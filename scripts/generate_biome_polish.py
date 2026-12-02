"""Deterministic low-resolution material and prop sheets for World V7.1.3."""
from pathlib import Path
from random import Random
from math import sin

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / "resources/images/biome_v7_1_3"
GROUPS = (
    ("sand", "fine coarse dune ripple gravel cracked arroyo red-rock yellow-rock scree grit trail"),
    ("dry", "saguaro forked barrel agave succulent thorn straw snag tall-saguaro cluster sage yucca"),
    ("ruins", "column wall court well skeleton skull slab pebbles arch hoodoo plinth lintel"),
    ("oasis", "palm leaning-palm palms reeds iris wet-sand bank-stones frond"),
    ("rock", "granite gneiss talus grit moss meadow path weathered wet quartz shale basalt"),
    ("snow", "powder packed drift bank dusted ice scree frost frozen-rill crust"),
    ("alpine", "pine snowy-fir shrub flowers snag moss cairn boulders chips grass gentian low-fir"),
    ("edge", "plain-rock forest-rock rock-snow snow-soil plain-sand marsh-sand sand-rock sand-wet rock-water scree-snow grass-sand moss-rock"),
)
EDGE_PAIRS = (
    ((151, 153, 106), (134, 126, 106)), ((105, 127, 88), (133, 131, 119)),
    ((144, 144, 136), (199, 208, 209)), ((196, 203, 197), (148, 134, 106)),
    ((151, 153, 102), (196, 150, 92)), ((119, 130, 93), (176, 145, 98)),
    ((190, 146, 87), (155, 117, 84)), ((179, 139, 89), (124, 110, 77)),
    ((142, 136, 118), (110, 122, 114)), ((156, 147, 129), (195, 203, 200)),
    ((130, 146, 96), (189, 149, 94)), ((103, 126, 86), (146, 141, 118)),
)


def tone(rgb, value):
    return tuple(max(0, min(255, c + value)) for c in rgb)


