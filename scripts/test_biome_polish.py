import unittest
from io import BytesIO

from PIL import Image

import generate_biome_polish as generator


class BiomePolishTest(unittest.TestCase):
    def test_atlases_match_generator_and_contain_distinct_tiles(self):
        total = 0
        for group, atlas in generator.sheets():
            filename = generator.ROOT / f"{group}.png"
            count = len(dict(generator.GROUPS)[group].split())
            total += count
            with Image.open(filename) as stored:
                self.assertEqual(stored.mode, "RGBA")
                self.assertEqual(stored.size, (count * 32, 32))
                self.assertEqual(len({
                    stored.crop((i * 32, 0, (i + 1) * 32, 32)).tobytes()
                    for i in range(count)
                }), count)
            encoded = BytesIO()
            atlas.save(encoded, format="PNG", optimize=True)
            self.assertEqual(filename.read_bytes(), encoded.getvalue())
        self.assertEqual(total, 90)
