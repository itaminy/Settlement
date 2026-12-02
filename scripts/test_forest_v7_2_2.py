import unittest

from PIL import Image, ImageChops

from generate_forest_visual_v2 import ROOT
from generate_forest_v7_2_2 import polished_atlas


class ForestV722AtlasTest(unittest.TestCase):
    def test_export_matches_polish_and_preserves_approved_deciduous_art(self):
        with Image.open("resources/images/forest_v7_2_2/trees.png") as new, \
                Image.open(ROOT / "trees.png") as approved:
            self.assertEqual(polished_atlas().tobytes(), new.tobytes())
            diff = ImageChops.difference(new.getchannel("A"), approved.getchannel("A"))
            self.assertGreaterEqual(diff.getbbox()[1], 5 * 256)
            self.assertEqual(approved.crop((0, 0, 768, 1280)).tobytes(),
                             new.crop((0, 0, 768, 1280)).tobytes())
