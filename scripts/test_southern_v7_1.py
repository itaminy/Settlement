import unittest

import numpy as np

from generate_southern_v7_1 import CELL, MATERIALS, cliff_faces, render


class SouthernTerrainTest(unittest.TestCase):
    def test_collision_faces_stay_inside_walls(self):
        blocked = np.zeros((80, 80), bool)
        blocked[14:59, 15:54] = True
        zero = np.zeros(blocked.shape, np.float32)
        face, _, cap = cliff_faces(blocked, zero + 73, zero, zero)
        self.assertFalse(face[~blocked].any())
        self.assertFalse(cap[~blocked].any())
        self.assertGreater(face[57, 23], face[15, 23])

    def test_tile_seed_and_protected_water(self):
        lut = np.array([[MATERIALS["mountain"], MATERIALS["canyon"]],
                        [MATERIALS["protected"], MATERIALS["dry"]]], np.uint8)
        heights = np.array([[75, 19], [0, 0]], np.float32)
        geometry = (0, 51, lut, heights, heights > 40)
        first = render(geometry, 33)
        self.assertTrue(np.array_equal(first, render(geometry, 33)))
        self.assertFalse(np.array_equal(first, render(geometry, 34)))
        self.assertTrue(first[:CELL, :, 3].any())
        self.assertEqual(int(first[CELL // 2, CELL // 2, 3]), 255)
        self.assertFalse(first[CELL:, :CELL, 3].any())
