import unittest

from PIL import Image

from generate_world_v7_2_final import ROOT, cascade


class WorldV72FinalArtTest(unittest.TestCase):
    def test_waterfall_frames_are_distinct_reproducible_cutouts(self):
        frames = [cascade(i) for i in range(8)]
        self.assertEqual(8, len({im.tobytes() for im in frames}))
        for i, frame in enumerate(frames):
            with Image.open(ROOT / f"fall-{i}.png") as art:
                self.assertEqual(("RGBA", (320, 188)), (art.mode, art.size))
                self.assertEqual(frame.tobytes(), art.tobytes())
                x, y, right, bottom = art.getbbox()
                self.assertGreaterEqual(min(x, y, 320 - right, 188 - bottom), 4)
