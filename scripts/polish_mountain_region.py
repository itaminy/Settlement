"""Finish the existing regional render and generate a seamless valley underlay."""
import argparse
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter
from scipy.ndimage import distance_transform_edt, gaussian_filter


def smooth(low, high, values):
    t = np.clip((values - low) / (high - low), 0, 1)
    return t * t * (3 - 2 * t)


def noise(rng, width, height, step):
    cells = rng.integers(0, 256, (height // step + 2, width // step + 2), dtype=np.uint8)
    return np.asarray(Image.fromarray(cells).resize((width, height), Image.Resampling.BICUBIC)) / 255.0


def polish(source, destination):
    rng = np.random.default_rng(711)
    with Image.open(source) as raw:
        rgba = np.asarray(raw.convert("RGBA"))
    height, width = rgba.shape[:2]
    inside = rgba[..., 3] > 125
    depth = distance_transform_edt(inside)
    grain = noise(rng, width, height, 5)
    patch = noise(rng, width, height, 47)
    y, x = np.ogrid[:height, :width]
    local_y = (y - 32) / 32
    alpha = rgba[..., 3] * smooth(0.3, 3.5 + 6 * grain, depth)
    alpha *= smooth(0, 6, local_y + (patch-.5)*4)
    rock = rgba[..., :3].astype(np.float32)
    detail = rock - gaussian_filter(rock, (1.3, 1.3, 0))
    sharp = rock + .95 * detail + 7 * (grain[..., None] - .5)
    # Darken the rocks around the existing fall. Water remains in its own layer.
    local_x = (x - 48) / 32
    wet = np.exp(-((local_x-31.6)/1.4)**2 - ((local_y-17.1)/1.8)**2)
    sharp *= (1 - .23 * wet)[..., None]
    sharp = np.clip(np.round(sharp / 4) * 4, 0, 255).astype(np.uint8)
    image = np.dstack((sharp, alpha.astype(np.uint8)))
    image[image[..., 3] == 0] = 0
    Image.fromarray(image).save(destination / "southwest.png", optimize=True)

    # Soil joins the preserved grass gradually in the north and east.
    edge = smooth(0, 8, local_y + (patch-.5)*5) * (1-smooth(42, 50, (x-32)/32))
    scrub = smooth(.27, .73, .73 * patch + .27 * grain)
    snow = smooth(31, 45, local_y + (patch-.5)*12)
    snow *= 1 - .80 * smooth(.60, .84, patch)
    gravel = np.stack((117 + 27*patch, 108 + 22*patch, 89 + 16*patch), axis=-1)
    meadow = np.stack((93 + 27*patch, 112 + 30*patch, 68 + 20*patch), axis=-1)
    soil = gravel * (1-scrub[..., None]) + meadow * scrub[..., None]
    ash = np.array([157, 171, 160])
    soil = soil * (1-snow[..., None]) + ash * snow[..., None]
    flecks = (grain > .85) * 15 - (grain < .17) * 14 + (rng.random((height,width))-.5)*7
    soil = np.clip(np.round((soil + flecks[...,None]) / 6) * 6, 0, 255)
    floor = np.dstack((soil, edge * 224)).astype(np.uint8)
    floor[floor[..., 3] == 0] = 0
    Image.fromarray(floor).save(destination / "valley-floor.png", optimize=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    polish(args.source, args.destination)
