from pathlib import Path
import unittest

from PIL import Image

import generate_forest_v7_2_1 as forest


class ForestAtlasesTest(unittest.TestCase):
    def test_export_matches_deterministic_source(self):
        for filename, expected in (
            ("trees", forest.sheet([forest.tree(i, a) for i in range(9) for a in range(3)], 3, 128)),
            ("understory", forest.sheet([forest.prop(k, v) for k in forest.PROPS for v in range(2)], 6, 32)),
            ("soil", forest.sheet([forest.soil(i) for i in range(18)], 6, 96, "RGB")),
        ):
            with Image.open(Path(forest.ROOT, f"{filename}.png")) as sheet:
                self.assertEqual(expected.mode, sheet.mode)
                self.assertEqual(expected.size, sheet.size)
                self.assertEqual(expected.tobytes(), sheet.tobytes())

    def test_tree_borders_and_silhouettes(self):
        variants = [forest.tree(i, a) for i in range(9) for a in range(3)]
        self.assertEqual(27, len({im.getchannel("A").tobytes() for im in variants}))
        for im in variants:
            left, top, right, bottom = im.getbbox()
            self.assertGreaterEqual(min(left, top, 128 - right, 128 - bottom), 3)

    def test_understory_is_fully_visible(self):
        for kind in forest.PROPS:
            for variant in range(2):
                im = forest.prop(kind, variant)
                left, top, right, bottom = im.getbbox()
                self.assertGreaterEqual(min(left, top, 32 - right, 32 - bottom), 1)
