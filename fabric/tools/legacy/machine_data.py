"""Translate only the declared 1.21.1 experiment machine layouts."""
from __future__ import annotations

from dataclasses import dataclass
import re

from nbt_io import (
    BYTE, COMPOUND, DOUBLE, INT, INTS, LIST, LONG, LONGS, SHORT, STRING,
    Tag, Unsupported, compounds, ints,
)

DROPLETS_PER_MB = 81
NUMERIC = (BYTE, SHORT, INT, LONG)
EMPTY = object()


def field(data, key, kind, default=EMPTY):
    value = data.get(key)
    if value is None:
        if default is EMPTY:
            raise Unsupported(f"missing {key}")
        return default
    if value.kind not in (kind if isinstance(kind, tuple) else (kind,)):
        raise Unsupported(f"unexpected NBT type in {key}")
    return value.value


def entries(data, key):
    value = field(data, key, LIST)
    if value.element != COMPOUND and (value.values or value.element != 0):
        raise Unsupported(f"{key} is not a list of compounds")
    return value.values


def check_stack(stack, description):
    # The Java 1.21.1 stack codec accepts counts 1..99 and a component patch
    # encoded as a compound. Invalid stacks are otherwise silently read as empty.
    item = field(stack, "id", STRING)
    count = field(stack, "count", NUMERIC, 1)
    if not re.fullmatch(r"(?:[a-z0-9_.-]*:)?[a-z0-9_./-]+", item) or item in ("minecraft:air", ":air", "air"):
        raise Unsupported(f"invalid item ID {item!r} in {description}")
    if not 1 <= count <= 99:
        raise Unsupported(f"invalid stack in {description}")
    if "components" in stack:
        field(stack, "components", COMPOUND)


def inventory(data, key, expected):
    inv = field(data, key, COMPOUND)
    size = field(inv, "Size", INT, expected)
    if size != expected:
        raise Unsupported(f"{key} has {size} slots, expected {expected}")
    if set(inv) - {"Size", "Items"}:
        raise Unsupported(f"unknown inventory fields in {key}")
    items = {}
    for stack in entries(inv, "Items"):
        slot = field(stack, "Slot", NUMERIC)
        if not 0 <= slot < expected or slot in items:
            raise Unsupported(f"unknown or duplicate {key} slot {slot}")
        check_stack(stack, f"{key} slot {slot}")
        items[slot] = stack
    return items


def remap(items, size, mapping):
    output = []
    for old_slot, new_slot in mapping.items():
        if old_slot not in items:
            continue
        stack = items[old_slot].copy()
        stack["Slot"] = Tag(INT, new_slot)
        output.append(stack)
    return Tag(COMPOUND, {"Size": Tag(INT, size), "Items": compounds(output)})


@dataclass(frozen=True)
class Layout:
    inputs: int
    outputs: int
    old_size: int
    new_size: int
    tanks: tuple[tuple[str, ...], ...] = ()


# A tuple of alternatives occupies one tank. The order is the RC2 tank index.
LAYOUTS = {
    "kiln": Layout(2, 1, 4, 5, (("oxygen_input",),)),
    "compressor": Layout(1, 1, 4, 4, (("helium_gas",),)),
    "peltier_cooler": Layout(0, 1, 2, 3, (("water",),)),
    "electrolyzer": Layout(0, 0, 1, 2, (("water",), ("hydrogen",), ("oxygen",))),
    "archive_terminal": Layout(4, 1, 6, 7),
    "precision_assembler": Layout(21, 1, 26, 6),
    "catalytic_reactor": Layout(5, 2, 8, 9, (("water", "nitrogen"),)),
    "cooling_tower_controller": Layout(5, 1, 7, 8, (
        ("helium_gas", "tower_feed_water", "tower_feed_lava"), ("nitrogen",), ("liquid_helium",))),
    "laser_cooler": Layout(4, 1, 8, 8, (("nitrogen",), ("liquid_helium",))),
    "entanglement_synthesizer": Layout(5, 1, 8, 8, (("nitrogen",),)),
}
SEPARATE = {"laser_cooler", "entanglement_synthesizer", "cooling_tower_controller"}
MACHINE_IDS = {"machine", *SEPARATE}
FLUID_IDS = {
    "oxygen_input": "singulo:oxygen", "oxygen": "singulo:oxygen", "hydrogen": "singulo:hydrogen",
    "water": "minecraft:water", "tower_feed_water": "minecraft:water", "tower_feed_lava": "minecraft:lava",
    "nitrogen": "singulo:liquid_nitrogen", "liquid_helium": "singulo:liquid_helium", "helium_gas": "singulo:helium",
}
UNCHANGED_INVENTORIES = {
    "smes_cell": ("charge", 2), "smes_module": ("charge", 2), "food_printer": ("items", 7),
    "void_collector": ("output", 1), "deep_sea_collector": ("output", 1), "cosmic_muon_collector": ("output", 1),
}
TARGETS = MACHINE_IDS | set(UNCHANGED_INVENTORIES) | {
    "thermoelectric_generator", "hydrogen_fuel_cell", "fluid_pump", "cable", "fluid_pipe",
    "gravity_lift", "gravity_panel_receiver",
}


