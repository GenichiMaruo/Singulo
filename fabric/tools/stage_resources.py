"""Stage the first Fabric content slice from Singulo's existing generated assets."""
import json
import sys
from pathlib import Path

source = Path(sys.argv[1]).resolve()
target = Path(sys.argv[2]).resolve()
items = ("thermocouple_module", "basic_circuit", "basic_frame", "white_ceramic_composite",
         "unfired_ceramic", "steel_ingot", "steel_blend")
block = "thermoelectric_generator"
machines = (block, "smes_cell", "smes_module")
assets = Path("assets/singulo")
data = Path("data/singulo")


def read(path):
    return json.loads((source / path).read_text(encoding="utf-8"))


def write(path, obj):
    destination = target / path
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def copy(path):
    destination = target / path
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes((source / path).read_bytes())


models = [assets / "models/item" / f"{name}.json" for name in (*items, *machines)]
models.extend(assets / "models/block" / f"{base}{suffix}.json"
              for base in machines for suffix in ("", "_on"))
for model in models:
    copy(model)
    for texture in set(read(model).get("textures", {}).values()):
        if texture.startswith("singulo:"):
            copy(assets / "textures" / (texture.split(":", 1)[1] + ".png"))

# Time-field boosts are not part of the current Fabric build.
for machine in machines:
    state_path = assets / "blockstates" / f"{machine}.json"
    state = read(state_path)
    state["multipart"] = [part for part in state["multipart"] if "boosted" not in part["when"]]
    write(state_path, state)

for locale in ("en_us", "ja_jp", "ko_kr", "zh_cn", "zh_tw"):
    filename = assets / "lang" / f"{locale}.json"
    names = {f"item.singulo.{item}" for item in items} | {f"block.singulo.{name}" for name in machines} | { "itemGroup.singulo", "gui.singulo.energy", "gui.singulo.energy_rate",
        "gui.singulo.shift_detail", "gui.singulo.status.running", "gui.singulo.status.idle",
    }
    write(filename, {key: value for key, value in read(filename).items()
                     if key in names or key.startswith(("gui.singulo.thermo.", "gui.singulo.smes.", "gui.singulo.charge."))})

# Preserve the upstream recipe shapes and chaining. Substitute vanilla inputs for
# common tags in this isolated prototype, and keep only obtainable flux/carbon.
vanilla = {"c:ingots/iron": "minecraft:iron_ingot", "c:ingots/copper": "minecraft:copper_ingot",
           "c:dusts/redstone": "minecraft:redstone", "c:gems/quartz": "minecraft:quartz",
           "singulo:carbon": "minecraft:coal", "singulo:ceramic_flux": "minecraft:bone_meal",
           "c:sands": "#minecraft:sand", "c:ingots/steel": "singulo:steel_ingot"}


def replace_ingredients(value):
    if isinstance(value, dict):
        tag = value.get("tag")
        if tag in vanilla:
            ingredient = vanilla[tag]
            return {"tag": ingredient[1:]} if ingredient.startswith("#") else {"item": ingredient}
        return {k: replace_ingredients(v) for k, v in value.items()}
    if isinstance(value, list):
        return [replace_ingredients(v) for v in value]
    return value


for group, name in (
    ("crafting", block), ("crafting", "thermocouple_module"), ("crafting", "basic_frame"),
    ("crafting", "basic_circuit"), ("crafting", "steel_blend"), ("crafting", "unfired_ceramic"),
    ("blasting", "steel_ingot"), ("smelting", "white_ceramic_composite"),
):
    path = data / "recipe" / group / f"{name}.json"
    write(path, replace_ingredients(read(path)))

write(Path("data/minecraft/tags/block/mineable/pickaxe.json"),
      {"replace": False, "values": [f"singulo:{name}" for name in machines]})
for machine in machines:
    copy(data / "loot_table/blocks" / f"{machine}.json")
path = data / "thermal/default.json"
thermal = read(path)
thermal["hot"] = [entry for entry in thermal["hot"] if not entry["block"].startswith("singulo:")]
write(path, thermal)
