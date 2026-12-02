"""Bake the southern heightfield into seam-free, transparent pixel-art tiles."""

import argparse
import csv
from pathlib import Path

import numpy as np
from PIL import Image
from scipy.ndimage import distance_transform_edt, gaussian_filter, map_coordinates


CELL = 32
TILE = 192
MATERIALS = {"protected": 0, "dry": 1, "mountain": 2, "canyon": 3}


def smoothstep(value, low, high):
    weight = np.clip((value - low) / (high - low), 0, 1)
    return weight * weight * (3 - 2 * weight)


def read_geometry(source):
    with source.open(encoding="utf-8-sig", newline="") as handle:
        cells = {(int(row["x"]), int(row["y"])): row for row in csv.DictReader(handle)}
    visible = [y for (x, y), row in cells.items() if row["kind"] in ("mountain", "canyon")]
    if not visible:
        raise ValueError("Terrain CSV has no mountain or canyon cells")
    west, east = min(x for x, _ in cells), max(x for x, _ in cells) + 1
    north, south = max(min(y for _, y in cells), min(visible) - 2), max(y for _, y in cells) + 1
    lut = np.zeros((south - north, east - west), dtype=np.uint8)
    heights = np.zeros_like(lut, dtype=np.float32)
    blocked = np.empty_like(lut, dtype=bool)
    for y in range(north, south):
        for x in range(west, east):
            row = cells[x, y]
            i, j = y - north, x - west
            lut[i, j] = MATERIALS[row["kind"]]
            heights[i, j] = float(row["height"])
            blocked[i, j] = row.get("blocked", "0").lower() in {"1", "true"}
    return west, north, lut, heights, blocked


def sample(field, y, x, order=1):
    return map_coordinates(field, (y, x), order=order, mode="nearest")


def noise(rng, shape, extent, y, x):
    """Interpolate deterministic regional noise, then sample at pixel resolution."""
    ny, nx = extent
    field = rng.uniform(-1, 1, (ny, nx)).astype(np.float32)
    return sample(field, y * ((ny - 1) / max(1, shape[0] - 1)),
                  x * ((nx - 1) / max(1, shape[1] - 1)), order=3)


def earth_color(value, stops, colors):
    return np.stack([np.interp(value, stops, channel) for channel in zip(*colors)], axis=-1)


def cast_shadow(elevation):
    """Approximate NW sun occlusion with a horizon scan at several distances."""
    shade = np.zeros(elevation.shape, np.float32)
    for step in (4, 8, 14, 24, 40, 64):
        loss = elevation[:-step, :-step] - elevation[step:, step:] - step * .47
        np.maximum(shade[step:, step:], loss / (8 + step * .27), out=shade[step:, step:])
    return np.clip(shade, 0, 1)


def cliff_faces(blocked, elevation, broad, medium):
    """Face the south and east cuts of the collision mask toward the camera."""
    rows, cols = np.indices(blocked.shape, dtype=np.int32)
    next_south = np.minimum.accumulate(np.where(blocked, blocked.shape[0], rows)[::-1], axis=0)[::-1]
    next_east = np.minimum.accumulate(np.where(blocked, blocked.shape[1], cols)[:, ::-1], axis=1)[:, ::-1]
    depth_s = next_south - rows
    depth_e = next_east - cols
    # Width follows the exposed section of each slope; the foot stays inside its
    # impassable cell. The broken cap gives the top terrace a distinct silhouette.
    wall_height = np.clip(4 + elevation * .14 + broad * 5 + medium * 3, 4, 17)
    south = blocked * (1 - smoothstep(depth_s + medium * 3, wall_height - 2.2, wall_height))
    east = blocked * (1 - smoothstep(depth_e - medium * 2, wall_height * .50, wall_height * .65))
    face = np.maximum(south, .62 * east)
    seam = (depth_s + broad * 3 + medium * 1.4) % 5.4
    strata = np.where(seam < .6, -7, np.where(seam < 1.45, 5, 0))
    cap = blocked * (1 - smoothstep(np.abs(depth_s - wall_height), 1, 2.3))
    return face, strata * south, cap


