import unittest
import csv
import hashlib
import tempfile
from pathlib import Path

from build_release import (REQUIRED_TAP_WAVS, REQUIRED_VOICE_WAVS, expected_apk_name,
                           verify_audio_sources, verify_local_resources, verify_signing)
from verify_installed_apk import parse_dumpsys_package


class BuildReliabilityTest(unittest.TestCase):
    def test_expected_apk_name_includes_version_and_sha(self):
        self.assertEqual(
            expected_apk_name("hentai-clicker-desu", "1.1", 4, "3b7bf1a", False),
            "waifu-kiss-v1.1-vc4-3b7bf1a-release.apk",
        )
        self.assertEqual(
            expected_apk_name("hentai-clicker-desu", "1.1", 4, "3b7bf1a", True),
            "waifu-kiss-v1.1-vc4-3b7bf1a-dirty-release.apk",
        )
        self.assertEqual(
            expected_apk_name("demo", "1.2", 5, "abcdef1", False),
            "demo-v1.2-vc5-abcdef1-release.apk",
        )

    def test_parse_dumpsys_package_extracts_git_metadata(self):
        sample = """
Packages:
  Package [com.gxbriel.waifukiss] (1234abcd):
    versionCode=4 minSdk=26 targetSdk=35
    versionName=1.1
    firstInstallTime=2026-12-20 12:00:00
    lastUpdateTime=2026-12-31 03:10:00
    metaData={dev.gxbriel.lite.git_sha=3b7bf1a, dev.gxbriel.lite.git_dirty=false, dev.gxbriel.lite.edition=hentai-clicker-desu}
"""
        info = parse_dumpsys_package("com.gxbriel.waifukiss", sample)
        self.assertEqual(info.version_code, 4)
        self.assertEqual(info.version_name, "1.1")
        self.assertEqual(info.git_sha, "3b7bf1a")
        self.assertEqual(info.git_dirty, "false")
        self.assertEqual(info.edition, "hentai-clicker-desu")
        self.assertEqual(info.last_update_time, "2026-12-31 03:10:00")

    def test_parse_dumpsys_package_handles_missing_metadata(self):
        sample = """
  Package [com.gxbriel.waifukiss] (1234abcd):
    versionCode=3 minSdk=26 targetSdk=35
    versionName=1.1
"""
        info = parse_dumpsys_package("com.gxbriel.waifukiss", sample)
        self.assertEqual(info.version_code, 3)
        self.assertIsNone(info.git_sha)
        self.assertIsNone(info.git_dirty)
        self.assertIsNone(info.edition)

    def test_verify_local_resources_detects_missing_root(self):
        errors = verify_local_resources(Path("/nonexistent/waifu-kiss-root"), "hentai-clicker-desu")
        self.assertTrue(len(errors) >= 1)

    def test_required_audio_counts(self):
        self.assertEqual(len(REQUIRED_TAP_WAVS), 12)
        self.assertEqual(len(REQUIRED_VOICE_WAVS), 74)

    def test_audio_hashes_detect_tampering(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            raw = root / "app/src/main/res/raw"
            raw.mkdir(parents=True)
            manifest = root / "docs/voice-audit/resource-sha256.csv"
            manifest.parent.mkdir(parents=True)
            with manifest.open("w", newline="", encoding="utf8") as stream:
                writer = csv.writer(stream)
                writer.writerow(["name", "sha256"])
                for stem in REQUIRED_VOICE_WAVS + REQUIRED_TAP_WAVS:
                    name = stem + ".wav"
                    data = name.encode()
                    (raw / name).write_bytes(data)
                    writer.writerow([name, hashlib.sha256(data).hexdigest()])
            self.assertEqual(verify_audio_sources(root), [])
            (raw / (REQUIRED_TAP_WAVS[0] + ".wav")).write_bytes(b"changed")
            self.assertTrue(any("SHA-256 mismatch" in e for e in verify_audio_sources(root)))

    def test_signing_resolves_relative_to_properties(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            signing = root / "signing"
            signing.mkdir()
            (signing / "key.p12").write_bytes(b"fixture")
            (signing / "signing.properties").write_text(
                "storeFile=key.p12\nstorePassword=test\nkeyAlias=test\nkeyPassword=test\n",
                encoding="utf8")
            self.assertTrue(verify_signing(root)[0])


if __name__ == "__main__":
    unittest.main()
