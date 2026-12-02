"""Deterministic woodland sprite sheets. Run from the repository root."""
from math import cos, sin, tau
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw

ROOT = Path("resources/images/forest_v7_2_1")
SPECIES = (
    ("oak", (65, 91, 44)), ("birch", (95, 115, 56)),
    ("maple", (92, 103, 44)), ("aspen", (107, 127, 59)),
    ("willow", (67, 106, 58)), ("pine", (52, 84, 53)),
    ("spruce", (39, 72, 52)), ("fir", (49, 85, 65)),
    ("larch", (77, 103, 48)),
)
PROPS = (
    "berries", "fern", "sapling", "flowers", "fungi", "moss",
    "stump", "twigs", "log", "roots", "stones", "leaves",
    "cones", "grass", "bracket", "seedlings", "needles", "lichen",
)
SOILS = (
    (61, 65, 42), (76, 70, 45), (88, 75, 46), (66, 62, 43),
    (57, 68, 45), (74, 90, 49), (83, 80, 51), (78, 76, 59),
    (106, 91, 59), (98, 104, 58), (76, 82, 50), (70, 77, 54),
    (60, 71, 52), (63, 72, 54), (81, 88, 51), (84, 86, 61),
    (94, 91, 59), (96, 94, 64),
)


def shade(color, delta):
    return tuple(max(0, min(255, c + delta)) for c in color)


