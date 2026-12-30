"""Create disposable resources for Kotlin source checks. Never use for release."""
import argparse
import json
import shutil
import struct
import wave
import zlib
from pathlib import Path


def png_pixel():
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"\x00\x00\x00\x00\xff"))
            + chunk(b"IEND", b""))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--font", required=True, type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    res = root / "app/src/main/res"
    catalog = root / "editions/hentai-clicker-desu/assets/catalog.json"
    data = json.loads(catalog.read_text(encoding="utf-8-sig"))
    pixel = png_pixel()

    def create(path, content):
        if not path.exists() and not path.with_suffix(".webp").exists():
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(content)

    for character in data["characters"]:
        for stage in character["stages"]:
            art = stage.get("art")
            if art:
                path = catalog.parent / art
                if not path.resolve().is_relative_to(catalog.parent.resolve()):
                    raise ValueError("Invalid artwork path")
                # Packaging only. JVM tests do not decode these assets.
                create(path, pixel)
    for character in data["characters"]:
        for stage in character["stages"]:
            art = stage.get("art")
            if art:
                thumb_path = root / "app/build/generated/editionThumbs/main/thumbs" / Path(art).with_suffix(".webp")
                create(thumb_path, pixel)
    create(res / "drawable/ic_hud_heart.png", pixel)
    for name in ("affinity_ticket", "ic_launcher_foreground", "loading_bg", "loading_heart_marker"):
        create(res / "drawable-nodpi" / (name + ".png"), pixel)
    for density in ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"):
        create(res / ("mipmap-" + density) / "ic_launcher.png", pixel)
    if not args.font.is_file():
        raise FileNotFoundError(args.font)
    for name in ("rubik_regular", "rubik_medium", "rubik_bold", "nunito_wght", "onest_wght"):
        target = res / "font" / (name + ".ttf")
        if not target.exists():
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(args.font, target)
    for index in range(1, 13):
        target = res / "raw" / f"tap_{index:02}.wav"
        if not target.exists():
            target.parent.mkdir(parents=True, exist_ok=True)
            with wave.open(str(target), "wb") as output:
                output.setparams((1, 2, 8000, 0, "NONE", "not compressed"))
                output.writeframes(b"\x00\x00" * 80)


if __name__ == "__main__":
    main()
