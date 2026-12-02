"""Run with Blender in background mode to bake the isolated Swing prototype."""

import math
import random
import sys
from pathlib import Path

if "--clean-alpha" not in sys.argv:
    import bpy
    from mathutils import Vector

ROOT = Path.cwd()
OUTPUT = ROOT / "resources/images/mountain_prototype"
SOURCE = ROOT / "art/mountain_prototype/mountains.blend"

# Peak centers, base radii, and summit heights in tile units.
FORMS = {
    "spire": ([(-.55, .45, 2.65, 4.9), (.9, -.35, 1.75, 2.25),
               (-1.45, -.5, 1.05, 1.55)], 7.8, 3.0),
    "range": ([(-1.65, .20, 2.55, 3.9), (.12, .65, 2.7, 5.1),
               (1.65, -.2, 2.35, 3.70), (2.85, .25, 1.15, 2.1),
               (-.55, -1.24, 1.50, 2.42)], 10.5, 2.95),
    "plateau": ([(.20, .4, 2.90, 3.45), (-1.55, .2, 1.85, 1.96),
                 (.86, -1.33, 1.38, 1.73)], 8.6, 10.0),
}


def substrate(x, y, peaks, plateau):
    z = 0
    for px, py, radius, height in peaks:
        dx, dy = x - px, (y - py) * 1.12
        a = math.atan2(dy, dx)
        flutes = .95 + .115 * math.sin(5 * a + px) + .085 * math.cos(9 * a - py)
        r = math.hypot(dx, dy) / (radius * flutes)
        influence = max(0, 1 - r)
        if plateau and px == .20:
            # A wide summit bench with a broken rim and one sloped approach.
            saddle = max(0, math.cos(a + 1.8)) ** 13
            h = min(2.68, max(0, (1.04 - r) * (8.8 - 4.4 * saddle)))
        else:
            h = height * influence ** (.97 + .16 * math.sin(a * 3 + py))
        z = max(z, h)
    if z <= 0:
        return 0
    fracture = math.sin(x * 5.3 + y * 2.2) * .15 + math.sin(x * 10 - y * 7) * .046
    strata = math.sin(z * 10.5 + x * 1.55 - y * .6) * .105
    if plateau and z >= 2.67:
        bed = math.sin(x * 4.8 - y * 2.7)
        rim = max(0, math.sin(x * 1.6 + y * 2.1) - .62)
        return 2.68 + .034 * bed + .21 * rim
    return max(0, z + min(1, z * 1.3) * (fracture + strata))


def materials():
    colors = [(0.117, .122, .111), (.157, .162, .141), (.201, .201, .173),
              (.243, .244, .209), (.292, .290, .247), (.347, .339, .289),
              (.45, .54, .565), (.62, .72, .735), (.78, .85, .85)]
    result = []
    for index, color in enumerate(colors):
        mat = bpy.data.materials.new(f"{'Snow' if index >= 6 else 'Stone'} {index + 1}")
        mat.diffuse_color = (*color, 1)
        mat.use_nodes = True
        surface = mat.node_tree.nodes.get("Principled BSDF")
        surface.inputs["Roughness"].default_value = .92
        nodes, links = mat.node_tree.nodes, mat.node_tree.links
        grain = nodes.new("ShaderNodeTexNoise")
        grain.inputs["Scale"].default_value = 23
        grain.inputs["Detail"].default_value = 2
        links.new(nodes.new("ShaderNodeTexCoord").outputs["Object"], grain.inputs["Vector"])
        tones = nodes.new("ShaderNodeValToRGB")
        tones.color_ramp.interpolation = "CONSTANT"
        tones.color_ramp.elements[0].color = (*(c * .81 for c in color), 1)
        tones.color_ramp.elements[1].position = .68
        tones.color_ramp.elements[1].color = (*(min(c * 1.12, 1) for c in color), 1)
        tones.color_ramp.elements.new(.38).color = (*color, 1)
        links.new(grain.outputs["Fac"], tones.inputs[0])
        links.new(tones.outputs[0], surface.inputs["Base Color"])
        result.append(mat)
    return result