def divided(value, key, maximum):
    amount, remainder = divmod(value, DROPLETS_PER_MB)
    if remainder or not 0 <= amount <= maximum:
        raise Unsupported(f"{key}={value} cannot be divided exactly into supported units of 81")
    return amount


def tank(data, alternatives, capacity=8000):
    result = {}
    for fluid in alternatives:
        key = fluid + "_droplets"
        amount = divided(field(data, key, LONG, 0), key, capacity)
        data.pop(key, None)
        if not amount:
            continue
        if result:
            raise Unsupported(f"multiple fluids in one RC2 tank ({', '.join(alternatives)})")
        result["Fluid"] = Tag(COMPOUND, {
            "id": Tag(STRING, FLUID_IDS[fluid]), "amount": Tag(INT, amount),
        })
    return result


def processing(data, be_id, station):
    expected = station if station in SEPARATE else "machine"
    if station not in LAYOUTS or expected != be_id:
        raise Unsupported(f"unexpected block {station} for {be_id}")
    layout = LAYOUTS[station]
    if list(field(data, "slot_layout", INTS)) != [layout.inputs, layout.outputs]:
        raise Unsupported(f"unrecognized {station} slot_layout")
    if {"tanks", "assembly_grid", "assembly_returns", "legacy_assembly_inputs", "work_duration"} & data.keys():
        raise Unsupported("mixed or already converted machine schema")
    if (field(data, "progress", INT, 0) or field(data, "work_fraction", DOUBLE, 0)
            or field(data, "paid_duration", INT, 0) or field(data, "paid_usage", LONG, 0)):
        raise Unsupported("finish the active recipe in the old build first")
    if "mass_recipe" in data:
        # The old load path parses a missing string as ResourceLocation.tryParse(""),
        # then writes "minecraft:" after a reload. It has no path and names no recipe.
        if station != "compressor" or field(data, "mass_recipe", STRING) not in ("", "minecraft:"):
            raise Unsupported("switch the compressor back to normal mode in the old build first")
        del data["mass_recipe"]
    if "magazine" in data:
        magazine = field(data, "magazine", COMPOUND)
        if station not in ("laser_cooler", "precision_assembler") or set(magazine) - {"loaded", "returns"}:
            raise Unsupported("unrecognized catalyst magazine")
        if "loaded" in magazine:
            check_stack(field(magazine, "loaded", COMPOUND), "loaded catalyst")
        if "returns" in magazine:
            for entry in entries(magazine, "returns"):
                check_stack(entry, "catalyst returns")
    items = inventory(data, "items", layout.old_size)
    pending = field(data, "pending_returns", INTS, ())
    if len(set(pending)) != len(pending) or any(slot < 0 or slot >= layout.inputs or slot not in items for slot in pending):
        raise Unsupported("unknown return slot")
    if station == "precision_assembler":
        data["assembly_grid"] = remap(items, 21, {i: i for i in range(21)})
        data["assembly_returns"] = ints(pending)
        data["pending_returns"] = ints([])
        data["slot_layout"] = ints([0, 1])
        # Output, catalyst, speed, capacity, spent shells. Stock expansion starts empty.
        data["items"] = remap(items, 6, {21: 0, 24: 1, 22: 2, 23: 3, 25: 4})
    else:
        data["items"] = remap(items, layout.new_size, {i: i for i in range(layout.old_size)})
    data["tanks"] = compounds([tank(data, alternatives) for alternatives in layout.tanks])
    if station != "cooling_tower_controller":
        data["id"] = Tag(STRING, "singulo:machine")


