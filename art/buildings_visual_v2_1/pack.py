"""Pack V2.1 without writing to the V2.0 resources."""

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "buildings_visual_v2"))
import pack

pack.RAW = Path(".settlement/buildings-v21-render")
pack.OUT = Path("resources/images/buildings_visual_v2_1")
pack.main()
