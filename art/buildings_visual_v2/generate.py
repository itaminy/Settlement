"""Run with Blender --background --python .../generate.py from the repository root."""
from math import cos, sin, pi, radians
from pathlib import Path
from random import Random
import json
import sys

import bpy
from mathutils import Vector
from bpy_extras.object_utils import world_to_camera_view

ROOT = Path.cwd()
ART = ROOT / "art/buildings_visual_v2"
RAW = ROOT / ".settlement" / ("buildings-v2-sample" if "--sample" in sys.argv else "buildings-v2-render")
COLORS = {
    "oak": (107, 76, 48), "pine": (157, 119, 74), "aged": (91, 80, 62),
    "bark": (119, 83, 52), "straw": (161, 133, 70), "shingle": (99, 82, 66),
    "clay": (145, 83, 62), "stone": (119, 119, 105), "warm-stone": (140, 125, 102),
    "plaster": (192, 171, 127), "iron": (69, 74, 73), "shade": (50, 43, 34),
    "cloth": (155, 134, 90), "blue": (48, 91, 141), "red": (152, 57, 49),
    "glass": (82, 104, 99), "ember": (190, 106, 56), "leaf": (89, 112, 60),
}
BUILDINGS = {
    "residential": ("hut thatch-house log-house porch-house small-timber-house large-timber-house"
                    " timber-storey stone-storey stone-house manor").split(),
    "industry": ("small-sawmill large-sawmill smithy carpentry masonry windmill watermill"
                 " mine bakery pottery").split(),
    "civic": ("small-hall great-hall tavern timber-storehouse stone-storehouse granary"
              " market-tent covered-market stable farmstead").split(),
    "defence": ("wood-watchtower high-watchtower stone-watchtower fortified-tower timber-gate"
                " reinforced-gate stone-gate palisade timber-wall stone-wall").split(),
}
PROPS = ("wagon freight-wagon handcart market-cart barrel barrel-stack crate crate-stack "
         "grain-sack sack-stack woodpile split-wood hayrick hay-bale well roofed-well lamp "
         "sign bench workbench anvil firepit shelter stall basket produce-basket jug jug-set "
         "stone-fence timber-fence").split()
MAT = {}
ENTRIES = []
RNG = Random(20261130)
CURRENT = None


def material(key, delta=0):
    if (key, delta) not in MAT:
        m = bpy.data.materials.new(f"{key} {delta:+}")
        m.diffuse_color = tuple((max(0, min(255, c + delta)) / 255) ** 1.86 for c in COLORS[key]) + (1,)
        MAT[key, delta] = m
    return MAT[key, delta]


def mesh(label, vertices, faces, key, delta=0):
    data = bpy.data.meshes.new(label)
    data.from_pydata(vertices, [], faces)
    data.update()
    ob = bpy.data.objects.new(label, data)
    CURRENT.objects.link(ob)
    data.materials.append(material(key, delta))
    return ob


def block(label, x, y, z, a, b, h, key, delta=0):
    points = [(x + i*a/2, y + j*b/2, z + k*h)
              for k in (0, 1) for i, j in ((-1,-1),(1,-1),(1,1),(-1,1))]
    return mesh(label, points, [(3,2,1,0),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7),(4,5,6,7)], key, delta)


def beam(label, start, end, width, key, depth=None, delta=0):
    a, b = Vector(start), Vector(end)
    ob = block(label, 0, 0, -(b-a).length/2, width, depth or width, (b-a).length, key, delta)
    ob.location = (a+b)/2
    ob.rotation_euler = (b-a).to_track_quat('Z', 'Y').to_euler()
    return ob


def cylinder(label, x, y, z, radius, height, key, sides=12, delta=0):
    vertices = [(x + radius*cos(i*2*pi/sides), y + radius*sin(i*2*pi/sides), z + k*height)
                for k in (0,1) for i in range(sides)]
    faces = [(i, (i+1)%sides, (i+1)%sides+sides, i+sides) for i in range(sides)]
    faces += [tuple(reversed(range(sides))), tuple(range(sides, 2*sides))]
    return mesh(label, vertices, faces, key, delta)