def fuel_cell(data):
    if {"hydrogen", "oxygen", "carry", "generation_fraction"} & data.keys():
        raise Unsupported("mixed or already converted fuel cell")
    for key, capacity in (("hydrogen", 16_000), ("oxygen", 8_000)):
        if key + "_droplets" not in data:
            raise Unsupported(f"missing {key} tank")
        data[key] = Tag(COMPOUND, tank(data, (key,), capacity))
    credit = field(data, "generation_fraction_units", INT)
    if not 0 <= credit < 135:
        raise Unsupported("unexpected fuel cell fractional credit")
    # SinguloEnergyStorage.saveGeneration omits an exact zero.
    if credit:
        data["generation_fraction"] = Tag(DOUBLE, credit / 135)
    del data["generation_fraction_units"]


def pump(data):
    if field(data, "nextOutlet", INT, 0) not in range(6):
        raise Unsupported("invalid pump outlet")
    if not 0 <= field(data, "closed", INT, 0) < 64:
        raise Unsupported("invalid closed outlet mask")
    for source, dest, kind, limit in (
        ("fabricPrepaidDropletCredit", "prepaidMilliFe", INT, 999),
        ("fabricDropletCredit", "tickCredit", INT, 2_099_999_998),
        ("fabricMovedDroplets", "movedThisTick", LONG, 2**63 - 1),
    ):
        if source not in data:
            continue
        if dest in data:
            raise Unsupported(f"conflicting pump credit {dest}")
        value = field(data, source, LONG)
        result = -1 if value == -1 and dest == "tickCredit" else divided(value, source, limit)
        data[dest] = Tag(kind, result)
        del data[source]


# These receivers clamp their stored FE on reload. Reject an unsupported charge
# before producing a save that would discard it.
CHARGE_LIMITS = {
    "smes_cell": 10_000_000, "smes_module": 2_000_000_000, "gravity_lift": 100_000, "food_printer": 20_000,
}


def translate(data, be_id, station=None):
    if not 0 <= field(data, "energy", INT, 0) <= CHARGE_LIMITS.get(be_id, 2**31 - 1):
        raise Unsupported("energy is outside the target machine's range")
    if be_id == "cable" and field(data, "pending_power", LONG, 0) < 0:
        raise Unsupported("negative pending cable energy")
    if be_id == "thermoelectric_generator" and not 0 <= field(data, "generation_fraction", DOUBLE, 0) < 1:
        raise Unsupported("invalid fractional generator energy")
    if be_id in MACHINE_IDS:
        processing(data, be_id, station)
    elif be_id in UNCHANGED_INVENTORIES:
        inventory(data, *UNCHANGED_INVENTORIES[be_id])
    elif be_id == "thermoelectric_generator" and "fabric_cold_source" in data:
        field(data, "fabric_cold_source", LONG)
        if "meltSource" in data:
            raise Unsupported("two thermal source positions")
        data["meltSource"] = data.pop("fabric_cold_source")
    elif be_id == "hydrogen_fuel_cell":
        fuel_cell(data)
    elif be_id == "fluid_pump":
        pump(data)
    elif be_id == "gravity_panel_receiver" and field(data, "SkyPendingFe", LONG, 0):
        raise Unsupported("wait for the gravity receiver to discharge in the old build")
    leftover = [k for k in data if k.endswith("_droplets")]
    if leftover:
        raise Unsupported(f"unrecognized droplet fields {leftover}")


def block_name(chunk, position):
    x, y, z = position
    for section in entries(chunk, "sections"):
        if field(section, "Y", NUMERIC) != y // 16:
            continue
        blocks = field(section, "block_states", COMPOUND)
        palette = entries(blocks, "palette")
        if not 1 <= len(palette) <= 4096:
            raise Unsupported("invalid block palette size")
        index = 0
        if len(palette) > 1:
            bits = max(4, (len(palette) - 1).bit_length())
            offset = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
            data = field(blocks, "data", LONGS)
            word, slot = divmod(offset, 64 // bits)
            if word >= len(data):
                raise Unsupported("missing block-state data")
            index = (data[word] >> (slot * bits)) & ((1 << bits) - 1)
            if index >= len(palette):
                raise Unsupported("invalid block palette index")
        return field(palette[index], "Name", STRING)
    raise Unsupported("missing block section")
