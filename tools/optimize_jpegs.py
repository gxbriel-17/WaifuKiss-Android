"""One-pass, pixel-verified jpegtran optimization for catalog JPEGs."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import subprocess
import tempfile
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

from PIL import Image, ImageChops, ImageOps


def locate_source(art: str, assets: Path, originals: Path) -> Path:
    for root in (assets, originals):
        path = (root / art).resolve()
        if path.is_file() and path.is_relative_to(root.resolve()):
            return path
    raise FileNotFoundError(f"Missing source for {art}")


def identical_pixels(source: Path, candidate: Path) -> bool:
    try:
        with Image.open(source) as a, Image.open(candidate) as b:
            # Compare exactly what the decoders produce; keep EXIF orientation intact.
            if a.size != b.size or a.mode not in ("RGB", "L") or b.mode not in ("RGB", "L"):
                return False
            if a.info.get("exif") != b.info.get("exif") or a.info.get("icc_profile") != b.info.get("icc_profile"):
                return False
            return ImageChops.difference(a.copy(), b.copy()).getbbox() is None
    except Exception:
        return False


def optimize_one(art: str, source: Path, dest_root: Path, jpegtran: str) -> tuple[str, Path | None, int, str]:
    rel = Path(art)
    if rel.parts and rel.parts[0] == dest_root.name:
        rel = Path(*rel.parts[1:])
    output = dest_root / rel
    output.parent.mkdir(parents=True, exist_ok=True)
    fd, temporary_name = tempfile.mkstemp(suffix=".jpg", dir=output.parent)
    os.close(fd)
    temporary = Path(temporary_name)
    try:
        result = subprocess.run(
            [jpegtran, "-optimize", "-copy", "all", "-outfile", str(temporary), str(source)],
            capture_output=True, text=True, timeout=180,
        )
        if result.returncode != 0 or not temporary.is_file():
            return art, None, source.stat().st_size, "jpegtran failed"
        if temporary.stat().st_size >= source.stat().st_size:
            return art, None, source.stat().st_size, "not smaller"
        if not identical_pixels(source, temporary):
            return art, None, source.stat().st_size, "pixel/metadata verification failed"
        os.replace(temporary, output)
        return art, output, output.stat().st_size, "optimized"
    finally:
        temporary.unlink(missing_ok=True)


def main() -> int:
    batch_started = time.monotonic()
    parser = argparse.ArgumentParser()
    parser.add_argument("--edition", default="hentai-clicker-desu")
    parser.add_argument("--jpegtran", required=True)
    parser.add_argument("--jobs", type=int, default=max(2, min(8, os.cpu_count() or 4)))
    args = parser.parse_args()
    edition = Path(__file__).resolve().parents[1] / "editions" / args.edition
    assets, originals = edition / "assets", edition / "originals"
    catalog_path = assets / "catalog.json"
    catalog = json.loads(catalog_path.read_text(encoding="utf-8"))
    stages = [stage for character in catalog["characters"] for stage in character["stages"]]
    arts = list(dict.fromkeys(stage["art"] for stage in stages if str(stage.get("art", "")).lower().endswith((".jpg", ".jpeg"))))
    sources = {art: locate_source(art, assets, originals) for art in arts}
    dest_root = assets / "jpegtran"
    changed: dict[str, str] = {}
    counts = {"optimized": 0, "not smaller": 0, "pixel/metadata verification failed": 0, "jpegtran failed": 0}
    before = sum(source.stat().st_size for source in sources.values())
    with ThreadPoolExecutor(max_workers=max(1, args.jobs)) as pool:
        futures = [pool.submit(optimize_one, art, source, dest_root, args.jpegtran) for art, source in sources.items()]
        for future in as_completed(futures):
            art, output, size, status = future.result()
            counts[status] += 1
            if output:
                changed[art] = output.relative_to(assets).as_posix()
            print(f"{status}: {art}" + (f" ({size:,} bytes)" if output else ""), flush=True)
    if changed:
        for stage in stages:
            if stage.get("art") in changed:
                stage["art"] = changed[stage["art"]]
        temporary_catalog = catalog_path.with_suffix(".json.tmp")
        temporary_catalog.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        os.replace(temporary_catalog, catalog_path)
    after = sum((assets / changed.get(art, art)).stat().st_size for art in arts)
    print(json.dumps({"stages": len(stages), "unique_images": len(set(s["art"] for s in stages)), "jpeg_sources": len(arts), "webp_references_untouched": sum(str(s.get("art", "")).lower().endswith(".webp") for s in stages), "result": counts, "jpeg_bytes_before": before, "jpeg_bytes_after": after, "saved_bytes": before-after, "jobs": args.jobs, "batch_seconds": round(time.monotonic() - batch_started, 3)}, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
