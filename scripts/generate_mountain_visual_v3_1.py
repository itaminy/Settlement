"""Sculpt and bake the V3.1 mountain library with Blender, then finish the ground layers."""
import argparse
import json
import math
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import generate_mountain_visual_v3 as v3
from generate_mountain_visual_v3_assembly import NAME, PARTS, SPEC

ROOT = Path.cwd()
OUTPUT = ROOT / "resources/images/mountain_visual_v3_1"
SOURCE = ROOT / "art/mountain_visual_v3_1"
SCRATCH = ROOT / ".settlement/mountain-v3-1"
MODELS = {**v3.MODELS, NAME: SPEC}
CATEGORIES = {name: i for i, name in enumerate(("peak", "ridge", "plateau", "foothill", "cliff", "rock", "scree"))}
BASE_PROFILE = v3.profile


def smooth(lo, hi, value):
    t = max(0., min(1., (value - lo) / (hi - lo)))
    return t * t * (3 - 2 * t)


def lattice(x, y, seed):
    value = ((x * 1836311903) ^ (y * 2971215073) ^ (seed * 2246822519)) & 0xffffffff
    value = ((value ^ (value >> 16)) * 0x45d9f3b) & 0xffffffff
    return (value ^ (value >> 16)) / 0xffffffff


def noise(x, y, seed):
    ix, iy = math.floor(x), math.floor(y)
    u, v = smooth(0, 1, x - ix), smooth(0, 1, y - iy)
    low = (1 - u) * lattice(ix, iy, seed) + u * lattice(ix + 1, iy, seed)
    high = (1 - u) * lattice(ix, iy + 1, seed) + u * lattice(ix + 1, iy + 1, seed)
    return low + (high - low) * v


def scree_height(x, y, base, height, seed):
    """Gather angled chips around independently offset stone centres."""
    scale = .67
    ix, iy = math.floor(x / scale), math.floor(y / scale)
    chips = 0.
    for j in range(iy - 1, iy + 2):
        for i in range(ix - 1, ix + 2):
            size = lattice(i, j, seed + 14)
            if size < .36:
                continue
            dx = x - scale * (i + lattice(i, j, seed + 15))
            dy = y - scale * (j + lattice(i, j, seed + 16))
            radius = .11 + .32 * size
            edge = max(abs(dx + .39 * dy), abs(dy - .25 * dx), abs(.57 * dx + .73 * dy))
            chips = max(chips, max(0, 1 - edge / radius) * (.18 + .63 * size))
    return min(height * 1.07, .26 * base + chips * (.65 + .28 * height) * smooth(0, .22, base))


def ramp_x(y):
    return 1.10 + .23 * (y + 2) + .32 * math.sin((y + 2) * .83)


def plateau_height(x, y, height, width, depth, shape, co, cross):
    u = (x + (co - .5) * 1.62 + .22) / width
    v = (y + (cross - .5) * 1.27 - .39) / depth
    angle = math.atan2(v, u)
    rim = 1 + .075 * math.cos(3 * angle + shape) + .043 * math.sin(5 * angle - .64 * shape)
    q = max(0, 1 - math.hypot(u, v) / rim)
    side = noise(x * .36 + y * .17, y * .42, 277 + shape) - .5
    tread = .34 * smooth(.015, .28 + .15 * side, q)
    middle = .37 * smooth(.15 + .13 * side, .43 + .14 * side - .055 * (shape == 1), q)
    summit = .29 * smooth(.33 + .08 * side, .52 + .07 * side, q)
    z = height * (tread + middle + summit)
    if shape == 2:
        z = max(z, height * .57 * smooth(.99, .43, math.hypot((x - 1.8) / width, (y + .90) / depth)))
    if shape == 3:
        advance = min(1, max(0, (y + depth + .44) / (depth - .76)))
        along = advance * (1 - smooth(-1.18, .44, y))
        across = 1 - smooth(.86, 2.19 + .63 * co, abs(x - ramp_x(y)))
        z = max(z, height * along * across)
    return z


