"""Inventory and compare catalog content in an APK or an edition's assets."""
import argparse
import hashlib
import json
import struct
import sys
import zipfile
from pathlib import Path, PurePosixPath


def webp_size(data):
    if data[:4] != b"RIFF" or data[8:12] != b"WEBP":
        raise ValueError("not a WebP")
    pos = 12
    while pos + 8 <= len(data):
        kind = data[pos:pos + 4]
        length = struct.unpack_from("<I", data, pos + 4)[0]
        chunk = data[pos + 8:pos + 8 + length]
        if kind == b"VP8X" and len(chunk) >= 10:
            return [1 + int.from_bytes(chunk[4:7], "little"), 1 + int.from_bytes(chunk[7:10], "little")]
        if kind == b"VP8L" and len(chunk) >= 5 and chunk[0] == 0x2f:
            bits = int.from_bytes(chunk[1:5], "little")
            return [(bits & 0x3fff) + 1, ((bits >> 14) & 0x3fff) + 1]
        if kind == b"VP8 " and len(chunk) >= 10 and chunk[3:6] == b"\x9d\x01\x2a":
            w, h = struct.unpack_from("<HH", chunk, 6)
            return [w & 0x3fff, h & 0x3fff]
        pos += 8 + length + (length & 1)
    raise ValueError("missing WebP dimensions")


def inventory(read):
    catalog = json.loads(read("catalog.json"))
    heroes, ids, paths = [], set(), set()
    for hero in catalog["characters"]:
        hid = hero["id"]
        if hid in ids:
            raise ValueError(f"duplicate hero: {hid}")
        ids.add(hid)
        stages = []
        for index, stage in enumerate(hero["stages"]):
            path = stage["art"]
            if not path.startswith("webp/") or ".." in PurePosixPath(path).parts or "\\" in path:
                raise ValueError(f"unsafe art path: {path}")
            if path in paths:
                raise ValueError(f"duplicate art path: {path}")
            paths.add(path)
            data = read(path)
            stages.append({"position": index, **stage, "sha256": hashlib.sha256(data).hexdigest(),
                           "bytes": len(data), "dimensions": webp_size(data)})
        heroes.append({"position": len(heroes), **{k: v for k, v in hero.items() if k != "stages"}, "stages": stages})
    return {"schema": 1, "characters": heroes}


def check_preserved(result, expected):
    current = {h["id"]: h for h in result["characters"]}
    for position, hero in enumerate(expected["characters"]):
        found = current.get(hero["id"])
        # Pending unlocks in existing saves store the target as an index.
        if not found or found["position"] != position:
            return f"Existing hero index changed: {hero['id']}"
        old = [(s["art"], s["sha256"]) for s in hero["stages"]]
        new = [(s["art"], s["sha256"]) for s in found["stages"]]
        if new[:len(old)] != old:
            return f"Existing content changed: {hero['id']}"
    return None


def main():
    parser = argparse.ArgumentParser()
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--apk", type=Path)
    source.add_argument("--assets", type=Path)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--reference", type=Path)
    parser.add_argument("--music-from", type=Path, help="Require identical MP3 files from this directory")
    parser.add_argument("--preserve-existing", action="store_true",
                        help="Allow additions while preserving existing hero IDs and art identity")
    args = parser.parse_args()
    if args.apk:
        with zipfile.ZipFile(args.apk) as archive:
            result = inventory(lambda path: archive.read("assets/" + path))
            selected = {"assets/" + s["art"] for h in result["characters"] for s in h["stages"]}
            packaged = {n for n in archive.namelist() if n.startswith("assets/webp/") and not n.endswith("/")}
            if packaged != selected:
                raise ValueError("APK contains unreferenced or missing art")
            if args.music_from:
                tracks = sorted(args.music_from.glob("*.mp3"))
                if not tracks:
                    raise ValueError("No required music tracks found")
                expected = {"assets/music/" + p.name for p in tracks}
                actual = {n for n in archive.namelist() if n.startswith("assets/music/") and not n.endswith("/")}
                if actual != expected:
                    raise ValueError("APK music inventory differs from source")
                for track in tracks:
                    if archive.read("assets/music/" + track.name) != track.read_bytes():
                        raise ValueError(f"APK music differs: {track.name}")
    else:
        result = inventory(lambda path: (args.assets / path).read_bytes())
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if args.reference:
        expected = json.loads(args.reference.read_text(encoding="utf-8"))
        if args.preserve_existing:
            error = check_preserved(result, expected)
            if error:
                print(error, file=sys.stderr)
                return 1
        elif result != expected:
            print("Content differs from reference", file=sys.stderr)
            return 1
    print(f"Characters: {len(result['characters'])}; arts: {sum(len(c['stages']) for c in result['characters'])}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
