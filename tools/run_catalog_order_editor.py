"""Run the local browser editor for character/stage order and HP goals."""
from __future__ import annotations

import argparse
import json
import mimetypes
import os
import re
import tempfile
import shutil
import threading
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import unquote, urlsplit
from hp_curve import HP_DEFAULTS


PROJECT_ROOT = Path(__file__).resolve().parents[1]
EDITOR_FILE = Path(__file__).with_name("catalog-order-editor.html")
IDENTIFIER = re.compile(r"^[a-z0-9_-]+$")


def character_asset_root(art: str, character_id: str) -> Path | None:
    """Return a character-specific asset directory inferred from its catalog paths."""
    parts = Path(art).parts
    if len(parts) >= 3 and parts[0] == "webp":
        return Path(parts[0]) / parts[1]
    if len(parts) >= 3 and parts[1] == "webp":
        return Path(parts[0])
    if len(parts) == 2 and parts[0] == character_id:
        return Path(parts[0])
    return None


def is_under_art_root(art: str, root: Path) -> bool:
    parts = Path(art).parts
    return len(parts) > len(root.parts) and parts[:len(root.parts)] == root.parts


def unique_archive_path(root: Path, relative: Path, suffix: str) -> Path:
    destination = root / relative
    if not destination.exists():
        return destination
    number = 1
    while True:
        candidate = destination.with_name(f"{destination.name}.{suffix}-{number}")
        if not candidate.exists():
            return candidate
        number += 1


