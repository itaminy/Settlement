import json
from collections import Counter
from itertools import combinations
from pathlib import Path
import unittest

from PIL import Image


ROOT = Path("resources/images/buildings_visual_v2")


class BuildingsAtlasTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.models = json.loads((ROOT / "models.json").read_text(encoding="utf-8"))
        cls.pages = {
            i: Image.open(ROOT / f"atlas-{i}.png")
            for i in {model["page"] for model in cls.models}
        }

    @classmethod
    def tearDownClass(cls):
        for page in cls.pages.values():
            page.close()

    def test_counts_and_metadata(self):
        self.assertEqual(94, len({model["id"] for model in self.models}))
        groups = Counter(model["category"] for model in self.models)
        for category in ("residential", "industry", "civic", "defence"):
            self.assertEqual(10, groups[category])
        self.assertEqual(30, groups["decoration"])
        self.assertEqual(9, groups["segment"])
        self.assertEqual(13, groups["material"])
        for model in self.models:
            self.assertGreater(model["height"], 0)
            self.assertTrue(model["purpose"])
            self.assertTrue(all(value >= 1 for value in model["footprint"]))
            self.assertTrue(all(0 <= x < n for x, n in zip(model["anchor"], model["sprite-size"])))

    def test_atlas_sprite_bounds(self):
        for page in self.pages.values():
            self.assertEqual({0, 255}, {alpha for _, alpha in page.getchannel("A").getcolors(256)})
        for model in self.models:
            image = self.pages[model["page"]]
            self.assertEqual("RGBA", image.mode)
            x, y, w, h = model["bounds"]
            self.assertEqual([w, h], model["sprite-size"])
            self.assertLessEqual(x + w, image.width)
            self.assertLessEqual(y + h, image.height)
            left, top, right, bottom = image.crop((x, y, x + w, y + h)).getbbox()
            self.assertGreaterEqual(min(left, top, w - right, h - bottom), 4, model["id"])
        for a, b in combinations(self.models, 2):
            if a["page"] == b["page"]:
                x, y, w, h = a["bounds"]
                u, v, s, t = b["bounds"]
                self.assertTrue(x+w <= u or u+s <= x or y+h <= v or v+t <= y)

    def test_team_markings_share_shape_but_not_color(self):
        flag = {}
        for model in self.models:
            if model["category"] == "team":
                x, y, w, h = model["bounds"]
                flag[model["id"]] = self.pages[model["page"]].crop((x, y, x + w, y + h))
        self.assertEqual(flag["banner-blue"].getchannel("A").tobytes(),
                         flag["banner-red"].getchannel("A").tobytes())
        self.assertNotEqual(flag["banner-blue"].tobytes(), flag["banner-red"].tobytes())

    def test_projected_wall_modules_have_no_empty_column_between_anchors(self):
        by_id = {model["id"]: model for model in self.models}
        for name in ("palisade", "timber-wall", "stone-wall"):
            straight = by_id[name + "--straight"]
            self.assertEqual([71, 14], straight["module-step"])
            canvas = Image.new("RGBA", (420, 290))
            for i, suffix in enumerate(("end", "straight", "corner")):
                model = by_id[name + "--" + suffix]
                x, y, w, h = model["bounds"]
                dx, dy = model["anchor"]
                part = self.pages[model["page"]].crop((x, y, x + w, y + h))
                canvas.alpha_composite(part, (110 + 71*i - dx, 160 + 14*i - dy))
            alpha = canvas.getchannel("A")
            for x in range(110, 253):
                self.assertIsNotNone(alpha.crop((x, 0, x+1, alpha.height)).getbbox(), (name, x))
