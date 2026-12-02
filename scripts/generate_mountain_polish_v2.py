"""Bake eight compatible additions without rebuilding Mountain Visual V3.1."""
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import generate_mountain_visual_v3_1 as library

MODELS = {
    "sharp-alpine-peak": ("peak", 13, 5.4, 4.8, .38, 1),
    "layered-granite-cliff": ("cliff", 8.1, 7.4, 3.7, .13, 2),
    "snow-ridge-extension": ("ridge", 12.8, 12.5, 5.8, .71, 4),
    "natural-rock-arch": ("cliff", 3.2, 4.0, 2.1, .02, 0),
    "mountain-terrace": ("plateau", 5.8, 6.7, 5.7, .09, 2),
    "foothill-cluster": ("foothill", 2.4, 5.6, 4.3, 0, 1),
    "integrated-stone-stairway": ("plateau", 3.1, 4.1, 4.4, 0, 3),
    "waterfall-cliff": ("cliff", 6.9, 5.6, 3.6, .09, 1),
}

original_sculpt = library.sculpt


def sculpt(spec, x, y):
    name = next(key for key, model in MODELS.items() if model is spec)
    h = original_sculpt(spec, x, y)
    grain = library.noise(x*.67 + y*.21, y*.43, 340)
    if name == "natural-rock-arch":
        return max(0, 3.0*(1-math.hypot((abs(x)-2.2)/1.45,y/1.8))) * (.88 + .23*grain)
    if name in ("layered-granite-cliff", "mountain-terrace"):
        bed = h / (.63 + .20*grain)
        h -= min(h, .19) * math.sin(2*math.pi*bed) * library.smooth(.24, .95, h)
    if name == "sharp-alpine-peak":
        fissure = abs(x+.43*y-.42*(grain-.5))
        h -= .75 * (1-library.smooth(.06,.45,fissure)) * library.smooth(.5,3,h)
    if name == "waterfall-cliff":
        channel = abs(x - .28*math.sin(y))
        h *= .36 + .64*library.smooth(.31,1.26,channel)
    if name == "integrated-stone-stairway" and -4.2 < y < -.8 and abs(x-library.ramp_x(y)) < .86:
        rise = max(0, min(3.03, (y+4.4)*.95))
        h = math.floor(rise/.235)*.235
    if name == "foothill-cluster":
        h *= .64 + .58*library.noise(x*.54,y*.74,137)
    return max(0,h)


def add_arch(scene, material):
    import bpy

    points, faces = [], []
    for step in range(33):
        a = math.pi * step / 32
        for ring in range(12):
            b = 2 * math.pi * ring / 12
            thickness = .72 + .18 * library.noise(step/6, ring/4, 87)
            points.append(((2.24 + thickness*.77*math.cos(b)) * math.cos(a),
                           .18*math.sin(3*a) + thickness*math.sin(b),
                           .86 + (2.46 + thickness*math.cos(b)) * math.sin(a)))
    for step in range(32):
        for ring in range(12):
            q, r = step*12+ring, step*12+(ring+1)%12
            faces.append((q,r,r+12,q+12))
    faces.extend((tuple(reversed(range(12))), tuple(range(384,396))))
    mesh = bpy.data.meshes.new("Passable arch voussoirs")
    mesh.from_pydata(points, [], faces)
    mesh.update()
    mesh.materials.append(material)
    scene.collection.objects.link(bpy.data.objects.new("Independent arch crown", mesh))


def main():
    library.MODELS = MODELS
    library.OUTPUT = Path("resources/images/mountain_visual_v3_1_additions")
    library.SOURCE = Path("art/mountain_visual_v3_1_additions")
    library.SCRATCH = Path(".settlement/m711-additions")
    args = library.options()
    if args.clean_alpha:
        library.finish_ground(args)
        return
    library.sculpt = sculpt
    bake_model = library.v3.bake

    def bake_with_arch(name, spec, palette):
        scene, record = bake_model(name, spec, palette)
        if name == "natural-rock-arch":
            add_arch(scene, palette[0])
            record = record[:-1] + " :portal [[0 -1] [0 0] [0 1]] :clearance 2.4}"
        scene.cycles.use_denoising = False
        return scene, record

    library.v3.bake = bake_with_arch
    library.bake(args)


if __name__ == "__main__":
    main()
