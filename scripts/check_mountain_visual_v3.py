"""Check exported mountain PNGs and optionally compare an independent bake."""

import argparse
import hashlib
from pathlib import Path

from PIL import Image


def check_png(path):
    with Image.open(path) as image:
        if image.format != "PNG" or image.mode != "RGBA":
            raise ValueError(f"{path}: expected RGBA PNG")
        alpha = image.getchannel("A")
        box = alpha.getbbox()
        if not box:
            raise ValueError(f"{path}: empty alpha")
        left, top, right, bottom = box
        margin = min(left, top, image.width - right, image.height - bottom)
        if margin < 1:
            raise ValueError(f"{path}: opaque pixels meet the image boundary")
        return hashlib.sha256(image.tobytes()).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path, nargs="?",
                        default=Path("resources/images/mountain_visual_v3"))
    parser.add_argument("--compare", type=Path,
                        help="directory containing PNGs from a second export")
    args = parser.parse_args()
    images = sorted(args.directory.glob("*.png"))
    if not images:
        raise ValueError(f"{args.directory}: no PNGs")
    compared = 0
    for path in images:
        checksum = check_png(path)
        if args.compare:
            other = args.compare / path.name
            if other.exists():
                if checksum != check_png(other):
                    raise ValueError(f"{path.name}: different decoded pixels in second export")
                compared += 1
    if args.compare and not compared:
        raise ValueError("No common PNG names to compare")
    print(f"{len(images)} PNG, {sum(path.stat().st_size for path in images)} bytes, {compared} compared")


if __name__ == "__main__":
    main()
