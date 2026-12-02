"""Validate the exported atlas and optionally compare a second Blender render."""

import argparse
import csv
from pathlib import Path

from PIL import Image, ImageChops


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("survey", type=Path)
    parser.add_argument("--repeat", type=Path)
    parser.add_argument("--atlas", type=Path)
    args = parser.parse_args()
    asset = args.atlas or Path(__file__).resolve().parents[1] / "resources/images/canyon_region_v7_1_2/rock.png"
    with Image.open(asset) as png:
        png.verify()
    with Image.open(asset) as png:
        assert png.mode == "RGBA" and png.size == (1472, 1376)
        alpha = png.getchannel("A")
        assert alpha.getextrema() == (0, 255)
        walls, projected, ravine_centers = 0, 0, 0
        with args.survey.open(newline="", encoding="utf-8-sig") as source:
            for row in csv.DictReader(source):
                x, y = (int(row["x"]) - 54) * 32 + 16, (int(row["y"]) - 57) * 32 + 16
                opacity = alpha.getpixel((x, y))
                if row["wet"] == "1":
                    assert opacity == 0, (row["x"], row["y"])
                if float(row["depth"]) > 0:
                    ravine_centers += 1
                    assert opacity > 127, (row["x"], row["y"])
                if row["wall"] == "1":
                    walls += 1
                    projected += opacity > 127
        assert walls > 0 and projected / walls >= .80, (projected, walls)
        replay = "not requested"
        if args.repeat:
            with Image.open(args.repeat) as repeat:
                diff = ImageChops.difference(png, repeat)
                extrema = diff.getextrema()
                peak = max(hi for _, hi in extrema[:3])
                assert extrema[-1] == (0, 0) and peak <= 2
                pixels = diff.tobytes()
                changed = sum(1 for r, g, b in zip(pixels[0::4], pixels[1::4], pixels[2::4]) if r or g or b)
                assert changed <= png.width * png.height // 10000, changed
                replay = f"{changed} RGB rounding differences (max {peak}), identical alpha"
        print(f"RGBA {png.size}, opaque wall centers {projected}/{walls}, "
              f"ravine centers {ravine_centers}, pixel replay: {replay}")


if __name__ == "__main__":
    main()
