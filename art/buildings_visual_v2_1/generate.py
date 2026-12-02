"""Build the refined library with Blender, reusing V2.0's camera and anchors."""

from math import cos, pi, sin
from pathlib import Path
from random import Random
import sys
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "buildings_visual_v2"))
import generate as base


ROOT = Path.cwd()
SAMPLES = {"large-timber-house", "smithy", "fortified-tower", "wagon"}
sample = "--sample" in sys.argv
base.ART = ROOT / "art/buildings_visual_v2_1"
base.RAW = ROOT / ".settlement" / ("buildings-v21-sample" if sample else "buildings-v21-render")
base.COLORS.update(oak=(118, 79, 48), pine=(169, 124, 77), aged=(82, 65, 51),
                   bark=(119, 81, 54), clay=(153, 87, 63), shingle=(103, 89, 69),
                   straw=(174, 142, 76), plaster=(203, 178, 133), stone=(119, 116, 105),
                   **{"warm-stone": (140, 125, 107)})
block, beam, mesh, cylinder = base.block, base.beam, base.mesh, base.cylinder
old_roof, old_prop, old_build = base.roof, base.prop, base.build
detail = Random()


def plank(x, y, z, w, h, wood="oak", d=.045):
    block("split timber", x, y, z, w, d, h, wood, detail.randrange(-12, 13))


def stone_course(x, y, z, width, height, key, side=False):
    start = -width / 2
    while start < width / 2 - .016:
        end = min(width / 2, start + detail.uniform(.135, .35))
        if end - start < .04:
            break
        center = (start + end) / 2
        half = (end - start) / 2 - .009
        chip = min(.026, half * .45)
        lower = detail.uniform(0, .023)
        outline = [(-half+chip,lower), (half-chip,0), (half,.032),
                   (half-chip,height), (-half+chip,height-detail.uniform(0,.024)), (-half,.036)]
        depth = detail.uniform(.028, .065)
        vertices = []
        for inset in (0, depth):
            for offset, up in outline:
                vertices.append((x-inset,y+center+offset,z+up) if side
                                else (x+center+offset,y+inset,z+up))
        mesh("split fieldstone", vertices,
             [(0,1,2,3,4,5), *((i,i+6,(i+1)%6+6,(i+1)%6) for i in range(6))],
             key, detail.randrange(-13, 14))
        start = end


def frame(x, y, z, width, height, glazed=True):
    block("recess", x, y-.012, z, width, .045, height, "shade")
    block("lintel", x, y-.067, z+height-.045, width+.12, .095, .065, "aged")
    for side in (-1, 1):
        block("jamb", x+side*width*.5, y-.07, z, .062, .095, height, "pine", -12)
    if glazed:
        block("dull reflection", x-.055, y-.04, z+.075, width*.44, .021, height*.67, "glass", 7)
        block("mullion", x, y-.070, z+.035, .036, .061, height-.058, "aged")
        block("sill", x, y-.071, z-.041, width+.13, .13, .053, "pine", -5)


