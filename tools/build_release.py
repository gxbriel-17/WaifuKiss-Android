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
import collections
import csv
import re
import shutil
import tempfile
import hashlib
import json
import os
import subprocess
import sys
import zipfile
from pathlib import Path

from content_manifest import inventory

ROOT = Path(__file__).resolve().parents[1]

PRODUCTION_CERT_SHA256 = "c4952e188f59c9a9b6a0efe06bc6ac4336903bb7b10997774e088c30e1c85171"
REQUIRED_FONTS = ("rubik_regular", "rubik_medium", "rubik_bold")
REQUIRED_NODPI = ("affinity_ticket", "ic_launcher_foreground", "loading_bg", "loading_heart_marker")
REQUIRED_MIPMAPS = ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
REQUIRED_TAP_WAVS = tuple(f"tap_{idx:02}" for idx in range(1, 13))
REQUIRED_VOICE_WAVS = tuple(
    [
        f"voice_{group}_{idx}"
        for group in ("original", "up15", "down15", "up25")
        for idx in range(3, 18)
    ]
    + [
        "voice_short_ah_1", "voice_short_ah_6", "voice_short_ah_11", "voice_short_ah_12",
        "voice_short_oh_2", "voice_short_oh_3", "voice_short_oh_4", "voice_short_oh_5",
        "voice_short_oh_7", "voice_short_oh_13", "voice_short_oh_14",
        "voice_short_mmm_8", "voice_short_mmm_9", "voice_short_mmm_10",
    ]
)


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
    errors: list[str] = verify_audio_sources(root)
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
    for stem in REQUIRED_TAP_WAVS:
        wav = res_dir / "raw" / f"{stem}.wav"
        if not wav.is_file():
            errors.append(f"Missing {wav}")
    for stem in REQUIRED_VOICE_WAVS:
        wav = res_dir / "raw" / f"{stem}.wav"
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
    raw = Path(store_rel)
    candidates = [raw] if raw.is_absolute() else [props_file.parent / raw, root / raw]
    store_path = next((p.resolve() for p in candidates if p.is_file()), candidates[0].resolve())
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


def find_sdk_tool(name: str, root: Path = ROOT) -> Path | None:
    candidates: list[Path] = []
    for env_key in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        val = os.environ.get(env_key)
        if val:
            candidates.append(Path(val))
    local_props = root / "local.properties"
    if local_props.is_file():
        for line in local_props.read_text(encoding="utf-8", errors="ignore").splitlines():
            if line.startswith("sdk.dir="):
                raw = line.split("=", 1)[1].strip().replace("\\:", ":").replace("\\\\", "\\")
                candidates.append(Path(raw))
    exe_names = [f"{name}.bat", f"{name}.exe", name] if os.name == "nt" else [name]
    for sdk in candidates:
        build_tools = sdk / "build-tools"
        if build_tools.is_dir():
            for ver_dir in sorted(build_tools.iterdir(), reverse=True):
                for exe in exe_names:
                    candidate = ver_dir / exe
                    if candidate.is_file():
                        return candidate
    return None


