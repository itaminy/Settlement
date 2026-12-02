"""Generate original 2.5D wetland materials and sprites using Pillow."""
from math import cos, sin, tau
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw

from generate_forest_v7_2_1 import sheet, shade

ROOT = Path("resources/images/wetlands_v7_2_4")
GROUND = ((82, 95, 61), (87, 102, 62), (94, 107, 67), (89, 106, 65),
          (83, 89, 63), (93, 93, 67), (105, 99, 69), (99, 95, 72),
          (79, 103, 67), (83, 108, 65), (91, 109, 71), (85, 98, 69),
          (104, 107, 73), (113, 109, 77), (120, 113, 81), (101, 99, 73))
PLANTS = ("reeds", "cattails", "sedge", "shrubs", "roots", "logs", "snags", "stones")


def surface(index):
    rng = Random(7241 + index)
    color = GROUND[index]
    im = Image.new("RGB", (64, 64))
    for y in range(64):
        for x in range(64):
            v = x * tau / 64
            t = y * tau / 64
            delta = int(3 * sin(v + 2 * t + index) + 2 * cos(3 * v - t + index))
            im.putpixel((x, y), shade(color, delta + rng.choice((-2, -1, 0, 1, 2))))
    d = ImageDraw.Draw(im)
    for _ in range(390):
        x, y = rng.randrange(64), rng.randrange(64)
        tint = shade(color, rng.choice((-17, -10, -5, 7, 12, 16)))
        d.line((x, y, (x + 1) % 64, y), fill=tint) if x != 63 else d.point((x, y), fill=tint)
    for _ in range(22):
        x, y = rng.randrange(5, 59), rng.randrange(5, 59)
        if index in (6, 7, 13, 14, 15):
            d.polygon([(x - 3, y), (x, y - 2), (x + 3, y - 1), (x + 2, y + 1), (x, y + 2)],
                      fill=shade(color, 9), outline=shade(color, -10))
        else:
            d.line([(x - 3, y + 2), (x, y + 3), (x + 1, y - 1)], fill=shade(color, 13))
            d.point((x + 2, y + 1), fill=shade(color, -15))
    if index in (4, 7, 11, 12):
        for _ in range(2):
            x, y = rng.randrange(10, 52), rng.randrange(8, 58)
            rim = [(x - 7, y), (x - 4, y - 2), (x + 3, y - 3),
                   (x + 7, y - 1), (x + 6, y + 2), (x - 4, y + 2)]
            d.polygon(rim, fill=shade(color, -12))
            d.line((x - 3, y - 1, x + 4, y - 2), fill=shade(color, 14))
    return im