def make_handler(edition: str):
    assets_root = (PROJECT_ROOT / "editions" / edition / "assets").resolve()
    catalog_path = assets_root / "catalog.json"

    class Handler(BaseHTTPRequestHandler):
        server_version = "LocalCatalogEditor/1.0"

        def log_message(self, _format, *_args):
            pass

        def send_bytes(self, status: int, body: bytes, content_type: str):
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Content-Security-Policy", "default-src 'self'; img-src 'self'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'")
            self.end_headers()
            self.wfile.write(body)

        def send_json(self, status: int, value):
            body = json.dumps(value, ensure_ascii=False).encode("utf-8")
            self.send_bytes(status, body, "application/json; charset=utf-8")

        def read_catalog(self):
            raw = catalog_path.read_bytes()
            catalog = json.loads(raw.decode("utf-8-sig"))
            if not isinstance(catalog, dict) or not isinstance(catalog.get("characters"), list):
                raise ValueError("Некорректная структура catalog.json")
            return catalog, raw.startswith(b"\xef\xbb\xbf")

        def do_GET(self):
            route = urlsplit(self.path).path
            if route == "/":
                try:
                    self.send_bytes(200, EDITOR_FILE.read_bytes(), "text/html; charset=utf-8")
                except OSError as error:
                    self.send_json(500, {"error": str(error)})
                return
            if route == "/api/catalog":
                try:
                    catalog, _ = self.read_catalog()
                    for character in catalog["characters"]:
                        stages = character.get("stages", [])
                        defaults = HP_DEFAULTS.get(len(stages)) if character.get("hpTemplate") == "recommended" else None
                        for index, stage in enumerate(stages):
                            if "goal" not in stage and defaults is not None:
                                stage["goal"] = defaults[index]
                            art = stage.get("art")
                            if isinstance(art, str) and art:
                                candidate = (assets_root / art).resolve()
                                stage["_missing"] = not (candidate.is_relative_to(assets_root) and candidate.is_file())
                            else:
                                stage["_missing"] = True
                    catalog["_hpDefaults"] = {str(k): v for k, v in HP_DEFAULTS.items()}
                    self.send_json(200, catalog)
                except (OSError, ValueError, json.JSONDecodeError) as error:
                    self.send_json(500, {"error": str(error)})
                return
            if route == "/api/validate":
                try:
                    import validate_editions
                    errors, warnings = validate_editions.validate(PROJECT_ROOT / "editions" / edition)
                    self.send_json(200, {"errors": errors, "warnings": warnings})
                except Exception as error:
                    self.send_json(500, {"error": str(error)})
                return
            if route.startswith("/assets/"):
                relative = unquote(route[len("/assets/"):]).replace("\\", "/")
                candidate = (assets_root / relative).resolve()
                if not candidate.is_relative_to(assets_root) or not candidate.is_file():
                    self.send_json(404, {"error": "Файл не найден"})
                    return
                mime = mimetypes.guess_type(candidate.name)[0] or "application/octet-stream"
                try:
                    self.send_bytes(200, candidate.read_bytes(), mime)
                except OSError as error:
                    self.send_json(500, {"error": str(error)})
                return
            self.send_json(404, {"error": "Маршрут не найден"})

        def do_POST(self):
            origin = self.headers.get("Origin")
            if origin != f"http://127.0.0.1:{self.server.server_port}":
                self.send_json(403, {"error": "Запрос должен исходить из локального редактора"})
                return
            if urlsplit(self.path).path != "/api/catalog/order":
                self.send_json(404, {"error": "Маршрут не найден"})
                return
            try:
                size = int(self.headers.get("Content-Length", "0"))
                if size <= 0 or size > 2_000_000:
                    raise ValueError("Некорректный размер запроса")
                payload = json.loads(self.rfile.read(size).decode("utf-8"))
                catalog, had_bom = self.read_catalog()
                chars = catalog["characters"]
                old_art_paths = {
                    stage.get("art")
                    for char in chars if isinstance(char, dict)
                    for stage in char.get("stages", []) if isinstance(stage, dict)
                    if isinstance(stage.get("art"), str)
                }
                by_id = {char.get("id"): char for char in chars if isinstance(char, dict)}
                additions = payload.get("newCharacters", {})
                if not isinstance(additions, dict):
                    raise ValueError("Некорректный список новых героинь")
                for cid, char in additions.items():
                    if (not isinstance(cid, str) or not IDENTIFIER.fullmatch(cid) or cid in by_id
                            or not isinstance(char, dict) or char.get("id") != cid
                            or not isinstance(char.get("name"), str) or not char["name"].strip()
                            or not re.fullmatch(r"#[0-9a-fA-F]{6}", str(char.get("color")))):
                        raise ValueError("Некорректные данные новой героини")
                    stages = char.get("stages")
                    if not isinstance(stages, list) or not stages:
                        raise ValueError("Новой героине нужны арты")
                    for stage in stages:
                        art = stage.get("art") if isinstance(stage, dict) else None
                        if (not isinstance(art, str) or not re.fullmatch(r"[a-zA-Z0-9_/-]+\.(webp|jpg|png)", art)
                                or any(part in ("", ".", "..", "originals") for part in art.split("/"))):
                            raise ValueError("Некорректный путь арта")
                        candidate = (assets_root / art).resolve()
                        if not candidate.is_relative_to(assets_root) or not candidate.is_file():
                            raise ValueError(f"Архив арта не найден: {art}")
                    by_id[cid] = {key: char[key] for key in ("id", "name", "color", "subtitle", "stages", "hpTemplate") if key in char}
                order = payload.get("characterOrder")
                if (not isinstance(order, list) or not order or any(not isinstance(item, str) for item in order)
                        or len(set(order)) != len(order) or not set(order).issubset(by_id)):
                    raise ValueError("Список героинь изменился или содержит повторения; перезагрузи каталог")
                stage_orders = payload.get("stageOrders")
                hp_goals = payload.get("hpGoals")
                stage_titles = payload.get("stageTitles")
                character_names = payload.get("characterNames")
                active_ids = set(order)
                if (not isinstance(stage_orders, dict) or set(stage_orders) != active_ids
                        or not isinstance(hp_goals, dict) or set(hp_goals) != active_ids):
                    raise ValueError("В запросе отсутствуют порядок артов или HP")
                if stage_titles is not None and (not isinstance(stage_titles, dict) or set(stage_titles) != active_ids):
                    raise ValueError("Некорректный список названий этапов")
                if character_names is not None and (not isinstance(character_names, dict) or set(character_names) != active_ids):
                    raise ValueError("Некорректный список имён героинь")

                updated = []
                for character_id in order:
                    char = by_id[character_id]
                    stages = char.get("stages")
                    indices = stage_orders.get(character_id)
                    goals = hp_goals.get(character_id)
                    titles = stage_titles.get(character_id) if stage_titles is not None else None
                    if (not isinstance(stages, list) or not stages or not isinstance(indices, list) or not indices
                            or any(type(index) is not int or index < 0 or index >= len(stages) for index in indices)
                            or len(set(indices)) != len(indices)):
                        raise ValueError(f"Некорректный порядок этапов у {character_id}")
                    if not isinstance(goals, list) or len(goals) != len(indices) or any(type(goal) is not int or not 1 <= goal <= 1_000_000 for goal in goals):
                        raise ValueError(f"HP у {character_id}: укажи целые значения от 1 до 1 000 000 для каждого этапа")
                    if (titles is not None and (not isinstance(titles, list) or len(titles) != len(indices)
                            or any(not isinstance(title, str) or not title.strip() or len(title.strip()) > 80 for title in titles))):
                        raise ValueError(f"Названия этапов у {character_id}: укажи непустое название длиной до 80 символов для каждого этапа")
                    if isinstance(character_names, dict) and isinstance(character_names.get(character_id), str):
                        new_name = character_names[character_id].strip()
                        if new_name:
                            char["name"] = new_name
                    char["stages"] = [stages[index] for index in indices]
                    for stage_index, (stage, goal) in enumerate(zip(char["stages"], goals)):
                        if not isinstance(stage, dict):
                            raise ValueError(f"Некорректное описание этапа у {character_id}")
                        stage.pop("_missing", None)
                        stage["goal"] = goal
                        if titles is not None:
                            stage["title"] = titles[stage_index].strip()
                    if len(char["stages"]) > 7:
                        char.pop("hpTemplate", None)
                    updated.append(char)
                catalog.pop("_hpDefaults", None)
                catalog["characters"] = updated
                new_art_paths = {
                    stage.get("art")
                    for char in updated
                    for stage in char.get("stages", []) if isinstance(stage, dict)
                    if isinstance(stage.get("art"), str)
                }
                removed_art_paths = old_art_paths - new_art_paths
                deleted_ids = {char["id"] for char in chars} - active_ids
                deleted_art_roots = set()
                for character_id in deleted_ids:
                    for stage in by_id[character_id].get("stages", []):
                        art = stage.get("art") if isinstance(stage, dict) else None
                        if isinstance(art, str):
                            root = character_asset_root(art, character_id)
                            if root is not None:
                                deleted_art_roots.add(root)
                serialized = json.dumps(catalog, ensure_ascii=False, indent=2) + "\n"
                data = ("\ufeff" if had_bom else "").encode("utf-8") + serialized.encode("utf-8")
                with tempfile.NamedTemporaryFile("wb", dir=catalog_path.parent, prefix="catalog.", suffix=".tmp", delete=False) as temp:
                    temp.write(data)
                    temp_path = Path(temp.name)
                archived_root = PROJECT_ROOT / "editions" / edition / "removed-art"
                moved_files = []
                moved_folders = []
                try:
                    archived_folders = set()
                    for relative_root in sorted(deleted_art_roots, key=lambda path: path.as_posix()):
                        if any(is_under_art_root(art, relative_root) for art in new_art_paths):
                            continue
                        source = (assets_root / relative_root).resolve()
                        if not source.is_relative_to(assets_root) or not source.is_dir():
                            continue
                        destination = unique_archive_path(archived_root, relative_root, "removed")
                        if not destination.resolve().is_relative_to(archived_root.resolve()):
                            raise ValueError("Недопустимый путь папки с изображениями")
                        destination.parent.mkdir(parents=True, exist_ok=True)
                        os.replace(source, destination)
                        moved_folders.append((source, destination))
                        archived_folders.add(relative_root)
                    for relative in sorted(removed_art_paths):
                        if any(is_under_art_root(relative, root) for root in archived_folders):
                            continue
                        source = (assets_root / relative).resolve()
                        if not source.is_relative_to(assets_root) or not source.is_file():
                            continue
                        destination = (archived_root / relative).resolve()
                        if not destination.is_relative_to(archived_root.resolve()):
                            raise ValueError("Недопустимый путь изображения")
                        destination.parent.mkdir(parents=True, exist_ok=True)
                        if destination.exists():
                            destination = unique_archive_path(archived_root, Path(relative), "removed")
                        os.replace(source, destination)
                        moved_files.append((source, destination))
                    backup_dir = catalog_path.parent.parent / "catalog-backups"
                    backup_dir.mkdir(exist_ok=True)
                    with tempfile.NamedTemporaryFile(prefix="catalog-", suffix=".json", dir=backup_dir, delete=False) as backup:
                        backup_path = Path(backup.name)
                    shutil.copy2(catalog_path, backup_path)
                    os.replace(temp_path, catalog_path)
                    temp_path = None
                except Exception:
                    for source, destination in reversed(moved_files + moved_folders):
                        source.parent.mkdir(parents=True, exist_ok=True)
                        if destination.exists():
                            os.replace(destination, source)
                    raise
                finally:
                    if temp_path and temp_path.exists():
                        temp_path.unlink()
                self.send_json(200, {
                    "ok": True,
                    "characters": len(updated),
                    "archived": len(moved_files),
                    "archivedFolders": len(moved_folders),
                    "removedCharacters": len(deleted_ids),
                })
            except (OSError, ValueError, KeyError, TypeError, json.JSONDecodeError) as error:
                self.send_json(400, {"error": str(error)})

    return Handler


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--edition", default="hentai-clicker-desu", help="Папка редакции внутри editions/")
    parser.add_argument("--port", type=int, default=8765)
    args = parser.parse_args()
    if not IDENTIFIER.fullmatch(args.edition):
        parser.error("edition может содержать только латиницу в нижнем регистре, цифры, _ и -")
    edition_assets = PROJECT_ROOT / "editions" / args.edition / "assets"
    if not (edition_assets / "catalog.json").is_file():
        parser.error(f"Не найден каталог: {edition_assets / 'catalog.json'}")
    server = ThreadingHTTPServer(("127.0.0.1", args.port), make_handler(args.edition))
    url = f"http://127.0.0.1:{server.server_port}/"
    print(f"Редактор для {args.edition} запущен: {url}", flush=True)
    print("Оставь это окно открытым. Для остановки нажми Ctrl+C.", flush=True)
    threading.Timer(0.35, lambda: webbrowser.open(url)).start()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nЛокальный редактор остановлен.")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
