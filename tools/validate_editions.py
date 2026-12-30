"""Validate local edition manifests before Android compilation. No external dependencies."""
import hashlib
import json
import re
import sys
import argparse
from hp_curve import HP_DEFAULTS
from pathlib import Path

COLOR = re.compile(r"#[0-9a-fA-F]{6}")
IDENT = re.compile(r"[a-z0-9_-]+")
ART = re.compile(r"[a-zA-Z0-9_/-]+\.(webp|jpg|png)")


def validate(pack):
    errors, warnings = [], []
    root = pack / "assets"
    try:
        manifest = json.loads((root / "catalog.json").read_text(encoding="utf-8-sig"))
        if not isinstance(manifest, dict):
            raise ValueError("catalog must be an object")
    except (OSError, ValueError) as exc:
        return [str(exc)], warnings
    allow_placeholders = manifest.get("allowPlaceholders") is True
    chars = manifest.get("characters")
    if not isinstance(chars, list) or not chars:
        return ["characters must be a nonempty list"], warnings
    for key in ("title", "subtitle"):
        if not isinstance(manifest.get(key), str) or not manifest[key].strip():
            errors.append(f"missing {key}")
    if not COLOR.fullmatch(str(manifest.get("accent"))):
        errors.append("invalid accent")
    ids, used, digests = set(), set(), set()
    for c in chars:
        if not isinstance(c, dict):
            errors.append("character must be an object")
            continue
        cid = c.get("id")
        if not isinstance(cid, str) or not IDENT.fullmatch(cid) or cid in ids:
            errors.append(f"invalid or duplicate character ID: {cid}")
            continue
        ids.add(cid)
        if not isinstance(c.get("name"), str) or not c["name"].strip():
            errors.append(f"{cid}: missing name")
        if not COLOR.fullmatch(str(c.get("color"))):
            errors.append(f"{cid}: invalid color")
        stages = c.get("stages")
        if not isinstance(stages, list) or not stages:
            errors.append(f"{cid}: at least one stage required")
            continue
        template = c.get("hpTemplate")
        if template is not None and template != "recommended":
            errors.append(f"{cid}: invalid hpTemplate (expected recommended)")
        if template == "recommended" and len(stages) > 7:
            errors.append(f"{cid}: recommended HP template supports at most 7 stages")
        for i, stage in enumerate(stages, 1):
            label = f"{cid}/{i}"
            if not isinstance(stage, dict):
                errors.append(f"{label}: invalid stage")
                continue
            goal = stage.get("goal")
            if "goal" not in stage and template == "recommended" and len(stages) <= 7:
                pass
            elif type(goal) is not int or not 1 <= goal <= 1_000_000:
                errors.append(f"{label}: invalid goal")
            if not isinstance(stage.get("title"), str) or not stage["title"].strip():
                errors.append(f"{label}: missing title")
            if template == "recommended" and len(stages) in HP_DEFAULTS and type(goal) is int and goal != HP_DEFAULTS[len(stages)][i - 1]:
                warnings.append(f"{label}: manual HP {goal} differs from recommended {HP_DEFAULTS[len(stages)][i - 1]}")
            art = stage.get("art")
            if art is None and allow_placeholders:
                continue
            if not isinstance(art, str) or not ART.fullmatch(art) or any(not s or s in (".", "..") for s in art.split("/")):
                errors.append(f"{label}: invalid art path")
                continue
            if art.split("/", 1)[0].lower() == "originals":
                errors.append(f"{label}: catalog must not reference originals/: {art}")
                continue
            candidate = root / art
            if not candidate.resolve().is_relative_to(root.resolve()):
                errors.append(f"{label}: missing/invalid file {art}")
                continue
            file = candidate
            if not file.is_file():
                errors.append(f"{label}: missing selected asset {art} (originals are never packaged)")
                continue
            is_reused = art in used
            used.add(art)
            blob = file.read_bytes()
            digest = hashlib.sha256(blob).hexdigest()
            if not is_reused and digest in digests:
                errors.append(f"{label}: duplicate image bytes")
            digests.add(digest)
            ext = file.suffix
            valid = (ext == ".webp" and blob[:4] == b"RIFF" and blob[8:12] == b"WEBP"
                     or ext == ".png" and blob[:8] == b"\x89PNG\r\n\x1a\n"
                     or ext == ".jpg" and blob[:3] == b"\xff\xd8\xff")
            if not valid:
                errors.append(f"{label}: invalid image header")
            if len(blob) > 350 * 1024:
                warnings.append(f"{art}: {len(blob)//1024} KiB (target <= 350)")
    # Generated thumbnails correspond only to catalog-selected artwork.
    used.update(f"gallery_blur/{art}.webp" for art in tuple(used))
    # Candidate files under .optimized are an offline optimization workspace;
    # Gradle stages only paths referenced by catalog.json, so these never ship.
    extra = {p.relative_to(root).as_posix() for p in root.rglob("*") if p.is_file() and p.suffix.lower() in {".webp",".jpg",".jpeg",".png"} and ".optimized" not in p.relative_to(root).parts} - used
    if extra:
        errors.append("unused images: " + ", ".join(sorted(extra)))
    return errors, warnings


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--edition")
    args = parser.parse_args()
    packs = [Path("editions") / args.edition] if args.edition else sorted(p for p in Path("editions").iterdir() if p.is_dir())
    if not packs:
        return 1
    failed = False
    for pack in packs:
        errors, warnings = validate(pack)
        for warning in warnings:
            print(f"WARNING {pack.name}: {warning}")
        for error in errors:
            print(f"ERROR {pack.name}: {error}")
        print(f"{pack.name}: {'FAIL' if errors else 'OK'}")
        failed |= bool(errors)
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
