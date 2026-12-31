"""Generate and verify release provenance without embedding local paths or secrets."""
import argparse
import hashlib
import json
import re
import subprocess
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
METADATA = "build-provenance.json"


def digest(stream):
    h = hashlib.sha256()
    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
        h.update(chunk)
    return h.hexdigest()


def inventory(edition):
    if not re.fullmatch(r"[a-z0-9_-]+", edition):
        raise ValueError("Invalid edition")
    base = ROOT / "editions" / edition / "assets"
    catalog = json.loads((base / "catalog.json").read_text(encoding="utf-8-sig"))
    names = {"catalog.json"}
    for hero in catalog["characters"]:
        for stage in hero["stages"]:
            if stage.get("art"):
                names.add(stage["art"])
    names.update(p.relative_to(base).as_posix() for p in (base / "music").glob("*.mp3"))
    if not any(n.startswith("music/") for n in names):
        raise ValueError("Edition music is missing")
    result = {}
    for name in sorted(names):
        path = (base / name).resolve()
        if not path.is_relative_to(base.resolve()) or "originals" in Path(name).parts:
            raise ValueError(f"Unsafe asset: {name}")
        with path.open("rb") as f:
            result[name] = digest(f)
    return result


def resource_inventory():
    base = ROOT / "app/src/main/res"
    files = {p.relative_to(base).as_posix(): p for p in base.rglob("*") if p.is_file()}
    available = {(name.split("/")[0].split("-")[0], path.stem)
                 for name, path in files.items() if "/" in name}
    sources = list((ROOT / "app/src/main/java").rglob("*.kt"))
    sources += list((ROOT / "app/src/main").rglob("*.xml"))
    required = set()
    for source in sources:
        text = source.read_text(encoding="utf-8-sig")
        required.update(re.findall(r"(?<![\w.])R\.(raw|font|drawable|mipmap)\.(\w+)", text))
        required.update(re.findall(r"@(?:\+)?(raw|font|drawable|mipmap)/(\w+)", text))
    missing = sorted(required - available)
    if missing:
        raise ValueError("Missing local Android resources: " + ", ".join(f"{t}/{n}" for t, n in missing))
    result = {}
    for name, path in sorted(files.items()):
        with path.open("rb") as f:
            result[name] = digest(f)
    return result


def manifest_hash(files):
    return hashlib.sha256(json.dumps(files, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def generate(args):
    files = inventory(args.edition)
    resources = resource_inventory()
    metadata = {
        "schema": 1, "variant": "release", "edition": args.edition,
        "applicationId": args.application_id, "versionName": args.version_name,
        "versionCode": args.version_code, "gitSha": args.sha,
        "dirty": args.dirty == "true", "assetManifestSha256": manifest_hash(files),
        "assets": files, "androidResources": resources,
        "resourceManifestSha256": manifest_hash(resources),
    }
    out = Path(args.output)
    out.mkdir(parents=True, exist_ok=True)
    (out / METADATA).write_text(json.dumps(metadata, sort_keys=True, separators=(",", ":")), encoding="utf-8")


def verify(args):
    apk = Path(args.apk)
    with zipfile.ZipFile(apk) as z:
        meta = json.loads(z.read("assets/" + METADATA))
        expected = inventory(args.edition)
        resources = resource_inventory()
        if (meta["variant"] != "release" or meta["edition"] != args.edition
                or meta["applicationId"] != args.application_id
                or meta["versionName"] != args.version_name or meta["versionCode"] != args.version_code
                or meta["gitSha"] != args.sha or meta["dirty"] or meta["assets"] != expected
                or meta["assetManifestSha256"] != manifest_hash(expected)
                or meta["androidResources"] != resources
                or meta["resourceManifestSha256"] != manifest_hash(resources)):
            raise ValueError("APK provenance does not match the requested clean release")
        for name, sha in expected.items():
            with z.open("assets/" + name) as f:
                if digest(f) != sha:
                    raise ValueError(f"APK asset mismatch: {name}")
        # Raw audio and fonts are packaged byte-for-byte, even when R8
        # renames their ZIP entries. Drawables and XML are compiled by AAPT.
        binary_hashes = {sha for name, sha in resources.items()
                         if name.split("/")[0].split("-")[0] in {"raw", "font"}
                         and Path(name).suffix.lower() in {".wav", ".mp3", ".ttf", ".otf"}}
        packaged_hashes = set()
        for entry in z.infolist():
            if entry.filename.startswith("res/") and Path(entry.filename).suffix.lower() in {".wav", ".mp3", ".ttf", ".otf"}:
                with z.open(entry) as f:
                    packaged_hashes.add(digest(f))
        if not binary_hashes <= packaged_hashes:
            raise ValueError("Some Android audio/font resources are missing from the APK")
        allowed = set(expected) | {METADATA}
        thumbs = {"thumbs/" + str(Path(name).with_suffix(".webp")).replace(chr(92), "/")
                  for name in expected if name.startswith("webp/")}
        allowed.update(thumbs)
        names = set(z.namelist())
        for name in thumbs:
            if "assets/" + name not in names:
                raise ValueError(f"Missing generated thumbnail: {name}")
        for name in names:
            if name.startswith("assets/") and not name.endswith("/"):
                relative = name.removeprefix("assets/")
                if relative not in allowed and not relative.startswith("dexopt/"):
                    raise ValueError(f"Unexpected APK asset: {name}")
    badging = subprocess.check_output([args.aapt, "dump", "badging", str(apk)], text=True, encoding="utf-8")
    package = re.search(r"package: name='([^']+)' versionCode='([^']+)' versionName='([^']*)'", badging)
    if not package or package.groups() != (args.application_id, str(args.version_code), args.version_name):
        raise ValueError("APK package/version mismatch")
    if "application-debuggable" in badging:
        raise ValueError("Debuggable APK is not a production release")
    cert = None
    if args.apksigner:
        output = subprocess.check_output([args.apksigner, "verify", "--print-certs", str(apk)], text=True, encoding="utf-8")
        match = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-fA-F]+)", output)
        if not match:
            raise ValueError("No signing certificate")
        cert = match.group(1).lower()
        if args.cert and cert != args.cert.replace(":", "").lower():
            raise ValueError("Signing certificate differs from the expected certificate")
    with apk.open("rb") as f:
        apk_sha = digest(f)
    print(json.dumps({"apk": str(apk.resolve()), "sha256": apk_sha, "certificateSha256": cert,
                      **{k: meta[k] for k in ("gitSha", "edition", "variant", "applicationId",
                                               "versionName", "versionCode", "assetManifestSha256")}},
                     ensure_ascii=False))


def main():
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(dest="action", required=True)
    for action in ("generate", "verify"):
        s = sub.add_parser(action)
        s.add_argument("--edition", required=True)
        s.add_argument("--application-id", required=True)
        s.add_argument("--version-name", required=True)
        s.add_argument("--version-code", required=True, type=int)
        s.add_argument("--sha", required=True)
        if action == "generate":
            s.add_argument("--dirty", choices=("true", "false"), required=True)
            s.add_argument("--output", required=True)
        else:
            s.add_argument("--apk", required=True)
            s.add_argument("--aapt", required=True)
            s.add_argument("--apksigner")
            s.add_argument("--cert")
    sub.add_parser("check-local")
    args = p.parse_args()
    try:
        if args.action == "check-local":
            resource_inventory()
        else:
            (generate if args.action == "generate" else verify)(args)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile, subprocess.CalledProcessError) as exc:
        p.exit(1, f"Provenance error: {exc}\n")


if __name__ == "__main__":
    main()
