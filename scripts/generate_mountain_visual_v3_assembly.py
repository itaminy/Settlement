"""Bake a continuous ridge junction from the library profiles."""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import generate_mountain_visual_v3 as library

NAME = "assembly-chain"
PARTS = [("ridge-curved", -4.5, 1.0), ("ridge-branch", 4.8, -.7),
         ("foothill-rib", -.3, -4.1)]
SPEC = ("ridge", 14, 17.5, 9.4, .35, 2)


def build():
    import bpy

    bpy.ops.wm.read_factory_settings(use_empty=True)
    palette = (library.palette_for_library() if hasattr(library, "palette_for_library")
               else library.materials())
    original = library.profile
    parts = [(library.MODELS[name], x, y) for name, x, y in PARTS]

    def joined(_spec, x, y):
        _, middle, hi = sorted(original(spec, x - dx, y - dy) for spec, dx, dy in parts)
        if middle <= 0:
            return hi
        # The shared shoulder falls away continuously at the perimeter.
        difference = hi - middle
        blend = max(0, 1 - difference / 2.4) ** 2
        return hi + .48 * blend * min(1, middle * 1.4)

    library.profile = joined
    scene, record = library.bake(NAME, SPEC, palette)
    (library.OUT / "assembly.edn").write_text("{\n" + record + "\n}\n", encoding="utf-8")
    bpy.context.window.scene = scene
    for other in list(bpy.data.scenes):
        if other != scene:
            bpy.data.scenes.remove(other)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(library.ART / "assembly.blend"), compress=True)
    bpy.ops.render.render(write_still=True, scene=scene.name)


if __name__ == "__main__":
    if "--clean-alpha" in sys.argv:
        library.MODELS = {NAME: SPEC}
        library.complete()
    else:
        build()
