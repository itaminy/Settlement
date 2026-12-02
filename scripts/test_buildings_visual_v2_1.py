import json
from pathlib import Path

from PIL import Image

import test_buildings_visual_v2 as original


class BuildingsRefinementTest(original.BuildingsAtlasTest):
    @classmethod
    def setUpClass(cls):
        saved = original.ROOT
        try:
            original.ROOT = Path("resources/images/buildings_visual_v2_1")
            super().setUpClass()
        finally:
            original.ROOT = saved

    def test_world_footprints_and_module_pitch_match_v20(self):
        previous = json.loads((original.ROOT / "models.json").read_text(encoding="utf-8"))
        fields = ("footprint", "entry", "module-step", "teams")

        def metadata(records):
            return {model["id"]: [model.get(field) for field in fields] for model in records}

        self.assertEqual(metadata(previous), metadata(self.models))

    def test_wall_modules_have_no_detached_parts(self):
        for model in self.models:
            if model["category"] != "segment":
                continue
            x, y, width, height = model["bounds"]
            sprite = self.pages[model["page"]].crop((x, y, x + width, y + height))
            pixels = {(i % width, i // width)
                      for i, alpha in enumerate(sprite.getchannel("A").tobytes()) if alpha}
            queue = [pixels.pop()]
            while queue:
                px, py = queue.pop()
                for dx in (-1, 0, 1):
                    for dy in (-1, 0, 1):
                        neighbour = px + dx, py + dy
                        if neighbour in pixels:
                            pixels.remove(neighbour)
                            queue.append(neighbour)
            self.assertFalse(pixels, model["id"])

    def test_fortification_gate_shares_wall_projection(self):
        models = {entry["id"]: entry for entry in self.models}
        for gate, wall in (("stone-gate", "stone-wall--straight"),
                           ("reinforced-gate", "timber-wall--straight")):
            gate_row = Image.new("RGBA", (340, 240))
            for model_id, ox, oy in ((wall, 88, 144), (gate, 170, 160), (wall, 252, 176)):
                model = models[model_id]
                x, y, w, h = model["bounds"]
                ax, ay = model["anchor"]
                sprite = self.pages[model["page"]].crop((x, y, x+w, y+h))
                gate_row.alpha_composite(sprite, (ox-ax, oy-ay))
            alpha = gate_row.getchannel("A")
            for x in range(88, 253):
                self.assertIsNotNone(alpha.crop((x, 0, x+1, alpha.height)).getbbox(), (gate, x))
