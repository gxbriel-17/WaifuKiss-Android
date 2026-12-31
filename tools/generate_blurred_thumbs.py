"""Generate incremental pre-blurred WebP thumbnails for unique catalog artworks."""
import argparse
import json
from pathlib import Path


def collect_unique_arts(catalog_path: Path) -> list[str]:
    data = json.loads(catalog_path.read_text(encoding="utf-8-sig"))
    seen: set[str] = set()
    arts: list[str] = []
    for character in data.get("characters", []):
        for stage in character.get("stages", []):
            art = stage.get("art")
            if art and art not in seen:
                seen.add(art)
                arts.append(art)
    return arts


def thumb_rel_path(art: str) -> Path:
    return Path("thumbs") / Path(art).with_suffix(".webp")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--edition", default="hentai-clicker-desu")
    parser.add_argument("--output-dir", type=Path, default=None)
    parser.add_argument("--max-size", type=int, default=512)
    parser.add_argument("--blur-radius", type=float, default=18.0)
    parser.add_argument("--quality", type=int, default=80)
    args = parser.parse_args()

    root = Path(__file__).resolve().parents[1]
    assets_dir = root / "editions" / args.edition / "assets"
    out_root = args.output_dir if args.output_dir is not None else (assets_dir / "thumbs")
    catalog_path = assets_dir / "catalog.json"
    if not catalog_path.is_file():
        raise FileNotFoundError(f"Missing catalog: {catalog_path}")

    arts = collect_unique_arts(catalog_path)
    expected_thumbs = {out_root / Path(art).with_suffix(".webp") for art in arts}
    if out_root.is_dir():
        for existing in out_root.rglob("*.webp"):
            if existing not in expected_thumbs:
                existing.unlink()

    pending: list[tuple[Path, Path]] = []
    for art in arts:
        src = assets_dir / art
        if not src.is_file():
            continue
        dst = out_root / Path(art).with_suffix(".webp")
        if dst.is_file() and (src.stat().st_size <= 128 or dst.stat().st_mtime + 1.0 >= src.stat().st_mtime):
            continue
        pending.append((src, dst))

    if not pending:
        print(f"Blurred thumbs up to date ({len(arts)} unique arts).")
        return 0

    try:
        from PIL import Image, ImageFilter, ImageOps
    except ImportError:
        import shutil
        if all(src.stat().st_size <= 128 for src, _ in pending):
            for src, dst in pending:
                dst.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(src, dst)
            print(f"Copied {len(pending)} CI fixture thumb stubs (Pillow not installed).")
            return 0
        raise

    generated = 0
    for src, dst in pending:
        dst.parent.mkdir(parents=True, exist_ok=True)
        with Image.open(src) as raw:
            im = ImageOps.exif_transpose(raw)
            if im.mode not in ("RGB", "RGBA"):
                im = im.convert("RGBA" if "A" in im.getbands() else "RGB")
            im.thumbnail((args.max_size, args.max_size), Image.Resampling.LANCZOS)
            blurred = im.filter(ImageFilter.GaussianBlur(radius=args.blur_radius))
            blurred.save(dst, format="WEBP", quality=args.quality, method=6)
            generated += 1

    print(f"Generated {generated} blurred WebP thumbs ({len(arts)} total unique arts).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
