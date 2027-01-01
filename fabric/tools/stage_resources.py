"""Stage the first Fabric content slice from Singulo's existing generated assets."""
import json
import sys
from pathlib import Path
from android_part_data import ANDROID_ENCHANTMENT_TAGS, ANDROID_PART_LABELS, ANDROID_PARTS
from ruin_building_data import ORBITAL_ATTACK_ERROR
from ruin_building_data import RUIN_BLUEPRINTS, RUIN_BLOCKS, RUIN_RECIPES, FACILITY_BLOCKS, FACILITY_RECIPES, LAB_LOG_KEYS

source = Path(sys.argv[1]).resolve()
target = Path(sys.argv[2]).resolve()
orbital_items = ("program_card", "particle_focus_lens", "gravity_well_core", "regenerative_plating",
                 "jamming_signal_core", "tactical_composite")
field_nodes = ("android_work_console", "android_recipe_rack", "android_delivery_port")
items = ("work_location_card", "procedure_card", *orbital_items, "thermocouple_module", "basic_circuit", "basic_frame", "white_ceramic_composite",
         "unfired_ceramic", "steel_ingot", "steel_blend", "limestone_powder", "steel_plate",
         "ceramic_substrate", "unfired_teacup", "android_teacup", "carbon_dust", "zinc_dust",
         "zinc_ingot", "unfired_phosphor", "mass_pellet", "fluid_canister", "control_unit", "degraded_control_unit", "observation_log", "crystal_memory", "blank_data_card", "data_card_observation_log", "decoded_record", "raw_meteoric_iron", "meteoric_iron_ingot", "stardust", "meteor_compass", "magnetic_key", "overclock_chip", "capacity_upgrade_1", "superconducting_coil", "superconducting_wire", "empty_coolant_cartridge", "coolant_cartridge", "helium_cartridge", "bismuth_ingot", "security_drone_spawn_egg", "android_repair_kit", "drone_memory", "drone_memory_jet", "drone_memory_gravity", "void_dust", "pressure_crystal", *ANDROID_PARTS, *RUIN_BLUEPRINTS)
meteor_blocks = ("meteorite_crust", "meteoric_iron_chunk", "stardust_cluster", "meteorite_core")
block = "thermoelectric_generator"
machines = (block, "smes_cell", "smes_module", "kiln", "compressor", "peltier_cooler", "electrolyzer", "hydrogen_fuel_cell", "archive_terminal", "precision_assembler", "catalytic_reactor", "void_collector", "deep_sea_collector")
cables = ("copper_wire", "superconducting_cable", "topological_wire", "horizon_bus")
video_devices = ("camera_repeater", "video_cable", "camera_controller", "camera_monitor")
pipes = ("fluid_pipe", "vacuum_jacketed_pipe", "superfluid_conduit", "horizon_duct")
tower_parts = tuple("cooling_tower_" + name for name in ("base", "casing", "glass", "heat_exchange_core", "coolant_band", "rim", "grate"))
white_panels = ("white_panel", "white_light_panel", "white_panel_stairs", "white_panel_wall", "white_glass_panel", "white_star_glass_panel")
opaque_pair_slabs = ("white_panel_slab", "black_reinforced_panel_slab")
opaque_pair_items = ("black_reinforced_panel", *opaque_pair_slabs)
pressure_shell = ("pressure_hull", "pressure_glass", "welded_hatch")
gravity_blocks = ("zero_gravity_block", "gravity_panel_receiver")
blocks = (*field_nodes, "gravity_lift", *gravity_blocks, *white_panels, *opaque_pair_items, *machines, "food_printer", "cooling_tower_controller", *tower_parts, "bismuth_crystal_block", "glowing_bismuth_crystal", *cables, *pipes, "cover_frame", "fluid_pump", "cosmic_muon_collector", "compressed_block_1", "ruin_cache", "ruin_guard_dock", "sealed_container_1", *meteor_blocks, *RUIN_BLOCKS, *FACILITY_BLOCKS)
blocks += ("status_lamp", "compressed_metal_block_1")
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


def model_ref(ref):
    if not ref.startswith("singulo:"):
        return
    key = assets / "models" / (ref.split(":", 1)[1] + ".json")
    if key in copied_models:
        return
    copied_models.add(key)
    model = read(key)
    copy(key)
    model_ref(model.get("parent", ""))
    for override in model.get("overrides", []):
        model_ref(override["model"])
    for texture in set(model.get("textures", {}).values()):
        if texture.startswith("singulo:"):
            copy(assets / "textures" / (texture.split(":", 1)[1] + ".png"))


def model_refs(obj):
    if isinstance(obj, dict):
        if "model" in obj:
            model_ref(obj["model"])
        for child in obj.values():
            model_refs(child)
    elif isinstance(obj, list):
        for child in obj:
            model_refs(child)


