"""Pixel-art waterfall animation at the existing cascade anchor."""
from math import sin
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw

ROOT = Path("resources/images/world_v7_2_final")


def cascade(phase):
    im = Image.new("RGBA", (320, 188))
    d = ImageDraw.Draw(im)
    palette = ((52, 111, 119, 219), (70, 132, 138, 229), (87, 149, 152, 237),
               (116, 168, 168, 237), (151, 190, 185, 242), (193, 216, 201, 246))
    rng = Random(72042)
    # Irregular wet shoulder rocks share the existing sill and fall footprint.
    for x, y, w in ((124, 72, 11), (197, 86, 10), (128, 128, 13), (194, 127, 13)):
        d.polygon([(x - w, y + 6), (x - w + 3, y), (x + 3, y - 3),
                   (x + w, y + 2), (x + w - 2, y + 8), (x - 4, y + 9)],
                  fill=(49, 63, 59, 202))
        d.line((x - w + 3, y + 1, x + 4, y - 2), fill=(100, 115, 103, 192), width=2)
    for y in range(59, 143):
        t = (y - 59) / 84
        left = round(125 + 2 * sin(y * .14) + 4 * t)
        right = round(195 + 3 * sin(y * .09 + 1) - 2 * t)
        for x in range(left, right + 1):
            edge = min(x - left, right - x)
            crest = round(58 + 3 * sin((x - 122) * .22) + 2 * sin(x * .48))
            if y < crest or edge == 0 and (x * 5 + y) % 5 < 2:
                continue
            course = x + 2.7 * sin(y * .084 + x * .041) + t * 5
            drift = y - phase * 3
            waves = sin(course * .49 + drift * .05) + .62 * sin(course * .83 - drift * .08)
            value = 2.5 + waves * 1.25 - t * .3 + rng.choice((-.5, 0, .5))
            if y < 65 or y > 133:
                value += .8
            r, g, b, alpha = palette[min(5, max(0, int(value)))]
            blend = min(1, (y - crest + 1) / 10, (edge + 1) / 4, (144 - y) / 5)
            d.point((x, y), fill=(r, g, b, round(alpha * blend)))
    spray = Random(72777)
    for _ in range(94):
        x = spray.randrange(112, 215)
        span = abs(160 - x) / 50
        y = 136 + spray.randrange(-5, 16) + round(span * 4)
        w = spray.randrange(1, 6)
        alpha = 57 + (x * 7 + y * 11 + phase * 19) % 121
        d.line((x, y, x + w, y - (w % 2)), fill=(188, 218, 205, alpha))
        if (x + phase) % 11 == 0:
            d.point((x - 1, y - 6), fill=(209, 228, 213, alpha))
    return im


def main():
    ROOT.mkdir(parents=True, exist_ok=True)
    for i in range(8):
        cascade(i).save(ROOT / f"fall-{i}.png", optimize=True)


if __name__ == "__main__":
    main()
