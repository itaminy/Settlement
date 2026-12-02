"""Build the isolated Forest Visual V2 library from painted Settlement foliage."""
from functools import lru_cache
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw, ImageEnhance, ImageOps

from generate_forest_v7_2_1 import PROPS, prop, sheet, soil

ROOT = Path("resources/images/forest_visual_v2")
SOURCE = Path("resources/images/forest_v6_5")
SPECIES = ("Oak", "Birch", "Maple", "Aspen", "Willow", "Pine", "Spruce", "Fir", "Larch")
AGES = ("Young", "Mature", "Old")
BASE = 235
COLORS = ((0, 6, -2), (8, 13, 4), (13, 6, -8), (13, 15, 1), (-3, 11, 0),
          (4, 5, 0), (-3, 1, 2), (1, 9, 6), (15, 12, -4))


@lru_cache
def foliage(kind, index):
    im = Image.open(SOURCE / f"{kind}-{index}.png").convert("RGBA")
    w, h = im.size
    # Recover painted foliage without the stem, keeping each pixel facet.
    im = im.crop((0, 0, w, round(h * (.73 if kind == "leaf" else .81))))
    for y in range(im.height):
        for x in range(im.width):
            r, g, b, a = im.getpixel((x, y))
            if r > g or (g < 28 and r > b * 1.24):
                im.putpixel((x, y), (0, 0, 0, 0))
    return im.crop(im.getbbox())


def stamp(dst, src, cx, cy, width, height, color, light=0, mirror=False, angle=0):
    im = src.resize((max(2, round(width)), max(2, round(height))), Image.Resampling.NEAREST)
    if mirror:
        im = ImageOps.mirror(im)
    if angle:
        im = im.rotate(angle, Image.Resampling.NEAREST, expand=True)
    r, g, b, a = im.split()
    channels = [ch.point([max(0, min(255, i + delta + light)) for i in range(256)])
                for ch, delta in zip((r, g, b), color)]
    dst.alpha_composite(Image.merge("RGBA", (*channels, a)),
                        (round(cx - im.width / 2), round(cy - im.height / 2)))