isolated_quantum_items = ("quantum_data_fragment", "data_card_quantum_fragment", "entangled_element", "quantum_key",
                          "cold_atoms", "cold_atom_trap", "degraded_cold_atom_trap", "muon_catalyst", "spent_muon_catalyst",
                          "bose_condensate_catalyst", "spent_bose_condensate_catalyst")
isolated_quantum_machines = ("entanglement_synthesizer", "laser_cooler")
isolated_echo_items = ("echo_projector", "sentinel_core", "awakening_echo_core", "echo_chapter")
copied_models = set()
for name in (*items, *blocks):
    model_ref(f"singulo:item/{name}")
for name in blocks:
    path = assets / "blockstates" / f"{name}.json"
    state = read(path)
    if name in (*field_nodes, *machines, "cooling_tower_controller", "cosmic_muon_collector"):
        # Time-field boosts are not part of the current Fabric build.
        state["multipart"] = [part for part in state["multipart"] if "boosted" not in part["when"]]
    elif name in (*cables, *pipes):
        # Opaque/glass inlay rendering is separate from the functional frame port.
        for part in state["multipart"]:
            if "cover" in part.get("when", {}):
                part["when"]["cover"] = "frame"
    model_refs(state)
    if name in (*white_panels, *opaque_pair_items, *FACILITY_BLOCKS, *gravity_blocks, "gravity_lift", "status_lamp"):
        copy(path)
    else:
        write(path, state)

for animation in ("idle", "warn"):
    copy(assets / "textures/block" / f"status_lamp_{animation}.png.mcmeta")

# The itemless mixed slab keeps only the genuine white and black states.
# Collapsar and translucent variants wait for their own material implementations.
opaque_mixed_state = assets / "blockstates/mixed_panel_slab.json"
opaque_mixed = read(opaque_mixed_state)
opaque_mixed["variants"] = {key: value for key, value in opaque_mixed["variants"].items()
                            if "collapsar" not in key}
model_refs(opaque_mixed)
write(opaque_mixed_state, opaque_mixed)
opaque_mixed_loot = data / "loot_table/blocks/mixed_panel_slab.json"
layer_loot = read(opaque_mixed_loot)
for pool in layer_loot["pools"]:
    for entry in pool["entries"]:
        entry["children"] = [child for child in entry["children"]
                             if child["name"] != "singulo:collapsar_reinforced_panel_slab"]
write(opaque_mixed_loot, layer_loot)

# Original visuals are useful to the isolated implementation, but do not activate recipes or registries.
for name in (*isolated_quantum_items, *isolated_quantum_machines):
    model_ref(f"singulo:item/{name}")
for name in isolated_quantum_machines:
    quantum_state = assets / "blockstates" / f"{name}.json"
    quantum_visuals = read(quantum_state)
    quantum_visuals["multipart"] = [part for part in quantum_visuals["multipart"] if "boosted" not in part.get("when", {})]
    model_refs(quantum_visuals)
    write(quantum_state, quantum_visuals)
    copy(assets / "textures/block" / f"{name}_front_on.png.mcmeta")

for name in isolated_echo_items:
    model_ref(f"singulo:item/{name}")
projector_state = assets / "blockstates/echo_projector.json"
model_refs(read(projector_state))
copy(projector_state)
guardian_state = assets / "blockstates/guardian_core.json"
model_refs(read(guardian_state))
copy(guardian_state)

# Asset selection is independent of registration. Some late items still require the isolated profile.
for name in ("gravity_boots", "muon_bundle", "exotic_matter", "fulgurite", "optical_lattice_substrate", "singularity_key", "gravity_field_stabilizer", "confinement_ring", "empty_black_hole_vessel", "nihonium", "nihonium_ingot", "nihonium_plate", "hawking_collector", "singularity_seed", "singularity_core", "hawking_condensate"):
    model_ref("singulo:item/" + name)
for part in ("lab_reactor_console", "ruin_relay", "bulkhead", "frame_drag_floor", "drag_brake", "reactor_core_controller", "reactor_shell", "reactor_gyro_drive", "reactor_stabilizer"):
    model_ref("singulo:item/" + part)
    state = assets / "blockstates" / (part + ".json")
    model_refs(read(state))
    copy(state)

for collector in ("void_collector", "deep_sea_collector"):
    copy(assets / "textures/block" / f"{collector}_front_on.png.mcmeta")

# The pressure materials have no original crafting recipe or standalone worldgen.
for part in pressure_shell:
    model_ref("singulo:item/" + part)
    state = assets / "blockstates" / f"{part}.json"
    model_refs(read(state))
    copy(state)
    copy(data / "loot_table/blocks" / f"{part}.json")

