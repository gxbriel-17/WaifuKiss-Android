#!/usr/bin/env python3
"""
Verify the APK installed on a connected Android device via ADB against local Git HEAD
or an explicit expected Git SHA / versionCode.
"""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


@dataclass(frozen=True)
class InstalledPackageInfo:
    package_name: str
    version_code: int | None
    version_name: str | None
    git_sha: str | None
    git_dirty: str | None
    edition: str | None
    first_install_time: str | None
    last_update_time: str | None


def parse_dumpsys_package(package_name: str, output: str) -> InstalledPackageInfo:
    vc_match = re.search(r"\bversionCode=(\d+)", output)
    vn_match = re.search(r"\bversionName=([^\s]+)", output)
    first_match = re.search(r"\bfirstInstallTime=([^\r\n]+)", output)
    last_match = re.search(r"\blastUpdateTime=([^\r\n]+)", output)
    sha_match = re.search(r"dev\.gxbriel\.lite\.git_sha=([^\s,}]+)", output)
    dirty_match = re.search(r"dev\.gxbriel\.lite\.git_dirty=([^\s,}]+)", output)
    edition_match = re.search(r"dev\.gxbriel\.lite\.edition=([^\s,}]+)", output)

    return InstalledPackageInfo(
        package_name=package_name,
        version_code=int(vc_match.group(1)) if vc_match else None,
        version_name=vn_match.group(1) if vn_match else None,
        git_sha=sha_match.group(1) if sha_match else None,
        git_dirty=dirty_match.group(1) if dirty_match else None,
        edition=edition_match.group(1) if edition_match else None,
        first_install_time=first_match.group(1).strip() if first_match else None,
        last_update_time=last_match.group(1).strip() if last_match else None,
    )


def get_head_sha(root: Path = ROOT) -> str:
    res = subprocess.run(
        ["git", "rev-parse", "--short=7", "HEAD"],
        cwd=str(root),
        check=True,
        capture_output=True,
        text=True,
    )
    return res.stdout.strip()


def fetch_dumpsys(package_name: str, serial: str | None) -> str:
    cmd = ["adb"]
    if serial:
        cmd.extend(["-s", serial])
    cmd.extend(["shell", "dumpsys", "package", package_name])
    res = subprocess.run(cmd, check=True, capture_output=True, text=True, encoding="utf-8", errors="replace")
    return res.stdout


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--package", default="com.gxbriel.waifukiss")
    parser.add_argument("--serial", default=None, help="ADB device serial")
    parser.add_argument("--expected-sha", default=None, help="Expected 7-char Git SHA (defaults to local HEAD)")
    parser.add_argument("--expected-version-code", type=int, default=None)
    parser.add_argument("--expected-version-name", default=None)
    args = parser.parse_args()

    expected_sha = args.expected_sha or get_head_sha(ROOT)
    raw = fetch_dumpsys(args.package, args.serial)
    if f"Unable to find package: {args.package}" in raw or "versionCode=" not in raw:
        print(f"MISMATCH: Package {args.package} is not installed on device.", file=sys.stderr)
        return 1

    info = parse_dumpsys_package(args.package, raw)
    print(f"Package:      {info.package_name}")
    print(f"Version:      {info.version_name} (code={info.version_code})")
    print(f"Git SHA:      {info.git_sha or '<missing>'} (dirty={info.git_dirty or '<missing>'})")
    print(f"Edition:      {info.edition or '<missing>'}")
    print(f"Updated:      {info.last_update_time}")
    print(f"Expected SHA: {expected_sha}")

    failures: list[str] = []
    if info.git_sha != expected_sha:
        failures.append(f"Git SHA mismatch: installed={info.git_sha!r} expected={expected_sha!r}")
    if info.git_dirty == "true":
        failures.append("Installed APK was built from a dirty working tree (git_dirty=true)")
    if args.expected_version_code is not None and info.version_code != args.expected_version_code:
        failures.append(f"versionCode mismatch: installed={info.version_code} expected={args.expected_version_code}")
    if args.expected_version_name is not None and info.version_name != args.expected_version_name:
        failures.append(f"versionName mismatch: installed={info.version_name!r} expected={args.expected_version_name!r}")

    if failures:
        for item in failures:
            print(f"MISMATCH: {item}", file=sys.stderr)
        return 2

    print("MATCH: Installed APK matches expected Git commit and metadata.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
