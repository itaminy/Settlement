"""Export the actual sculpted height at each cell center from the regional Blender mesh."""
from pathlib import Path
import sys

import bpy


def export(output):
    mesh = bpy.data.objects["Rock and snow"].data
    assert len(mesh.vertices) == 401 * 401
    rows = []
    for y in range(50):
        samples = [mesh.vertices[(4 + y * 8) * 401 + 4 + x * 8].co.z for x in range(50)]
        rows.append(" [" + " ".join(f"{height:.4f}" for height in samples) + "]")
    output.write_text("[\n" + "\n".join(rows) + "\n]\n", encoding="ascii")


if __name__ == "__main__":
    export(Path(sys.argv[sys.argv.index("--") + 1]).resolve())