for tier in (2, 4):
    for kind in ("block", "item"):
        model_ref(f"singulo:{kind}/sealed_container_{tier}")
    copy(assets / f"blockstates/sealed_container_{tier}.json")
model_ref("singulo:item/fulgurite_block")
model_refs(read(assets / "blockstates/fulgurite_block.json"))
copy(assets / "blockstates/fulgurite_block.json")
copy(assets / "textures/models/armor/gravity_layer_1.png")

# Only the RC1 observation path. The root background is artwork, not a block registration.
for goal in ("root", "steel", "circuit", "archive", "ruin_observation", "records"):
    copy(data / "advancement" / f"{goal}.json")
copy(assets / "textures/block/degenerate_furnace_frame.png")

# Handbook index from v0.30.1 (802e9837). It remains a client asset.
tools = Path(__file__).parent
handbook_lang = json.loads((tools / "handbook_lang.json").read_text(encoding="utf-8"))
model_ref("singulo:item/handbook")
# Guide art only. None of these is an obtainable Fabric item.
for illustration in ("holo_projector", "multiblock_port", "explorer_compass"):
    model_ref(f"singulo:item/{illustration}")
copy(data / "recipe/crafting/handbook.json")
copy(assets / "guide/advancements.json")
(target / assets / "guide/chapters.json").write_bytes((tools / "handbook_chapters.json").read_bytes())
(target / assets / "supporters.json").write_bytes((source.parents[1] / "main/resources" / assets / "supporters.json").read_bytes())

# RC2 power and cooling branch off the existing circuit advancement.
for goal in ("thermo", "compressor", "tower"):
    copy(data / "advancement" / f"{goal}.json")