def sculpt(spec, x, y):
    category, height, width, depth, _, shape = spec
    seed = shape + 37 * CATEGORIES[category]
    co = noise(x * .53 + y * .19, y * .67, seed)
    cross = noise(x * .38, y * .39 - x * .13, seed + 1)
    if category == "plateau":
        z = plateau_height(x, y, height, width, depth, shape, co, cross)
    else:
        z = BASE_PROFILE(spec, x + (co - .5) * .66, y + (cross - .5) * .72, details=False)
    if z <= 0:
        return 0
    if category == "scree":
        return scree_height(x, y, z, height, seed)
    planes = noise(x * .91 + y * .33, y * .81 - z * .13, seed + 2)
    joints = noise(x * 2.31 + y * .45, y * 1.93 - z * .21, seed + 3)
    fractures = (1 - smooth(.035, .15, abs(joints - .48))) * smooth(.36, .7, cross)
    ledges = smooth(.40, .68, planes) - .37
    erosion = (co - .48) * 1.18 + .67 * ledges + .49 * (joints - .5) - .68 * fractures
    if category == "foothill":
        z *= .65 + .36 * cross
        erosion *= .51
    envelope = smooth(0, .48, z)
    if category == "plateau":
        envelope *= 1 - .76 * smooth(.76, .97, z / height)
        if shape == 3:
            envelope *= 1 - .62 * smooth(.6, 1.3, -y) * (1 - smooth(.76, 1.68, abs(x - ramp_x(y))))
    if category in ("peak", "ridge"):
        envelope *= 1 - .68 * smooth(.77, 1, z / height)
    amount = min(1.25, height * (.37 if category == "rock" else .64))
    return max(0, z + amount * envelope * erosion)


def merged_profile(x, y):
    _, shoulder, crown = sorted(sculpt(v3.MODELS[name], x - dx, y - dy) for name, dx, dy in PARTS)
    return crown + .64 * smooth(0, 1.3, shoulder) * (1 - smooth(0, 3.4, crown - shoulder))