def crown(draw, rng, cx, cy, rx, ry, color, angular=False):
    """A stepped group of coherent shade planes, with directional leaf clusters."""
    rim = []
    for i in range(14):
        theta = tau * i / 14
        scale = rng.uniform(.77, 1.12)
        rim.append((round(cx + rx * cos(theta) * scale),
                    round(cy + ry * sin(theta) * scale)))
    draw.polygon(rim, fill=shade(color, -27))
    draw.polygon([(x - 1, y - 2) for x, y in rim], fill=color)
    for _ in range(max(3, rx * ry // 32)):
        x = cx + rng.randrange(-rx * 2 // 3, max(1, rx // 2))
        y = cy + rng.randrange(-ry * 2 // 3, max(1, ry // 3))
        if ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 < .57:
            w, h = rng.randint(2, 5), rng.randint(1, 3)
            draw.polygon([(x - w, y), (x - w + 2, y - h), (x + 2, y - h - 1),
                          (x + w, y), (x + w - 2, y + h), (x - 1, y + h)],
                         fill=shade(color, rng.choice((-16, 9, 15, 20))))
    for _ in range(int(rx * ry * .35)):
        dx, dy = rng.uniform(-1, 1), rng.uniform(-1, 1)
        if dx * dx + dy * dy > .74:
            continue
        x, y = round(cx + rx * dx), round(cy + ry * dy)
        c = shade(color, rng.choice((-11, -5, 6, 13, 23)) - round((dx + dy) * 10))
        w = rng.randint(1, 3)
        draw.polygon([(x, y), (x + w, y - 1), (x + w + 1, y),
                      (x + 1, y + (1 if angular else 2))], fill=c)


def tree(species, age):
    name, color = SPECIES[species]
    rng = Random(72100 + 37 * species + age)
    im = Image.new("RGBA", (128, 128))
    d = ImageDraw.Draw(im)
    base = 120
    height = (43, 75, 99)[age] + (9 if species in (1, 5, 6, 7) else 0)
    top = base - height
    lean = rng.randint(-9, 9)
    width = (2, 4, 7)[age] - (1 if species in (1, 3, 6) else 0)
    bark = (133, 129, 105) if species in (1, 3) else (91, 72, 48)
    for sign in (-1, 1):
        d.polygon([(64, 112), (64 + sign * (width + 6), 122),
                   (64 + sign * width, 121)], fill=shade(bark, -20))
    d.polygon([(64 - width, base), (65 - width // 2, 84), (64 + lean - 1, top),
               (66 + lean, top), (65 + width // 2, 87), (64 + width, base)],
              fill=shade(bark, -20))
    d.line([(63 - width // 2, base - 1), (64 - width // 2, 86),
            (64 + lean, top)], fill=bark, width=max(1, width // 2))
    for y in range(max(top + 20, 78), base, 3):
        x = 64 + round(lean * (base - y) / height)
        d.line((x - width // 2, y, x + width // 2, y),
               fill=shade(bark, rng.choice((-34, -19, 7))))

    if species < 5 or species == 5:
        architecture = {
            "oak": [(-.76, .39), (.77, .36), (-.36, .65), (.42, .70), (-.04, .82)],
            "birch": [(-.31, .36), (.39, .52), (-.24, .72), (.14, .9)],
            "maple": [(-.74, .49), (.68, .42), (.45, .69), (-.36, .73), (.07, .85)],
            "aspen": [(-.67, .51), (.64, .59), (-.24, .74), (.34, .89), (-.12, .96)],
            "willow": [(-.75, .44), (.73, .48), (-.36, .62), (.38, .64), (0, .77)],
            "pine": [(-.63, .56), (.57, .67), (-.37, .74), (.27, .86), (0, .94)],
        }[name]
        spread = (17, 28, 41)[age] * (.64 if name in ("birch", "aspen") else 1)
        if name in ("oak", "maple", "willow"):
            crown(d, rng, 64 + lean, int(base - .68 * height),
                  int(spread * .67), max(5, int(height * .20)), shade(color, -12))
        for i, (dx, dy) in enumerate(architecture):
            cx, cy = int(64 + dx * spread + lean * dy), int(base - dy * height)
            d.line([(64, min(108, cy + height // 4)), (cx, cy + 3)], fill=bark,
                   width=max(1, width // 2))
            if name == "willow":
                for j in range(-6, 8, 2):
                    end = cy + rng.randint(height // 6, height // 3)
                    d.line([(cx + j, cy), (cx + j + j // 4, end)],
                           fill=shade(color, -15 + j), width=2)
            rx = int(spread * (.40 if name in ("pine", "birch", "aspen") else .54))
            ry = max(5, int(height * (.11 if name == "pine" else .16)))
            crown(d, rng, cx, cy, rx, ry if name != "aspen" else max(5, ry - 3),
                  shade(color, i * 3 - 8), name == "pine")
    else:
        tiers = (5, 8, 11)[age]
        spread = (16, 29, 40)[age]
        for i in range(tiers):
            level = i / tiers
            cy = round(base - height * (.23 + level * .76))
            center = 64 + round(lean * level)
            radius = max(3, round(spread * (1 - level) * rng.uniform(.83, 1.11)))
            left = center - radius + rng.randint(-3, 2)
            right = max(left + 3, center + radius + rng.randint(-3, 3))
            taper = {"spruce": 9, "fir": 5, "larch": 3}[name]
            c = shade(color, rng.randint(-9, 7) + i)
            outline = [(center, cy - taper - 3), (right - 3, cy - 1), (right, cy + 4),
                       (right - radius // 4, cy + 3), (center + 1, cy + 7),
                       (left + 4, cy + 4), (left, cy + 4), (left + radius // 4, cy)]
            d.polygon(outline, fill=shade(c, -20))
            d.polygon([outline[j] for j in (0, 4, 5, 6, 7)], fill=shade(c, 5))
            for _ in range(radius * 2):
                x = rng.randrange(left + 2, right)
                y = cy + rng.randint(1, 4) - (taper * (radius - abs(x - center)) // max(1, radius))
                d.line((x, y, x + rng.randint(1, 2), y + 1),
                       fill=shade(c, rng.randint(0, 19) - (9 if x > center else 0)))
    return im


def prop(kind, variant):
    rng = Random(72130 + 19 * PROPS.index(kind) + variant)
    im = Image.new("RGBA", (32, 32))
    d = ImageDraw.Draw(im)
    green, bark, rock = (71, 99, 49), (106, 78, 48), (112, 116, 99)
    if kind in {"berries", "fern", "sapling", "flowers", "grass", "seedlings"}:
        for i in range(7 if kind in {"fern", "grass"} else 4 + variant):
            x, y = rng.randrange(8, 24), rng.randrange(6, 17)
            d.line([(16, 26), ((16 + x) // 2, y + 6), (x, y)], fill=shade(green, -15), width=1)
            if kind == "fern":
                for j in range(4):
                    px, py = (x * (4 - j) + 16 * j) // 4, y + j * 3
                    d.line((px - 3, py + 1, px + 1, py - 2), fill=shade(green, 10 + 4 * j))
                    d.line((px + 3, py + 1, px, py), fill=shade(green, -4))
            elif kind == "grass":
                d.line((x, y, (x + 16) // 2, y + 6), fill=shade(green, 23))
            else:
                crown(d, rng, x, y + 3, 3 + variant, 3, green)
                if kind in {"flowers", "berries"}:
                    c = ((225, 200, 127) if variant == 0 else (178, 148, 192)) if kind == "flowers" else (155, 62, 51)
                    d.line((x - 1, y, x + 1, y), fill=c)
                    d.point((x, y - 1), fill=shade(c, 18))
    elif kind in {"fungi", "bracket", "cones"}:
        for _ in range(3 + variant):
            x, y = rng.randrange(7, 25), rng.randrange(12, 25)
            c = (118, 72, 44) if kind == "cones" else ((174, 111, 67) if variant == 0 else (161, 63, 49))
            if kind != "cones":
                d.line((x, y, x, y + 4), fill=(182, 166, 123), width=2)
            d.polygon([(x - 4, y), (x - 2, y - 3), (x + 2, y - 3), (x + 4, y)],
                      fill=shade(c, -14))
            d.line((x - 2, y - 2, x + 1, y - 2), fill=shade(c, 27))
    elif kind in {"stump", "twigs", "log", "roots"}:
        points = [(7, 24), (13, 20 - variant * 3), (24, 12)]
        if kind == "stump":
            d.polygon([(9, 25), (12, 13), (22, 12), (24, 25), (19, 23), (14, 24)], fill=shade(bark, -17))
            d.ellipse((11, 9, 22, 16), fill=shade(bark, 34), outline=bark)
            d.arc((14, 10, 20, 15), 20, 280, fill=bark)
        else:
            d.line(points, fill=shade(bark, -20), width=6 if kind == "log" else 3)
            d.line([(x, y - 1) for x, y in points], fill=shade(bark, 12), width=2)
            d.line([(14, 19), (19, 21), (22, 20)], fill=bark, width=2)
            if kind == "log":
                d.ellipse((4, 21, 10, 26), fill=shade(bark, 30), outline=bark)
    else:
        color = {"stones": rock, "moss": green, "lichen": (117, 123, 80),
                 "leaves": (122, 92, 51), "needles": (104, 86, 49)}[kind]
        for _ in range(9 if kind in {"leaves", "needles"} else 5):
            x, y = rng.randrange(7, 25), rng.randrange(12, 24)
            if kind in {"leaves", "needles"}:
                d.line((x, y, x + rng.randint(1, 3), y - 1), fill=shade(color, rng.randint(-15, 25)))
            else:
                crown(d, rng, x, y, 3 + variant, 2 + variant, color, True)
    return im


def soil(index, size=96):
    rng = Random(72900 + index)
    color = SOILS[index]
    im = Image.new("RGB", (size, size), color)
    d = ImageDraw.Draw(im)
    # Wrap each stamp so all surfaces tile without seams.
    for i in range(520):
        x, y = rng.randrange(size), rng.randrange(size)
        delta = rng.choice((-13, -7, -3, 3, 7, 11))
        c = shade(color, delta)
        dx = rng.randrange(1, 5 if i % 9 == 0 else 3)
        for ox in (-size, 0, size):
            for oy in (-size, 0, size):
                d.line((x + ox, y + oy, x + ox + dx, y + oy - i % 2), fill=c)
    for _ in range(30):
        x, y = rng.randrange(size), rng.randrange(size)
        for ox in (-size, 0, size):
            for oy in (-size, 0, size):
                u, v = x + ox, y + oy
                if index in (1, 2, 11, 12):
                    d.line((u, v, u + 3, v + (1 if index != 2 else -2)),
                           fill=shade((104, 86, 49), rng.randrange(-14, 15)))
                elif index in (5, 9, 10, 14):
                    d.line([(u - 2, v), (u, v + 2), (u + 1, v - 2)],
                           fill=shade(color, rng.randrange(7, 19)))
                elif index in (7, 15, 16, 17):
                    d.polygon([(u - 2, v), (u, v - 2), (u + 2, v - 1), (u + 3, v + 1),
                               (u, v + 2)], fill=shade(color, 12), outline=shade(color, -9))
                elif index == 6:
                    d.line([(u - 3, v), (u - 1, v - 1), (u + 3, v + 1), (u + 6, v)],
                           fill=shade(color, -19))
                else:
                    d.point((u, v), fill=shade(color, 18))
    return im


def sheet(items, columns, size, mode="RGBA"):
    result = Image.new(mode, (columns * size, ((len(items) + columns - 1) // columns) * size))
    for i, im in enumerate(items):
        result.paste(im, (i % columns * size, i // columns * size))
    return result


def main():
    ROOT.mkdir(parents=True, exist_ok=True)
    sheet([tree(i, a) for i in range(9) for a in range(3)], 3, 128).save(ROOT / "trees.png", optimize=True)
    sheet([prop(k, v) for k in PROPS for v in range(2)], 6, 32).save(ROOT / "understory.png", optimize=True)
    sheet([soil(i) for i in range(len(SOILS))], 6, 96, "RGB").save(ROOT / "soil.png", optimize=True)


if __name__ == "__main__":
    main()
