import unittest

from PIL import Image

import generate_forest_visual_v2 as forest


class ForestVisualV2Test(unittest.TestCase):
    def test_trees_are_reproducible_with_distinct_silhouettes(self):
        models = [forest.model(i, a) for i in range(9) for a in range(3)]
        self.assertEqual(27, len({im.getchannel("A").tobytes() for im in models}))
        expected = forest.sheet(models, 3, 256)
        with Image.open(forest.ROOT / "trees.png") as exported:
            self.assertEqual("RGBA", exported.mode)
            self.assertEqual(expected.size, exported.size)
            self.assertEqual(expected.tobytes(), exported.tobytes())

    def test_clear_edges_and_consistent_trunk_anchor(self):
        for species in range(9):
            sizes = []
            for age in range(3):
                tree = forest.model(species, age)
                l, t, r, b = tree.getbbox()
                self.assertGreaterEqual(min(l, t, 256 - r, 256 - b), 3)
                self.assertNotEqual(0, tree.getpixel((128, forest.BASE))[3])
                sizes.append(b - t)
            young, mature, old = sizes
            self.assertLess(young, mature)
            self.assertLess(mature, old)

    def test_soil_atlas(self):
        with Image.open(forest.ROOT / "soil.png") as image:
            self.assertEqual("RGB", image.mode)
            self.assertEqual((576, 288), image.size)
            self.assertEqual(forest.sheet([forest.material(i) for i in range(18)], 6, 96, "RGB").tobytes(),
                             image.tobytes())