def terrain_material(plateau=False):
    import bpy

    material = bpy.data.materials.new("Jointed stone and wind-packed snow")
    material.use_nodes = True
    nodes = material.node_tree.nodes
    link = material.node_tree.links.new
    rock = nodes.get("Principled BSDF")
    rock.inputs["Roughness"].default_value = .91
    rock.inputs["Specular IOR Level"].default_value = .22
    coord = nodes.new("ShaderNodeTexCoord")

    def texture(scale, detail, label):
        tex = nodes.new("ShaderNodeTexNoise")
        tex.label = label
        tex.inputs["Scale"].default_value = scale
        tex.inputs["Detail"].default_value = detail
        link(coord.outputs["Object"], tex.inputs["Vector"])
        return tex

    def ramp(source, stops):
        node = nodes.new("ShaderNodeValToRGB")
        palette = node.color_ramp
        palette.interpolation = "LINEAR"
        for i, (offset, color) in enumerate(stops):
            item = palette.elements[i] if i < 2 else palette.elements.new(offset)
            item.position, item.color = offset, (*color, 1)
        link(source, node.inputs["Fac"])
        return node.outputs["Color"]

    stone = texture(1.32, 3.0, "Mineral masses")
    lamina = texture(2.2, 2.0, "Discontinuous slanted bedding")
    vector = nodes.new("ShaderNodeVectorMath")
    vector.operation = "MULTIPLY"
    vector.inputs[1].default_value = (.83, .91, 1.29)
    link(coord.outputs["Object"], vector.inputs[0])
    link(vector.outputs[0], lamina.inputs["Vector"])
    mix = nodes.new("ShaderNodeMixRGB")
    mix.inputs[0].default_value = .26
    link(stone.outputs["Fac"], mix.inputs[1])
    link(lamina.outputs["Fac"], mix.inputs[2])
    stone_color = ramp(mix.outputs[0], [(.22, (.079, .095, .105)), (.82, (.37, .331, .255)),
                                        (.38, (.126, .145, .151)), (.49, (.224, .212, .185)),
                                        (.59, (.30, .272, .218))])
    plants = nodes.new("ShaderNodeAttribute")
    plants.attribute_name = "ground-vegetation"
    soil = ramp(stone.outputs["Fac"], [(.22, (.073, .078, .047)), (.80, (.26, .28, .133)),
                                       (.52, (.16, .162, .082))])
    ground = nodes.new("ShaderNodeMixRGB")
    link(plants.outputs["Fac"], ground.inputs[0])
    link(stone_color, ground.inputs[1])
    link(soil, ground.inputs[2])
    color = ground.outputs[0]
    if plateau:
        material.name = "Terraced stone with worn gravel"
        track = nodes.new("ShaderNodeAttribute")
        track.attribute_name = "gravel-approach"
        gravel = ramp(lamina.outputs["Fac"], [(.22, (.19, .174, .129)), (.78, (.32, .30, .244)),
                                              (.50, (.24, .223, .171))])
        worn = nodes.new("ShaderNodeMixRGB")
        link(track.outputs["Fac"], worn.inputs[0])
        link(color, worn.inputs[1])
        link(gravel, worn.inputs[2])
        color = worn.outputs[0]
    link(color, rock.inputs["Base Color"])
    chips = texture(13.0, 2.0, "Mineral grain")
    fine = nodes.new("ShaderNodeBump")
    fine.inputs["Strength"].default_value = .42
    fine.inputs["Distance"].default_value = .21
    link(chips.outputs["Fac"], fine.inputs["Height"])
    coarse = nodes.new("ShaderNodeBump")
    coarse.inputs["Strength"].default_value = .37
    coarse.inputs["Distance"].default_value = .16
    geometry = nodes.new("ShaderNodeNewGeometry")
    facet = nodes.new("ShaderNodeMix")
    facet.data_type = "VECTOR"
    facet.inputs[0].default_value = .37
    link(geometry.outputs["Normal"], facet.inputs[4])
    link(geometry.outputs["True Normal"], facet.inputs[5])
    link(facet.outputs[1], fine.inputs["Normal"])
    link(fine.outputs[0], coarse.inputs["Normal"])
    link(lamina.outputs["Fac"], coarse.inputs["Height"])
    link(coarse.outputs[0], rock.inputs["Normal"])

    snow = nodes.new("ShaderNodeBsdfPrincipled")
    snow.inputs["Roughness"].default_value = .93
    snow.inputs["Specular IOR Level"].default_value = .18
    link(ramp(chips.outputs["Fac"], [(.20, (.42, .52, .59)), (.80, (.84, .89, .91))]),
         snow.inputs["Base Color"])
    link(fine.outputs[0], snow.inputs["Normal"])
    coverage = nodes.new("ShaderNodeAttribute")
    coverage.attribute_name = "snow-cover"
    combine = nodes.new("ShaderNodeMixShader")
    link(coverage.outputs["Fac"], combine.inputs[0])
    link(rock.outputs[0], combine.inputs[1])
    link(snow.outputs[0], combine.inputs[2])
    link(combine.outputs[0], nodes.get("Material Output").inputs["Surface"])
    return material


