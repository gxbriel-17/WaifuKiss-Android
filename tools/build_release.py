#!/usr/bin/env python3
"""
Reproducible production Release build & preflight verifier for Waifu Kiss.

Checks before building:
1. Git repository state (HEAD SHA, branch, clean tracked working tree unless --allow-dirty).
2. Edition catalog and local assets (webp, music) via tools/validate_editions.py.
3. Required local app resources (raw sound effects, Rubik fonts, launcher/HUD drawables).
4. Signing configuration (signing/signing.properties + keystore file) unless --allow-unsigned.
5. Runs release unit tests, lintRelease, and assembleRelease with explicit Git SHA & version flags.
6. Verifies the output APK filename (contains versionName, versionCode, and Git SHA) and prints SHA-256.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

REQUIRED_FONTS = ("rubik_regular", "rubik_medium", "rubik_bold")
REQUIRED_NODPI = ("affinity_ticket", "ic_launcher_foreground", "loading_bg", "loading_heart_marker")
REQUIRED_MIPMAPS = ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")


def run(cmd: list[str], cwd: Path = ROOT, capture: bool = False) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        cmd,
        cwd=str(cwd),
        check=True,
        text=True,
        capture_output=capture,
        encoding="utf-8",
        errors="replace",
    )


def get_git_state(cwd: Path = ROOT) -> tuple[str, str, bool]:
    sha = run(["git", "rev-parse", "--short=7", "HEAD"], cwd=cwd, capture=True).stdout.strip()
    branch = run(["git", "rev-parse", "--abbrev-ref", "HEAD"], cwd=cwd, capture=True).stdout.strip()
    status = run(["git", "status", "--porcelain", "--untracked-files=no"], cwd=cwd, capture=True).stdout.strip()
    return branch, sha, bool(status)


def find_resource_with_ext(directory: Path, stem: str, exts: tuple[str, ...]) -> Path | None:
    for ext in exts:
        candidate = directory / f"{stem}{ext}"
        if candidate.is_file():
            return candidate
    return None


def verify_local_resources(root: Path, edition: str, require_music: bool = True) -> list[str]:
    errors: list[str] = []
    assets_dir = root / "editions" / edition / "assets"
    catalog_path = assets_dir / "catalog.json"
    if not catalog_path.is_file():
        errors.append(f"Missing catalog: {catalog_path}")
        return errors

    catalog = json.loads(catalog_path.read_text(encoding="utf-8-sig"))
    for ch in catalog.get("characters", []):
        for st in ch.get("stages", []):
            art = st.get("art")
            if art and not (assets_dir / art).is_file():
                errors.append(f"Missing art asset: {assets_dir / art}")

    if require_music and edition == "hentai-clicker-desu":
        music_dir = assets_dir / "music"
        mp3s = sorted(music_dir.glob("*.mp3")) if music_dir.is_dir() else []
        if len(mp3s) < 6:
            errors.append(f"Expected >= 6 music MP3 tracks in {music_dir}, found {len(mp3s)}")

    res_dir = root / "app" / "src" / "main" / "res"
    if not find_resource_with_ext(res_dir / "drawable", "ic_hud_heart", (".png", ".webp")):
        errors.append("Missing res/drawable/ic_hud_heart.(png|webp)")
    for name in REQUIRED_NODPI:
        if not find_resource_with_ext(res_dir / "drawable-nodpi", name, (".png", ".webp")):
            errors.append(f"Missing res/drawable-nodpi/{name}.(png|webp)")
    for density in REQUIRED_MIPMAPS:
        if not find_resource_with_ext(res_dir / f"mipmap-{density}", "ic_launcher", (".png", ".webp")):
            errors.append(f"Missing res/mipmap-{density}/ic_launcher.(png|webp)")
    for font in REQUIRED_FONTS:
        if not (res_dir / "font" / f"{font}.ttf").is_file():
            errors.append(f"Missing res/font/{font}.ttf")
    for idx in range(1, 13):
        wav = res_dir / "raw" / f"tap_{idx:02}.wav"
        if not wav.is_file():
            errors.append(f"Missing {wav}")
    return errors


def verify_signing(root: Path) -> tuple[bool, str]:
    props_file = root / "signing" / "signing.properties"
    if not props_file.is_file():
        return False, f"Missing {props_file}"
    props: dict[str, str] = {}
    for line in props_file.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        props[k.strip()] = v.strip()
    store_rel = props.get("storeFile", "")
    if not store_rel:
        return False, "signing.properties is missing storeFile"
    store_path = (root / store_rel).resolve() if not Path(store_rel).is_absolute() else Path(store_rel)
    if not store_path.is_file():
        return False, f"Keystore file not found: {store_path}"
    for key in ("storePassword", "keyAlias", "keyPassword"):
        if not props.get(key):
            return False, f"signing.properties is missing {key}"
    return True, f"Release keystore verified ({store_path.name}, alias={props['keyAlias']})"


def expected_apk_name(edition: str, version_name: str, version_code: int, git_sha: str, git_dirty: bool) -> str:
    slug = "waifu-kiss" if edition == "hentai-clicker-desu" else edition
    dirty = "-dirty" if git_dirty else ""
    return f"{slug}-v{version_name}-vc{version_code}-{git_sha}{dirty}-release.apk"


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--edition", default="hentai-clicker-desu")
    parser.add_argument("--version-code", type=int, default=4)
    parser.add_argument("--version-name", default="1.1")
    parser.add_argument("--allow-dirty", action="store_true", help="Allow uncommitted changes in tracked files")
    parser.add_argument("--allow-unsigned", action="store_true", help="Allow unsigned release build when signing.properties is absent")
    parser.add_argument("--skip-checks", action="store_true", help="Skip unit tests and lint (assembleRelease only)")
    parser.add_argument("--dry-run", action="store_true", help="Run preflight checks only without calling Gradle")
    args = parser.parse_args()

    branch, sha, dirty = get_git_state(ROOT)
    print(f"[Git] branch={branch} sha={sha} dirty={dirty}")
    if dirty and not args.allow_dirty:
        print("ERROR: Tracked files have uncommitted changes. Commit/stash them or pass --allow-dirty.", file=sys.stderr)
        return 2

    res_errors = verify_local_resources(ROOT, args.edition)
    if res_errors:
        for err in res_errors:
            print(f"ERROR: {err}", file=sys.stderr)
        return 3
    print(f"[Resources] edition={args.edition} OK")

    run([sys.executable, str(ROOT / "tools" / "validate_editions.py")], cwd=ROOT)

    signing_ok, signing_msg = verify_signing(ROOT)
    print(f"[Signing] {signing_msg}")
    if not signing_ok and not args.allow_unsigned:
        print("ERROR: Release signing is required for production APK. Pass --allow-unsigned for unsigned test builds.", file=sys.stderr)
        return 4

    apk_name = expected_apk_name(args.edition, args.version_name, args.version_code, sha, dirty)
    apk_path = ROOT / "app" / "build" / "outputs" / "apk" / "release" / apk_name
    if args.dry_run:
        print(f"[DryRun] Expected APK: {apk_path}")
        return 0

    gradle_cmd = [str(ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew"))]
    if not (ROOT / "gradle" / "wrapper" / "gradle-wrapper.jar").is_file():
        gradle_cmd = ["gradle"]

    tasks = [":app:assembleRelease"] if args.skip_checks else [":app:testReleaseUnitTest", ":app:lintRelease", ":app:assembleRelease"]
    cmd = gradle_cmd + tasks + [
        f"-Pedition={args.edition}",
        f"-PgameVersionCode={args.version_code}",
        f"-PgameVersionName={args.version_name}",
        f"-PgitSha={sha}",
        f"-PgitDirty={'true' if dirty else 'false'}",
        f"-PrequireReleaseSigning={'false' if args.allow_unsigned else 'true'}",
        "--no-daemon",
    ]
    print("[Gradle]", " ".join(cmd))
    run(cmd, cwd=ROOT)

    if not apk_path.is_file():
        unsigned_candidate = apk_path.with_name(apk_apk := apk_name.replace("-release.apk", "-release-unsigned.apk"))
        if args.allow_unsigned and unsigned_candidate.is_file():
            apk_path = unsigned_candidate
        else:
            print(f"ERROR: Expected APK not found at {apk_path}", file=sys.stderr)
            return 5

    digest = sha256_file(apk_path)
    size_mib = apk_path.stat().st_size / (1024 * 1024)
    print(f"[Artifact] {apk_path}")
    print(f"[Size]     {size_mib:.2f} MiB")
    print(f"[SHA-256]  {digest}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