station_module_lang = json.loads(Path(__file__).with_name("station_module_lang.json").read_text(encoding="utf-8"))
food_labels = json.loads(Path(__file__).with_name("food_resources.json").read_text(encoding="utf-8"))
camera_labels = json.loads(Path(__file__).with_name("camera_resources.json").read_text(encoding="utf-8"))
soundproof_resources = json.loads(Path(__file__).with_name("soundproof_resources.json").read_text(encoding="utf-8"))
# RC1 80836c95 texts absent from the older generated snapshot.
catalyst_times = {
    "ja_jp": ("残り寿命　%s", "%s tick"),
    "en_us": ("Remaining lifetime · %s", "%s tick(s)"),
    "ko_kr": ("남은 수명　%s", "%s틱"),
    "zh_cn": ("剩余寿命　%s", "%s tick"),
    "zh_tw": ("剩餘壽命　%s", "%s tick"),
}
for locale in ("en_us", "ja_jp", "ko_kr", "zh_cn", "zh_tw"):
    filename = assets / "lang" / f"{locale}.json"
    orbital_keys = {key for key in read(filename) if key.startswith(("tooltip.singulo.program_card.",
                    "program.singulo.error", "gui.singulo.status_lamp.", "message.singulo.status_lamp."))}
    lift_keys = {key for key in read(filename) if key.startswith("gui.singulo.gravity_lift.")}
    names = lift_keys | {"gui.singulo.status.off"} | {f"item.singulo.{item}" for item in items} | {f"block.singulo.{name}" for name in (*blocks, *isolated_quantum_machines)} | {f"item.singulo.{item}" for item in isolated_quantum_items} | { "itemGroup.singulo", "item.singulo.blueprint.hint", "gui.singulo.energy", "gui.singulo.energy_rate",
        "tooltip.singulo.overclock_rates", "tooltip.singulo.uses", "tooltip.singulo.repairs", "gui.singulo.shift_detail", "gui.singulo.status.running", "gui.singulo.status.idle", "tooltip.singulo.cable_rate",
        "tooltip.singulo.fluid_pipe.capacity", "tooltip.singulo.fluid_pipe.unlimited",
        "fluid_type.singulo.hydrogen", "fluid_type.singulo.oxygen", "fluid_type.singulo.liquid_nitrogen", "fluid_type.singulo.liquid_helium", "fluid_type.singulo.helium", "gui.singulo.reactor.state.unformed", "gui.singulo.mass_buffer", "gui.singulo.mode.normal", "gui.singulo.mode.mass", "gui.singulo.mode.hint",
        "gui.singulo.status.no_power", "gui.singulo.status.output_full", "gui.singulo.generator_slots.water", "gui.singulo.cache.sealed", "tooltip.singulo.stage", "tooltip.singulo.creative_only", "stage.singulo.1", "stage.singulo.2", "stage.singulo.3", "stage.singulo.4", "tooltip.singulo.worn_out", "tooltip.singulo.beyond_repair",
        "message.singulo.records_complete", "message.singulo.record_read", *ANDROID_PART_LABELS, *LAB_LOG_KEYS,
        "entity.singulo.security_drone", "entity.singulo.horizon_bolt", "entity.singulo.android_laser",
        *(f"item.singulo.android_memory_{kind}" for kind in ("blade", "saber", "whip")),
        "block.singulo.food_printer", "desc.singulo.food_printer",
        "block.singulo.ruin_android_fabricator", "block.singulo.android_station",
        "message.singulo.android_station.inserted", "message.singulo.android_station.full",
        "gui.singulo.android_station.mode.0", "gui.singulo.android_station.mode.1", "gui.singulo.android_station.mode.2",
        "gui.singulo.android_station.follow_only", "gui.singulo.android_station.escort", "gui.singulo.android_station.recall",
        "gui.singulo.android_station.locked", "item.singulo.shield_permit", "stage.singulo.5",
        *(f"gui.singulo.android_station.status.{n}" for n in (0, 1, 2, 3, 4, 5, 6, 8, 9, 10, 11, 12, 13)),
        "gui.singulo.android_station.status.waiting",
        "entity.singulo.blade_android", "gui.singulo.android.nickname.blade",
        "entity.singulo.saber_android", "gui.singulo.android.nickname.saber",
        "entity.singulo.whip_android", "gui.singulo.android.nickname.whip", "entity.singulo.android_crescent",
        *(f"subtitles.singulo.android.{cue}" for cue in ("power_down", "charge_start", "charged", "blade_cast")), "subtitles.singulo.security_drone.sputter",
        "subtitles.singulo.horizon_warden.bolt_hit", "death.attack.singulo.tidal", "death.attack.singulo.tidal.player",
    }
    names.update({"gui.singulo.make_free.on", "gui.singulo.make_free.off"})
    names.update({"gui.singulo.catalyst.loaded", "gui.singulo.catalyst.loaded_hint", "gui.singulo.catalyst.eject_hint",
                  "gui.singulo.slot.catalyst", "tooltip.singulo.seconds", "tooltip.singulo.minutes", "tooltip.singulo.min_sec"})
    names.update({"gui.singulo.power.on", "gui.singulo.power.off", "gui.singulo.reason.off"})
    names.update({"gui.singulo.empty_tank", "gui.singulo.fluid", "gui.singulo.reason.no_power"})
    names.update({"summary.singulo.compressor", "desc.singulo.compressor",
                  "howto.singulo.compressor", "tooltip.singulo.more"})
    names.update({"desc.singulo.handbook", "howto.singulo.handbook", "item.singulo.handbook",
                  "key.singulo.handbook_lookup", "key.categories.singulo", "message.singulo.welcome"})
    # Handbook row labels only. These names do not require registered blocks.
    names.update({"block.singulo.accelerator_controller", "block.singulo.quantum_heat_engine",
                  "block.singulo.blueprint_table", "block.singulo.construction_scanner",
                  "block.singulo.construction_station", "block.singulo.jet_forge_core"})
    names.update(key for key in read(filename) if key.startswith(("guide.singulo.", "gui.singulo.handbook.",
                                                                 "gui.singulo.supporters.", "advancement.singulo.")))
    names.update(key for key in read(filename) if key.startswith(("message.singulo.work_location.",
                 "tooltip.singulo.work_location.", "message.singulo.work_link.")))
    names.update({"gui.singulo.work_console.start", "gui.singulo.work_console.cancel",
                  "gui.singulo.recipe_encoder.kind.mine", "gui.singulo.recipe_encoder.encode"})
    names.update(orbital_keys - {"program.singulo.error.cannot_attack"})
    names.update(f"desc.singulo.{name}" for name in (*orbital_items, "status_lamp"))
    names.update({f"item.singulo.{name}" for name in isolated_echo_items} |
                 {"block.singulo.echo_projector", "block.singulo.guardian_core", "gui.singulo.boss.party",
                  "subtitles.singulo.guardian_core.awaken", "subtitles.singulo.vault.unseal",
                  "item.singulo.capacity_upgrade_1", "item.singulo.gravity_boots", "item.singulo.muon_bundle", "block.singulo.sealed_container_2", "block.singulo.sealed_container_4", "item.singulo.singularity_key", "item.singulo.void_dust", "item.singulo.gravity_field_stabilizer", "item.singulo.confinement_ring", "item.singulo.empty_black_hole_vessel", "item.singulo.nihonium", "item.singulo.nihonium_ingot", "item.singulo.nihonium_plate", "item.singulo.hawking_collector", "item.singulo.singularity_seed", "item.singulo.singularity_core", "item.singulo.hawking_condensate", "block.singulo.reactor_core_controller", "block.singulo.reactor_shell", "block.singulo.reactor_stabilizer", "block.singulo.reactor_gyro_drive", "desc.singulo.void_collector", "subtitles.singulo.void_collector.collect", "desc.singulo.deep_sea_collector", "subtitles.singulo.deep_sea_collector.collect",
                  "subtitles.singulo.gravity_boots.wall_jump", "block.singulo.fulgurite_block",
                  "block.singulo.bulkhead", "block.singulo.pressure_hull", "block.singulo.pressure_glass", "block.singulo.welded_hatch", "block.singulo.frame_drag_floor", "block.singulo.drag_brake", "block.singulo.ruin_relay", "entity.singulo.hull_repairer", "item.singulo.exotic_matter", "item.singulo.optical_lattice_substrate", "item.singulo.phase_sync_plate", "item.singulo.fulgurite", "subtitles.singulo.fulgurite.form"})
    names.update({"item.singulo.neutrino_scanner", "gauntlet.singulo.no_energy", "gauntlet.singulo.charged",
                  "message.singulo.neutrino_scan", "message.singulo.neutrino_hidden", "tooltip.singulo.scanner_tier",
                  "tooltip.singulo.energy", "gui.singulo.shift_detail"})
    write(filename, {"gui.singulo.catalyst.remaining": catalyst_times[locale][0], "tooltip.singulo.ticks": catalyst_times[locale][1],
                     "program.singulo.error.cannot_attack": ORBITAL_ATTACK_ERROR[locale],
                     "block.singulo.soundproof_panel": soundproof_resources["name"][locale], **station_module_lang[locale], **camera_labels[locale], **food_labels[locale], **{key: value for key, value in read(filename).items() if key.startswith(("gui.singulo.food_printer.", "gui.singulo.select."))}, **{key: value for key, value in read(filename).items()
                     if key in names or key.startswith(("entity.singulo.echo_sentinel", "entity.singulo.ergosphere_leviathan", "subtitles.singulo.ergosphere_leviathan.", "subtitles.singulo.echo_projector.", "subtitles.singulo.echo_sentinel.", "gui.singulo.muon_collector.", "gui.singulo.device.muon.", "gui.singulo.guardian.", "gui.singulo.relay.", "gui.singulo.brake.", "message.singulo.void_collector.", "message.singulo.deep_sea_collector.",
                                                "item.singulo.shield_permit.", "gui.singulo.thermo.", "gui.singulo.smes.", "gui.singulo.charge.", "gui.singulo.device.pump.", "gui.singulo.sides.face.",
                                                "gui.singulo.sides.mode.", "message.singulo.fuel_cell.", "item.singulo.fluid_canister.", "tooltip.singulo.fluid_canister.", "direction.singulo.", "record.singulo.", "compass.singulo.meteor.", "message.singulo.sealed.", "subtitles.singulo.sealed_container.", "lab.singulo.reactor."))},
                     **handbook_lang[locale]})