def roof(x, y, z, w, d, rise, key, form="gable"):
    w, d = w + .38, d + .40
    if form == "shed":
        ridge = [(x-w/2,y+d/2,z+rise),(x+w/2,y+d/2,z+rise)]
        sides = [((x-w/2,y-d/2,z),(x+w/2,y-d/2,z),*ridge)]
    else:
        rs = .28 if form == "hip" else .5
        ridge = [(x-w*rs,y,z+rise),(x+w*rs,y,z+rise)]
        sides = [((x-w/2,y+s*d/2,z),(x+w/2,y+s*d/2,z),*ridge) for s in (-1,1)]
        for sign, point in zip((-1,1),ridge):
            mesh("gable", [(x+sign*w/2,y-d/2,z-.05),(x+sign*w/2,y+d/2,z-.05),point],
                 [(0,1,2)], "oak" if form == "gable" else key)
    for left,right,start,end in sides:
        l,r,u,v=map(Vector,(left,right,start,end))
        mesh("roof plane", [l,r,v,u], [(0,1,2,3)], key)
        rows=max(4,round((v-r).length / (.13 if key == "straw" else .19)))
        cols=max(4,round(w/(.15 if key == "straw" else .26)))
        for row in range(rows):
            t=(row+.45)/rows
            lo=l.lerp(u,t); hi=r.lerp(v,t)
            for column in range(cols):
                value = min(.99, (column + .35 + .23*(row%2))/cols)
                p=lo.lerp(hi,value)
                p.z += .013
                if key == "straw":
                    q = p + (u-l).normalized()*.12
                    beam("thatch bundle",p,q,.035,"straw",delta=RNG.randrange(-12,13))
                else:
                    q=lo.lerp(hi,min(.985,value+.77/cols))
                    q.z += .013
                    beam("tile edge",p,q,.038,key,delta=RNG.randrange(-15,18))
        beam("eaves",left,right,.104,"aged")
    beam("ridge cap",*ridge,.13,key,delta=11)


def shell(x,y,w,d,h,wall,cover,rise,form="gable",floor=0,door=True):
    block("stone footing",x,y,floor,w+.12,d+.12,.19,"stone")
    block("wall mass",x,y,floor+.17,w,d,h,wall)
    front=y-d/2
    count=max(3,round(w/.27))
    if wall in ("stone","warm-stone"):
        for row in range(round(h/.21)):
            for i in range(count):
                xx=x-w/2+(i+.43+.18*(row%2))*(w/count)
                block("face masonry",xx,front-.025,floor+.19+row*.21,w/count*.91,.064,.17,wall,RNG.randrange(-14,16))
            for i in range(max(2,round(d/.27))):
                yy=y-d/2+(i+.52)*.27
                if yy<y+d/2-.07:
                    block("return masonry",x+w/2,yy,floor+.19+row*.21,.048,.235,.17,wall,RNG.randrange(-9,11))
    elif wall == "plaster":
        for i in range(4):
            xx=x+w*(i/3-.5)
            block("framing stud",xx,front-.034,floor+.18,.105,.09,h,"aged")
        for side in (-1,1):
            beam("diagonal brace",(x+side*w/2,front-.044,floor+.25),
                 (x+side*w/6,front-.044,floor+h-.12),.08,"oak")
        block("wall plate",x,front-.04,floor+h-.05,w+.08,.10,.11,"oak")
    elif wall == "bark":
        for j in range(round(h/.17)):
            zz=floor+.22+j*.17
            beam("stacked log",(x-w/2-.07,front,zz),(x+w/2+.07,front,zz),.138,"bark",delta=RNG.randrange(-11,13))
            beam("return log",(x+w/2,y-d/2-.09,zz),(x+w/2,y+d/2+.09,zz),.138,"bark",delta=RNG.randrange(-11,13))
    else:
        for i in range(count*2):
            xx=x-w/2+(i+.50)*w/(2*count)
            block("siding board",xx,front-.013,floor+.18,w/(2*count)*.84,.035,h-.03,wall,RNG.randrange(-11,12))
    if door:
        block("door surround", x,front-.071,floor+.18,.51,.09,.81,"aged")
        block("door", x,front-.125,floor+.21,.39,.048,.70,"oak")
        block("latch",x+.11,front-.16,floor+.54,.065,.045,.040,"iron")
        block("threshold",x,front-.17,floor+.02,.66,.40,.14,"warm-stone")
    for xx in (x-w*.29,x+w*.29):
        window(xx,front,floor+.29+h*.42,.31 if w<2 else .39)
    roof(x,y,floor+h+.18,w,d,rise,cover,form)


def window(x,y,z,w):
    block("window frame",x,y-.07,z,w+.10,.12,.42,"aged")
    block("glazing",x,y-.14,z+.054,w,.05,.31,"glass")
    block("mullion",x,y-.17,z+.045,.034,.04,.33,"pine")
    block("sill",x,y-.15,z-.035,w+.18,.19,.07,"pine")