def shell(x,y,w,d,h,wall,cover,rise,form="gable",floor=0,door=True):
    front = y-d/2
    block("mortar bed",x,y,floor+.018,w+.14,d+.14,.177,"shade",15)
    block("facade substrate",x,y,floor+.165,w,d,h,wall,-7)
    for side in (False, True):
        sx, sy = (x+w/2+.056,y) if side else (x, front-.055)
        span = d+.13 if side else w+.13
        stone_course(sx,sy,floor+.032,span,.128,"warm-stone",side)
    window_z = floor + min(.71,h*.54)
    windows = (x-w*.29,x+w*.29)
    for side in (False, True):
        span=d if side else w
        sx,sy=(x+w/2+.007,y) if side else (x,front-.012)
        if wall in ("stone","warm-stone"):
            for row in range(round(h/.17)):
                stone_course(sx,sy,floor+.19+row*.166,span,.146,wall,side)
        elif wall == "bark":
            for row in range(round(h/.153)):
                z=floor+.244+row*.15
                if side:
                    beam("squared log",(sx,y-span*.51,z),(sx,y+span*.53,z),.129,wall,delta=detail.randrange(-15,16))
                else:
                    beam("squared log",(x-span*.53,sy,z),(x+span*.53,sy,z),.129,wall,delta=detail.randrange(-15,16))
        elif wall != "plaster":
            edge = -span/2
            while edge < span/2-.033:
                width=min(detail.uniform(.075,.143),span/2-edge)
                mid=edge+width/2
                if side:
                    block("riven siding",sx,y+mid,floor+.18,.044,width-.012,h-.025,wall,detail.randrange(-16,16))
                else:
                    plank(x+mid,sy,floor+.18,width-.013,h-.025,wall)
                    if detail.random()<.52:
                        block("wood split",x+mid+.013,sy-.024,floor+.24+detail.random()*h*.43,.015,.005,.19,"aged")
                edge+=width
    for side in (-1,1):
        if wall not in ("stone","warm-stone"):
            xx=x+side*(w*.5-.046)
            block("corner upright",xx,front-.065,floor+.16,.14,.14,h+.025,"aged")
            beam("carpenter brace",(xx,front-.093,floor+h-.06),
                 (x+side*w*.31,front-.093,floor+h*.73),.075,"oak",delta=7)
        if wall=="plaster":
            xx=x+side*w*.13
            block("inner framing",xx,front-.064,floor+.177,.095,.105,h,"aged")
            beam("lower cross brace",(xx,front-.080,floor+.21),
                 (x+side*w*.42,front-.080,window_z-.012),.072,"aged")
    block("wall plate under eaves",x,front-.047,floor+h+.065,w+.1,.13,.108,"aged")
    for xx in windows:
        frame(xx,front-.084,window_z,.30 if w<2 else .35,.31)
        for sign in (-1,1):
            plank(xx+sign*.224,front-.122,window_z,.089,.30,"aged")
    if door:
        frame(x,front-.088,floor+.18,.51,.75,False)
        for i in range(4):
            plank(x+(i-1.5)*.101,front-.126,floor+.20,.087,.65)
        for z in (.32,.66):
            block("hinge strap",x-.1,front-.156,floor+z,.202,.027,.033,"iron",12)
        for run in range(2):
            block("worn threshold",x,front-.27+run*.066,floor+.02+run*.064,.66-run*.09,.24,.065,"warm-stone")
    roof(x,y,floor+h+.18,w,d,rise,cover,form)


def roof(x,y,z,w,d,rise,key,form="gable"):
    old_roof(x,y,z,w,d,rise,key,form)
    # Broken staggered courses following each visible slope. A tile has a lip
    # and a low back edge, while a thatch course tapers past the eaves.
    half=(d+.40)/2
    slopes=(-1,) if form=="shed" else (-1,1)
    span=w+.38
    for sign in slopes:
        slope=half*2 if form=="shed" else half
        rows=max(4,round(slope/.14))
        for j in range(rows):
            t=j/rows
            inset=1-.44*t if form=="hip" else 1
            limit=span*inset*.5-.044
            start=-limit + (j%2)*.066
            while start<limit-.043:
                end=min(limit,start+detail.uniform(.112,.204))
                lip=z+rise*t+.025
                yy=y+sign*(half-slope*t)
                depth=slope/rows*.88
                tail=detail.uniform(.003,.037) if key=="straw" else .008
                mesh("scalloped roof course",
                     [(x+start,yy+sign*tail,lip),(x+end,yy+sign*tail,lip-.006),
                      (x+end-.01,yy-sign*depth,lip+rise/rows*.83),
                      (x+start+.013,yy-sign*depth,lip+rise/rows*.83)],
                     [(0,1,2,3) if sign<0 else (3,2,1,0)],key,detail.randrange(-11,15))
                start=end+.014
        if form!="shed":
            for i in range(round(span/.22)):
                lx=x-span*.43+i*.194
                if lx<x+span*.47:
                    block("rafter end",lx,y+sign*(half-.132),z-.096,.071,.18,.075,"oak")