# Keep the four exact authored Research manifests inert, with all original references.
# None of their worldgen entries can load until all actual neighborhoods and palette types are ported.
for label, original in (
    ("structure", data / "worldgen/structure/research_building.json"),
    ("structure_set", data / "worldgen/structure_set/research_building.json"),
    ("template_pool", data / "worldgen/template_pool/ruins/research_building.json"),
    ("biomes", data / "tags/worldgen/biome/has_structure/research_building.json"),
):
    inert = target / assets / "port_prerequisites" / f"research_{label}.json"
    inert.parent.mkdir(parents=True, exist_ok=True)
    inert.write_bytes((source / original).read_bytes())

# RC2 scanner boards. Preserve the complete ruin tag, allowing only missing registry entries
# to be absent in the normal profile. Optional entries still match if an isolated profile adds them.
model_ref("singulo:item/neutrino_scanner")
copy(data / "recipe/precision_assembler/neutrino_scanner.json")
for sensitivity in ("scanner_tier_2", "scanner_tier_3"):
    copy(data / f"tags/block/{sensitivity}.json")
ruin_tag = data / "tags/block/ruin_blocks.json"
ruin_targets = read(ruin_tag)
optional_targets = {"singulo:" + name for name in (
    "seal_console", "guardian_core", "echo_projector", "factory_line", "anomaly_emitter")}
ruin_targets["values"] = [{"id": value, "required": False} if value in optional_targets else value
                          for value in ruin_targets["values"]]
write(ruin_tag, ruin_targets)

# Fabric API supplies the common vanilla tags. Copy Singulo tags byte-for-byte
# now that every alternative in the carbon tag exists on this build.
for tag in ("limestone", "ceramic_flux", "carbon"):
    copy(data / "tags/item" / f"{tag}.json")
for tag in ("ingots/steel", "plates/steel", "ingots/bismuth"):
    copy(Path("data/c/tags/item") / f"{tag}.json")