def model(species, age):
    rng = Random(720201 + species * 97 + age)
    canvas = Image.new("RGBA", (256, 256))
    d = ImageDraw.Draw(canvas)
    name = SPECIES[species]
    height = round((168 if species < 5 else (186 if name == "Fir" else 190)) * (.55, 1, 1.22)[age])
    width = round((158, 116, 154, 105, 154, 127, 109, 138, 131)[species] * (.55, 1, 1.25)[age])
    cy = BASE - height
    trunk_top = cy + round(height * (.29 if species < 6 else .16))
    foot = 128
    lean = rng.choice((-1, 1)) * rng.randint(4, 11)
    barkw = (4, 8, 12)[age] if species not in (1, 3, 6) else (3, 5, 7)[age]
    pale = species in (1, 3)
    bark = (152, 146, 111) if pale else (101, 73, 45)
    for i in range(4):
        x = foot + (-1 if i % 2 else 1) * (barkw + rng.randrange(3, 11))
        d.polygon([(foot - 4, BASE - 11), (foot + 5, BASE - 9), (x, BASE + i),
                   ((x + foot) // 2, BASE - 1)], fill=(58, 46, 32))
        d.line((foot, BASE - 7, x, BASE + i), fill=bark, width=2)
    d.polygon([(foot - barkw, BASE), (foot - barkw // 2, BASE - height // 2),
               (foot + lean, trunk_top), (foot + lean + 2, trunk_top),
               (foot + barkw // 2, BASE - height // 2), (foot + barkw, BASE)],
              fill=tuple(c - 27 for c in bark))
    d.line([(foot - barkw // 2, BASE), (foot - barkw // 3, BASE - height // 2),
            (foot + lean, trunk_top + 1)], fill=bark, width=max(2, barkw // 2))
    for _ in range(height // 2):
        y = rng.randrange(BASE - height // 2, BASE)
        dx = rng.randint(-max(1, barkw // 2), max(1, barkw // 2))
        delta = rng.choice((-31, -13, 12, 23))
        c = tuple(max(0, t + delta) for t in bark)
        if pale:
            d.line((foot + dx, y, foot + dx + rng.randint(1, 3), y), fill=c)
        else:
            d.line((foot + dx, y, foot + dx, min(BASE, y + rng.randint(1, 5))), fill=c)

    if species < 6:
        layout = (
            [(-.28, .42, .64, .44), (.24, .44, .65, .42), (-.16, .27, .58, .43),
             (.15, .25, .55, .43), (.01, .56, .78, .38)],
            [(-.29, .46, .49, .37), (.28, .43, .51, .40), (-.16, .32, .52, .46),
             (.14, .23, .48, .40), (.0, .35, .60, .40)],
            [(-.27, .42, .60, .42), (.28, .37, .59, .43), (.01, .26, .62, .45),
             (-.12, .56, .71, .39), (.18, .49, .53, .35)],
            [(-.25, .47, .57, .36), (.23, .41, .61, .42), (-.11, .29, .52, .42),
             (.15, .24, .51, .43), (-.04, .43, .67, .38)],
            [(-.27, .47, .63, .60), (.27, .47, .61, .57), (-.12, .29, .58, .41),
             (.21, .31, .56, .43), (-.01, .48, .73, .45)],
            [(-.32, .44, .62, .29), (.27, .36, .60, .26), (-.19, .26, .67, .29),
             (.20, .19, .54, .24), (.03, .32, .65, .29)],
        )[species]
        parts = []
        for j, (dx, dy, w, h) in enumerate(layout):
            x = foot + dx * width + lean * (1 - dy)
            y = cy + dy * height
            parts.append((j, x, y, w * width, h * height))
            bend = (round((x + foot) / 2), round(y + height * .31))
            d.line([(foot, BASE - height // 6), bend, (round(x), round(y))],
                   fill=tuple(c - 16 for c in bark), width=max(2, barkw // 2))
            d.line([bend, (round(x), round(y))], fill=bark, width=2)
        if name == "Willow":
            for _, x, y, w, h in parts:
                for k in range(7):
                    xx = round(x + w * rng.uniform(-.32, .32))
                    yy = round(y + h * .1)
                    d.line([(xx, yy), (xx + rng.randint(-4, 4), yy + round(h * .50)),
                            (xx + rng.randint(-5, 5), yy + round(h * rng.uniform(.58, .77)))],
                           fill=rng.choice(((46, 70, 40), (59, 86, 45), (70, 101, 52))), width=2)
        for j, x, y, w, h in parts:
            src = foliage("pine" if name == "Pine" else "leaf", (j + species + age) % 6)
            if name == "Pine":
                src = src.crop((0, src.height * 3 // 5, src.width, src.height))
            stamp(canvas, src, x, y, w, h,
                  COLORS[species], (-9, -14, 6, 2, -3)[j], j % 2 != 0, rng.randint(-7, 7))
    else:
        tiers = (5, 7, 9)[age]
        src = foliage("pine", species - 6)
        for i in range(tiers):
            t = i / (tiers - 1)
            y = BASE - height * (.22 + t * .66)
            x = foot + t * lean
            w = width * (.96 - t * .74)
            h = height * (.29 - t * .07)
            for sign in (-1, 1):
                dx = sign * w * rng.uniform(.16, .22)
                d.line([(round(x), round(y)), (round(x + dx), round(y + h * .3))],
                       fill=bark, width=max(1, barkw // 3))
                segment = src.crop((0 if sign < 0 else src.width // 2,
                                    src.height * 3 // 5, src.width // 2 if sign < 0 else src.width,
                                    src.height))
                stamp(canvas, segment, x + dx, y, w * rng.uniform(.53, .62), h,
                      COLORS[species], (-5 if sign > 0 else 5) + rng.randint(-7, 6),
                      angle=sign * ({"Spruce": -14, "Fir": -2, "Larch": 12}[name]))
        stamp(canvas, src.crop((0, 0, src.width, src.height * 2 // 3)),
              foot + lean, cy + height * .14, width * .32, height * .29, COLORS[species], 7)
    return canvas


def material(index):
    im = soil(index)
    rng = Random(72520 + index)
    d = ImageDraw.Draw(im)
    for _ in range(32):
        x, y = rng.randrange(8, 89), rng.randrange(8, 89)
        for _ in range(rng.randint(2, 7)):
            u, v = x + rng.randint(-6, 6), y + rng.randint(-6, 6)
            r, g, b = im.getpixel((u, v))
            delta = rng.choice((-9, -5, 4, 9))
            d.line((u, v, u + 2, v + rng.randint(-1, 1)),
                   fill=(r + delta, g + delta + 3, b + delta))
    return im


def main():
    ROOT.mkdir(parents=True, exist_ok=True)
    sheet([model(i, a) for i in range(9) for a in range(3)], 3, 256).save(ROOT / "trees.png", optimize=True)
    props = [ImageEnhance.Contrast(prop(kind, age)).enhance(1.12) for kind in PROPS for age in range(2)]
    sheet(props, 6, 32).save(ROOT / "understory.png", optimize=True)
    sheet([material(i) for i in range(18)], 6, 96, "RGB").save(ROOT / "soil.png", optimize=True)


if __name__ == "__main__":
    main()
