"""Measure whether the regional Blender projection obscures protected world cells."""
import csv
import sys
from pathlib import Path

from PIL import Image


def check(csv_path, render_path):
    with csv_path.open(encoding="utf-8-sig") as stream:
        protected = [(int(row["x"]), int(row["y"])) for row in csv.DictReader(stream)
                     if row["protected"] == "1"]
    with Image.open(render_path) as render:
        assert render.mode == "RGBA" and render.size == (1664, 1664)
        alpha = render.getchannel("A")
        covered = []
        for x, y in protected:
            # The bake has 32 px/cell and a one-cell gutter around the region.
            u, v = 48 + 32*x, 48 + 32*(y-50)
            center = alpha.crop((u-4, v-4, u+4, v+4))
            if sum(center.histogram()[160:]) >= 32:
                covered.append((x, y))
        print(f"Protected cells with rock across their center: {len(covered)}/{len(protected)}")
        if covered:
            print("Examples:", covered[:20])
        return not covered


if __name__ == "__main__":
    sys.exit(0 if check(*map(Path, sys.argv[1:])) else 1)