def prop(name,x=0,y=0):
    old_prop(name,x,y)
    if name in {"wagon","freight-wagon","handcart","market-cart"}:
        length=.67 if name in {"wagon","freight-wagon"} else .40
        for sign in (-1,1):
            beam("worn axle brace",(x+sign*.25,y-length,.34),(x+sign*.18,y+length,.19),.045,"iron")
    elif name in {"barrel","barrel-stack","crate","crate-stack"}:
        block("maker's plate",x,y-.213,.22,.11,.025,.077,"pine",13)
    elif name in {"well","roofed-well"}:
        for i in range(9):
            a=i*2*pi/9
            cylinder("worn curb stone",x+.29*cos(a),y+.29*sin(a),.253,.104,.059,"warm-stone",5,detail.randrange(-9,12))
        block("bucket handle",x+.32,y-.23,.129,.11,.04,.044,"iron")
    elif name in {"lamp","sign"}:
        beam("bracket",(x,y,.54),(x+.25,y,.82),.041,"iron")
    elif name in {"workbench","bench","stall","shelter"}:
        for sign in (-1,1):
            beam("mortised diagonal",(x+sign*.39,y-.19,.08),(x+sign*.19,y-.19,.49),.053,"aged")
    elif name in {"hayrick","hay-bale","grain-sack","sack-stack"}:
        for i in range(5):
            beam("loose straw",(x-.24+i*.095,y-.23,.014),(x-.13+i*.089,y-.36,.041),.022,"straw")
    elif name in {"basket","produce-basket","jug","jug-set"}:
        cylinder("small clay stopper",x,y-.025,.29,.051,.041,"clay",8,11)
    else:
        block("weathered base detail",x+.12,y-.20,.012,.22,.076,.049,"warm-stone",detail.randrange(-12,13))


