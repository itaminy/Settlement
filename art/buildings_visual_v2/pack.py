"""Pack the Blender renders and write Swing's atlas manifest."""
import json
from pathlib import Path

from PIL import Image, ImageDraw

RAW = Path(".settlement/buildings-v2-render")
OUT = Path("resources/images/buildings_visual_v2")
WIDTH = 1024


def edn(value):
    if isinstance(value, dict):
        return "{" + " ".join(f":{k} {edn(v)}" for k, v in value.items()) + "}"
    if isinstance(value, (tuple, list)):
        return "[" + " ".join(map(edn, value)) + "]"
    return json.dumps(value) if value is not None else "nil"


def banner(team):
    im = Image.new("RGBA", (26, 44))
    d = ImageDraw.Draw(im)
    main, accent, shadow = {
        "blue": ((61, 105, 167), (119, 157, 198), (37, 64, 104)),
        "red": ((160, 61, 46), (202, 108, 83), (111, 42, 34)),
    }[team]
    d.rectangle((7, 5, 9, 39), fill=(75, 53, 33))
    d.line((7, 7, 7, 38), fill=(153, 114, 68))
    d.rectangle((6, 4, 10, 7), fill=(171, 134, 75))
    d.polygon([(9, 9), (21, 10), (21, 25), (15, 23), (9, 27)], fill=shadow)
    d.polygon([(10, 10), (20, 11), (20, 23), (15, 21), (10, 24)], fill=main)
    d.line((10, 10, 19, 11), fill=accent)
    d.polygon([(13, 13), (17, 15), (15, 19), (13, 18)], fill=(215, 196, 138))
    return im


def manifest():
    items = []
    for entry in json.loads((RAW / "models.json").read_text(encoding="utf-8")):
        with Image.open(RAW / f"{entry['id']}.png") as atlas:
            image = atlas.convert("RGBA")
        left, top, right, bottom = image.getbbox()
        if min(left, top, 256-right, 256-bottom) < 1:
            raise ValueError(f"Clipped Blender render: {entry['id']} {image.getbbox()}")
        crop = image.crop((left, top, right, bottom))
        padded = Image.new("RGBA", (crop.width+8, crop.height+8))
        padded.paste(crop, (4, 4))
        ox, oy = entry.pop("origin")
        entry["sprite-size"] = list(padded.size)
        entry["anchor"] = [ox-left+4, oy-top+4]
        entry["occlusion"] = [4, 4, padded.width-4, padded.height-4]
        items.append((entry, padded))
    for team in ("blue", "red"):
        im = banner(team)
        items.append(({"id": f"banner-{team}", "category": "team",
                       "purpose": "team banner", "footprint": [1, 1], "height": .82,
                       "sprite-size": list(im.size), "anchor": [8, 40],
                       "occlusion": [6, 4, 22, 40], "teams": [team]}, im))
    return items


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    entries = []
    pages = []
    x = y = row = 0
    page = Image.new("RGBA", (WIDTH, 1024))
    for entry, img in sorted(manifest(), key=lambda item: (-item[1].height, item[0]["id"])):
        w, h = img.size
        if x + w > WIDTH:
            x, y, row = 0, y+row, 0
        if y + h > 1024:
            pages.append(page.crop((0, 0, WIDTH, y)))
            page = Image.new("RGBA", (WIDTH, 1024))
            x = y = row = 0
        page.paste(img, (x, y))
        entries.append(entry | {"page": len(pages), "bounds": [x, y, w, h]})
        x += w
        row = max(row, h)
    pages.append(page.crop((0, 0, WIDTH, y+row)))
    for i, img in enumerate(pages):
        img.save(OUT / f"atlas-{i}.png", optimize=True)
    entries.sort(key=lambda model: (model["category"], model["id"]))
    (OUT / "models.edn").write_text(chr(10).join(["[", *map(edn, entries), "]"]), encoding="utf-8")
    (OUT / "models.json").write_text(json.dumps(entries, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
