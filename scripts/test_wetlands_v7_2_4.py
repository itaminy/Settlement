import unittest

from PIL import Image

import generate_wetlands_v7_2_4 as wet


class WetlandAssetsTest(unittest.TestCase):
    def test_atlases_match_source(self):
        sprites = [wet.plant(kind, j) for kind in wet.PLANTS for j in range(4)]
        pads = [wet.water(i) for i in range(10)]
        sources = (
            ("ground", [wet.surface(i) for i in range(16)], 4, 64, "RGB"),
            ("plants", sprites, 8, 48, "RGBA"),
            ("water", pads, 5, 32, "RGBA"),
            ("banks", [wet.bank(i) for i in range(8)], 4, 32, "RGBA"),
        )
        for filename, images, columns, size, mode in sources:
            self.assertEqual(len(images), len({im.tobytes() for im in images}))
            with Image.open(wet.ROOT / f"{filename}.png") as image:
                generated = wet.sheet(images, columns, size, mode)
                self.assertEqual(generated.mode, image.mode)
                self.assertEqual(generated.size, image.size)
                self.assertEqual(generated.tobytes(), image.tobytes())
        for image in sprites + pads:
            x, y, r, b = image.getbbox()
            self.assertGreaterEqual(min(x, y, image.width - r, image.height - b), 1)