def embellish(name,category,index):
    if category=="residential":
        if index in (4,5,6,7,9):
            # Place the front wall above the local roof plane. The rear wall
            # intersects the slope, so the dormer reads as an inset volume.
            z={4:1.72,5:1.90,6:2.59,7:2.64,9:1.90}[index]
            x=.48 if index==9 else (-.36 if index in (4,6) else .25)
            y=-.70
            block("dormer body",x,y,z,.51,.46,.41,"plaster")
            frame(x,y-.233,z+.087,.23,.215)
            roof(x,y,z+.415,.34,.28,.24,
                 "clay" if index in (4,7,9) else "shingle")
        if index in (6,7):
            w,d=(2.32,1.76) if index==6 else (2.59,1.81)
            front=-d/2
            if index==7:
                for row in range(5):
                    stone_course(0,front-.018,.205+row*.167,w,.144,"warm-stone")
                    stone_course(w/2+.016,0,.205+row*.167,d,.144,"warm-stone",True)
            else:
                for i in range(18):
                    plank((i-8.5)*.124,front-.02,.179,.111,.91,"oak")
            frame(-.16,front-.105,.17,.51,.71,False)
            for i in range(4):
                plank(-.16+(i-1.5)*.10,front-.138,.192,.082,.618)
            frame(.56,front-.10,.42,.38,.34)
            block("floor joist apron",0,front-.065,1.15,w+.23,.159,.104,"aged")
            block("threshold slab",-.16,front-.19,.036,.63,.37,.11,"warm-stone")
        if index in (2,3,5,8,9):
            prop("woodpile" if index==2 else "jug-set",
                 -.62 if index<5 else .75,-.98)
    elif category=="industry":
        if name=="smithy":
            for i in range(5):
                beam("bar stock",(.30+i*.085,-.98,.069),(.39+i*.085,-.68,.087),.043,"iron",delta=10)
            stone_course(.51,-.44,.61,.62,.145,"warm-stone")
        elif name=="watermill":
            for x in (.66,1.20):
                beam("wheel trestle",(x,-.11,.08),(.93,-.11,1.06),.088,"aged")
            cylinder("hub pin",.93,-.58,.80,.105,.095,"iron",8,14)
        elif name=="windmill":
            for a in range(4):
                angle=.39+a*pi/2
                dx,dz=cos(angle),sin(angle)
                beam("outer sail batten",(dx*.45-dz*.29,-1.07,2.06+dz*.45+dx*.29),
                     (dx*1.16-dz*.29,-1.07,2.06+dz*1.16+dx*.29),.039,"pine")
            block("drive hub",0,-1.10,1.99,.23,.15,.23,"aged")
        elif name=="mine":
            for i in range(10):
                cylinder("mine spoil",(-1 if i<5 else 1)*(.62+i%5*.12),-.42-i%3*.16,
                         .04,.12,.09+i%3*.035,"stone",5,detail.randrange(-14,13))
        elif name in {"bakery","pottery"}:
            prop("produce-basket" if name=="bakery" else "jug-set",.43,-.98)
            block("tool shelf",.83,-.29,.62,.76,.19,.065,"aged")
        else:
            for i in range(5 if name=="large-sawmill" else 3):
                block("dressed stock",-.92+i*.31,-.93,.06,.24,.39,.10,
                      "stone" if name=="masonry" else "pine",detail.randrange(-10,10))
    elif category=="civic":
        if name in {"market-tent","covered-market"}:
            for x in ((-.53,.53) if name=="market-tent" else (-1.15,0,1.10)):
                prop("produce-basket",x,-.65)
                block("folded dyed linen",x+.18,-.27,.425,.25,.19,.061,"cloth",17)
        elif name in {"small-hall","great-hall","tavern"}:
            block("carved hanging sign",-.72,-1.27,1.08,.35,.068,.23,"aged")
            block("painted sign center",-.72,-1.31,1.126,.24,.017,.132,"warm-stone",14)
            if name=="great-hall":
                roof(-.64,-.43,2.04,1.14,.98,.65,"clay","gable")
                frame(-.64,-.96,1.79,.53,.46)
        else:
            prop("grain-sack" if name in {"granary","farmstead","stable"} else "barrel",.91,-1.03)
    elif category=="defence" and name.endswith("tower"):
        if "stone" in name or name=="fortified-tower":
            for x in (-.43,.43):
                frame(x,-.716,1.26,.12,.49,False)
            block("machicolation shelf",0,-.64,1.83,1.62,.24,.17,"warm-stone")
            for x in (-.63,-.30,.30,.63):
                block("stone corbel",x,-.73,1.71,.15,.21,.19,"stone")
        else:
            for x in (-.18,.23):
                beam("ladder stile",(x,-.60,.04),(x,-.57,2.00 if index==0 else 2.65),.061,"aged")
    elif category=="defence" and name.endswith("gate"):
        for side in (-1,1):
            for z in (.34,.78):
                block("gate hinge and pins",side*.42,-.13,z,.23,.051,.060,"iron",15)
                block("hinge rivet",side*.51,-.16,z+.010,.061,.022,.042,"warm-stone")
            block("abutment plinth",side*.82,0,.048,.60,.81,.17,"warm-stone")
    elif category=="segment" or category=="defence":
        if name.startswith("stone"):
            stone_course(0,-.24,.045,1.60,.156,"warm-stone")
            stone_course(0,-.23,.48,1.60,.113,"stone")
        else:
            for side in (-1,1):
                block("pegged rail joint",side*.66,-.162,.79,.077,.031,.071,"pine",12)


def build(name,category,index):
    if sample and name not in SAMPLES:
        return
    detail.seed(1079+sum((i+1)*ord(char) for i,char in enumerate(name)))
    if category == "segment":
        style, _, turn = name.partition("--")
        # Use the original straight module and metadata, but turn the entire
        # return assembly, including the origins of its angled braces.
        old_build(style+"--straight",category,index)
        collection, entry = base.ENTRIES[-1]
        collection.name = name
        entry.update(id=name, purpose=name.replace("--"," ").replace("-"," "))
        if turn == "corner":
            first = set(collection.objects)
            base.wall(style,.85,1.16,0,0)
            base.bpy.context.view_layer.update()
            transform = Matrix.Translation(Vector((.67,.40,0))) @ Matrix.Rotation(pi/2,4,"Z")
            for obj in set(collection.objects)-first:
                obj.matrix_world = transform @ obj.matrix_world
        elif turn == "end":
            block("capped end",.76,0,0,.17,.44,1.12,"stone" if style=="stone-wall" else "oak")
    else:
        old_build(name,category,index)
    embellish(name,category,index)


old_setup = base.setup


def setup():
    scene = old_setup()
    scene.display.shading.cavity_ridge_factor = .64
    scene.display.shading.cavity_valley_factor = .55
    return scene


base.shell, base.roof, base.prop, base.build, base.setup = shell, roof, prop, build, setup
base.main()