for group, name in (
    ("crafting", block), ("crafting", "thermocouple_module"), ("crafting", "basic_frame"),
    ("crafting", "basic_circuit"), ("crafting", "smes_cell"), ("crafting", "capacity_upgrade_1"), ("crafting", "steel_blend"), ("crafting", "unfired_ceramic"),
    ("blasting", "steel_ingot"), ("blasting", "meteoric_iron_ingot"), ("smelting", "white_ceramic_composite"),
    ("crafting", "copper_wire"), ("crafting", "cover_frame"), ("crafting", "superconducting_cable"),
    ("crafting", "superconducting_cable_from_copper_wire"),
    ("crafting", "meteor_compass"), ("crafting", "limestone_powder"), ("crafting", "steel_plate_by_hand"),
    ("crafting", "fluid_pipe"), ("crafting", "vacuum_jacketed_pipe"), ("crafting", "fluid_pump"), ("crafting", "peltier_cooler"), ("peltier_cooler", "ice_from_peltier"),
    ("crafting", "archive_terminal"), ("archive_terminal", "restore_degraded_control_unit"),
    ("crafting", "blank_data_card"), ("archive_terminal", "data_card_observation_log"),
    ("archive_terminal", "restore_observation_log"), ("archive_terminal", "decoded_record"),
    ("crafting", "fluid_canister"), ("crafting", "hydrogen_fuel_cell"), ("crafting", "electrolyzer"), ("electrolyzer", "hydrogen"), ("kiln", "steel_ingot_from_oxygen"),
    ("crafting", "compressor"), ("crafting", "unfired_phosphor"),
    ("kiln", "zinc_ingot"), ("kiln", "glowstone_dust_from_phosphor"),
    ("crafting", "kiln"), ("crafting", "unfired_teacup"), ("smelting", "android_teacup"),
    ("kiln", "steel_ingot"), ("kiln", "white_ceramic_composite"), ("kiln", "ceramic_substrate"),
    ("kiln", "copper_ingot_from_copper_wire"), ("kiln", "android_teacup_from_kiln"),
):
    path = data / "recipe" / group / f"{name}.json"
    copy(path)

# Explicit allowlist: the other compressor recipes need mass, custom component
# predicates, fluids or later-stage materials which this slice does not provide.
dry_compressor = (
    "carbon_dust", "zinc_dust", "steel_plate", "limestone_powder",
    "ice_from_snow", "packed_ice_from_ice", "blue_ice_from_packed_ice",
    "gravel_from_cobblestone", "sand_from_gravel", "sand_from_sandstone",
    *(f"{metal}_nugget_from_{equipment}_{kind}"
      for metal, equipment in (("iron", "iron"), ("gold", "golden"))
      for kind in ("axe", "boots", "chestplate", "helmet", "hoe", "leggings", "pickaxe", "shovel", "sword")),
)
for name in dry_compressor:
    path = data / "recipe/compressor" / f"{name}.json"
    recipe = read(path)
    if recipe["station"] != "compressor" or recipe.get("stage", 1) != 1:
        raise ValueError(f"Not a stage-one compressor recipe: {path}")
    copy(path)

copy(data / "tags/item/metal_core.json")
for name in ("compressed_block_1", "compressed_metal_block_1", "mass_pellet"):
    copy(data / "recipe/compressor" / f"{name}.json")
copy(data / "mass_values/default.json")

for name in white_panels:
    copy(data / "recipe/crafting" / f"{name}.json")
for name in opaque_pair_items:
    copy(data / "recipe/crafting" / f"{name}.json")
for name in ("white_panel_stairs", "white_panel_wall", *opaque_pair_slabs):
    copy(data / "recipe/stonecutting" / f"{name}.json")

for filename in sorted(RUIN_RECIPES | FACILITY_RECIPES):
    copy(Path(filename))
copy(Path("data/c/tags/item/plates/steel.json"))

# Keep the original harvest and shape tag membership for the ported ruin blocks.
ruin_ids = {f"singulo:{name}" for name in ("status_lamp", *RUIN_BLOCKS, *FACILITY_BLOCKS, *meteor_blocks, *white_panels, *opaque_pair_items, "mixed_panel_slab", *pressure_shell, *gravity_blocks)}
for name, existing in (
    ("mineable/pickaxe", [*field_nodes, *machines, "fulgurite_block", "cooling_tower_controller", *tower_parts, "bismuth_crystal_block", "glowing_bismuth_crystal", "fluid_pump", "cosmic_muon_collector", "compressed_block_1", "compressed_metal_block_1", "sealed_container_1", "soundproof_panel", "security_camera", "panoramic_camera", "motion_camera", "android_station", "food_printer", "laser_cooler", "entanglement_synthesizer", "gravity_lift", *video_devices]),
    ("needs_iron_tool", ["compressed_block_1", "compressed_metal_block_1", "soundproof_panel", "security_camera", "panoramic_camera", "motion_camera", *video_devices]),
    ("needs_diamond_tool", []),
    ("slabs", []), ("stairs", []), ("walls", []),
):
    path = Path("data/minecraft/tags/block") / f"{name}.json"
    original = read(path)
    write(path, {"replace": False, "values": list(dict.fromkeys(
        [*(f"singulo:{block}" for block in existing), *(x for x in original["values"]
         if isinstance(x, str) and x in ruin_ids)]))})

