"""Bake a connected southwest terrain mesh using the Mountain Visual V3.1 material."""
import csv
import math
import sys
from array import array
from bisect import bisect_right
from pathlib import Path

import bpy
from mathutils import Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from generate_mountain_visual_v3_1 import noise, terrain_material
from generate_mountain_prototype import scene_for


def bake(source, output):
    with source.open(encoding="utf-8-sig") as stream:
        rows = list(csv.DictReader(stream))
        field = {
            (int(row["x"]), int(row["y"])): (float(row["height"]), float(row["snow"]))
            for row in rows
        }
    if len(field) != 2500:
        raise ValueError("Expected 50×50 southwest cells")
    protected_by_column = {x: [] for x in range(50)}
    for row in rows:
        if row["protected"] == "1":
            protected_by_column[int(row["x"])].append(int(row["y"]))
    for cells in protected_by_column.values():
        cells.sort()

    def sample(x, y, channel):
        x, y = max(0, min(49, x)), max(50, min(99, y))
        a, b = math.floor(x), math.floor(y)
        u, v = x-a, y-b
        return sum(w * field[min(49, ax), min(99, ay)][channel]
                   for ax, ay, w in ((a,b,(1-u)*(1-v)), (a+1,b,u*(1-v)),
                                     (a,b+1,(1-u)*v), (a+1,b+1,u*v)))

    bpy.ops.wm.read_factory_settings(use_empty=True)
    material = terrain_material()
    scene = scene_for("Southwest", [(0, 0, .5, .5)], 1, 99, [material] * 9)
    bpy.data.objects.remove(scene.objects["Southwest"], do_unlink=True)
    next(o for o in scene.objects if o.is_shadow_catcher).hide_render = True
    resolution = 8
    size = 50 * resolution + 1
    angle = math.radians(57)
    lift = math.cos(angle)
    vertices, coordinates, faces = [], [], []
    for j in range(size):
        for i in range(size):
            x, y = i/resolution - .5, 49.5 + j/resolution
            h = sample(x, y, 0)
            detail = noise(x*.91+y*.24, y*1.12, 75)-.5
            seam = noise(x*2.14, y*1.73-h*.28, 61)
            z = max(0, h + min(h*.38, 1.1)*(detail + .45*(seam-.5)))
            # Preserve the exported navigation heights at integer cell centers.
            between_centers = min(1.0, 2 * math.hypot(x-round(x), y-round(y)))
            joint = abs(noise(x*.86+y*.29, y*1.04-h*.19, 515)-.53)
            erosion = max(0.0, 1-joint/.14)
            ledge = noise(x*.45+h*.58, y*.75, 411)-.47
            z = max(0.0, z + between_centers*min(.39,h*.23)*(.85*ledge-.71*erosion))
            # A height of one shifts the projected point north by cos(57°) cells.
            # Reserve room for the whole lip, including triangles next to the center.
            for column in range(max(0, math.ceil(x-.75)), min(49, math.floor(x+.75))+1):
                cells = protected_by_column[column]
                index = bisect_right(cells, y+.18)
                if index:
                    clearance = y-cells[index-1]-.43
                    z = min(z, max(0.0, clearance/lift))
            vertices.append((x-24.5, (74.5-y)/math.sin(angle), z))
            coordinates.append((x, y))
    for j in range(size-1):
        for i in range(size-1):
            a = j*size+i
            b, c, d = a+1, a+size, a+size+1
            if max(vertices[k][2] for k in (a,b,c,d)) > .04:
                faces.extend(((a,c,b),(b,c,d)) if (i+j)%2 else ((a,c,d),(a,d,b)))
    mesh = bpy.data.meshes.new("Continuous southwest")
    mesh.from_pydata(vertices, [], faces)
    mesh.update()
    mesh.materials.append(material)
    scene.collection.objects.link(bpy.data.objects.new("Rock and snow", mesh))
    for face in mesh.polygons:
        x, y, z = face.center
        face.use_smooth = z < 1.4 or noise(x*.8, y*.59, 279) > .38
    mesh.attributes.new("snow-cover", "FLOAT", "POINT")
    mesh.attributes.new("ground-vegetation", "FLOAT", "POINT")
    coat, plants = (mesh.attributes[name] for name in ("snow-cover", "ground-vegetation"))
    normals = array("f", [0]) * (3 * len(vertices))
    mesh.vertices.foreach_get("normal", normals)
    snow_values, plant_values = array("f"), array("f")
    for index, (x, y) in enumerate(coordinates):
        slope = max(0.0, normals[3*index + 2])
        snow_values.append(sample(x,y,1)*min(1,slope*1.5))
        plant_values.append(max(0, 1-vertices[index][2]/3)*slope*.5*noise(x,y,71))
    coat.data.foreach_set("value", snow_values)
    plants.data.foreach_set("value", plant_values)

    target = Vector((0, 0, 0))
    scene.camera.location = target + Vector((0,-math.cos(angle),math.sin(angle)))*85
    scene.camera.data.ortho_scale = 52
    scene.render.resolution_x = 1664
    scene.render.resolution_y = 1664
    scene.cycles.samples = 12
    scene.cycles.adaptive_threshold = .11
    scene.render.filter_size = .72
    scene.world.node_tree.nodes["Background"].inputs[1].default_value = .43
    output.mkdir(parents=True, exist_ok=True)
    scene.render.filepath = str(output / "southwest.png")
    bpy.context.window.scene = scene
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(output / "southwest.blend"), compress=True)
    bpy.ops.render.render(write_still=True, scene=scene.name)


if __name__ == "__main__":
    inp, out = map(lambda s: Path(s).resolve(), sys.argv[sys.argv.index("--")+1:])
    bake(inp, out)
