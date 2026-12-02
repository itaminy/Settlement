import unittest

from PIL import Image

import generate_meadows_v7_2_3 as meadows


class MeadowsV723AtlasTest(unittest.TestCase):
    def test_atlases_match_deterministic_source(self):
        surfaces = [meadows.soil(i) for i in range(len(meadows.PALETTES))]
        plants = [meadows.vegetation(kind, i) for kind in meadows.KINDS for i in range(5)]
        self.assertEqual(22, len({image.tobytes() for image in surfaces}))
        self.assertEqual(40, len({image.tobytes() for image in plants}))
        for name, expected in (
            ("surfaces", meadows.sheet(surfaces, 6, 64, "RGB")),
            ("vegetation", meadows.sheet(plants, 8, 32)),
        ):
            with Image.open(meadows.ROOT / f"{name}.png") as image:
                self.assertEqual(expected.mode, image.mode)
                self.assertEqual(expected.size, image.size)
                self.assertEqual(expected.tobytes(), image.tobytes())

    def test_transparent_plant_margins(self):
        for kind in meadows.KINDS:
            for variant in range(5):
                left, top, right, bottom = meadows.vegetation(kind, variant).getbbox()
                self.assertGreaterEqual(min(left, top, 32 - right, 32 - bottom), 1)
