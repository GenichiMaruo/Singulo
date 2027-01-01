"""Source-only fixture for v0.30.1 (802e98372d5d1bac52e46d830bfd2a7f5ffb0fbc).

Run python3 -B fabric/tools/check_sunken_antechamber.py from a checkout.
Checks the reviewed registration paths for -PtierFourLoot=true. The pinned
fixture includes the exact property values, omitted defaults and NBT tag types.
This source check cannot prove live registry contents or structure placement.
"""
from collections import Counter
import gzip
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import re
import struct

FABRIC = Path(__file__).resolve().parents[1]
DATA = FABRIC.parent / "src/generated/resources/data/singulo"
PACKAGE = Path("io/github/genichimaruo/singulo")
MAIN = FABRIC / "src/main/java" / PACKAGE
TEST = FABRIC / "src/gametest/java" / PACKAGE
TEST_DATA = FABRIC / "src/gametest/resources/data/singulo"
TEMPLATE = "structure/ruins/sunken_reactor_antechamber.nbt"
TABLE = "loot_table/sealed/tier_4.json"
NBT_SHA = "4a4e05d7d16491d446fdb4d6cf86dff2ba33a2028184e6b14e0a7babc95e0cd4"
LOOT_SHA = "944a715c93f5eabfe224172b62e8e02e0ca374e99941131a05583469fc6d1cf2"


def check(condition, message):
    if not condition:
        raise ValueError(message)


def read_structure(raw):
    # The generator in tools/nbt.py uses this subset. Reject unknown tag types.
    stream = BytesIO(raw)

    def number(fmt):
        return struct.unpack(fmt, stream.read(struct.calcsize(fmt)))[0]

    def string():
        return stream.read(number(">H")).decode()

    def read(tag):
        if tag == 1:
            return number(">b")
        if tag == 3:
            return number(">i")
        if tag == 8:
            return string()
        if tag == 9:
            kind, length = number(">B"), number(">i")
            return [read(kind) for _ in range(length)]
        if tag == 10:
            obj = {}
            while kind := number(">B"):
                key = string()
                obj[key] = read(kind)
            return obj
        raise ValueError(f"Unsupported tag {tag}")

    if number(">B") != 10 or string():
        raise ValueError("Expected unnamed compound")
    result = read(10)
    if stream.read(1):
        raise ValueError("Trailing data")
    return result


def fixture(raw, loot):
    check(sha256(raw).hexdigest() == NBT_SHA, "Not the original Sunken antechamber")
    check(sha256(loot).hexdigest() == LOOT_SHA, "Not the original tier-4 table")
    structure = read_structure(gzip.decompress(raw))
    palette = structure["palette"]
    blocks = structure["blocks"]
    names = {tuple(b["pos"]): palette[b["state"]]["Name"] for b in blocks}
    tags = {tuple(b["pos"]): b["nbt"] for b in blocks if "nbt" in b}

    check(structure["size"] == [68, 36, 112] and not structure["entities"], "Bounds or entities")
    check(len(names) == len(blocks) == 74283 and len(set(names.values())) == 75, "Incomplete structure")
    check(len(palette) == 123 and {b["state"] for b in blocks} == set(range(123)), "Incomplete palette")
    check(all(all(0 <= v < d for v, d in zip(pos, structure["size"])) for pos in names), "Outside bounds")
    check({pos for pos, name in names.items() if name == "singulo:desk_monitor"} ==
          {(27, 10, 63), (29, 10, 63), (33, 10, 63), (35, 10, 63), (37, 10, 84)}, "Desk positions")
    check({pos for pos, name in names.items() if name == "minecraft:warped_wall_sign"} ==
          {pos for pos, tag in tags.items() if tag.get("id") == "minecraft:sign"}, "Sign payloads")

    def payloads(name):
        return {pos: tag for pos, tag in tags.items() if names[pos] == "singulo:" + name}

    check(len(tags) == 18 and sum(t.get("id") == "minecraft:sign" for t in tags.values()) == 9, "Signs")
    check(payloads("ruin_guard_dock") == {(8, 9, 27): {"tier": 3}, (54, 9, 25): {"tier": 3}}, "Docks")
    check(payloads("sealed_container_4") == {(29, 10, 16): {"Loot": 1}, (43, 9, 109): {"Loot": 1}},
          "Both sealed containers must start with pending loot")
    check(payloads("ruin_cache") == {(31, 10, 16): {"ruin": "sunken_reactor", "reconstruction_revision": 1}},
          "Separate guarded vault")
    relays = payloads("ruin_relay")
    check(sorted(t["mode"] for t in relays.values()) == ["drain", "extract", "guarded", "plain"], "Relay modes")
    check(relays[31, 9, 98]["guardian"] == "hull_repairer", "Guardian")
    for pos, tag in relays.items():
        def absolute(offset):
            return tuple(a + b for a, b in zip(pos, offset))
        check({absolute(s) for s in tag["stations"]} == relays.keys(), "Disconnected relay")
        check(absolute(tag["door"]) == (31, 9, 53), "Wrong gate")
    check(all(names[x, y, 53] == "singulo:bulkhead" for x in range(30, 33) for y in range(9, 13)), "Gate")

    blocks_used = Counter(n[8:] for n in names.values() if n.startswith("singulo:"))
    items = {entry["name"] for pool in json.loads(loot)["pools"] for entry in pool["entries"]
             if entry["type"] == "minecraft:item"}
    print(f"{len(blocks)} blocks, {len(palette)} states, {len(tags)} BE payloads, {len(items)} loot IDs")
    return blocks_used, items, palette


