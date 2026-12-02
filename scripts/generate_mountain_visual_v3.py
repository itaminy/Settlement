"""Deterministic Blender source and sprite baking for Mountain Visual V3."""
import argparse
import math
import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from generate_mountain_prototype import materials, scene_for

ROOT = Path.cwd()
ART = ROOT / "art/mountain_visual_v3"
OUT = ROOT / "resources/images/mountain_visual_v3"
# category, height, x-radius, y-radius, snow fraction, profile
MODELS = {
    "spire": ("peak", 13, 4.6, 4.6, .36, 0),
    "asymmetric": ("peak", 15, 5.6, 4.8, .24, 1),
    "massive": ("peak", 12, 8.0, 5.6, .47, 2),
    "needles": ("peak", 14, 6.4, 4.7, .40, 3),
    "ridge-straight": ("ridge", 11, 11, 5.3, .25, 0),
    "ridge-curved": ("ridge", 13, 11.5, 6.1, .32, 1),
    "ridge-branch": ("ridge", 14, 11.4, 6.4, .40, 2),
    "ridge-varied": ("ridge", 12, 11.8, 5.8, .27, 3),
    "ridge-snow": ("ridge", 16, 11, 6.5, .67, 4),
    "plateau-wide": ("plateau", 5.6, 7.4, 5.9, 0, 0),
    "plateau-steep": ("plateau", 8.4, 5.9, 5.1, .03, 1),
    "plateau-tiered": ("plateau", 7.4, 7.0, 5.7, .12, 2),
    "plateau-ramp": ("plateau", 5.7, 7.3, 5.4, 0, 3),
    "foothill-low": ("foothill", 2.0, 5.3, 3.7, 0, 0),
    "foothill-green": ("foothill", 3.1, 5.0, 4.0, 0, 1),
    "foothill-scree": ("foothill", 3.9, 5.0, 3.4, .04, 2),
    "foothill-rib": ("foothill", 4.8, 4.9, 4.1, .16, 3),
    "cliff-long": ("cliff", 7.8, 8.2, 2.9, 0, 0),
    "cliff-curved": ("cliff", 8.8, 7.0, 3.7, .14, 1),
    "cliff-notch": ("cliff", 9.3, 6.4, 3.6, .24, 2),
    "rock-slab": ("rock", 1.3, 1.8, 1.3, 0, 0),
    "rock-split": ("rock", 2.1, 1.6, 1.5, .04, 1),
    "rock-needle": ("rock", 2.8, 1.1, 1.0, .13, 2),
    "scree-fan": ("scree", 1.0, 3.3, 2.2, 0, 0),
    "scree-rubble": ("scree", .65, 2.4, 1.8, 0, 1),
    "scree-talus": ("scree", 1.5, 3.3, 1.6, .09, 2),
}
COS, SIN = math.cos(math.radians(57)), math.sin(math.radians(57))


def profile(spec, x, y, *, details=True):
    category, height, width, depth, _, shape = spec
    u, v = x / width, y / depth
    angle = math.atan2(v, u)
    if category in ("ridge", "cliff"):
        drift = (.31 * math.sin(u * 2.6) if shape in (1, 2) else .08 * u)
        v -= drift
    r = math.hypot(u, v) / (1 + .09 * math.sin(angle * 5 + shape))
    if r >= 1.02:
        return 0
    q = max(0, 1 - r)
    if category == "plateau":
        ramp = max(0, math.cos(angle + 1.36)) ** 12 if shape == 3 else 0
        core = min(1, q * (3.8 - 2.75 * ramp if shape != 1 else 6.3))
        if shape == 2 and .50 < core < .87:
            core = .61 + (core - .50) * .11
    elif category in ("ridge", "cliff"):
        across = max(0, 1 - abs(v) / max(.1, math.sqrt(max(0, 1-u*u))))
        caps = .83 + .13 * math.cos(u * (8 + shape) + shape) + .08 * math.sin(19*u + .5)
        if category == "cliff":
            core = min(1, across * 2.5) * caps * max(0, 1 - u*u) ** .54
        else:
            core = across ** .92 * caps * max(0, 1-u*u) ** .48
            if shape == 2:
                core = max(core, .71 * max(0, 1-math.hypot(u+.26, v*.85-.42)*1.6))
    elif category == "peak":
        heads = [(0, 0, 1.0)]
        if shape == 1:
            heads = [(-.24, .12, 1), (.29, -.09, .52)]
        if shape == 2:
            heads = [(-.21, -.06, .8), (.1, .14, 1), (.37, 0, .63)]
        if shape == 3:
            heads = [(-.31, .10, .83), (0, -.06, .97), (.33, .05, 1)]
        core = max(level * max(0, 1-math.hypot(u-a, v-b)*1.35)**.87 for a,b,level in heads)
        core = max(core, .48 * q)
    elif category == "scree":
        grains = math.sin(x*8.7+y*5.6+shape)*math.sin(y*12.1-x*3.6)
        core = q * (.44 + .56 * max(0, grains))
    elif category == "rock":
        core = min(1, 1.8*q) ** (1 + .53*shape)
    else:
        core = q ** (.76 + .14*shape)
    base = height * core
    if not details:
        return base
    frac = math.sin(x*2.83 + y*1.46 + .8*math.sin(y*1.19+shape))
    fissure = (1-abs(frac))**7
    ribs = math.sin(y*2.1 - x*.55 + math.sin(x*.67+shape))
    amount = min(.46, height*.16)*min(1, base*2.6)
    if category == "plateau" and core > .95:
        amount *= .15
    return max(0, base + amount*(.37*ribs - .73*fissure))


