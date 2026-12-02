"""Polish conifer tier joins without replacing the approved Forest Visual V2 atlas."""
from pathlib import Path

from PIL import Image

from generate_forest_visual_v2 import ROOT, sheet


def polished_atlas():
    with Image.open(ROOT / "trees.png") as atlas:
        trees = [atlas.crop((i % 3 * 256, i // 3 * 256, (i % 3 + 1) * 256,
                            (i // 3 + 1) * 256)) for i in range(27)]
    for original in trees[15:]:
        pixels = original.copy()
        _, top, _, bottom = original.getbbox()
        for y in range(top + 3, bottom - 10):
            radius = 6 + int(26 * (y - top) / (bottom - top))
            for x in range(128 - radius, 129 + radius):
                if pixels.getpixel((x, y))[3]:
                    continue
                a = pixels.getpixel((x, y - 2))
                b = pixels.getpixel((x, y + 2))
                if a[3] and b[3] and a[1] > a[0] and b[1] > b[0]:
                    original.putpixel((x, y), tuple((u + v) // 2 for u, v in zip(a, b)))
    return sheet(trees, 3, 256)


def main():
    root = Path("resources/images/forest_v7_2_2")
    root.mkdir(parents=True, exist_ok=True)
    polished_atlas().save(root / "trees.png", optimize=True)


if __name__ == "__main__":
    main()