def verify_built_apk(
    apk_path: Path,
    root: Path,
    edition: str,
    expected_app_id: str,
    expected_version_code: int,
    expected_version_name: str,
    require_signed: bool,
    expected_cert_sha256: str | None = PRODUCTION_CERT_SHA256,
) -> dict[str, object]:
    with zipfile.ZipFile(apk_path) as archive:
        result = inventory(lambda p: archive.read("assets/" + p))
        selected = {"assets/" + s["art"] for h in result["characters"] for s in h["stages"]}
        packaged = {n for n in archive.namelist() if n.startswith("assets/webp/") and not n.endswith("/")}
        if packaged != selected:
            raise ValueError(f"APK art mismatch: missing={len(selected - packaged)}, extra={len(packaged - selected)}")

    aapt2 = find_sdk_tool("aapt2", root)
    if aapt2 is None:
        raise FileNotFoundError("aapt2 not found in Android SDK build-tools")
    badging = subprocess.check_output(
        [str(aapt2), "dump", "badging", str(apk_path)],
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    m = re.search(r"package:\s+name='([^']+)'\s+versionCode='(\d+)'\s+versionName='([^']*)'", badging)
    if not m:
        raise ValueError("Failed to parse applicationId/versionCode/versionName from aapt2 badging")
    app_id, ver_code, ver_name = m.group(1), int(m.group(2)), m.group(3)
    if app_id != expected_app_id:
        raise ValueError(f"APK applicationId {app_id} != expected {expected_app_id}")
    if ver_code != expected_version_code or ver_name != expected_version_name:
        raise ValueError(f"APK version {ver_name} ({ver_code}) != expected {expected_version_name} ({expected_version_code})")

    resources_out = subprocess.check_output(
        [str(aapt2), "dump", "resources", str(apk_path)],
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    raw_names = set(re.findall(r"resource 0x[0-9a-fA-F]+ raw/([a-z0-9_]+)", resources_out))
    missing_tap = [s for s in REQUIRED_TAP_WAVS if s not in raw_names]
    missing_voice = [s for s in REQUIRED_VOICE_WAVS if s not in raw_names]
    if missing_tap or missing_voice:
        raise ValueError(f"APK missing raw audio resources: tap={missing_tap[:5]}, voice={missing_voice[:5]}")

    apksigner = find_sdk_tool("apksigner", root)
    if apksigner is None:
        raise FileNotFoundError("apksigner not found in Android SDK build-tools")
    sig_proc = subprocess.run(
        [str(apksigner), "verify", "--print-certs", str(apk_path)],
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    cert_sha256 = ""
    if sig_proc.returncode != 0:
        if require_signed:
            raise ValueError(f"apksigner verify failed:\n{sig_proc.stderr or sig_proc.stdout}")
    else:
        combined = (sig_proc.stdout or "") + "\n" + (sig_proc.stderr or "")
        cm = re.search(r"SHA-256 digest:\s*([0-9a-fA-F]+)", combined)
        cert_sha256 = cm.group(1).lower() if cm else ""
        if require_signed and expected_cert_sha256 and cert_sha256 != expected_cert_sha256.lower():
            raise ValueError(f"APK cert SHA-256 {cert_sha256} != expected production {expected_cert_sha256}")

    return {
        "applicationId": app_id,
        "versionName": ver_name,
        "versionCode": ver_code,
        "certSha256": cert_sha256,
        "tapWavsInApk": len([s for s in REQUIRED_TAP_WAVS if s in raw_names]),
        "voiceWavsInApk": len([s for s in REQUIRED_VOICE_WAVS if s in raw_names]),
        "heroes": len(result["characters"]),
        "arts": len(selected),
    }



def verify_audio_sources(root: Path) -> list[str]:
    manifest = root / "docs" / "voice-audit" / "resource-sha256.csv"
    expected = {name + ".wav" for name in REQUIRED_VOICE_WAVS + REQUIRED_TAP_WAVS}
    try:
        with manifest.open(encoding="utf-8-sig", newline="") as stream:
            rows = list(csv.DictReader(stream))
        hashes = {row["name"]: row["sha256"].lower() for row in rows}
    except (OSError, KeyError, csv.Error) as exc:
        return [f"Cannot read audio hash manifest: {exc}"]
    if len(rows) != len(hashes) or set(hashes) != expected:
        return ["Audio manifest must contain exactly the required 74 voice and 12 tap files"]
    errors = []
    raw = root / "app/src/main/res/raw"
    for name, digest in hashes.items():
        path = raw / name
        if not re.fullmatch(r"[0-9a-f]{64}", digest):
            errors.append(f"Invalid SHA-256 for {name}")
        elif not path.is_file():
            errors.append(f"Missing audio: {name}")
        elif sha256_file(path) != digest:
            errors.append(f"Audio SHA-256 mismatch: {name}")
    return errors


def sdk_tool(name: str) -> str:
    found = find_sdk_tool(name)
    if found is None:
        raise RuntimeError(f"Android SDK tool not found: {name}")
    return str(found)


def certificate_fingerprints(apk: Path) -> tuple[str, ...]:
    result = run([sdk_tool("apksigner"), "verify", "--print-certs", str(apk)], capture=True)
    fingerprints = re.findall(r"^(?:Signer #\d+|V\d+ Signer:) certificate SHA-256 digest: ([0-9a-fA-F]+)\s*$",
                              result.stdout, re.MULTILINE)
    if not fingerprints:
        raise RuntimeError("apksigner did not return signer certificate SHA-256")
    return tuple(sorted({x.lower() for x in fingerprints}))


def installed_fingerprints(application_id: str, serial: str | None) -> tuple[str, ...]:
    adb = shutil.which("adb")
    if not adb:
        raise RuntimeError("adb not found")
    command = [adb] + (["-s", serial] if serial else [])
    result = run(command + ["shell", "pm", "path", application_id], capture=True)
    paths = [line.removeprefix("package:").strip() for line in result.stdout.splitlines()
             if line.startswith("package:")]
    base = next((path for path in paths if path.endswith("/base.apk")), None)
    if not base:
        raise RuntimeError(f"Installed production package not found: {application_id}")
    scratch = ROOT / ".local-audit"
    scratch.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="installed-cert-", dir=scratch) as tmp:
        apk = Path(tmp) / "base.apk"
        run(command + ["pull", base, str(apk)], capture=True)
        return certificate_fingerprints(apk)


def zip_sha256(archive: zipfile.ZipFile, name: str) -> str:
    digest = hashlib.sha256()
    with archive.open(name) as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def verify_apk(apk: Path, edition: str, application_id: str, version_name: str,
               version_code: int, serial: str | None, expected_git_sha: str | None = None) -> dict:
    # The existing verifier checks raw Android resource names as well as APK identity.
    packaged = verify_built_apk(apk, ROOT, edition, application_id, version_code, version_name, True,
                                PRODUCTION_CERT_SHA256 if application_id == "com.gxbriel.waifukiss" else None)
    badging = run([sdk_tool("aapt"), "dump", "badging", str(apk)], capture=True).stdout
    package_line = next((line for line in badging.splitlines() if line.startswith("package: ")), "")
    fields = dict(re.findall(r"\b(name|versionCode|versionName)='([^']*)'", package_line))
    if (fields.get("name"), fields.get("versionName"), fields.get("versionCode")) != (
            application_id, version_name, str(version_code)):
        raise RuntimeError(f"APK identity mismatch: {fields}")

    errors = verify_audio_sources(ROOT)
    if errors:
        raise RuntimeError("; ".join(errors))
    raw = ROOT / "app/src/main/res/raw"
    expected_audio = collections.Counter(sha256_file(raw / n) for n in (name + ".wav" for name in REQUIRED_VOICE_WAVS + REQUIRED_TAP_WAVS))
    assets = ROOT / "editions" / edition / "assets"
    catalog = json.loads((assets / "catalog.json").read_text(encoding="utf-8-sig"))
    required_assets = {"catalog.json"}
    required_assets.update(stage["art"] for character in catalog["characters"]
                           for stage in character["stages"] if stage.get("art"))
    required_assets.update(p.relative_to(assets).as_posix() for p in (assets / "music").glob("*.mp3"))
    with zipfile.ZipFile(apk) as archive:
        names = set(archive.namelist())
        provenance = json.loads(archive.read("assets/apk-provenance.json"))
        if (provenance.get("applicationId"), provenance.get("versionName"), provenance.get("versionCode"),
                provenance.get("edition")) != (application_id, version_name, version_code, edition):
            raise RuntimeError("APK provenance identity mismatch")
        if expected_git_sha and provenance.get("gitSha") != expected_git_sha:
            raise RuntimeError("APK provenance Git SHA mismatch")
        # R8 may rename raw resource paths. Compare the actual WAV bytes.
        packaged_audio = collections.Counter(zip_sha256(archive, n) for n in names if n.endswith(".wav"))
        if expected_audio - packaged_audio:
            raise RuntimeError("APK is missing or changed required voice/tap WAV content")
        for name in sorted(required_assets):
            entry = "assets/" + name
            if entry not in names or zip_sha256(archive, entry) != sha256_file(assets / name):
                raise RuntimeError(f"Missing or changed APK edition asset: {name}")

    certificate = certificate_fingerprints(apk)
    installed = installed_fingerprints(application_id, serial)
    if certificate != installed:
        raise RuntimeError("APK certificate differs from installed production certificate")
    return {
        "gitSha": provenance.get("gitSha"),
        "gitDirty": provenance.get("gitDirty"),
        "applicationId": application_id,
        "versionName": version_name,
        "versionCode": version_code,
        "certificateSha256": list(certificate),
        "installedCertificateMatch": True,
        "voiceWavVerified": len(REQUIRED_VOICE_WAVS),
        "tapWavVerified": len(REQUIRED_TAP_WAVS),
        "editionAssetsVerified": len(required_assets),
        "apk": str(apk.resolve()),
        "apkSha256": sha256_file(apk),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--edition", default="hentai-clicker-desu")
    parser.add_argument("--version-code", type=int, default=4)
    parser.add_argument("--version-name", default="1.1")
    parser.add_argument("--application-id")
    parser.add_argument("--device-serial")
    parser.add_argument("--verify-apk", type=Path, help="Verify an existing signed APK")
    parser.add_argument("--allow-dirty", action="store_true")
    parser.add_argument("--skip-checks", action="store_true", help="Skip unit tests and lint")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    if not re.fullmatch(r"[a-z0-9_-]+", args.edition):
        parser.error("Invalid edition")
    application_id = args.application_id or (
        "com.gxbriel.waifukiss" if args.edition == "hentai-clicker-desu"
        else "dev.gxbriel.lite." + args.edition.replace("-", "_")
    )
    try:
        branch, sha, dirty = get_git_state(ROOT)
        print(f"[Git] branch={branch} sha={sha} dirty={dirty}", flush=True)
        if dirty and not args.allow_dirty and not args.verify_apk:
            raise RuntimeError("Tracked files are dirty; commit changes or use --allow-dirty")
        errors = verify_local_resources(ROOT, args.edition)
        if errors:
            raise RuntimeError("; ".join(errors))
        run([sys.executable, str(ROOT / "tools/validate_editions.py")])
        signing_ok, message = verify_signing(ROOT)
        if not signing_ok:
            raise RuntimeError(message)
        print("[Signing] Configuration and keystore present", flush=True)
        # Fail before an expensive build if the production installation is unavailable.
        installed_fingerprints(application_id, args.device_serial)
        apk = args.verify_apk or ROOT / "app/build/outputs/apk/release" / expected_apk_name(
            args.edition, args.version_name, args.version_code, sha, dirty)
        if args.dry_run:
            print(f"[DryRun] {apk}")
            return 0
        if not args.verify_apk:
            wrapper = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
            gradle = str(wrapper) if (ROOT / "gradle/wrapper/gradle-wrapper.jar").is_file() else shutil.which("gradle")
            if not gradle:
                raise RuntimeError("Gradle not found")
            tasks = [":app:assembleRelease"] if args.skip_checks else [
                ":app:testReleaseUnitTest", ":app:lintRelease", ":app:assembleRelease"]
            cmd = [gradle, *tasks, f"-Pedition={args.edition}", f"-PgameId={application_id}",
                   f"-PgameVersionCode={args.version_code}", f"-PgameVersionName={args.version_name}",
                   f"-PgitSha={sha}", f"-PgitDirty={str(dirty).lower()}",
                   "-PrequireReleaseSigning=true", "--no-daemon"]
            run(cmd)
        if not apk.is_file():
            raise RuntimeError(f"APK not found: {apk}")
        result = verify_apk(apk, args.edition, application_id, args.version_name,
                            args.version_code, args.device_serial, None if args.verify_apk else sha)
        print(json.dumps(result, ensure_ascii=False, indent=2))
        return 0
    except (OSError, ValueError, KeyError, RuntimeError, subprocess.CalledProcessError,
            zipfile.BadZipFile) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