def bake(name, spec, palette):
    import bpy
    from mathutils import Vector
    category, height, w, d, snow, shape = spec
    scene = scene_for(name, [(0, 0, .5, .5)], 1, 99, palette)
    bpy.data.objects.remove(scene.objects[name], do_unlink=True)
    receiver = next(o for o in scene.objects if o.is_shadow_catcher)
    receiver.hide_render = True
    step = .12 if height >= 3 else .075
    cols, rows = math.ceil(w*2.1/step), math.ceil(d*2.1/step)
    rng = random.Random(name)
    verts = []
    for j in range(rows+1):
        for i in range(cols+1):
            x = (i-cols/2)*step + rng.uniform(-.021,.021)
            y = (j-rows/2)*step + rng.uniform(-.021,.021)
            verts.append((x, y, profile(spec,x,y)))
    faces = []
    for j in range(rows):
        for i in range(cols):
            a = j*(cols+1)+i
            b,c,e = a+1,a+cols+1,a+cols+2
            pair = ((a,b,e),(a,e,c)) if (i+j)%2 else ((a,b,c),(b,e,c))
            faces.extend(f for f in pair if max(verts[k][2] for k in f) > .02)
    used = sorted({i for face in faces for i in face})
    remap = {i:j for j,i in enumerate(used)}
    mesh = bpy.data.meshes.new(name+" sculpted terrain")
    mesh.from_pydata([verts[i] for i in used], [], [tuple(remap[k] for k in f) for f in faces])
    mesh.update()
    scene.collection.objects.link(bpy.data.objects.new(name, mesh))
    for mat in palette:
        mesh.materials.append(mat)
    for f in mesh.polygons:
        x,y,z = f.center
        fracture = math.sin(x * 1.36 - y * 1.14 + .8 * math.sin(y * .77))
        band = math.sin(1.54 * z + .92 * x - .48 * y + math.sin(y * .83 + shape))
        snowline = height * (1 - snow) + .54 * math.sin(x * .9 - y * .6) + .28 * fracture
        if snow and z > snowline and f.normal.z > .28 + .08*math.sin(y):
            packed = .35 * band + .64 * fracture + .22 * math.sin(x * 4.6 + y * 2.5)
            f.material_index = 6 + int(packed > -.36) + int(packed > .62)
        else:
            tone = 2.35 + .38 * band + .72 * fracture + .45 * f.normal.z
            tone += .58 * math.sin(x * .66 + y * .79 + shape)
            f.material_index = max(0,min(5,round(tone)))
    # The orthographic frame encompasses the solid, the projected ground footprint
    # and enough room for diagonal sunlight.
    width = math.ceil((2*w+height*.84+2.6)*32/16)*16
    tall = math.ceil((2*d*SIN+height*(COS+.53*SIN)+2.6)*32/16)*16
    ax = round(width/2-height*.34*32)
    ay = round(tall/2+height*.11*32)
    target = Vector(((width/2-ax)/32, (ay-tall/2)/(32*SIN), 0))
    camera = scene.camera
    camera.location = target + Vector((0,-COS,SIN))*38
    camera.data.ortho_scale = width/32
    scene.render.resolution_x, scene.render.resolution_y = width,tall
    scene.cycles.samples = 8
    scene.cycles.adaptive_threshold = .13
    scene.world.node_tree.nodes["Background"].inputs[1].default_value = .29
    scene.render.filepath = str(OUT / (name+".png"))
    # Orthographic shadow from the same mesh footprint. Export polygon coordinates
    # and rasterize outside Blender to avoid retaining duplicate render passes.
    import json
    ground = [(round(ax+32*(x+.69*z),2), round(ay-32*SIN*(y-.48*z),2)) for x,y,z in verts]
    scratch = ROOT / ".settlement/mountain-v3-shadow"
    scratch.mkdir(parents=True,exist_ok=True)
    (scratch/(name+".json")).write_text(json.dumps([width,tall,ground,faces],separators=(",",":")))
    cells = [(x,-y) for x in range(-math.ceil(w+1),math.ceil(w+1))
             for y in range(-math.ceil(d+1),math.ceil(d+1))
             if max(profile(spec,x+a,y+b) for a in (-.29,0,.29) for b in (-.29,0,.29))>.055]
    pairs = lambda values: " ".join(f"[{x} {y}]" for x,y in values)
    plateau = [(x,y) for x,y in cells if category=="plateau" and profile(spec,x,-y)>.95*height]
    ports = [min(cells, key=lambda p: (p[0], abs(p[1]))),
             min(cells, key=lambda p: (-p[0], abs(p[1])))]
    approaches = [min(cells, key=lambda p: (-p[1], abs(p[0])))] if plateau else []
    data = (f' :category :{category} :anchor-x {ax} :anchor-y {ay} :height {max(z for x,y,z in verts):.2f}'
            f' :width {2*math.ceil(w)} :depth {2*math.ceil(d)} :cells #{{{pairs(cells)}}}'
            f' :collision :footprint :connections [{pairs(ports)}] :plateau #{{{pairs(plateau)}}} :approaches [{pairs(approaches)}]'
            f' :draw {{:pixels-per-cell 32 :elevation 57 :shadow-layer :ground}} :snow {snow}')
    return scene, f' "{name}" {{{data}}}'