def render(geometry, seed):
    _, _, lut, cell_height, cell_blocked = geometry
    nh, nw = lut.shape
    shape = nh * CELL, nw * CELL
    yy, xx = np.indices(shape, dtype=np.float32)
    rng = np.random.default_rng(seed % (2 ** 64))
    broad = noise(rng, shape, (18, 36), yy, xx)
    medium = noise(rng, shape, (65, 141), yy, xx)
    grain = noise(rng, shape, (251, 533), yy, xx)
    coarse_x = (xx + broad * 12 + medium * 4 + .5) / CELL - .5
    coarse_y = (yy + broad * 9 - medium * 4 + .5) / CELL - .5
    material = sample(lut, coarse_y, coarse_x, 0)
    exact = np.repeat(np.repeat(lut, CELL, axis=0), CELL, axis=1)
    mountain = material == MATERIALS["mountain"]
    canyon = material == MATERIALS["canyon"]
    protected = exact == MATERIALS["protected"]
    visible = (mountain | canyon) & ~protected
    distance = distance_transform_edt(np.pad(visible, 1, mode="edge"))[1:-1, 1:-1]
    alpha = smoothstep(distance + medium * 3, 0, 21) * visible

    exact_blocked = np.repeat(np.repeat(cell_blocked, CELL, axis=0), CELL, axis=1)
    local_y = (yy + .5) % CELL - CELL / 2
    local_x = (xx + .5) % CELL - CELL / 2
    core = 1 - smoothstep(np.hypot(local_y, local_x), 7, CELL / 2)
    np.maximum(alpha, core * exact_blocked * ~protected, out=alpha)
    rock_edge = gaussian_filter(exact_blocked.astype(np.float32), 3.5)
    h = sample(cell_height, coarse_y, coarse_x, order=3)
    elevation = np.clip(h, 0, 100) + broad * 4.4 + medium * 1.8 + grain * .34
    step = 5.7 + broad * 1.15
    rocks = 0.37 * elevation + 0.63 * (elevation // step) * step
    height = gaussian_filter(elevation + (rocks - elevation) * .65 * rock_edge, .7)
    slope_y, slope_x = np.gradient(height)
    steep = np.hypot(slope_y, slope_x)
    walls = smoothstep(steep, .22, 1.0) * rock_edge
    light = np.clip((slope_x * .64 + slope_y) * -.40, -.41, .34)
    # Keep the stepped highlight planes readable at the minimum client zoom.
    light = np.rint(light * 28) / 28
    shade = cast_shadow(height)
    hollow = np.clip((gaussian_filter(height, 11) - height) * .12, 0, 1)
    noise_pixels = rng.integers(-3, 4, size=shape, dtype=np.int8)

    rock = earth_color(
        elevation + medium * 8, [0, 18, 42, 68, 100],
        [(114, 122, 82), (109, 116, 81), (115, 119, 105), (134, 137, 126), (156, 165, 160)],
    ).astype(np.float32)
    snow = smoothstep(elevation + broad * 8 + grain * 4 - steep * 8, 70, 89)
    snow *= 1 - .7 * walls
    rock *= 1 - snow[:, :, None]
    rock += snow[:, :, None] * np.array([213, 228, 225], np.float32)

    sand = earth_color(
        elevation + medium * 6, [0, 16, 39, 66, 100],
        [(160, 129, 81), (179, 143, 95), (192, 146, 97), (180, 113, 73), (208, 158, 101)],
    ).astype(np.float32)
    contour = (elevation * 1.46 + yy * .023 + broad * 4 + medium * 1.7) % 7.0
    stripe = np.where(contour < .95, -11, np.where(contour < 1.8, 7, 0))
    sand += (stripe * (.2 + .8 * rock_edge) + medium * 4)[:, :, None]
    basin_depth = (1 - smoothstep(h, 16, 49)) * smoothstep(yy, 6 * CELL, 14 * CELL)
    sand -= basin_depth[:, :, None] * np.array([25, 26, 19], np.float32)
    rgb = np.where(mountain[:, :, None], rock, sand)
    roughness = grain * 6 + medium * 4 + broad * 5 + noise_pixels
    exposed = smoothstep(steep, .23, .85) * (1 - .72 * snow)
    # Smaller fractured strata on exposed faces, aligned with the local slope.
    bedding = (height * 1.9 + xx * .10 - yy * .06 + medium * 5 + grain * 1.6) % 5.8
    chips = np.where(bedding < .69, -13, np.where(bedding < 1.46, 8, 0))
    roughness += exposed * (chips + np.rint(grain * 4) * 2)
    ledge = (height + medium * 1.4) % 4.3
    ledges = np.where(ledge < .45, -22, np.where(ledge < .9, 12, 0)) * walls
    rgb += (roughness + ledges)[:, :, None]
    rgb *= (1 + light - shade * .39 - walls * .13 - hollow * .12)[:, :, None]
    rounded = gaussian_filter(exact_blocked.astype(np.float32), 7.0)
    rounded = sample(rounded, yy + broad * 5 + medium * 3, xx + broad * 8 - medium * 4)
    face, strata, cap = cliff_faces(rounded > .53, elevation, broad, medium)
    collar = smoothstep(rock_edge, .25, .78)
    face *= collar
    cap *= collar
    face_color = np.where(mountain[:, :, None], [81, 83, 78], [142, 93, 63])
    face_color = face_color + (strata + grain * 4 + medium * 6)[:, :, None]
    rgb += (face_color - rgb) * (.69 * face[:, :, None])
    rgb += (cap * (9 + np.maximum(light, 0) * 14))[:, :, None]
    rgba = np.empty((*shape, 4), np.uint8)
    rgba[:, :, :3] = np.clip(rgb, 0, 255)
    rgba[:, :, 3] = np.rint(alpha * 255).astype(np.uint8)
    rgba[rgba[:, :, 3] == 0] = 0
    return rgba


def write_tiles(geometry, rgba, output, manifest, seed):
    west, north, _, _, _ = geometry
    output.mkdir(parents=True, exist_ok=True)
    tiles = []
    for top in range(0, rgba.shape[0], TILE):
        for left in range(0, rgba.shape[1], TILE):
            pixels = rgba[top:top + TILE, left:left + TILE]
            height, width = pixels.shape[:2]
            if not pixels[:, :, 3].any():
                continue
            x, y = west * 64 + left * 2, north * 64 + top * 2
            name = f"{x}_{y}.png"
            Image.fromarray(pixels, "RGBA").save(output / name, optimize=True)
            tiles.append(f' {{:asset "{name}" :x {x} :y {y} :width {width * 2} :height {height * 2}}}')
    header = f"{{:tile-size {TILE * 2} :seed {seed}\n :tiles [\n"
    manifest.write_text(header + "\n".join(tiles) + "\n ]}\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", type=Path)
    parser.add_argument("--seed", type=int, default=592321)
    parser.add_argument("--output", type=Path, default=Path("resources/images/southern_v7_1"))
    parser.add_argument("--manifest", type=Path, default=Path("resources/southern_v7_1.edn"))
    args = parser.parse_args()
    geometry = read_geometry(args.csv)
    write_tiles(geometry, render(geometry, args.seed), args.output, args.manifest, args.seed)


if __name__ == "__main__":
    main()