def plant(kind, variant):
    rng = Random(72410 + PLANTS.index(kind) * 47 + variant)
    im = Image.new("RGBA", (48, 48))
    d = ImageDraw.Draw(im)
    moss, wood = (86, 114, 62), (109, 84, 54)
    if kind in ("reeds", "cattails", "sedge"):
        for i in range(9 + variant * 2):
            x, y = rng.randrange(11, 38), rng.randrange(34, 44)
            h = rng.randint(17, 31) if kind != "sedge" else rng.randint(7, 15)
            dx = rng.randint(-6, 6)
            tx, ty = x + dx, y - h
            color = shade(moss, rng.randrange(-22, 24))
            d.line([(x, y), (x + dx // 3, y - h // 2), (tx, ty)], fill=color, width=2)
            d.line((x + 1, y - 2, tx + 1, ty + 4), fill=shade(color, 15))
            d.polygon([(x, y - 5), (x - 4, y - 14), (x - dx - 4, y - 15), (x + 2, y - 5)],
                      fill=shade(color, -9))
            if kind == "cattails" and i % 3:
                d.rounded_rectangle((tx - 2, ty - 2, tx + 1, ty + 4), radius=1, fill=(102, 71, 47))
                d.line((tx - 1, ty - 1, tx - 1, ty + 3), fill=(145, 106, 63))
    elif kind in ("logs", "roots", "snags"):
        if kind == "snags":
            pts = [(22, 40), (24, 24), (18 + variant, 9)]
            d.line(pts, fill=shade(wood, -23), width=8)
            d.line([(x - 2, y) for x, y in pts], fill=shade(wood, 7), width=2)
            d.line([(22, 29), (31, 23), (33, 16)], fill=wood, width=3)
            d.line([(23, 36), (34, 41)], fill=shade(wood, -13), width=3)
        else:
            pts = [(9, 37), (22, 30 - variant), (38, 25 - variant * 2)]
            d.line(pts, fill=shade(wood, -24), width=10 if kind == "logs" else 5)
            d.line([(x, y - 2) for x, y in pts], fill=wood, width=2)
            if kind == "logs":
                d.ellipse((6, 33, 15, 42), fill=(153, 115, 72), outline=shade(wood, -24))
                d.arc((8, 35, 13, 40), 20, 260, fill=shade(wood, -4))
        for _ in range(9):
            x, y = rng.randrange(13, 30), rng.randrange(31, 39)
            if im.getpixel((x, y))[3]:
                d.line((x, y, x + 2, y), fill=shade(moss, rng.randint(-8, 15)))
    else:
        for _ in range(8 + variant):
            x, y = rng.randrange(8, 40), rng.randrange(25, 39)
            c = shade(moss if kind == "shrubs" else (122, 129, 116), rng.randint(-18, 14))
            d.polygon([(x - 5, y), (x - 3, y - 3), (x + 3, y - 4), (x + 5, y - 1),
                       (x + 4, y + 2), (x, y + 3)], fill=shade(c, -18))
            d.line((x - 3, y - 2, x + 3, y - 3), fill=shade(c, 17))
    return im


def water(index):
    rng = Random(724100 + index)
    im = Image.new("RGBA", (32, 32))
    d = ImageDraw.Draw(im)
    for _ in range(3 + index % 4):
        x, y = rng.randrange(7, 25), rng.randrange(10, 24)
        w = rng.randrange(3, 6)
        c = shade((75, 110, 62), rng.randint(-21, 19))
        if index < 6:
            d.polygon([(x-w, y), (x-2, y-3), (x+2, y-3), (x+w, y),
                       (x+1, y+3), (x-3, y+2)], fill=c, outline=shade(c, -16))
            d.line((x+1, y, x+w, y-2), fill=(34, 88, 85))
            if index >= 3:
                d.line((x-1, y-2, x+2, y-2), fill=(218, 192, 174))
                d.point((x, y-3), fill=(234, 213, 183))
        else:
            d.line([(x-3, y+1), (x-1, y-2), (x+2, y-3), (x+w, y-1)], fill=(*c, 131), width=2)
    return im


def bank(index):
    rng = Random(724300 + index)
    im = Image.new("RGBA", (32, 32))
    colors = ((125, 121, 87), (103, 111, 76), (97, 106, 75), (128, 117, 84))
    for x in range(32):
        boundary = 4.2 + 2.6 * sin(x * tau / 32 + index) + rng.uniform(-.8, .8)
        for y in range(1, 16):
            alpha = round(max(0, 89 - 13 * abs(y - boundary)) * min(1, y / 3))
            if alpha:
                im.putpixel((x, y), (*shade(colors[index % 4], rng.randrange(-10, 11)), alpha))
    return im


def main():
    ROOT.mkdir(parents=True, exist_ok=True)
    sheet([surface(i) for i in range(16)], 4, 64, "RGB").save(ROOT / "ground.png", optimize=True)
    sheet([plant(k, i) for k in PLANTS for i in range(4)], 8, 48).save(ROOT / "plants.png", optimize=True)
    sheet([water(i) for i in range(10)], 5, 32).save(ROOT / "water.png", optimize=True)
    sheet([bank(i) for i in range(8)], 4, 32).save(ROOT / "banks.png", optimize=True)


if __name__ == "__main__":
    main()