def chimney(x,y,z,height=.75):
    block("chimney",x,y,z,.39,.43,height,"warm-stone")
    for i in range(3):
        block("chimney course",x,y-.22,z+height*(i+1)/4,.41,.046,.043,"stone")
    block("chimney cap",x,y,z+height,.49,.51,.11,"stone")
    block("chimney throat",x,y,z+height+.11,.27,.31,.01,"shade")


def canopy(x,y,z,w,d,key="cloth"):
    for a in (-1,1):
        for b in (-1,1):
            block("canopy post",x+a*(w/2-.09),y+b*(d/2-.1),0,.12,.12,z,"oak")
    roof(x,y,z,w,d,.31,key,"shed")


def wheel(x,y,z,r,water=False,sideways=False):
    def point(dx,dz):
        return (x,y+dx,z+dz) if sideways else (x+dx,y,z+dz)

    for i in range(12):
        a=2*pi*i/12
        b=2*pi*(i+1)/12
        p=point(r*cos(a),r*sin(a)); q=point(r*cos(b),r*sin(b))
        beam("rim",p,q,.083,"aged")
        if i%2==0:
            beam("spoke",(x,y,z),p,.055,"pine")
        if water:
            block("paddle",p[0],y,p[2]-.07,.11,.44,.15,"oak")
    a,b=(((x-.15,y,z),(x+.15,y,z)) if sideways else ((x,y-.15,z),(x,y+.15,z)))
    beam("axle",a,b,.13,"iron")


def barrel(x,y,z=0,s=1):
    for band,r,h,key in ((0,.155,.09,"oak"),(.085,.184,.205,"pine"),(.28,.155,.078,"oak"),
                         (.08,.187,.028,"iron"),(.27,.185,.026,"iron")):
        cylinder("barrel",x,y,z+s*band,s*r,s*h,key)
    for i in range(12):
        a=i*pi/6
        xx=x+s*.181*cos(a); yy=y+s*.181*sin(a)
        beam("stave seam",(xx,yy,z+s*.10),(xx,yy,z+s*.27),.012,"oak")


def crate(x,y,z=0,s=1):
    block("crate boards",x,y,z,.42*s,.40*s,.33*s,"oak")
    for dx in (-.17,.17):
        block("crate batten",x+dx*s,y-.205*s,z,.055*s,.024*s,.33*s,"pine")
    for level in (.015,.27):
        block("crate brace",x,y-.21*s,z+level*s,.44*s,.028*s,.055*s,"pine")


