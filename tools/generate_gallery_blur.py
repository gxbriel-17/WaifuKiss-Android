from pathlib import Path
from PIL import Image, ImageFilter, ImageOps
from concurrent.futures import ThreadPoolExecutor
import argparse
import json
import os


def generate(assets, jobs):
    catalog = json.loads((assets / "catalog.json").read_text(encoding="utf-8-sig"))
    arts = sorted({s["art"] for c in catalog["characters"] for s in c["stages"] if s.get("art")})
    root = assets.resolve()

    def prepare(art):
        source = (root / art).resolve()
        if not source.is_relative_to(root) or Path(art).is_absolute() or ".." in Path(art).parts:
            raise ValueError(f"Invalid art path: {art}")
        target = root / "gallery_blur" / (art + ".webp")
        if target.is_file() and target.stat().st_mtime_ns >= source.stat().st_mtime_ns:
            return target.stat().st_size, False
        target.parent.mkdir(parents=True, exist_ok=True)
        temp = target.with_suffix(".tmp")
        try:
            with Image.open(source) as image:
                image = ImageOps.exif_transpose(image)
                image.thumbnail((512, 512), Image.Resampling.LANCZOS)
                image = image.convert("RGBA" if "A" in image.getbands() or "transparency" in image.info else "RGB")
                blurred = image.filter(ImageFilter.GaussianBlur(radius=max(12, max(image.size) * 0.04)))
                blurred.save(temp, format="WEBP", quality=80, method=4)
            os.replace(temp, target)
        finally:
            temp.unlink(missing_ok=True)
        return target.stat().st_size, True

    with ThreadPoolExecutor(max_workers=jobs) as pool:
        results = list(pool.map(prepare, arts))
    print(f"Gallery blur: {len(results)} files, {sum(n for n, _ in results)} bytes, "
          f"{sum(changed for _, changed in results)} generated")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--assets", type=Path, required=True)
    parser.add_argument("--jobs", type=int, default=4)
    args = parser.parse_args()
    if args.jobs < 1:
        parser.error("--jobs must be positive")
    generate(args.assets, args.jobs)