def sculpt(scene, name, peaks, span, snowline, palette):
    rng = random.Random(f"settlement_{name}")
    step = .105
    cols, rows = math.ceil(span / step), 72
    verts = []
    for j in range(rows + 1):
        for i in range(cols + 1):
            x = (i - cols / 2) * step + rng.uniform(-.035, .035)
            y = (j - rows / 2) * step + rng.uniform(-.035, .035)
            verts.append((x, y, substrate(x, y, peaks, name == "plateau")))
    triangles = []
    for j in range(rows):
        for i in range(cols):
            a = j * (cols + 1) + i
            b, c, d = a + 1, a + cols + 1, a + cols + 2
            pair = ((a, b, d), (a, d, c)) if (i + j) % 2 else ((a, b, c), (b, d, c))
            triangles.extend(face for face in pair if max(verts[v][2] for v in face) > .012)
    mesh = bpy.data.meshes.new(f"{name} fractured bedrock")
    mesh.from_pydata(verts, [], triangles)
    mesh.update()
    obj = bpy.data.objects.new(name, mesh)
    scene.collection.objects.link(obj)
    for mat in palette:
        mesh.materials.append(mat)
    for face in mesh.polygons:
        x, y, z = face.center
        seam = math.sin(z * 7 + x * 1.7 - y * .45)
        snow_height = snowline + .3 * math.sin(x * 2.4 - y * 1.2)
        if z > snow_height and face.normal.z > (.34 if z < snowline + .55 else .17):
            face.material_index = 7 + (seam > .33)
        else:
            face.material_index = max(0, min(5, round(2.6 + seam + face.normal.z * .85 + rng.uniform(-.5, .5))))
    return obj


def scene_for(name, peaks, span, snowline, palette):
    scene = bpy.data.scenes.new(name)
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 32
    scene.cycles.use_denoising = True
    scene.render.film_transparent = True
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.resolution_x = 448 if name != "range" else 544
    scene.render.resolution_y = 384
    scene.render.resolution_percentage = 100
    scene.view_settings.view_transform = "Standard"
    scene.world = bpy.data.worlds.new(f"{name} fill")
    scene.world.use_nodes = True
    scene.world.node_tree.nodes["Background"].inputs[0].default_value = (.80, .85, .91, 1)
    scene.world.node_tree.nodes["Background"].inputs[1].default_value = .45
    sculpt(scene, name, peaks, span, snowline, palette)
    ground = bpy.data.meshes.new("Shadow catcher plane")
    ground.from_pydata([(-18, -18, -.024), (18, -18, -.024),
                        (18, 18, -.024), (-18, 18, -.024)], [], [(0, 1, 2, 3)])
    receiver = bpy.data.objects.new("Ground shadows only", ground)
    scene.collection.objects.link(receiver)
    receiver.is_shadow_catcher = True
    camera = bpy.data.objects.new("Settlement orthographic", bpy.data.cameras.new("Orthographic"))
    scene.collection.objects.link(camera)
    target = Vector((0, 0, 1.75))
    elevation = math.radians(57)
    camera.location = target + Vector((0, -math.cos(elevation), math.sin(elevation))) * 18
    camera.rotation_euler = (target - camera.location).to_track_quat("-Z", "Y").to_euler()
    camera.data.type = "ORTHO"
    camera.data.ortho_scale = scene.render.resolution_x / 32
    scene.camera = camera
    sunlight = bpy.data.lights.new("Northwest sun", "SUN")
    sunlight.energy = 2.0
    sunlight.angle = math.radians(6)
    light = bpy.data.objects.new("Northwest sun", sunlight)
    scene.collection.objects.link(light)
    light.rotation_euler = Vector((.69, -.48, -1)).to_track_quat("-Z", "Y").to_euler()
    return scene


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    SOURCE.parent.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    palette = materials()
    scenes = [scene_for(name, *spec, palette) for name, spec in FORMS.items()]
    bpy.context.window.scene = scenes[0]
    bpy.context.preferences.filepaths.save_version = 0
    for scene in scenes:
        scene.render.filepath = f"//../../resources/images/mountain_prototype/{scene.name}.png"
    bpy.ops.wm.save_as_mainfile(filepath=str(SOURCE), compress=True)
    selected = set(sys.argv[sys.argv.index("--") + 1:]) if "--" in sys.argv else set()
    for scene in scenes:
        if not selected or scene.name in selected:
            bpy.ops.render.render(write_still=True, scene=scene.name)


def clean_alpha():
    from PIL import Image

    for name in FORMS:
        path = OUTPUT / f"{name}.png"
        with Image.open(path) as source:
            sprite = source.convert("RGBA")
        # Cycles' shadow catcher leaves low-opacity noise in empty pixels.
        alpha = sprite.getchannel("A").point(lambda a: 0 if a < 8 else a)
        sprite.putalpha(alpha)
        sprite.save(path, optimize=True)


if __name__ == "__main__":
    if "--clean-alpha" in sys.argv:
        clean_alpha()
    else:
        main()