def source(path, *markers):
    text = path.read_text(encoding="utf-8")
    for marker in markers:
        check(marker in text, f"Review {path.name} for {marker}")
    return text


def states(palette):
    # Minecraft 1.21.1 supplies 27 vanilla block IDs. The pinned digest covers
    # all vanilla variants. Check mod properties against the staged classes.
    shared = FABRIC.parent / "src/main/java" / PACKAGE / "ruin"
    staged = source(FABRIC / "tools/stage_shared_java.py")
    for name, fields in (("lab/LabDecorBlock", "FACING"), ("lab/LabFacingBlock", "FACING, POWERED"),
                         ("lab/LabPoweredBlock", "POWERED"), ("lab/InstrumentPanelBlock", "CHANNEL"),
                         ("lab/LabTerminalBlock", "FACING, LOG"), ("FactoryConveyorBlock", "FACING, RUNNING, WARN"),
                         ("RuinCacheBlock", "SEALED")):
        check(f'"ruin/{name}.java"' in staged, name)
        source(shared / (name + ".java"), f"builder.add({fields})")
    source(shared / "lab/InstrumentPanelBlock.java", 'create("channel", 0, 2)', "super.createBlockStateDefinition")
    source(shared / "lab/LabTerminalBlock.java", 'create("log", 0, 15)')
    source(MAIN / "ruin/lab/PressureGlassBlock.java", "extends PressureHullBlock")
    source(MAIN / "ruin/lab/PressureHullBlock.java", "builder.add(SEALED)")
    source(MAIN / "ruin/lab/BulkheadBlock.java", "builder.add(OPEN, WIRED)")
    source(MAIN / "ruin/DragBrakeBlock.java", "builder.add(ENGAGED, SEGMENT)", "FrameDragFloorBlock.SEGMENT")
    source(MAIN / "ruin/FrameDragFloorBlock.java", "builder.add(FACING, ACTIVE, SEGMENT)", 'create("segment", 0, 3)')
    source(MAIN / "ruin/RuinRelayBlock.java", "builder.add(ACTIVE, FORWARD, MIRRORED, WATERLOGGED)",
           "setValue(FORWARD, Direction.SOUTH)", "setValue(MIRRORED, false)", "rotation.rotate")
    fields = {
        "annunciator_panel operator_desk operator_chair paper_stack trash_bin desk_monitor": "facing",
        "dial_panel mimic_panel": "facing channel", "lab_terminal": "facing log",
        "server_rack": "facing powered", "facility_light emergency_light": "powered",
        "factory_conveyor": "facing running warn", "bulkhead": "open wired",
        "pressure_hull pressure_glass ruin_cache": "sealed", "drag_brake": "engaged segment",
        "frame_drag_floor": "facing active segment", "ruin_relay": "active waterlogged",
        "ruin_panel_stairs mossy_ruin_panel_stairs": "facing half shape waterlogged",
        "ruin_panel_slab cracked_ruin_panel_slab mossy_ruin_panel_slab": "type waterlogged",
        "ruin_panel_wall": "north south west east up waterlogged",
    }
    authored = {name: set(keys.split()) for ids, keys in fields.items() for name in ids.split()}
    check(Counter(state["Name"].split(":")[0] for state in palette) ==
          {"minecraft": 35, "singulo": 88}, "State counts")
    for state in palette:
        if state["Name"].startswith("minecraft:"):
            continue
        name = state["Name"].removeprefix("singulo:")
        props = state.get("Properties", {})
        # Two slab IDs occur both with explicit values and with vanilla defaults.
        if name in ("cracked_ruin_panel_slab", "ruin_panel_slab") and not props:
            continue
        check(props.keys() == authored.get(name, set()), state)
        if name == "desk_monitor":
            check(props["facing"] == "south", state)
        for prop, limit in (("channel", 2), ("segment", 3), ("log", 15)):
            if prop in props:
                check(0 <= int(props[prop]) <= limit, state)