slab_item_tag = Path("data/minecraft/tags/item/slabs.json")
write(slab_item_tag, {"replace": False, "values": [name for name in read(slab_item_tag)["values"]
                                                  if name in {f"singulo:{slab}" for slab in opaque_pair_slabs}]})
for name in (*blocks, "fulgurite_block"):
    copy(data / "loot_table/blocks" / f"{name}.json")
copy(data / "loot_table/ruins/observation_post.json")
copy(data / "loot_table/ruins/orbital_drop_pod.json")
copy(data / "loot_table/sealed/tier_1.json")
copy(assets / "textures/misc/white.png")
for texture in ("lab_machine_side", "lab_machine_top"):
    copy(assets / "textures/block" / f"{texture}.png")
copy(assets / "models/item/shield_permit.json")
copy(assets / "textures/item/shield_permit.png")
for suffix in ("", "_glow_1", "_glow_2", "_glow_3"):
    copy(assets / f"textures/entity/security_drone{suffix}.png")
for android in ("blade", "saber", "whip"):
    copy(assets / f"models/item/android_memory_{android}.json")
    copy(assets / f"textures/item/android_memory_{android}.png")
    for suffix in ("", "_glow"):
        copy(assets / f"textures/entity/{android}_android{suffix}.png")
copy(data / "damage_type/tidal.json")
copy(data / "loot_table/entities/facility_drone.json")
copy(data / "loot_table/entities/facility_android.json")
# Ruin fabricators are not obtainable inventory blocks.
dormant_loot = target / assets / "port_prerequisites/ruin_android_fabricator_loot.json"
dormant_loot.parent.mkdir(parents=True, exist_ok=True)
dormant_loot.write_bytes((source / data / "loot_table/blocks/ruin_android_fabricator.json").read_bytes())
copy(data / "recipe/crafting/food_printer.json")
for name in ("restore_degraded_cold_atom_trap", "cold_atoms", "bose_condensate_catalyst", "optical_lattice_substrate"):
    copy(data / "recipe/laser_cooler" / f"{name}.json")
# RC1 changes only the FE/t of these two 0.30.1 assembly boards.
for name in ("deep_sea_collector", "entanglement_synthesizer"):
    board = data / "recipe/precision_assembler" / f"{name}.json"
    recipe = json.loads((source / board).read_bytes())
    recipe["energy"] = 2_000
    write(board, recipe)
for name in ("archive_terminal/data_card_quantum_fragment", "entanglement_synthesizer/entangled_element"):
    copy(data / "recipe" / f"{name}.json")
copy(data / "loot_table/blocks/entanglement_synthesizer.json")
copy(data / "recipe/precision_assembler/quantum_key.json")
for name in ("phase_sync_plate", "ender_pearl_from_entanglement"):
    copy(data / "recipe/entanglement_synthesizer" / f"{name}.json")
model_ref("singulo:item/phase_sync_plate")
copy(data / "tags/item/muon_catalysts.json")
copy(data / "loot_table/blocks/laser_cooler.json")
for name in field_nodes:
    copy(assets / f"textures/block/{name}_front_on.png.mcmeta")
copy(data / "recipe/precision_assembler/android_work_console.json")
for name in (*field_nodes[1:], "procedure_card", "work_location_card"):
    copy(data / f"recipe/crafting/{name}.json")
copy(data / "loot_table/blocks/android_station.json")
copy(data / "recipe/precision_assembler/android_station.json")
# RC2 moves the two existing boards to stage 2. Its new stage-3 lift board
# lives in src/main/resources instead of the obsolete crafting recipe.
for name in gravity_blocks:
    board = data / "recipe/precision_assembler" / f"{name}.json"
    write(board, read(board) | {"stage": 2})
for file in ("blockstates/android_station.json", "models/block/android_station.json", "models/block/android_station_on.json",
             "models/item/android_station.json", "models/block/boost_overlay.json",
             "textures/block/android_station_front.png", "textures/block/android_station_front_on.png",
             "textures/block/android_station_front_on.png.mcmeta", "textures/block/android_station_top.png",
             "textures/block/android_station_top.png.mcmeta"):
    copy(assets / file)
