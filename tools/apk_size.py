"""Measure APK ZIP entries without extracting contents."""
import sys
from collections import Counter
from pathlib import Path
from zipfile import ZipFile

for name in sys.argv[1:]:
    totals = Counter()
    with ZipFile(name) as archive:
        entries = archive.infolist()
        for info in entries:
            path = info.filename
            group = ("DEX" if path.endswith(".dex") else "assets" if path.startswith("assets/")
                     else "native" if path.startswith("lib/") else "resources" if path.startswith("res/") or path == "resources.arsc"
                     else "other")
            totals[group] += info.compress_size
        print(f"\n{Path(name).name}: {Path(name).stat().st_size / 1048576:.2f} MiB")
        for group, size in totals.most_common():
            print(f"{group:12} {size / 1048576:8.2f} MiB")
        print("Largest entries (compressed):")
        for info in sorted(entries, key=lambda entry: entry.compress_size, reverse=True)[:10]:
            print(f"{info.compress_size / 1024:9.1f} KiB  {info.filename}")
