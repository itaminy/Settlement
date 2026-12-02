"""Seeded, seamless half-resolution meadow materials and pixel-art foliage."""
from math import cos, sin, tau
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw

from generate_forest_v7_2_1 import sheet, shade

ROOT = Path("resources/images/meadows_v7_2_3")
PALETTES = (
    (117, 140, 74), (120, 143, 76), (126, 145, 80), (112, 134, 71),
    (120, 145, 77), (116, 140, 75), (130, 148, 83), (123, 139, 71),
    (107, 131, 62), (111, 137, 65), (114, 135, 63), (106, 128, 66),
    (139, 147, 79), (143, 146, 83), (146, 142, 82), (134, 140, 77),
    (107, 130, 66), (111, 136, 71), (109, 128, 68), (121, 137, 78),
    (134, 132, 79), (126, 126, 81),
)
KINDS = ("flowers", "tall-grass", "short-grass", "clover", "shrubs",
         "dry-stems", "blossom-shrubs", "pebbles")
FLOWERS = ((224, 212, 154), (212, 173, 77), (155, 161, 207), (204, 136, 145), (226, 211, 185))


def soil(index):
    size = 64
    rng = Random(723001 + index)
    rgb = PALETTES[index]
    im = Image.new("RGB", (size, size))
    px = im.load()
    phase = rng.random() * tau
    for y in range(size):
        for x in range(size):
            u, v = x / size * tau, y / size * tau
            field = sin(u + 2 * v + phase) * 3 + cos(3 * u - v + phase) * 2
            tint = int(field) + rng.choice((-2, -1, 0, 0, 1, 2))
            px[x, y] = shade(rgb, tint)
    d = ImageDraw.Draw(im)
    for n in range(210 + (index // 4) * 12):
        x, y = rng.randrange(size), rng.randrange(size)
        length = rng.choices((0, 1, 2, 3), (20, 44, 29, 7))[0]
        value = rng.choice((-12, -7, -4, 5, 9, 15))
        color = shade(rgb, value)
        for ox in (-size, 0, size):
            for oy in (-size, 0, size):
                u, v = x + ox, y + oy
                d.line((u, v, u + length, v - n % 2), fill=color)
    for _ in range(24):
        x, y = rng.randrange(size), rng.randrange(size)
        for dx, dy in ((-2, 1), (0, 0), (1, 2), (4, -1)):
            u, v = (x + dx) % size, (y + dy) % size
            d.point((u, v), fill=shade(rgb, -15))
            d.point((u, (v - 1) % size), fill=shade(rgb, rng.choice((8, 13, 17))))
    if index in (14, 15, 20, 21):
        for _ in range(18):
            x, y = rng.randrange(3, 61), rng.randrange(3, 61)
            d.polygon([(x, y), (x + 2, y - 1), (x + 3, y), (x + 2, y + 1)],
                      fill=shade((143, 130, 90), rng.randint(-11, 9)))
    return im


def vegetation(kind, variant):
    rng = Random(723100 + KINDS.index(kind) * 19 + variant)
    image = Image.new("RGBA", (32, 32))
    d = ImageDraw.Draw(image)
    grass = (81 + variant * 3, 111 + variant * 2, 49 + variant * 2)
    if kind == "pebbles":
        for _ in range(3 + variant):
            x, y = rng.randrange(6, 25), rng.randrange(17, 26)
            w = rng.randint(2, 4)
            rock = (135 + variant * 4, 136 + variant * 2, 115)
            d.polygon([(x - w, y), (x - 1, y - 3), (x + w - 1, y - 2), (x + w, y + 1),
                       (x, y + 2)], fill=shade(rock, -29))
            d.line([(x - w + 1, y - 1), (x - 1, y - 2), (x + w - 2, y - 1)], fill=shade(rock, 13))
        return image
    if kind in ("shrubs", "blossom-shrubs"):
        for i in range(8 + variant):
            x, y = rng.randrange(7, 25), rng.randrange(15, 25)
            color = shade(grass, rng.randint(-17, 14) - (y - 20))
            d.polygon([(x - 4, y), (x - 2, y - 3), (x + 2, y - 3),
                       (x + 4, y - 1), (x + 3, y + 2), (x - 2, y + 2)], fill=color)
            d.line((x - 2, y - 2, x + 1, y - 2), fill=shade(color, 20))
            if kind == "blossom-shrubs" and not i % 2:
                d.line((x - 1, y - 3, x + 1, y - 3), fill=FLOWERS[variant])
                d.point((x, y - 4), fill=shade(FLOWERS[variant], 13))
        return image

    count = (9 + variant if kind in ("short-grass", "tall-grass", "flowers") else 4 + variant // 2)
    for i in range(count):
        x, y = rng.randrange(8, 25), rng.randrange(19, 27)
        height = rng.randint(14, 21) if kind == "tall-grass" else (
            rng.randint(10, 14) if kind in ("flowers", "dry-stems") else rng.randint(5, 9))
        lean = rng.randint(-5, 4)
        stem = (120, 112, 63) if kind == "dry-stems" else shade(grass, rng.randint(-15, 16))
        tip_x, tip_y = x + lean, max(3, y - height)
        d.line([(x, y), (x + lean // 3, y - height // 2), (tip_x, tip_y)], fill=stem)
        d.line((x, y - 2, x - rng.randint(2, 4), y - 5), fill=shade(stem, -7))
        if kind == "flowers":
            c = FLOWERS[variant]
            d.line((tip_x - 1, tip_y, tip_x + 1, tip_y), fill=c)
            d.point((tip_x, tip_y - 1), fill=shade(c, 22))
            if i % 3 == 0:
                d.line((tip_x - 1, tip_y + 1, tip_x + 1, tip_y + 1), fill=shade(c, -20))
        elif kind == "clover":
            for dx, dy in ((-2, 0), (0, -2), (2, -1)):
                d.rectangle((tip_x + dx, tip_y + dy, tip_x + dx + 1, tip_y + dy + 1),
                            fill=shade(stem, 15))
        elif kind == "dry-stems":
            d.line((tip_x - 1, tip_y, tip_x + 1, tip_y - 1), fill=(173, 149, 89))
        else:
            d.line((tip_x, tip_y + 1, tip_x + 1, tip_y + 3), fill=shade(stem, 17))
    return image


def main():
    ROOT.mkdir(parents=True, exist_ok=True)
    sheet([soil(i) for i in range(len(PALETTES))], 6, 64, "RGB").save(ROOT / "surfaces.png", optimize=True)
    sheet([vegetation(kind, i) for kind in KINDS for i in range(5)], 8, 32).save(
        ROOT / "vegetation.png", optimize=True)


if __name__ == "__main__":
    main()
