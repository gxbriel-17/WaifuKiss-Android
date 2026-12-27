import json
import tempfile
import unittest
from pathlib import Path
from validate_editions import validate


class ValidateTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.pack = Path(self.tmp.name) / "demo"
        self.assets = self.pack / "assets"
        self.assets.mkdir(parents=True)
        self.catalog = dict(title="Demo", subtitle="Test", accent="#AA00BB", allowPlaceholders=True,
                            characters=[dict(id="one", name="One", color="#112233",
                                             stages=[dict(title=str(i), goal=50) for i in range(5)])])

    def run_validation(self):
        (self.assets / "catalog.json").write_text(json.dumps(self.catalog), encoding="utf-8")
        return validate(self.pack)[0]

    def test_demo(self):
        self.assertEqual([], self.run_validation())

    def test_variable_stage_counts(self):
        for count in (1, 2, 3, 5, 7, 12):
            with self.subTest(count=count):
                self.catalog["characters"][0]["stages"] = [
                    dict(title=str(i), goal=100 - i) for i in range(count)]
                self.assertEqual([], self.run_validation())

    def test_mixed_stage_counts(self):
        for count in (1, 2, 9):
            self.catalog["characters"].append(dict(id=f"char_{count}", name="Example",
                color="#112233", stages=[dict(title=str(i), goal=50) for i in range(count)]))
        self.assertEqual([], self.run_validation())

    def test_empty_stages(self):
        self.catalog["characters"][0]["stages"] = []
        self.assertTrue(self.run_validation())

    def test_missing_art(self):
        self.catalog["allowPlaceholders"] = False
        self.assertTrue(self.run_validation())

    def test_recommended_hp_template_with_manual_override(self):
        character = self.catalog["characters"][0]
        character["hpTemplate"] = "recommended"
        for stage in character["stages"]:
            stage.pop("goal")
        character["stages"][2]["goal"] = 275
        self.assertEqual([], self.run_validation())

    def test_unknown_hp_template_is_rejected(self):
        self.catalog["characters"][0]["hpTemplate"] = "fast"
        self.assertTrue(self.run_validation())

    def test_bad_goal(self):
        self.catalog["characters"][0]["stages"][0]["goal"] = True
        self.assertTrue(self.run_validation())

    def test_unused_art(self):
        (self.assets / "unused.png").write_bytes(b"unused")
        self.assertTrue(self.run_validation())

    def test_duplicate_id(self):
        self.catalog["characters"].append(self.catalog["characters"][0])
        self.assertTrue(self.run_validation())
