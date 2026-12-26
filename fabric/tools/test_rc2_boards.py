"""Static regression checks. No class loading, Minecraft, or test world."""
import copy
import json
import sys
import tempfile
from pathlib import Path

from stage_rc2_boards import CATALOG, decode, stage


def reject(action):
    try:
        action()
    except ValueError:
        return
    raise AssertionError("unexpected acceptance")


def check(root, manifest):
    with tempfile.TemporaryDirectory() as work:
        out = Path(work) / "boards"
        stage(root, manifest, out)
        index = json.loads((out / "singulo-dev-boards.json").read_text())
        files = list((out / "data").rglob("*.json"))
        assert len(files) == len(index["boards"]) == 13
        assert all(f.read_bytes() == (root / f.relative_to(out)).read_bytes() for f in files)
        assert not any("neoforge:conditions" in spec for spec in index["boards"])
        stripped = Path(work) / "missing.java"
        stripped.write_text(manifest.read_text().replace('"precision_actuator"', '"absent"'))
        reject(lambda: stage(root, stripped, Path(work) / "failed"))
        assert not (Path(work) / "failed").exists()
        allowed = set(index["required"] + json.loads(CATALOG.read_text())["ordinary"])
        spec = index["boards"][0]
        decode(json.dumps(spec), allowed)
        for change in ("shape", "count", "uses", "station", "condition", "result"):
            r = copy.deepcopy(spec)
            if change == "shape": r["shape"][0] = "A    "
            if change == "count": r["ingredients"][0]["count"] += 1
            if change == "uses": r["ingredients"][0]["uses"] = 1
            if change == "station": r["station"] = "compressor"
            if change == "condition": r["neoforge:conditions"] = []
            if change == "result": r["result"]["count"] = 0
            reject(lambda: decode(json.dumps(r), allowed))
        print("13 original boards, no partial output on missing item, malformed boards rejected")


if __name__ == "__main__":
    check(*map(Path, sys.argv[1:]))
