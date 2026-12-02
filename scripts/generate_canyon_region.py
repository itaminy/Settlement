"""Build the continuous sandstone mesh from the authoritative server survey."""

import argparse
import csv
import math
import sys
from pathlib import Path

import bpy
from mathutils import Vector, noise


ROOT = Path(__file__).resolve().parents[1]
ORIGIN = (54, 57)
SIZE = (46, 43)
PALETTE = (
    (0.16, 0.053, 0.022, 1), (0.35, 0.135, 0.051, 1),
    (0.49, 0.224, 0.092, 1), (0.64, 0.344, 0.146, 1),
    (0.77, 0.479, 0.245, 1), (0.88, 0.632, 0.339, 1),
)
SPECIMENS = {
    "western-sandstone-mountain": (55, 69, 65, 82),
    "northern-ridge": (69, 57, 87, 64),
    "southern-mesa": (88, 94, 100, 100),
    "bridge-abutments": (66, 77, 73, 84),
    "weathered-western-peaks": (67, 66, 78, 76),
    "river-foothills": (54, 82, 63, 96),
    "high-wall": (95, 68, 100, 77),
    "low-wall": (74, 71, 78, 81),
    "straight-massif": (96, 91, 100, 100),
    "curved-wall": (82, 86, 89, 92),
    "inside-bend": (77, 68, 83, 76),
    "outside-bend": (89, 65, 96, 70),
    "fork": (77, 76, 86, 86),
    "narrow-pass": (74, 71, 82, 80),
    "wide-valley": (85, 81, 96, 91),
    "sand-plateau": (95, 88, 99, 94),
    "stepped-plateau": (95, 85, 99, 92),
    "isolated-pillar": (89, 70, 92, 73),
    "pillars": (88, 69, 95, 75),
    "layered-escarpment": (77, 67, 84, 72),
    "talus-and-sand": (73, 73, 77, 81),
    "weathered-massif": (92, 92, 100, 100),
    "stone-stairway": (95, 87, 98, 92),
    "gentle-ramp": (82, 88, 88, 92),
    "open-sand-transition": (73, 70, 78, 74),
    "oasis-wall": (96, 74, 100, 83),
    "blind-gorge": (86, 94, 94, 100),
    "continuous-canyon": (80, 64, 100, 100),
}


def read_survey(path):
    with path.open(newline="", encoding="utf-8-sig") as source:
        return {
            (int(row["x"]) - ORIGIN[0], int(row["y"]) - ORIGIN[1]):
            (float(row["height"]), row["wall"] == "1", row["protected"] == "1",
             int(row["lift"]), float(row["depth"]), row["wet"] == "1")
            for row in csv.DictReader(source)
        }


def arch_mesh(material, collection, name, spans):
    vertices, faces, strata = [], [], []
    rings, sides = 32, 10
    for center, radius, rise in spans:
        offset = len(vertices)
        for step in range(rings + 1):
            a = math.pi * step / rings
            for side in range(sides):
                b = 2 * math.pi * side / sides
                thickness = .31 + .12 * noise.noise(Vector((step * .27, side * .41, 6)))
                x = center + 19 + (radius + thickness * math.cos(b)) * math.cos(a)
                z = rise * math.sin(a) + thickness * math.cos(b) * math.sin(a) - .04
                y = -26.5 + math.sin(b) * (thickness + .18) + z * .52
                vertices.append((x, y, z))
                strata.append(z * 4 + .36 * math.sin(x * 1.2))
                if step < rings:
                    i = offset + step * sides + side
                    j = offset + step * sides + (side + 1) % sides
                    faces.append((i, j, j + sides, i + sides))
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(vertices, [], faces)
    mesh.update()
    mesh.attributes.new("bedding", "FLOAT", "POINT").data.foreach_set("value", strata)
    arch = bpy.data.objects.new(name, mesh)
    collection.objects.link(arch)
    mesh.materials.append(material)