def logpile(x,y,n=5,split=False):
    for i in range(n):
        xx=x+(i%4-1.5)*.16; z=.09+(i//4)*.15
        beam("split log" if split else "round timber",(xx,y-.34,z),(xx+.045,y+.34,z),.13,"bark",delta=RNG.randrange(-13,13))
        beam("cut end",(xx,y-.355,z),(xx,y-.325,z),.12,"pine",delta=12)


def prop(name,x=0,y=0):
    if name in ("wagon","freight-wagon","handcart","market-cart"):
        w=.84 if name in ("wagon","freight-wagon") else .53
        block("cart bed",x,y,.26,w,1.14,.13,"pine")
        for side in (-1,1):
            block("side rail",x+side*w/2,y,.38,.085,1.10,.23 if name=="freight-wagon" else .125,"oak")
            beam("pole",(x+side*w*.31,y-.43,.31),(x+side*.25,y-.92,.23),.065,"aged")
        for yy in ([y-.38,y+.37] if name in ("wagon","freight-wagon") else [y+.02]):
            wheel(x-w*.56,yy,.30,.27,sideways=True)
            wheel(x+w*.56,yy,.30,.27,sideways=True)
        if name=="market-cart":
            crate(x,y,.4,.72)
    elif name.startswith("barrel"):
        barrel(x,y)
        if name.endswith("stack"):
            barrel(x+.36,y+.09,0,.87); barrel(x+.17,y+.16,.32,.78)
    elif name.startswith("crate"):
        crate(x,y)
        if name.endswith("stack"):
            crate(x+.40,y+.17,0,.73); crate(x+.07,y+.04,.33,.73)
    elif name in ("grain-sack","sack-stack"):
        for i in range(1 if name=="grain-sack" else 4):
            xx=x+(i%2)*.24; yy=y+.17*(i//2)
            cylinder("linen sack",xx,yy,.02,.132,.23,"cloth",9,RNG.randrange(-10,12))
            cylinder("tie",xx,yy,.25,.065,.035,"aged",7)
    elif name in ("woodpile","split-wood"):
        logpile(x,y,10 if name=="woodpile" else 6,name=="split-wood")
    elif name in ("hayrick","hay-bale"):
        if name=="hayrick":
            for z,r in ((0,.51),(.19,.45),(.37,.32),(.54,.19),(.66,.10)):
                cylinder("hay layer",x,y,z,r,.19,"straw",11,RNG.randrange(-9,12))
        else:
            block("hay bundle",x,y,0,.78,.50,.33,"straw")
            for u in (-.22,.22):
                block("twine",x+u,y,.323,.035,.51,.021,"aged")
    elif name.endswith("well"):
        for i in range(12):
            a=i*pi/6
            block("well voussoir",x+.35*cos(a),y+.35*sin(a),.02,.24,.24,.34,"stone",RNG.randrange(-12,14))
        cylinder("well water",x,y,.13,.27,.012,"glass")
        if name=="roofed-well":
            canopy(x,y,1.06,.87,.74,"shingle")
    elif name in ("lamp","sign"):
        block("post",x,y,0,.12,.12,1.18,"oak")
        if name=="lamp":
            beam("lamp arm",(x,y,1.0),(x+.30,y,1.15),.045,"iron")
            block("lantern housing",x+.30,y,.84,.17,.17,.22,"iron")
            block("lit panes",x+.30,y,.88,.145,.18,.13,"ember")
        else:
            mesh("sign board",[(x-.04,y-.07,1.05),(x+.40,y-.07,1.05),(x+.55,y-.07,.96),
                               (x+.38,y-.07,.86),(x-.04,y-.07,.86)],[(0,1,2,3,4)],"pine")
    elif name in ("bench","workbench","stall"):
        z=.36 if name=="bench" else .62
        for dx in (-.35,.35):
            block("trestle",x+dx,y,0,.11,.31,z,"oak")
        block("top",x,y,z,.91,.39,.08,"pine")
        if name=="stall":
            canopy(x,y,1.26,1.07,.74,"cloth"); crate(x,y+.17,0,.68)
    elif name=="anvil":
        block("stump",x,y,0,.29,.28,.28,"bark")
        block("anvil waist",x,y,.28,.26,.17,.15,"iron")
        block("anvil table",x-.08,y,.42,.52,.23,.09,"iron",14)
        mesh("anvil horn",[(x+.13,y-.10,.42),(x+.13,y+.10,.42),(x+.37,y,.48),
                           (x+.13,y-.10,.51),(x+.13,y+.10,.51)],[(0,1,2),(0,2,3),(1,4,2),(2,4,3)],"iron")
    elif name=="firepit":
        for i in range(9):
            a=2*pi*i/9
            block("hearth stone",x+.29*cos(a),y+.29*sin(a),0,.19,.14,.13,"stone",RNG.randrange(-9,11))
        logpile(x,y,3,True); cylinder("embers",x,y,.10,.16,.04,"ember")
    elif name=="shelter":
        canopy(x,y,1.07,1.34,1.0,"shingle"); logpile(x,y,4)
    elif name in ("basket","produce-basket","jug","jug-set"):
        for i in range(3 if name=="jug-set" else 1):
            xx=x+i*.18
            cylinder("vessel",xx,y,0,.118,.21,"clay" if "jug" in name else "straw")
            cylinder("rim",xx,y,.21,.094,.055,"clay" if "jug" in name else "oak")
            if name=="produce-basket":
                for j in range(5):
                    cylinder("produce",xx+RNG.uniform(-.07,.07),y+RNG.uniform(-.07,.07),.24,.034,.04,"leaf",7)
    elif name.endswith("fence"):
        wall("stone-wall" if name=="stone-fence" else "palisade",.70,.46,x,y)
    else:
        raise ValueError(name)


def wall(name,w=1.60,h=1.16,x=0,y=0):
    if name=="stone-wall":
        block("wall core",x,y,0,w,.38,h,"stone")
        for j in range(max(2,round(h/.19))):
            for i in range(round(w/.20)):
                xx=x-w/2+(i+.52)*.20
                block("rough stone",xx,y-.19,j*.19,.187,.077,.17,"stone",RNG.randrange(-16,17))
        for xx in (x-w*.36,x,x+w*.36):
            block("merlon",xx,y,h,.19,.40,.19,"warm-stone")
    else:
        for i in range(max(4,round(w/.12))):
            xx=x-w/2+(i+.5)*w/max(4,round(w/.12))
            hh=h+(.04 if i%3 else .105)
            block("palisade stake",xx,y,0,.135,.19,hh-.14,"bark",RNG.randrange(-14,14))
            mesh("stake point",[(xx-.067,y-.10,hh-.14),(xx+.067,y-.10,hh-.14),
                                (xx+.067,y+.10,hh-.14),(xx-.067,y+.10,hh-.14),(xx,y,hh)],
                 [(0,1,4),(1,2,4),(2,3,4),(3,0,4)],"oak")
        for z in (.25,h*.69):
            block("cross rail",x,y-.105,z,w,.09,.10,"aged")
        if name=="timber-wall":
            block("wall footing",x,y,0,w,.37,.20,"stone")
            for xx in (x-w*.36,x+w*.36):
                beam("raker brace",(xx,y-.29,.04),(xx,y-.11,h*.71),.085,"pine")


def residential(index):
    layouts = [
        (1.62,1.26,.97,"pine","shingle",.59,"shed"),
        (2.04,1.57,1.01,"oak","straw",.78,"hip"),
        (2.45,1.62,1.08,"bark","shingle",.68,"gable"),
        (2.24,1.70,1.21,"pine","clay",.63,"gable"),
        (2.15,1.60,1.25,"plaster","clay",.83,"gable"),
        (3.10,2.03,1.43,"plaster","shingle",.89,"hip"),
        (2.32,1.76,1.08,"oak","shingle",.76,"gable"),
        (2.59,1.81,1.07,"warm-stone","clay",.78,"gable"),
        (2.67,1.99,1.34,"stone","shingle",.69,"hip"),
        (3.28,2.15,1.42,"plaster","clay",.93,"hip"),
    ]
    w,d,h,facade,cover,rise,form=layouts[index]
    if index in (6,7):
        block("lower footing",0,0,0,w+.1,d+.1,.19,"stone")
        block("lower storey",0,0,.16,w,d,h,facade)
        block("entrance",-.16,-d/2-.05,.16,.52,.10,.72,"aged")
        window(.56,-d/2,.42,.39)
        shell(.04,.015,w+.21,d+.19,1.03,"pine" if index==6 else "plaster",cover,rise,form,floor=h+.17,door=False)
        chimney(w*.28,.22,h+1.43)
    else:
        shell(0,0,w,d,h,facade,cover,rise,form)
        if index!=0:
            chimney(w*.29,.24,h+.39)
        if index in (3,5,9):
            canopy(-.20,-d/2-.33,1.06,1.11,.63,"shingle")
            block("porch",-.20,-d/2-.40,.015,1.14,.67,.14,"pine")
        if index in (5,9):
            shell(w*.41,.28,1.02,1.28,1.03,"oak","shingle",.54,"shed",door=False)
        if index==9:
            shell(-w*.40,.04,1.14,1.76,1.94,"warm-stone","clay",.71,"gable",door=False)
    return w,d,h+rise+.7+(1 if index in (6,7,9) else 0)


def industry(name):
    if name in ("small-sawmill","large-sawmill","carpentry","masonry"):
        large=name=="large-sawmill"
        w,d=(3.35,2.12) if large else (2.60,1.76)
        shell(-.34,.36,w*.68,d*.68,1.08,"plaster" if name=="carpentry" else "bark",
              "clay" if name=="masonry" else "shingle",.51,"shed")
        canopy(.62,-.33,1.02,w*.50,d*.53,"shingle")
        if "sawmill" in name:
            logpile(-.65,-.81,12 if large else 7)
            wheel(.81,-.76,.48,.31)
            prop("workbench",.66,-.46)
        elif name=="carpentry":
            prop("workbench",.50,-.69)
            crate(.98,-.89,0,.83)
            logpile(-.48,-.88,5,True)
        else:
            for i in range(5):
                block("dressed ashlar",.29+(i%3)*.32,-.86+(i//3)*.25,0,.28,.24,.20,
                      "stone",RNG.randrange(-10,12))
            prop("workbench",.51,-.38)
        return w,d,1.85
    if name=="windmill":
        cylinder("masonry mill tower",0,0,0,.78,1.88,"warm-stone",10)
        cylinder("upper mill",0,0,1.86,.69,.39,"oak",10)
        roof(0,0,2.19,1.37,1.38,.72,"shingle","hip")
        block("mill door",0,-.74,.07,.38,.12,.73,"oak")
        beam("shaft",(0,0,2.06),(0,-1.03,2.06),.13,"iron")
        for i in range(4):
            a=.39+i*pi/2
            b=(cos(a),sin(a))
            p=(b[0]*1.33,-1.04,2.06+b[1]*1.33)
            beam("sail spar",(0,-1.04,2.06),p,.09,"oak")
            for j in range(7):
                t=.38+j*.126
                xx,zz=b[0]*t,2.06+b[1]*t
                beam("sail slat",(xx,-1.041,zz),(xx-b[1]*.29,-1.041,zz+b[0]*.29),.05,
                     "cloth",delta=(-6 if j%2 else 6))
        return 2.7,2.0,3.5
    if name=="watermill":
        shell(-.42,.10,1.78,1.69,1.30,"plaster","shingle",.74)
        wheel(.93,-.44,.78,.73,True)
        beam("flume",(.92,-.09,1.04),(.92,1.01,1.13),.24,"oak")
        block("wheel bearing",.93,-.21,0,.31,.34,.91,"stone")
        return 3.1,2.1,2.25
    if name=="mine":
        for i in range(8):
            xx=(i%4-1.5)*.53
            yy=.10+.35*(i//4)
            block("cut rock",xx,yy,0,.61,.58,.94+RNG.uniform(-.13,.33),"stone",RNG.randrange(-17,15))
        block("adit",0,-.25,.01,.86,.08,.79,"shade")
        for x in (-.47,.47):
            block("pit prop",x,-.33,0,.15,.16,1.04,"oak")
            beam("pit rail",(x*.58,-.35,.05),(x*.58,-1.07,.05),.053,"iron")
        beam("pit header",(-.57,-.33,1.00),(.57,-.33,1.00),.16,"pine")
        for y in (-.45,-.63,-.81,-.99):
            block("sleeper",0,y,0,.68,.076,.04,"aged")
        prop("handcart",.95,-.42)
        return 2.7,2.7,1.3
    wall,cover = {"smithy":("stone","shingle"),"bakery":("plaster","clay"),
                  "pottery":("warm-stone","clay")}[name]
    shell(-.25,.13,1.85,1.55,1.10,wall,cover,.66)
    canopy(.85,-.40,1.04,1.06,.87,"shingle")
    if name=="smithy":
        chimney(.51,.33,.47,1.94)
        block("forge face",.52,-.32,.28,.55,.21,.43,"warm-stone")
        block("forge opening",.53,-.44,.37,.31,.041,.22,"ember")
        prop("anvil",.92,-.78)
    elif name=="bakery":
        chimney(.58,.26,.70,1.43)
        for z,r in ((.14,.38),(.38,.33),(.53,.24)):
            cylinder("bake oven",.82,-.57,z,r,.25,"warm-stone",12)
        block("oven mouth",.82,-.88,.28,.28,.08,.22,"shade")
        prop("grain-sack",1.06,-.92)
    else:
        chimney(.83,.11,.22,1.61)
        prop("jug-set",.58,-.81); prop("workbench",.71,-.54)
    return 3.0,2.15,2.55


def civic(name):
    if name in ("market-tent","covered-market"):
        w,d=(1.85,1.55) if name=="market-tent" else (3.46,2.31)
        canopy(0,0,1.25,w,d,"cloth" if name=="market-tent" else "clay")
        for i in range(1 if name=="market-tent" else 3):
            x=-w*.32+i*.80
            prop("workbench",x,-.23)
            crate(x,-.61,0,.8)
            prop("basket",x,.28)
        return w,d,1.65
    styles = {
        "small-hall":(2.90,1.92,1.48,"warm-stone","clay",.80,"gable"),
        "great-hall":(3.52,2.25,1.69,"plaster","clay",.92,"hip"),
        "tavern":(2.65,1.83,1.43,"plaster","straw",.76,"hip"),
        "timber-storehouse":(2.56,1.73,1.15,"aged","shingle",.56,"gable"),
        "stone-storehouse":(2.72,1.79,1.27,"stone","clay",.55,"shed"),
        "granary":(2.35,1.86,1.05,"pine","straw",.73,"hip"),
        "stable":(3.11,1.69,1.06,"bark","shingle",.62,"gable"),
        "farmstead":(3.21,2.01,1.19,"warm-stone","straw",.68,"hip"),
    }
    w,d,h,facade,cover,rise,form=styles[name]
    floor=.38 if name=="granary" else 0
    shell(0,.04,w,d,h,facade,cover,rise,form,floor)
    if name in ("small-hall","great-hall"):
        for x in (-.67,.67):
            block("portico pier",x,-d/2-.27,.12,.19,.22,1.21,"warm-stone")
        canopy(0,-d/2-.27,1.34,1.69,.57,"clay")
        block("hall steps",0,-d/2-.43,0,1.65,.53,.16,"stone")
        if name=="great-hall":
            shell(.69,.30,1.06,1.15,1.07,"stone","clay",.60,"hip",floor=1.57,door=False)
    elif name=="tavern":
        chimney(.99,.21,1.74)
        canopy(-.24,-d/2-.28,1.03,1.2,.61,"shingle")
        prop("sign",-.94,-d/2-.33); barrel(.93,-d/2-.14)
    elif "storehouse" in name or name=="granary":
        block("loading ledge",0,-d/2-.21,.05,1.34,.54,.27,"oak")
        prop("crate-stack",.61,-d/2-.28)
        if name=="granary":
            for x in (-.78,.78):
                for y in (-.55,.55):
                    block("raised granary pier",x,y,0,.37,.37,.39,"stone")
    elif name=="stable":
        for x in (-.83,.78):
            block("stable bay",x,-d/2-.07,.16,.68,.08,.77,"shade")
            block("half door",x,-d/2-.116,.16,.61,.078,.39,"pine")
        prop("hay-bale",1.07,-.99)
    else:
        chimney(.84,.36,1.41)
        prop("hayrick",.94,-.82); prop("woodpile",-.83,-.77)
    return w,d+.68,h+rise+.52


def defence(name):
    if name.endswith("wall") or name=="palisade":
        wall(name)
        return 1.60,.55,1.35
    if name.endswith("gate"):
        stone=name=="stone-gate"
        pier="stone" if stone else "bark"
        for x in (-.82,.82):
            block("gate pier",x,0,0,.52,.62,1.67,pier)
            block("pier footing",x,0,0,.62,.73,.20,"warm-stone")
            if stone:
                for z in (.31,.56,.80,1.04,1.28,1.52):
                    block("pier course",x,-.32,z,.53,.055,.16,"warm-stone",RNG.randrange(-15,9))
            roof(x,0,1.66,.57,.68,.31,"clay" if stone else "shingle","hip")
        block("head beam",0,0,1.18,1.67,.42,.24,pier)
        for side in (-1,1):
            block("gate leaf",side*.27,-.035,.13,.51,.12,1.07,"pine")
            beam("gate strap",(side*.10,-.111,.26),(side*.48,-.111,.96),.056,"iron")
        if name!="timber-gate":
            block("gallery beam",0,0,1.43,1.69,.62,.25,"aged")
            for x in (-.52,-.25,0,.25,.52):
                block("parapet",x,-.28,1.60,.14,.13,.28,pier)
        return 2.20,1.1,2.06
    stone=name in ("stone-watchtower","fortified-tower")
    high=name in ("high-watchtower","fortified-tower")
    h=2.72 if high else 2.05
    w=1.55 if stone else 1.12
    if stone:
        shell(0,0,w,1.32,h,"stone","clay",.38,"hip")
        for x in (-w*.39,w*.39):
            block("tower pilaster",x,-.69,.10,.23,.15,h-.27,"warm-stone")
    else:
        for x in (-.48,.48):
            for y in (-.45,.45):
                block("tower post",x,y,.06,.18,.18,h,"oak")
                block("post pad",x,y,0,.30,.30,.15,"stone")
            beam("cross brace",(-x,-.45,.22),(x,-.45,h-.25),.12,"pine")
        block("lookout platform",0,0,h-.25,w+.22,1.19,.21,"aged")
        for sign in (-1,1):
            block("rail",sign*.48,0,h-.05,.10,1.12,.28,"pine")
        for k in range(round(h/.20)):
            block("ladder rung",.05,-.55,.11+k*.20,.44,.10,.060,"pine")
        roof(0,0,h+.36,1.20,1.24,.55,"shingle","hip")
    return w+.30,1.52,h+.99


def setup():
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    scene=bpy.context.scene
    scene.render.engine="BLENDER_WORKBENCH"
    scene.render.resolution_x=scene.render.resolution_y=256
    scene.render.resolution_percentage=100
    scene.render.film_transparent=True
    scene.render.image_settings.file_format="PNG"
    scene.render.image_settings.color_mode="RGBA"
    scene.display.render_aa="OFF"
    shade=scene.display.shading
    shade.light="STUDIO"
    shade.studiolight_rotate_z=radians(18)
    shade.color_type="MATERIAL"
    shade.show_shadows=False
    shade.show_cavity=True
    shade.cavity_type="BOTH"
    shade.cavity_ridge_factor=1.0
    shade.cavity_valley_factor=.69
    shade.show_specular_highlight=False
    scene.view_settings.view_transform="Standard"
    scene.view_settings.exposure=.56
    camera=bpy.data.objects.new("Settlement orthographic",bpy.data.cameras.new("Settlement orthographic"))
    scene.collection.objects.link(camera)
    camera.data.type="ORTHO"
    camera.data.ortho_scale=5.45
    direction=Vector((3.0,-9.0,7.0))
    target=Vector((0,0,1.21))
    camera.location=target+direction
    camera.rotation_euler=(-direction).to_track_quat('-Z','Y').to_euler()
    scene.camera=camera
    return scene


def build(name,category,index):
    global CURRENT
    CURRENT=bpy.data.collections.new(name)
    bpy.context.scene.collection.children.link(CURRENT)
    RNG.seed(2400+sum(ord(c) for c in name))
    if category=="residential":
        dims=residential(index)
    elif category=="industry":
        dims=industry(name)
    elif category=="civic":
        dims=civic(name)
    elif category=="defence":
        dims=defence(name)
    elif category=="segment":
        style,_,turn=name.partition("--")
        wall(style)
        if turn=="corner":
            first=set(CURRENT.objects)
            wall(style,.85,1.16,0,0)
            for item in set(CURRENT.objects)-first:
                for point in item.data.vertices:
                    x,y,z=point.co[:]
                    point.co=(-y+.67,x+.40,z)
        elif turn=="end":
            block("capped end",.76,0,0,.17,.44,1.12,"stone" if style=="stone-wall" else "oak")
        dims=(1.60,1.36 if turn=="corner" else .55,1.38)
    elif category=="material":
        for j in range(5):
            for i in range(6):
                block(name,(i-2.5)*.17,(j-2)*.17,0,.162,.162,.09,name,RNG.randrange(-13,14))
        dims=(1.1,1,.1)
    else:
        prop(name)
        dims=(1.2,1.1,1.3)
    entry={"id":name,"category":category,"purpose":name.replace("--"," ").replace("-"," "),
           "footprint":[max(1,round(dims[0]*.73)),max(1,round(dims[1]*.73))],
           "height":round(dims[2],2),
           "entry":[0,round(-dims[1]/2-.12,2)]
           if category in ("residential","industry","civic") or name.endswith(("gate","tower")) else None,
           "teams":["neutral","blue","red"] if category in BUILDINGS else ["neutral"]}
    ENTRIES.append((CURRENT,entry))
    CURRENT.hide_render=True


def main():
    RAW.mkdir(parents=True,exist_ok=True)
    bpy.context.preferences.filepaths.save_version=0
    scene=setup()
    for category,names in BUILDINGS.items():
        for i,name in enumerate(names):
            build(name,category,i)
    for name in PROPS:
        build(name,"decoration",0)
    for style in ("palisade","timber-wall","stone-wall"):
        for variant in ("straight","corner","end"):
            build(style+"--"+variant,"segment",0)
    for name in tuple(COLORS)[:13]:
        build(name,"material",0)
    bpy.context.view_layer.update()
    anchor=world_to_camera_view(scene,scene.camera,Vector((0,0,0)))
    output=[]
    sample="--sample" in sys.argv
    for collection,entry in ENTRIES:
        if sample and entry["id"] not in ("large-timber-house","smithy","fortified-tower","wagon"):
            continue
        collection.hide_render=False
        scene.render.filepath=str(RAW/(entry["id"]+".png"))
        bpy.context.view_layer.update()
        vertices = [obj.matrix_world@Vector(corner) for obj in collection.objects for corner in obj.bound_box]
        floor = [world_to_camera_view(scene,scene.camera,Vector((v.x,v.y,0))) for v in vertices]
        step=world_to_camera_view(scene,scene.camera,Vector((1.60,0,0)))
        bpy.ops.render.render(write_still=True)
        collection.hide_render=True
        output.append(entry | {"origin":[round(anchor.x*256),round((1-anchor.y)*256)],
                               "height":round(max(v.z for v in vertices),2),
                               "base":[round((min(p.x for p in floor)-anchor.x)*256),
                                       round((anchor.y-max(p.y for p in floor))*256),
                                       round((max(p.x for p in floor)-anchor.x)*256),
                                       round((anchor.y-min(p.y for p in floor))*256)],
                               "module-step":[round((step.x-anchor.x)*256),round((anchor.y-step.y)*256)]})
    (RAW/"models.json").write_text(json.dumps(output,indent=2),encoding="utf-8")
    if not sample:
        for i,(collection,entry) in enumerate(ENTRIES):
            group=bpy.data.objects.new(entry["id"],None)
            group.location=((i%11)*5,(i//11)*-4,0)
            collection.objects.link(group)
            for item in collection.objects:
                if item!=group:
                    item.parent=group
            collection.hide_render=False
        bpy.ops.wm.save_as_mainfile(filepath=str(ART/"settlement-library.blend"),compress=True)


if __name__=="__main__":
    main()