def inventory(blocks, items, palette):
    states(palette)
    # Scope literals to reviewed registration helpers. RuinBuilding creates
    # stairs/slab/wall IDs from the original base name.
    init = source(MAIN / "fabric/SinguloFabric.java", "OwnedAndroidStationMenus.block()")
    building = source(MAIN / "fabric/RuinBuilding.java", "LabFacilityPalette.register(tab)",
                      "new BlockItem(block,", '"ruin_lamp_crimson"')
    source(MAIN / "android/OwnedAndroidStationMenus.java", "RuinAndroidRegistration.registered()")
    normal = set()
    for helper in ("fabric/RuinBuilding", "fabric/LabFacilityPalette", "fabric/RuinCaches",
                   "fabric/DockMaterials", "ruin/PressurePalette", "ruin/RuinRelayBlockEntity",
                   "ruin/FrameDragPalette", "android/RuinAndroidRegistration"):
        if helper not in ("fabric/LabFacilityPalette", "android/RuinAndroidRegistration"):
            check(helper.split("/")[-1] + ".register(items)" in init, helper)
        text = source(MAIN / (helper + ".java"), "BuiltInRegistries.BLOCK,")
        normal.update(re.findall(r'(?:block|glass|register|fitting|SinguloFabric\.id)\((?:tab, )?"([a-z_]+)"', text))
        for group in re.findall(r'for \(String id : List\.of\(([^)]+)\)\) \{\s*'
                                r'(?:shapes\(id,|block\(id,|glass\(id,|register\(tab, id,)', text):
            normal.update(re.findall(r'"([a-z_]+)"', group))
    for suffix, kind in (("_slab", "SlabBlock"), ("_stairs", "StairBlock"), ("_wall", "WallBlock")):
        check(f'block(prefix + "{suffix}", new {kind}(' in building, suffix)
        normal.update(base + suffix for base in ("ruin_panel", "mossy_ruin_panel", "cracked_ruin_panel"))
    source(MAIN / "fabric/RuinCaches.java", 'BuiltInRegistries.ITEM, SinguloFabric.id("crystal_memory")')
    source(MAIN / "ruin/RuinRelayBlockEntity.java", 'getList("door"', 'getList("stations"', 'getString("guardian")')
    source(MAIN / "ruin/GuardDockBlockEntity.java", 'getInt("tier")')
    source(FABRIC / "tools/stage_shared_java.py", "ruin/RuinCacheBlockEntity.java")
    source(MAIN / "ruin/GuardianCoreBlockEntity.java", 'SinguloFabric.id("guardian_core")')
    source(MAIN / "fabric/SealedContainers.java", 'id("sealed_container_" + tier)', "registerLateTierIsolated(4)",
           "addSupportedBlock(block)")
    source(MAIN / "ruin/SealedContainerBlockEntity.java", 'tag.getBoolean("Loot")', '"sealed/tier_"', '"singularity_key"')
    source(MAIN / "ruin/HullRepairerEncounter.java", 'id("hull_repairer")', 'id("exotic_matter")')
    source(MAIN / "fabric/PenroseIgnition.java", 'item("hawking_condensate")')
    source(MAIN / "fabric/VesselAssembly.java", 'register("micro_black_hole_vessel")')
    entries = json.loads(source(FABRIC / "src/gametest/resources/fabric.mod.json"))["entrypoints"]["main"]
    for name, marker in (("monitor/FactoryMonitor", "FactoryMonitorBlock.registerStorage()"),
                         ("ruin/SealedRecord", 'id("sealed_record")'),
                         ("item/DimensionalPocket", "DimensionalPocketItem.register()"),
                         ("ruin/EchoEncounter", "GuardianCoreBlockEntity.registerIsolated()"),
                         ("ruin/HullRepairer", "HullRepairerEncounter.registerIsolated()"),
                         ("ruin/LeviathanOpening", 'id("jet_condensate")'),
                         ("fabric/PenroseIgnition", "PenroseIgnition.registerIsolated()"),
                         ("fabric/VesselAssembly", "VesselAssembly.registerIsolated()"),
                         ("fabric/GravityStabilizer", 'id("gravity_field_stabilizer")'),
                         ("fabric/SingularitySeal", "SealedContainers.registerTierFourIsolated()")):
        path = PACKAGE / (name + "GameTests")
        check(".".join(path.parts) in entries, str(path))
        source(TEST / (name + "GameTests.java"), marker)
    source(TEST / "fabric/SingularitySealGameTests.java", 'id("singularity_key")')
    key = "recipe/precision_assembler/singularity_key.json"
    check(source(TEST_DATA / key) == source(DATA / key), "Original key recipe required")

    # Nine mod payloads, nine vanilla signs and sixteen implicit mod entities.
    expected = {"ruin_guard_dock": 2, "ruin_cache": 1, "ruin_relay": 4, "sealed_container_4": 2,
                "ruin_android_fabricator": 10, "guardian_core": 1, "desk_monitor": 5}
    check(all(blocks[block] == count for block, count in expected.items()), "BE counts")
    for helper, marker, factory in (
            ("fabric/RuinCaches", 'SinguloFabric.id("ruin_cache")', "RuinCacheBlockEntity::new, CACHE"),
            ("fabric/DockMaterials", 'SinguloFabric.id("ruin_guard_dock")', "GuardDockBlockEntity::new, DOCK"),
            ("ruin/RuinRelayBlockEntity", "id", "RuinRelayBlockEntity::new, RELAY"),
            ("fabric/SealedContainers", 'SinguloFabric.id("sealed_container")', "SealedContainerBlockEntity::new"),
            ("android/RuinAndroidRegistration", "id", "new AndroidFabricatorBlockEntity(fabricator.type"),
            ("ruin/GuardianCoreBlockEntity", "key", "GuardianCoreBlockEntity::new, BLOCK")):
        source(MAIN / (helper + ".java"), "BuiltInRegistries.BLOCK_ENTITY_TYPE, " + marker, factory)
    source(MAIN / "ruin/RuinRelayBlockEntity.java", 'getString("mode")', "wiredPosition(doorOffset)")
    source(FABRIC.parent / "src/main/java" / PACKAGE / "ruin/RuinCacheBlockEntity.java",
           'getInt("reconstruction_revision")', 'getString("ruin")')
    source(TEST / "monitor/FactoryMonitorBlock.java", "extends LabDecorBlock implements EntityBlock",
           'id("desk_monitor")', "BuiltInRegistries.BLOCK, id, new FactoryMonitorBlock(",
           'BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("factory_monitor")',
           "FactoryMonitorBlockEntity::new, desk")
    source(TEST / "monitor/FactoryMonitorBlockEntity.java", "super(FactoryMonitorBlock.TYPE", "loadAdditional")
    source(TEST / "ruin/SealedRecordGameTests.java", "new SealedRecordItem(")
    source(TEST / "ruin/SealedRecordItem.java", '"h01", "h02", "h03"', "AncientRecords.learnNext", "stack.shrink(1)")
    source(TEST / "item/DimensionalPocketItem.java", 'id("dimensional_pocket")', "ChestMenu.threeRows(")
    source(TEST / "item/DimensionalPocket.java", "SIZE = 27", ".persistent(", ".copyOnDeath()")
    source(TEST / "ruin/LeviathanOpeningGameTests.java", "LeviathanEncounter.registerIsolated()")
    source(MAIN / "ruin/LeviathanEncounter.java", 'id("ergosphere_leviathan")')
    isolated = {"guardian_core", "sealed_container_4", "desk_monitor"}
    check(blocks.keys() - normal == isolated, f"Review block coverage: {blocks.keys() - normal}")
    ordinary = {"singulo:crystal_memory", "singulo:ruin_lamp_crimson"}
    late = {"singulo:" + name for name in ("jet_condensate", "hawking_condensate", "exotic_matter",
                                          "sealed_record", "dimensional_pocket")}
    check(items == ordinary | late, "Unexpected loot inventory")
    build = source(FABRIC / "build.gradle", "gradleProperty('tierFourLoot').map { it.toBoolean() }.getOrElse(false)",
                   f"from(portResourceRoot.file('data/singulo/{TEMPLATE}')) {{ into 'fixtures' }}",
                   f"if (tierFourLoot) {{\n        def table = 'data/singulo/{TABLE}'", LOOT_SHA)
    check(build.index("tasks.named('processGametestResources')") < build.index(TEMPLATE) < build.index(TABLE),
          "Fixture scope")
    stage = source(FABRIC / "tools/stage_resources.py")
    for resource in (TEMPLATE, TABLE):
        check(resource not in stage and not (TEST_DATA / resource).exists()
              and not (FABRIC / "src/main/resources/data/singulo" / resource).exists(), resource)
    print(f"Source coverage: {len(blocks)} Singulo + 27 vanilla block IDs, 8 BE types, 34 instances")
    print("GameTest only:", sorted(isolated), "hull_repairer, singularity_key,", sorted(late))
    print("Original sealed/tier_4 requires -PtierFourLoot=true. No world placement tested.")


if __name__ == "__main__":
    inventory(*fixture((DATA / TEMPLATE).read_bytes(), (DATA / TABLE).read_bytes()))