def palette_for_library():
    palette = materials()
    for i,mat in enumerate(palette[:6]):
        ramp = next(n for n in mat.node_tree.nodes if n.type=="VALTORGB")
        for e in ramp.color_ramp.elements:
            r,g,b,a=e.color
            color = ((1.10,.96,.87) if i%3==0 else (.97,1.00,1.06) if i%3==1 else (1.08,1.04,.95))
            e.color=(r*color[0],g*color[1],b*color[2],a)
    return palette


def main():
    import bpy
    args = options()
    global OUT, ART
    OUT, ART = args.output.resolve(), args.source.resolve()
    OUT.mkdir(parents=True,exist_ok=True)
    ART.mkdir(parents=True,exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    palette = palette_for_library()
    snow_cover = {"none": 0.0, "light": .19, "medium": .38, "heavy": .64}
    selected = args.models or list(MODELS)
    items = []
    for name in selected:
        spec = MODELS[name]
        if args.snow:
            spec = (*spec[:4], snow_cover[args.snow], spec[5])
        items.append(bake(name, spec, palette))
    (OUT / "library.edn").write_text("{\n"+"\n".join(data for scene,data in items)+"\n}\n")
    bpy.context.window.scene = items[0][0]
    for scene in list(bpy.data.scenes):
        if scene not in [item[0] for item in items]:
            bpy.data.scenes.remove(scene)
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(ART/"mountains.blend"),compress=True)
    for scene,_ in items:
        bpy.ops.render.render(write_still=True,scene=scene.name)


def complete():
    import json
    from PIL import Image, ImageDraw, ImageFilter, ImageChops
    args=options()
    for name in args.models or MODELS:
        raw=ROOT / ".settlement/mountain-v3-shadow" / (name+".json")
        w,h,coords,faces=json.loads(raw.read_text())
        plane=Image.new("L",(w,h))
        draw=ImageDraw.Draw(plane)
        for face in faces:
            draw.polygon([tuple(coords[i]) for i in face],fill=98)
        plane=plane.filter(ImageFilter.GaussianBlur(2.0))
        path=args.output/(name+".png")
        with Image.open(path) as source:
            stone=source.convert("RGBA")
        alpha=stone.getchannel("A")
        plane=ImageChops.multiply(plane,alpha.point(lambda n:255-n))
        plane=plane.point(lambda a: a if a>=5 else 0)
        shadow=Image.new("RGBA",(w,h),(24,29,23,0))
        shadow.putalpha(plane)
        shadow.save(args.output/(name+"-shadow.png"),optimize=True)


def options():
    p=argparse.ArgumentParser()
    p.add_argument("--clean-alpha",action="store_true")
    p.add_argument("--output",type=Path,default=OUT)
    p.add_argument("--source",type=Path,default=ART)
    p.add_argument("--snow", choices=("none", "light", "medium", "heavy"))
    p.add_argument("models",nargs="*",choices=tuple(MODELS))
    argv=sys.argv[sys.argv.index("--")+1:] if "--" in sys.argv else sys.argv[1:]
    # Blender args do not belong to argparse.
    if "--python" in argv:
        argv=[]
    return p.parse_args(argv)


if __name__=="__main__":
    complete() if "--clean-alpha" in sys.argv else main()