def surface(group, index, rng):
    palettes = {"sand": (188, 147, 90), "rock": (123, 118, 111),
                "snow": (196, 207, 212), "edge": (163, 151, 121)}
    rgb = palettes[group]
    if group == "sand" and index in (6, 7, 9):
        rgb = (163, 111, 70)
    if group == "rock" and index in (4, 5):
        rgb = (119, 133, 91)
    if group == "edge":
        first, second = EDGE_PAIRS[index]
        rgb = tuple((a + b) // 2 for a, b in zip(first, second))
    image = Image.new("RGBA", (32, 32))
    for y in range(32):
        for x in range(32):
            wave = sin((x * (index % 4 + 1) + y * (index % 3 + 1)) * 6.283185 / 32)
            broad = sin(y * 6.283185 / 32 + sin(x * 6.283185 / 32))
            value = int(wave * (4 + index % 5) + broad * 4 + rng.choice((-5, -2, 0, 1, 3)))
            base = rgb
            if group == "edge":
                boundary = 15 + 4 * sin(y / 5 + index) + 2 * sin(y / 2)
                share = max(0, min(1, (x - boundary + 4) / 8))
                base = tuple(int(a + (b - a) * share) for a, b in zip(first, second))
            image.putpixel((x, y), tone(base, value) + (255,))
    draw = ImageDraw.Draw(image)
    if (group, index) in {("sand", 2), ("sand", 3), ("snow", 2), ("rock", 1)}:
        for row in range(2, 31, 6 if index == 3 else 9):
            ridge = [(x, row + int(2 * sin(x / 5 + row))) for x in range(32)]
            draw.line([(x, y + 1) for x, y in ridge], tone(rgb, -13))
            draw.line(ridge, tone(rgb, 16))
    if (group, index) in {("sand", 5), ("snow", 9)}:
        for offset in (0, 11, 22):
            points = [(offset + (y // 5 % 2) * 3, y) for y in range(0, 33, 5)]
            draw.line(points, tone(rgb, -24))
            for x, y in points[1::2]:
                draw.line([(x, y), (min(31, x + 6), y - 2)], tone(rgb, -19))
    if (group, index) == ("snow", 8):
        draw.line([(16 + int(4 * sin(y / 4)), y) for y in range(32)],
                  fill=(143, 179, 194), width=5)
    for _ in range(19 + index * 2):
        x, y = rng.randrange(2, 30), rng.randrange(2, 30)
        w = rng.randrange(1, 4 + index % 4)
        if index in (2, 3, 6, 7, 8):
            draw.line([(x, y), (min(x + w, 31), y - index % 3)], tone(rgb, 14), 1)
        elif index == 5:
            draw.line([(x, y), (x + 1, y + 2), (min(x + w, 31), y + 3)], tone(rgb, -17), 1)
        else:
            draw.polygon([(x, y), (min(x + w, 31), y - 1), (x + 1, y + 1)],
                         tone(rgb, rng.choice((-13, -8, 10, 15))))
    return image


def prop(group, name, index, rng):
    if name == "wet-sand":
        return surface("sand", 6, rng)
    image = Image.new("RGBA", (32, 32))
    d = ImageDraw.Draw(image)
    d.ellipse((5, 25, 26, 29), fill=(48, 40, 29, 79))
    green = (78, 109, 62)
    rock = (151, 124, 88) if group != "alpine" else (136, 143, 132)
    if "palm" in name:
        for center in ([12, 21] if name == "palms" else [16]):
            tip = center + (5 if name == "leaning-palm" else -2)
            d.line([(center, 26), (center, 19), (tip, 10)], fill=(114, 77, 44), width=3)
            for dx, dy in [(-10, 2), (-8, -4), (-2, -6), (5, -5), (9, 0), (6, 6)]:
                d.line([(tip, 10), (tip + dx // 2, 8), (tip + dx, 10 + dy)], fill=green, width=2)
    elif "saguaro" in name or name == "forked":
        top = 2 if name == "tall-saguaro" else 4 + index % 7
        d.rounded_rectangle((13, top, 19, 26), radius=3, fill=green)
        d.line((14, top + 2, 14, 24), fill=(117, 143, 80), width=1)
        for sign, y in ([(-1, 13), (-1, 22), (1, 18)] if name == "forked" else [(-1, 16), (1, 19)]):
            d.line([(16, y + 3), (16 + sign * 7, y), (16 + sign * 7, y - 5)], fill=green, width=3)
    elif name in {"snag", "pine", "snowy-fir", "low-fir"}:
        d.line([(16, 27), (15, 8), (18, 4)], fill=(111, 89, 64), width=3)
        for level, y in enumerate(range(14 if name == "low-fir" else 10, 25, 4)):
            w = level + (5 if name == "low-fir" else 3)
            d.line([(15 - w, y - 2), (15, y), (15 + w, y - 3)], fill=(108, 109, 76), width=2)
            if name != "snag":
                d.polygon([(15, y - 6), (13 - w, y + 1), (17 + w, y + 1)],
                          fill=(187, 199, 202) if name == "snowy-fir" and level % 2 else green)
    elif name in {"skull", "skeleton"}:
        d.ellipse((7, 12, 19, 22), fill=(219, 200, 155))
        d.rectangle((11, 22, 16, 25), fill=(191, 172, 131))
        d.point([(10, 18), (15, 18)], fill=(56, 45, 36))
        if name == "skeleton":
            d.line([(15, 23), (27, 20)], fill=(211, 192, 148), width=2)
            for x in range(17, 28, 3):
                d.arc((x - 1, 17, x + 4, 25), 30, 205, fill=(219, 200, 155))
    elif group == "ruins" and name in {"column", "wall", "court", "well", "arch", "plinth", "lintel"}:
        for n in range(2 if name == "column" else 4):
            x = 5 + 5 * n
            top = 9 + rng.randrange(7)
            if name == "arch" and n in (1, 2):
                top, bottom = 8, 14
            else:
                bottom = 26
            d.polygon([(x, top), (x + 4, top - 2), (x + 7, top + 1), (x + 7, bottom),
                       (x, bottom + 1)], fill=tone(rock, n * 5))
            for y in range(top + 3, bottom, 5):
                d.line((x, y, x + 6, y - 1), fill=tone(rock, -25))
    elif group == "ruins" or name in {"bank-stones", "cairn", "boulders", "chips"}:
        for _ in range(3 + index % 5):
            x, y, w = rng.randrange(5, 23), rng.randrange(15, 25), rng.randrange(2, 7)
            d.polygon([(x - 2, y), (x, y - w), (min(29, x + w), y - 2),
                       (min(29, x + w), y + 2), (x, y + 3)], fill=tone(rock, rng.randrange(-27, 23)))
            d.line((x, y - w, min(29, x + w - 1), y - 2), fill=tone(rock, 28))
    elif name in {"barrel", "cluster"}:
        for x, y, w in [(15, 20, 6), (10, 23, 4 + index % 2), (21, 24, 4)]:
            d.ellipse((x - w, y - w, x + w, y + w), fill=green)
            d.arc((x - w + 1, y - w + 1, x + w - 1, y + w - 1), 95, 275, fill=(127, 149, 83))
    else:
        for _ in range(5 + index % 8):
            x, y = rng.randrange(6, 26), rng.randrange(7 + index % 7, 23)
            base = rng.randrange(12, 21)
            color = (155, 136, 87) if name in {"straw", "thorn", "frond"} else tone(green, rng.randrange(-8, 21))
            d.polygon([(base, 27), (x, y), (x + 2, y + 2), (base + 1, 26)], fill=color)
            if name in {"iris", "flowers", "gentian"}:
                d.rectangle((x, y, x + 2, y + 1), fill=(198, 165, 192))
    return image


def sheets():
    for group, names in GROUPS:
        names = names.split()
        atlas = Image.new("RGBA", (32 * len(names), 32))
        for index, name in enumerate(names):
            rng = Random(f"{group}/{name}/713")
            tile = (surface(group, index, rng) if group in {"sand", "rock", "snow", "edge"}
                    else prop(group, name, index, rng))
            atlas.paste(tile, (32 * index, 0))
        yield group, atlas


def main():
    ROOT.mkdir(parents=True, exist_ok=True)
    for group, atlas in sheets():
        atlas.save(ROOT / f"{group}.png", optimize=True)


if __name__ == "__main__":
    main()