def finish_mesh(obj, material, spec, height_at):
    category, height, _, _, snow, shape = spec
    mesh = obj.data
    mesh.materials.clear()
    mesh.materials.append(material)
    for face in mesh.polygons:
        face.material_index = 0
        face.use_smooth = True
    mesh.attributes.new("snow-cover", "FLOAT", "POINT")
    mesh.attributes.new("ground-vegetation", "FLOAT", "POINT")
    approach = category == "plateau" and shape == 3
    if approach:
        mesh.attributes.new("gravel-approach", "FLOAT", "POINT")
    coat, plants = mesh.attributes["snow-cover"], mesh.attributes["ground-vegetation"]
    trail = mesh.attributes["gravel-approach"] if approach else None
    for vert in mesh.vertices:
        x, y, z = vert.co
        normal = vert.normal
        if category in ("foothill", "plateau", "scree"):
            patch = noise(x * .83 + .23 * y, y * .72, shape + 129)
            grit = noise(x * 4, y * 3.8, shape + 132)
            low = (1 - smooth(.58, .88, z / height)) if category == "foothill" else 1
            footing = smooth(.42, .91, normal.z) * smooth(.4, .86, .72 * patch + .28 * grit)
            shade = .84 if category == "foothill" else .44
            plants.data[vert.index].value = shade * low * footing
        if trail is not None:
            edge = .85 + .52 * noise(x * 1.8, y * 1.22, 611)
            track = 1 - smooth(.49, edge + .34, abs(x - ramp_x(y)))
            track *= smooth(.04, .44, z) * smooth(.22, 1.54, -y) * smooth(.44, .78, normal.z)
            trail.data[vert.index].value = track * .9
        if not snow:
            continue
        drift = noise(x * .53, y * .69, shape + 81) - .48
        pocket = sum(height_at(x + dx, y + dy) for dx, dy in
                     ((.31, 0), (-.31, 0), (0, .31), (0, -.31))) / 4 - z
        sheltered = -.13 * normal.x + .14 * normal.y
        accumulation = .51 * normal.z + 1.05 * pocket + sheltered + 1.15 * drift
        altitude = z / height
        score = altitude - (1 - snow) + .31 * (accumulation - .24)
        if category == "plateau":
            score -= .18 - .22 * noise(x * .68 + .36 * y, y * .84, 331 + shape)
        settling = normal.z + .32 * smooth(.59, .94, altitude) + .26 * pocket + .17 * drift
        coat.data[vert.index].value = smooth(-.023, .09, score) * smooth(.09, .43, settling)


def bake(args):
    import bpy

    for path in (args.output, args.source):
        path.mkdir(parents=True, exist_ok=True)
    raw = args.scratch / "sprites"
    raw.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    material = terrain_material()
    terrace_material = terrain_material(plateau=True)
    v3.OUT = args.output
    v3.ROOT = args.scratch
    items, assembly = [], []
    for name in args.models or MODELS:
        spec = MODELS[name]
        finish_material = terrace_material if spec[0] == "plateau" else material
        v3.profile = (lambda _spec, x, y: merged_profile(x, y)) if name == NAME else sculpt
        scene, record = v3.bake(name, spec, [finish_material] * 9)
        scene.render.filepath = "//" + Path(os.path.relpath(raw / (name + ".png"), args.source)).as_posix()
        if name == "plateau-ramp":
            path = " ".join(f"[{round(ramp_x(-y))} {y}]" for y in range(5, -1, -1))
            record = record[:-1] + f" :approach-path [{path}]}}"
        finish_mesh(scene.objects[name], finish_material, spec, lambda x, y: v3.profile(spec, x, y))
        scene.cycles.use_denoising = True
        scene.cycles.samples = 12
        scene.cycles.adaptive_threshold = .095
        scene.render.filter_size = .85
        scene.world.node_tree.nodes["Background"].inputs[1].default_value = .43
        (assembly if name == NAME else items).append((scene, record))
    for filename, records in (("library.edn", items), ("assembly.edn", assembly)):
        if records:
            (args.output / filename).write_text("{\n" + "\n".join(r for _, r in records) + "\n}\n")
    bpy.context.window.scene = (items or assembly)[0][0]
    for scene in list(bpy.data.scenes):
        if scene not in [s for s, _ in items + assembly]:
            bpy.data.scenes.remove(scene)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(args.source / "mountains.blend"), compress=True)
    for scene, _ in items + assembly:
        bpy.ops.render.render(write_still=True, scene=scene.name)