for file in ("blockstates/ruin_android_fabricator.json", "models/block/ruin_android_fabricator.json",
             "models/item/ruin_android_fabricator.json",
             "textures/block/ruin_android_fabricator.png", "textures/block/ruin_android_fabricator_side.png",
             "textures/block/ruin_android_fabricator_top.png", "textures/block/ruin_android_fabricator_top.png.mcmeta"):
    copy(assets / file)
copy(data / "recipe/crafting/android_repair_kit.json")
for name in ANDROID_PARTS:
    copy(data / "recipe/precision_assembler" / f"{name}.json")
for name in ANDROID_ENCHANTMENT_TAGS:
    path = Path("data/minecraft/tags/item/enchantable") / f"{name}.json"
    original = json.loads((source.parent.parent / "main/resources" / path).read_bytes())
    available = {f"singulo:{part}" for part in ANDROID_PARTS}
    write(path, {"replace": False, "values": [value for value in original["values"] if value in available]})
copy(assets / "textures/block/ruin_guard_dock.png.mcmeta")
for name in ("bypasses_armor", "bypasses_shield"):
    path = Path("data/minecraft/tags/damage_type") / f"{name}.json"
    original = read(path)
    write(path, {"replace": False, "values": [x for x in original["values"] if x == "singulo:tidal"]})
sound_definitions = assets / "sounds.json"
sounds = {key: value for key, value in read(sound_definitions).items()
          if key.startswith(("sealed_container.", "echo_sentinel.", "echo_projector.")) or key in ("security_drone.sputter", "horizon_warden.bolt_hit", "android.power_down",
              "android.charge_start", "android.charged", "android.blade_cast", "guardian_core.awaken", "vault.unseal", "gravity_boots.wall_jump", "fulgurite.form", "void_collector.collect", "deep_sea_collector.collect", *("ergosphere_leviathan." + s for s in ("emerge", "hatchling", "burst", "roar", "swallow", "rise", "dive")))}
sounds.update(soundproof_resources["sounds"])
write(sound_definitions, sounds)
for key, value in sounds.items():
    for sound in value["sounds"]:
        name = sound if isinstance(sound, str) else sound["name"]
        if not name.startswith("singulo:") or key in soundproof_resources["sounds"]:
            continue
        path = assets / "sounds" / (name.split(":", 1)[1] + ".ogg")
        destination = target / path
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_bytes((source.parent.parent / "main/resources" / path).read_bytes())
for name in (*tower_parts, "cooling_tower_controller", "cooling_tower_coolant_band_from_packed_ice",
             "cooling_tower_heat_exchange_core_from_packed_ice", "precision_assembler", "empty_coolant_cartridge"):
    copy(data / "recipe/crafting" / f"{name}.json")
for name in ("liquid_nitrogen", "superconducting_coil", "superconducting_wire", "coolant_cartridge",
             "blaze_powder_cryo_milled", "bone_meal_cryo_milled", "string_cryo_milled", "liquid_helium", "helium_cartridge",
             "packed_ice_from_water", "obsidian_from_lava", "topological_wire", "topological_wire_from_superconducting_cable"):
    copy(data / "recipe/cryogenic_cooling_tower" / f"{name}.json")
copy(data / "recipe/compressor/helium.json")
copy(data / "tags/item/helium_bearing_stone.json")
for station, name in (
    ("catalytic_reactor", "muon_bundle_recycled"),
    ("crafting", "cosmic_muon_collector"), ("crafting", "catalytic_reactor"), ("catalytic_reactor", "copper_ingot_refined"), ("catalytic_reactor", "quartz_from_sand"), ("catalytic_reactor", "muon_catalyst"),
    ("kiln", "meteoric_iron_ingot_from_kiln"), ("kiln", "bismuth_crystal_block"), ("crafting", "glowing_bismuth_crystal"),
):
    copy(data / "recipe" / station / f"{name}.json")
for name in ("magnetic_key", "sealed_container_1", "confinement_ring", "empty_black_hole_vessel"):
    copy(data / "recipe/precision_assembler" / f"{name}.json")
for folder in ("worldgen/structure", "worldgen/structure_set", "tags/worldgen/biome/has_structure"):
    copy(data / folder / "meteor_crater.json")
    copy(data / folder / "observation_post.json")
    copy(data / folder / "orbital_drop_pod.json")
copy(data / "worldgen/template_pool/ruins/observation_post.json")
copy(data / "structure/ruins/observation_post.nbt")
path = data / "thermal/default.json"
thermal = read(path)
thermal["hot"] = [entry for entry in thermal["hot"] if not entry["block"].startswith("singulo:") or entry["block"] == "singulo:kiln"]
write(path, thermal)