def add_library(vertices, faces, bedding, material):
    collection = bpy.data.collections.new("Desert Canyon Visual V1 | reusable specimens")
    bpy.context.scene.collection.children.link(collection)
    collection.hide_render = True
    for name, bounds in SPECIMENS.items():
        left, top, right, bottom = bounds
        remap, points, indices, layers = {}, [], [], []
        for face in faces:
            x, y, z = vertices[face[0]]
            wx, wy = x + ORIGIN[0], -y + z * .37 + ORIGIN[1]
            if not (left <= wx < right and top <= wy < bottom):
                continue
            polygon = []
            for index in face:
                if index not in remap:
                    remap[index] = len(points)
                    points.append(vertices[index])
                    layers.append(bedding[index])
                polygon.append(remap[index])
            indices.append(polygon)
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata(points, [], indices)
        mesh.update()
        mesh.materials.append(material)
        mesh.attributes.new("bedding", "FLOAT", "POINT").data.foreach_set("value", layers)
        specimen = bpy.data.objects.new(name, mesh)
        specimen["world_bounds"] = bounds
        collection.objects.link(specimen)
    arch_mesh(material, collection, "double-arch", [(11.36, 1.14, 1.8), (13.46, .96, 1.3)])
    collection.hide_viewport = True


def terrain(survey, polish=False):
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    resolution = 8
    nx, ny = [length * resolution for length in SIZE]
    vertices, faces, bedding = [], [], []

    def elevation(x, y):
        gx, gy = x - .5, y - .5
        ix, iy = math.floor(gx), math.floor(gy)
        tx, ty = gx - ix, gy - iy
        height = 0
        for j, wy in enumerate((1 - ty, ty)):
            for i, wx in enumerate((1 - tx, tx)):
                p = (max(0, min(SIZE[0] - 1, ix + i)), max(0, min(SIZE[1] - 1, iy + j)))
                h, wall, protected, lift, depth, _ = survey.get(p, (0, False, True, 0, 0, False))
                z = -depth if depth else max(.35, h) if wall else lift / 33.3 if lift else 0 if protected else min(h * .35, .14)
                height += wx * wy * z
        grain = noise.noise(Vector((x * 2.3, y * 2.1, 3)))
        edge_noise = noise.noise(Vector((x * .43, y * .37, 5)))
        margin = max(.24, .49 + .19 * edge_noise)
        edge = min(1, x / margin, y / margin)
        fade = edge * edge * (3 - 2 * edge)
        return fade * (height + grain * min(abs(height) * .25, .12))

    for v in range(ny + 1):
        for u in range(nx + 1):
            x, y = u / resolution, v / resolution
            z = elevation(x, y)
            wall = min(1, max(0, (abs(z) - .23) / .9)) if polish else 0
            fissure = noise.noise(Vector((x * 1.7, y * .89, 6)))
            offset = noise.noise(Vector((x * .71, y * 1.62, 8)))
            vertices.append((x + .11 * wall * fissure,
                             -y + z * .37 * min(1, (SIZE[1] - y) / 1.5) + .10 * wall * offset,
                             z))
            fracture = noise.noise(Vector((x * 1.3 + y * .31, y * .41, z * .23)))
            bedding.append(z * (.91 if polish else 1.2) + .25 * math.sin(x * .8 + y * .38)
                           + .58 * noise.noise(Vector((x * 1.6, y * 1.6, 9)))
                           + (fracture * 1.4 if polish else 0))
    stride = nx + 1
    for v in range(ny):
        for u in range(nx):
            i = v * stride + u
            face = (i, i + stride, i + stride + 1, i + 1)
            x = math.floor(sum(vertices[j][0] for j in face) / 4)
            y = math.floor(-sum(vertices[j][1] for j in face) / 4)
            cell = survey.get((x, y))
            if cell is not None and not cell[-1] and max(abs(vertices[j][2]) for j in face) > .095:
                faces.append(face)

    mesh = bpy.data.meshes.new("Continuous eroded sandstone")
    mesh.from_pydata(vertices, [], faces)
    mesh.update()
    rock = bpy.data.objects.new("Southeastern canyon system", mesh)
    bpy.context.collection.objects.link(rock)
    bed = mesh.attributes.new("bedding", "FLOAT", "POINT")
    bed.data.foreach_set("value", bedding)
    material = bpy.data.materials.new("Iron-stained sandstone")
    material.use_nodes = True
    tree = material.node_tree
    tree.nodes.clear()
    layer = tree.nodes.new("ShaderNodeAttribute")
    layer.attribute_name = "bedding"
    noise_node = tree.nodes.new("ShaderNodeTexNoise")
    noise_node.inputs["Scale"].default_value = 92
    noise_node.inputs["Detail"].default_value = 2
    mix = tree.nodes.new("ShaderNodeMath")
    mix.operation = "ADD"
    tree.links.new(layer.outputs["Fac"], mix.inputs[0])
    grain = tree.nodes.new("ShaderNodeMath")
    grain.operation = "MULTIPLY"
    grain.inputs[1].default_value = 1.1
    tree.links.new(noise_node.outputs["Fac"], grain.inputs[0])
    tree.links.new(grain.outputs[0], mix.inputs[1])
    repeat = tree.nodes.new("ShaderNodeMath")
    repeat.operation = "FRACT"
    tree.links.new(mix.outputs[0], repeat.inputs[0])
    palette = tree.nodes.new("ShaderNodeValToRGB")
    palette.color_ramp.interpolation = "LINEAR"
    for i, color in enumerate(PALETTE):
        element = (palette.color_ramp.elements[0] if i == 0 else
                   palette.color_ramp.elements[-1] if i == len(PALETTE) - 1 else
                   palette.color_ramp.elements.new(i / (len(PALETTE) - 1)))
        element.color = color
    tree.links.new(repeat.outputs[0], palette.inputs["Fac"])
    shader = tree.nodes.new("ShaderNodeBsdfPrincipled")
    output = tree.nodes.new("ShaderNodeOutputMaterial")
    tree.links.new(shader.outputs["BSDF"], output.inputs["Surface"])
    geometry = tree.nodes.new("ShaderNodeNewGeometry")
    split = tree.nodes.new("ShaderNodeSeparateXYZ")
    tree.links.new(geometry.outputs["Position"], split.inputs[0])
    shade = tree.nodes.new("ShaderNodeMapRange")
    shade.inputs["From Min"].default_value = -3.45
    shade.inputs["From Max"].default_value = .18
    shade.inputs["To Min"].default_value = .08 if polish else .12
    shade.inputs["To Max"].default_value = 1
    tree.links.new(split.outputs["Z"], shade.inputs["Value"])
    tint = tree.nodes.new("ShaderNodeMixRGB")
    tint.blend_type = "MULTIPLY"
    tint.inputs[0].default_value = 1
    tree.links.new(palette.outputs["Color"], tint.inputs[1])
    tree.links.new(shade.outputs[0], tint.inputs[2])
    tree.links.new(tint.outputs[0], shader.inputs["Base Color"])
    bump = tree.nodes.new("ShaderNodeBump")
    bump.inputs["Strength"].default_value = .47 if polish else .35
    bump.inputs["Distance"].default_value = .18
    tree.links.new(noise_node.outputs["Fac"], bump.inputs["Height"])
    tree.links.new(bump.outputs["Normal"], shader.inputs["Normal"])
    shader.inputs["Roughness"].default_value = .95
    rock.data.materials.append(material)
    arch_mesh(material, bpy.context.collection, "Approachable canyon arch", [(12.5, 1.04, 1.46)])
    add_library(vertices, faces, bedding, material)

    scene = bpy.context.scene
    bpy.ops.object.camera_add(location=(SIZE[0] / 2, -SIZE[1] / 2, 40))
    scene.camera = bpy.context.object
    scene.camera.data.type = "ORTHO"
    scene.camera.data.ortho_scale = max(SIZE)
    bpy.ops.object.light_add(type="SUN", location=(-8, 10, 20))
    sun = bpy.context.object
    sun.rotation_euler = Vector((.65, -.9, -1.35)).to_track_quat("-Z", "Y").to_euler()
    sun.data.energy = 2.0
    background = next(node for node in scene.world.node_tree.nodes if node.type == "BACKGROUND")
    background.inputs[0].default_value = (.32, .22, .14, 1)
    background.inputs[1].default_value = .65
    scene.view_settings.view_transform = "Standard"
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.film_transparent = True
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.resolution_x, scene.render.resolution_y = [32 * span for span in SIZE]
    scene.render.resolution_percentage = 100


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("survey", type=Path)
    parser.add_argument("--polish", action="store_true")
    args = parser.parse_args(sys.argv[sys.argv.index("--") + 1:])
    survey = read_survey(args.survey)
    if not survey or not all(0 <= x < SIZE[0] and 0 <= y < SIZE[1] for x, y in survey):
        raise ValueError("Incomplete server survey")
    terrain(survey, args.polish)
    blend = ROOT / ("art/biome_v7_1_3/canyon.blend" if args.polish else "art/desert_canyon_v1/canyon.blend")
    asset = ROOT / ("resources/images/biome_v7_1_3/canyon.png" if args.polish else
                    "resources/images/canyon_region_v7_1_2/rock.png")
    for path in (blend, asset):
        path.parent.mkdir(parents=True, exist_ok=True)
    bpy.context.scene.render.filepath = str(asset)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    bpy.ops.render.render(write_still=True)


if __name__ == "__main__":
    main()
