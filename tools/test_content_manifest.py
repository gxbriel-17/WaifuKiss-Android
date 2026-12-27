import unittest
from tools.content_manifest import check_preserved, inventory, webp_size
from copy import deepcopy
import json


def sample_webp(width, height):
    bits = (width - 1) | ((height - 1) << 14)
    chunk = b"\x2f" + bits.to_bytes(4, "little")
    return b"RIFF" + (18).to_bytes(4, "little") + b"WEBPVP8L" + (5).to_bytes(4, "little") + chunk + b"\0"


class ContentManifestTest(unittest.TestCase):
    def test_inventory_preserves_identity_and_dimensions(self):
        catalog = {"characters": [{"id": "hero", "stages": [{"art": "webp/hero/01.webp", "goal": 10}]}]}
        files = {"catalog.json": json.dumps(catalog).encode(), "webp/hero/01.webp": sample_webp(20, 30)}
        manifest = inventory(files.__getitem__)
        stage = manifest["characters"][0]["stages"][0]
        self.assertEqual(stage["dimensions"], [20, 30])
        self.assertEqual(stage["goal"], 10)
        self.assertEqual(len(stage["sha256"]), 64)

    def test_duplicate_art_is_rejected(self):
        catalog = {"characters": [{"id": "hero", "stages": [{"art": "webp/a.webp"}] * 2}]}
        files = {"catalog.json": json.dumps(catalog).encode(), "webp/a.webp": sample_webp(1, 1)}
        with self.assertRaisesRegex(ValueError, "duplicate art"):
            inventory(files.__getitem__)

    def test_invalid_image_is_rejected(self):
        with self.assertRaises(ValueError):
            webp_size(b"invalid")

    def test_existing_indices_and_art_are_preserved(self):
        expected = {"characters": [{"id": "a", "stages": [{"art": "a", "sha256": "123"}]}]}
        current = {"characters": [{"id": "a", "position": 0, "stages": [{"art": "a", "sha256": "123"}]}]}
        self.assertIsNone(check_preserved(current, expected))
        changed = deepcopy(current)
        changed["characters"][0]["position"] = 1
        self.assertIsNotNone(check_preserved(changed, expected))
        changed = deepcopy(current)
        changed["characters"][0]["stages"][0]["sha256"] = "456"
        self.assertIsNotNone(check_preserved(changed, expected))


if __name__ == "__main__":
    unittest.main()