def finish_ground(args):
    import numpy as np
    from PIL import Image, ImageDraw, ImageFilter
    from scipy.ndimage import distance_transform_edt

    for name in args.models or MODELS:
        path = args.output / (name + ".png")
        with Image.open(args.scratch / "sprites" / path.name) as source:
            stone = source.convert("RGBA")
        raw_alpha = np.asarray(stone.getchannel("A"))
        mask = raw_alpha > 185
        width, height = stone.size
        base = height - np.argmax(mask[::-1], axis=0) - 1
        y = np.arange(height)[:, None]
        rng = np.random.default_rng(sum(ord(c) for c in name))
        cells = Image.fromarray(rng.integers(0, 256, (height // 13 + 2, width // 13 + 2), dtype=np.uint8))
        broad = np.asarray(cells.resize((width, height), Image.Resampling.BILINEAR)) / 255
        has_rock = mask.any(axis=0)[None, :]
        foot = base[None, :] - y
        feather = np.clip((foot + 1.4) / (1.8 + 3.1 * broad), .28, 1)
        alpha = (raw_alpha * np.where(has_rock & (foot >= 0), feather, 1)).astype(np.uint8)
        alpha_image = Image.fromarray(alpha)
        rgb = stone.convert("RGB")
        sharpened = rgb.filter(ImageFilter.UnsharpMask(radius=.85, percent=94, threshold=3))
        crisp = sharpened.point(lambda channel: min(255, max(0, 4 * round(channel / 4))))
        rock = Image.composite(crisp, rgb, alpha_image.point(lambda a: 255 if a > 242 else 0))
        rock.putalpha(alpha_image)
        Image.composite(rock, Image.new("RGBA", rock.size), alpha_image.point(lambda a: 255 if a else 0)).save(
            path, optimize=True)
        pw, ph, points, faces = json.loads(
            (args.scratch / ".settlement/mountain-v3-shadow" / (name + ".json")).read_text())
        if (pw, ph) != (width, height):
            raise ValueError(f"{name}: projection and render use different canvas dimensions")
        plane = Image.new("L", (width, height))
        draw = ImageDraw.Draw(plane)
        for face in faces:
            draw.polygon([tuple(points[i]) for i in face], fill=82)
        shadow_alpha = np.asarray(plane.filter(ImageFilter.GaussianBlur(2.3)), dtype=np.float32)
        shadow_alpha *= 1 - alpha / 255
        shadow_alpha[shadow_alpha < 4] = 0

        distance = distance_transform_edt(~mask)
        detail = rng.random((height, width))
        under = (foot < 12) & has_rock
        radius = 5 + 20 * broad
        apron_alpha = np.clip(1 - distance / radius, 0, 1) ** 1.36
        drops = (detail > .967) & under & (distance < radius)
        apron_alpha = (apron_alpha * (45 + 75 * broad) + drops * 62) * under * (alpha < 65)
        warm = np.stack([100 + 38 * broad, 92 + 33 * broad, 70 + 35 * broad], axis=-1)
        quad = np.dstack([warm + drops[..., None] * 28, apron_alpha]).astype(np.uint8)
        quad[quad[..., 3] == 0] = 0
        shadow = Image.new("RGBA", (width, height), (22, 27, 26))
        shadow.putalpha(Image.fromarray(shadow_alpha.astype(np.uint8)))
        shadow.save(args.output / (name + "-shadow.png"), optimize=True)
        ground = Image.alpha_composite(Image.fromarray(quad), shadow)
        ground.save(args.output / (name + "-ground.png"), optimize=True)
    write_bounds(args)


def write_bounds(args):
    from PIL import Image

    records = []
    for name in args.models or MODELS:
        layers = []
        for suffix in ("", "-ground"):
            with Image.open(args.output / (name + suffix + ".png")) as image:
                bounds = image.getchannel("A").getbbox()
            layers.append("[" + " ".join(str(point) for point in bounds) + "]")
        records.append(f' "{name}" [{" ".join(layers)}]')
    (args.output / "bounds.edn").write_text("{\n" + "\n".join(records) + "\n}\n")


def options():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--clean-alpha", action="store_true")
    parser.add_argument("--output", type=Path, default=OUTPUT)
    parser.add_argument("--source", type=Path, default=SOURCE)
    parser.add_argument("--scratch", type=Path, default=SCRATCH)
    parser.add_argument("models", nargs="*", metavar="MODEL")
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else sys.argv[1:]
    args = parser.parse_args([] if "--python" in argv else argv)
    if any(name not in MODELS for name in args.models):
        parser.error("unknown model")
    args.output, args.source, args.scratch = (p.resolve() for p in (args.output, args.source, args.scratch))
    return args


if __name__ == "__main__":
    args = options()
    (finish_ground if args.clean_alpha else bake)(args)
