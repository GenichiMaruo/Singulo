"""RC2 precision boards. Writes only into the explicit itemSupply overlay."""
import hashlib
import json
import re
import sys
from collections import Counter
from pathlib import Path

CATALOG = Path(__file__).with_name("rc2_board_catalog.json")


def require(ok, why):
    if not ok:
        raise ValueError(why)


def positive(x):
    return type(x) is int and 0 < x <= 2147483647


def decode(raw, available):
    data = json.loads(raw)
    require(set(data) == set("type station stage time energy ingredients shape result".split()), "unknown fields or external condition")
    require(data["type"] == "singulo:machine" and data["station"] == "precision_assembler", "wrong engine")
    require(all(positive(data[k]) for k in ("stage", "time", "energy")) and data["stage"] <= 5, "invalid work")
    rows = data["shape"]
    require(len(rows) == 5 and all(isinstance(r, str) and re.fullmatch("[A-Z ]{5}", r) for r in rows), "bad shape")
    require(all(rows[y][x] == " " for x in (0, 4) for y in (0, 4)), "unusable corner")
    counts = Counter("".join(rows).replace(" ", ""))
    parts = data["ingredients"]
    require(0 < len(parts) <= 21 and len(parts) == len(counts), "missing symbol")
    ids = set()
    for n, part in enumerate(parts):
        require(set(part) == {"count", "ingredient"} and positive(part["count"])
                and counts[chr(65+n)] == part["count"], "charge or count mismatch")
        atom = part["ingredient"]
        if set(atom) == {"tag"}:
            require(re.fullmatch(r"c:[a-z0-9_/]+", atom["tag"]), "unexpected tag")
        else:
            require(set(atom) == {"item"}, "unknown ingredient")
            ids.add(atom["item"])
    result = data["result"]
    require(set(result) == {"id", "count"} and positive(result["count"]) and result["count"] <= 64, "bad result")
    ids.add(result["id"])
    for name in ids:
        require(re.fullmatch(r"(minecraft|singulo):[a-z0-9_]+", name), "external item " + name)
        require(not name.startswith("singulo:") or name[8:] in available, "missing item " + name)
    return data, ids


def stage(source, manifest, target):
    catalog = json.loads(CATALOG.read_text(encoding="utf-8"))
    materials = set(re.findall(r'^\s+[A-Z][A-Z_0-9]*\("([a-z_0-9]+)",', manifest.read_text(encoding="utf-8"), re.M))
    ordinary = set(catalog["ordinary"])
    require(not ordinary & materials, "overlapping item owners")
    ready, required = {}, set()
    for key, (digest, blocked) in catalog["boards"].items():
        if blocked:
            continue  # A new supply entry is not permission to unlock another board.
        require(re.fullmatch("[a-z0-9_]+", key), "invalid path")
        path = "data/singulo/recipe/precision_assembler/" + key + ".json"
        raw = (source / path).read_bytes()
        require(hashlib.sha256(raw).hexdigest() == digest, "different from RC2 " + key)
        recipe, ids = decode(raw, ordinary | materials)
        require(recipe["result"]["id"][8:] in materials, "not a development result")
        required.update(i[8:] for i in ids if i.startswith("singulo:") and i[8:] in materials)
        ready[path] = raw
    require(len(ready) == 13, "review the full allowlist before expanding")
    require(not target.exists() or not any(target.iterdir()), "use a fresh staging directory")
    for path, raw in ready.items():
        (target / path).parent.mkdir(parents=True, exist_ok=True)
        (target / path).write_bytes(raw)
    index = {"required": sorted(required), "boards": [json.loads(v) for v in ready.values()]}
    (target / "singulo-dev-boards.json").write_text(json.dumps(index, sort_keys=True), encoding="utf-8")


if __name__ == "__main__":
    stage(*map(Path, sys.argv[1:]))
