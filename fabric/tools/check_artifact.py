"""Check the exact remapped artifact without extracting it or running any binary."""
import hashlib
import io
import json
import sys
import zipfile
from pathlib import Path
from android_part_data import ANDROID_ENCHANTMENT_TAGS, ANDROID_PART_LABELS, ANDROID_PARTS
from ruin_building_data import RUIN_BLUEPRINTS, RUIN_BLOCKS, RUIN_RECIPES, FACILITY_BLOCKS, FACILITY_RECIPES, LAB_LOG_KEYS


def require(condition, message):
    if not condition:
        raise SystemExit(message)


require(len(sys.argv) == 2, "Expected one remapped Fabric jar")
path = Path(sys.argv[1])
with zipfile.ZipFile(path) as jar:
    require(jar.testzip() is None, "Corrupt resource in Fabric jar")
    names = set(jar.namelist())
    require(not any("/android/" + prefix in name for name in names
                    for prefix in ("AndroidFieldWorkGameTests",)),
            "Isolated field procedure leaked into the normal jar")
    require(not any("/fabric/FieldOrderParts" in name for name in names), "Workshop test supplier leaked into jar")
    mod = json.loads(jar.read("fabric.mod.json"))
    require(mod["id"] == "singulo" and mod["depends"]["minecraft"] == "=1.21.1",
            "Wrong mod ID or Minecraft target")
    require("alpha" in mod["version"] and
            path.name == f"Singulo-{mod['version']}-1.21.1-Fabric.jar",
            "Expected the Fabric experiment's versioned file name")
    require("META-INF/neoforge.mods.toml" not in names and not any(
        name.lower().endswith((".so", ".dll", ".dylib")) for name in names),
        "NeoForge metadata or native libraries leaked into the Fabric slice")
    require("fabric-gametest" not in mod["entrypoints"] and not any(
        name.endswith(("GameTests.class", "ObservationWorldgenProbe.class")) for name in names),
        "Test classes must stay out of the mod jar")
    require(not any(name.startswith(("io/github/genichimaruo/singulo/ruin/GravityRemnant",
                                     "io/github/genichimaruo/singulo/ruin/GravityDebris",
                                     "io/github/genichimaruo/singulo/ruin/Culture",
                                     "io/github/genichimaruo/singulo/fabric/CultureRestoration",
                                     "io/github/genichimaruo/singulo/fabric/CultureColdSupply"))
                    or name in {"data/singulo/loot_table/entities/gravity_remnant.json",
                                "data/singulo/loot_table/ruins/culture_facility.json"} for name in names),
            "The isolated culture encounter or its loot escaped into the normal jar")
    require("singulo.catalyst.gametest.mixins.json" not in names and not any(
        name.startswith("io/github/genichimaruo/singulo/fabric/CatalystDevice")
        or name.endswith("/StabilizerExplosionMixin.class") for name in names),
        "Isolated catalyst devices must stay out of the normal jar")
    require("singulo.accelerator.gametest.mixins.json" not in names and not any(
        name.endswith(("/AcceleratorBoardMixin.class", "/strange_matter_collector.json", "/strange_matter.json",
                       "/degenerate_precursor.json", "/nihonium_frame.json", "/nihonium_frame.png",
                       "/strangelet.json")) for name in names)
        and not any(b"block.singulo.strange_matter_collector" in jar.read(name)
                    or b"block.singulo.compressed_block_2" in jar.read(name)
                    or b"item.singulo.nihonium_frame" in jar.read(name) for name in names
                    if name.startswith("assets/singulo/lang/") and name.endswith(".json")),
        "Isolated accelerator containment escaped into the normal jar")
    require("data/singulo/recipe/precision_assembler/quantum_computing_module.json" not in names
            and "data/singulo/recipe/precision_assembler/laser_cooler.json" not in names
            and not any("/fabric/CompactorElectronics" in name for name in names),
            "Isolated controller supply chain escaped into the normal jar")
    require(not any("/fabric/DegenerateCompactor" in name
                    or "/fabric/CompactorShell" in name or "/fabric/ClientCompactorProbe" in name
                    or name in {"assets/singulo/models/item/degenerate_precursor.json",
                                "assets/singulo/textures/item/degenerate_precursor.png"}
                    or "/fabric/CompactorAssembly" in name
                    or name.startswith(("data/singulo/recipe/degenerate_compactor/",
                                        "data/singulo/recipe/precision_assembler/degenerate_compactor_",
                                        "data/singulo/recipe/compressor/compressed_block_2",
                                        "data/singulo/loot_table/blocks/degenerate_compactor_",
                                        "data/singulo/loot_table/blocks/compressed_block_2.",
                                        "assets/singulo/blockstates/degenerate_compactor_",
                                        "assets/singulo/blockstates/compressed_block_2.")) for name in names),
            "The test compactor or its parts escaped into the normal jar")
    for gated in ("compressed_block_3", "collapsar_lining", "compressed_metal_block_2", "degenerate_matter_shell"):
        require(not any(name.endswith("/" + gated + ".json") and name.startswith(
            ("data/singulo/recipe/", "data/singulo/loot_table/blocks/", "assets/singulo/blockstates/"))
            for name in names), f"Isolated compactor ingredient or product leaked: {gated}")
    require(names.isdisjoint({"assets/singulo/blockstates/singularity_encapsulator.json",
                              "data/singulo/loot_table/blocks/singularity_encapsulator.json"}) and not any(
        name.endswith("/" + part + ".json") and name.startswith("assets/singulo/models/item/")
        for name in names for part in ("collapsar_billet", "time_crystal_module", "degenerate_nucleus")),
        "Isolated encapsulator assets escaped into the normal jar")
    require(not any("/fabric/JetForge" in name or "/fabric/ClientJetForgeProbe" in name
                    or "/client/JetForgeScreen" in name or name.endswith("/jet_forge_bay.nbt")
                    or name == "data/singulo/recipe/precision_assembler/collapsar_parallel_cassette.json"
                    or "collapsar_parallel_cassette" in name or name.endswith("/nuclear_pasta.png")
                    or name.startswith(("data/singulo/recipe/accretion_jet_forge/", "assets/singulo/blockstates/jet_forge_"))
                    for name in names), "Isolated accretion jet forge leaked into the normal jar")
    # The existing Handbook illustration uses the model and texture, never the blockstate or board.
    require(names.isdisjoint({"data/singulo/recipe/crafting/multiblock_port.json",
                              "data/singulo/recipe/crafting/monopole_upgrade.json",
                              "assets/singulo/models/item/monopole_upgrade.json",
                              "assets/singulo/textures/item/monopole_upgrade.png",
                              "data/singulo/loot_table/blocks/multiblock_port.json",
                              "assets/singulo/blockstates/multiblock_port.json"}),
            "Test accelerator port data escaped into the normal jar")
    require("data/c/tags/item/ingots/zinc.json" not in names and not any(
        name.startswith(("data/singulo/recipe/particle_accelerator/", "data/singulo/recipe/crafting/accelerator_",
                         "data/singulo/loot_table/blocks/accelerator_"))
        or name.startswith("assets/singulo/blockstates/accelerator_")
        or name.endswith("/accelerator_bay.nbt") or "/fabric/Accelerator" in name
        or "/fabric/ClientAcceleratorProbe" in name or "/fabric/ClientLaserCoolerProbe" in name
        or "/client/AcceleratorScreen" in name for name in names),
        "The isolated accelerator or its test assets escaped into the normal jar")
    require(not any(name.endswith(("/jet_collector.json", "/jet_collector.png")) for name in names)
            and not any(b".singulo.jet_collector" in jar.read(name) for name in names
                        if name.startswith("assets/singulo/lang/") and name.endswith(".json")),
            "Isolated Penrose jet collector recipe, model, texture or translation leaked into the normal jar")
    require("data/singulo/loot_table/sealed/tier_4.json" not in names
            and "singulo.lamp.gametest.mixins.json" not in names
            and not any(name.endswith(("/RuinLampItemMixin.class", "/SinguloBlockItem.class",
                                       "/DimensionalPocketItem.class", "/SealedRecordItem.class")) for name in names),
            "Isolated tier-four rewards or item adapter escaped the GameTest profile")
    require(not any(name.endswith(("/FactoryMonitorBlock.class", "/FactoryMonitorBlockEntity.class",
                                   "/FactoryMonitor.class", "/ThermoelectricReport.class",
                                   "/MachineReport.class", "/MachineReports.class",
                                   "/sunken_reactor_antechamber.nbt")) for name in names),
            "Isolated factory monitor or raw antechamber fixture leaked into the normal jar")
    require("singulo.charge.gametest.mixins.json" not in names and not any(
        name.endswith(("/PlacedChargeTerrain.class", "/PlacedChargeDropMixin.class",
                       "/PlacedChargeFixtureBlock.class", "/PlacedChargeFixtureEntity.class",
                       "/PlacedChargeGameTestRegistration.class", "/PlacedChargeTerrainDriver.class"))
        or "/PlacedChargeTerrain$" in name or "/PlacedChargeFixtureBlock$" in name or "/PlacedChargeFixtureEntity$" in name for name in names),
        "Isolated placed-charge terrain and drop suppression must stay out of the mod jar")
    require(not any(name.endswith("/CameraTransportGameTestRegistration.class") for name in names),
            "Camera integration fixtures must stay out of the production JAR")
    # Check nested classes too. Client capture and display trials have no normal render entrypoint.
    probe_root = Path(__file__).resolve().parents[1] / "src/clientprobe/java"
    probe_types = {source.relative_to(probe_root).with_suffix("").as_posix()
                   for source in probe_root.rglob("*.java")}
    require("io/github/genichimaruo/singulo/client/DirectionalTerrainCapture" in probe_types,
            "Missing client probe source inventory")
    leaked = {name for name in names if name.endswith(".class")
              and (name[:-6].split("$", 1)[0] in probe_types
                   or name[:-6].split("$", 1)[0].endswith(("GameTests", "GameTestRegistration")))}
    require(not leaked, f"Test or capture classes leaked into normal jar: {sorted(leaked)}")
    transport = "io/github/genichimaruo/singulo/camera/"
    for cls in ("CameraNetwork", "CameraRepeaterBlock", "CameraRepeaterBlockEntity", "VideoCableBlock",
                "CameraControlSession", "CameraViewSession", "CameraControllerBlock", "CameraControllerBlockEntity",
                "CameraMonitorBlock", "CameraMonitorBlockEntity", "MonitorCaptureSession", "MonitorSubscriptions",
                "CameraTransportWire", "CameraTransportServer", "CameraTransportNetworking", "CameraControllerRegistration"):
        require(transport + cls + ".class" in names, f"Missing video transport logic: {cls}")
    require(not names.intersection({f"{prefix}/{device}.json"
                                    for prefix in ("assets/singulo/blockstates", "data/singulo/recipe/crafting")
                                    for device in ("sky_panel_controller", "surveillance_server", "split_monitor", "portable_monitor")}),
            "Gated camera projection and advanced displays must not stage player-facing recipes")
    for kind in ("main", "client"):
        for target in mod["entrypoints"][kind]:
            require(target.replace(".", "/") + ".class" in names, f"Missing entrypoint {target}")
    entrypoints = {kind: [jar.read(target.replace(".", "/") + ".class") for target in mod["entrypoints"][kind]]
                   for kind in ("main", "client")}
    require(any((transport + "CameraTransportNetworking").encode() in entrypoint for entrypoint in entrypoints["main"])
            and any(b"CameraTransportClient" in entrypoint for entrypoint in entrypoints["client"]),
            "Camera transport codecs and client handlers must be bound on both sides")
    require(any((transport + "CameraControllerRegistration").encode() in entrypoint for entrypoint in entrypoints["main"]),
            "Missing directional controller/monitor registration")
    client_transport = "io/github/genichimaruo/singulo/fabric/client/CameraTransportClient.class"
    require(client_transport in names and (transport + "MonitorSubscriptions").encode() in jar.read(client_transport),
            "Monitor subscription transport is not connected")
    screen = "io/github/genichimaruo/singulo/client/CameraControlScreen"
    require(screen + ".class" in names and client_transport in names and screen.encode() in jar.read(client_transport),
            "The directional controller must open the authenticated stock screen")
    for cls in ("CameraRepeaterBlock", "VideoCableBlock"):
        require(any((transport + cls).encode() in entrypoint for entrypoint in entrypoints["main"]),
                f"Missing normal video block registration: {cls}")
    android = "io/github/genichimaruo/singulo/android/"
    station_binder = android + "OwnedAndroidStationMenus"
    station_entries = station_binder + "$Entries"
    # The station and ruin Androids share one lazy common registry.
    require(any(station_binder.encode() in data for data in entrypoints["main"])
            and station_binder + ".class" in names and station_entries + ".class" in names
            and station_entries.encode() in jar.read(station_binder + ".class"),
            "Missing runtime Android station binding")
    registry = jar.read(station_entries + ".class")
    require((android + "RuinAndroidRegistration").encode() in registry and b"registered" in registry
            and (android + "OwnedAndroidStationBlock").encode() in registry,
            "Missing runtime ruin Android common registration through the station binder")
    require(any(b"RuinAndroidRegistration" in data for data in entrypoints["client"]),
            "Missing runtime ruin Android client renderer registration")
    require(any(station_binder.encode() in data and b"OwnedAndroidStationScreen" in data
                for data in entrypoints["client"]), "Missing runtime Android station client screen binding")
    for target in mod["entrypoints"]["main"]:
        require(not any(token in jar.read(target.replace(".", "/") + ".class")
                        for token in (b"ShieldPermitItem",
                                      b"ConstructionScannerBlock", b"ConstructionBlueprintItem", b"ConstructionScannerMenu", b"BlueprintTableBlock", b"ConstructionStationBlock", b"EchoEncounter", b"GuardianCoreBlock", b"AvoidingStructure", b"HullRepairerEncounter", b"LeviathanEncounter", b"VesselAssembly", b"HawkingAssembly", b"PenroseIgnition")),
                "Isolated feature types must not be enabled in production")
    relay_binder = "io/github/genichimaruo/singulo/ruin/RuinRelayBlockEntity"
    require(any(relay_binder.encode() in entry for entry in entrypoints["main"])
            and relay_binder + ".class" in names, "Missing normal wired relay and bulkhead binding")
    require(not names.intersection({"data/singulo/loot_table/entities/echo_sentinel.json",
                                    "data/singulo/loot_table/entities/hull_repairer.json",
                                    "data/singulo/loot_table/sealed/tier_2.json",
                                    "data/singulo/loot_table/blocks/sealed_container_2.json",
                                    "data/singulo/loot_table/ruins/research_building.json",
                                    "data/singulo/structure/ruins/research_building.nbt",
                                    "data/singulo/worldgen/structure/research_building.json",
                                    "data/singulo/worldgen/structure_set/research_building.json",
                                    "data/singulo/worldgen/template_pool/ruins/research_building.json",
                                    "data/singulo/tags/worldgen/biome/has_structure/research_building.json"}),
            "Isolated Echo encounter rewards or incomplete research worldgen escaped their profile")
    recipes = {name for name in names if name.startswith("data/singulo/recipe/") and name.endswith(".json")}
    require(not names.intersection({"data/singulo/loot_table/blocks/reactor_shell.json",
                                    "data/singulo/loot_table/blocks/reactor_gyro_drive.json"}),
            "Isolated reactor drops escaped the GameTest profile")
    require(not recipes.intersection({f"data/singulo/recipe/{name}.json" for name in (
        "precision_assembler/reactor_core_controller", "precision_assembler/reactor_gyro_drive",
        "precision_assembler/reactor_stabilizer",
        "precision_assembler/time_crystal_incubator", "time_crystal_incubator/restore_degraded_time_crystal_seed",
        "precision_assembler/degenerate_nucleus_reconstructed", "precision_assembler/time_crystal_module",
        "time_crystal_incubator/time_crystal_catalyst", "precision_assembler/frost_module",
        "singularity_encapsulator/micro_black_hole_vessel", "precision_assembler/singularity_key",
        "precision_assembler/singularity_encapsulator", "singularity_encapsulator/collapsar_billet",
        "precision_assembler/laser_cooler",
        "precision_assembler/sealed_container_2", "precision_assembler/void_collector",
    )}), "Isolated late-machine recipes escaped their registry profile")
    require(RUIN_RECIPES <= recipes, f"Missing ruin recipes: {sorted(RUIN_RECIPES - recipes)}")
    require(not any(name.rsplit("/", 1)[-1] in {"ruin_relay.json", "bulkhead.json",
                                                       "artificial_sky_panel.json", "sky_panel_cable.json"}
                    for name in recipes), "Facility blocks or isolated sky panels gained premature recipes")
    vessel_recipes = {f"data/singulo/recipe/{name}.json" for name in (
        "cryogenic_cooling_tower/topological_wire", "cryogenic_cooling_tower/topological_wire_from_superconducting_cable",
        "precision_assembler/confinement_ring", "precision_assembler/empty_black_hole_vessel",
    )}
    require(vessel_recipes <= recipes, f"Missing empty vessel recipes: {sorted(vessel_recipes - recipes)}")
    handbook_recipe = "data/singulo/recipe/crafting/handbook.json"
    require(handbook_recipe in recipes, "Missing ordinary Handbook recipe")
    field_recipes = {f"data/singulo/recipe/{name}.json" for name in (
        "precision_assembler/android_work_console", "crafting/android_recipe_rack",
        "crafting/android_delivery_port", "crafting/procedure_card", "crafting/work_location_card")}
    expected_base_recipes = len(field_recipes) + 154 + len(ANDROID_PARTS) + len(vessel_recipes) + 1
    def rc2_digest(path):
        # Compare Git line endings for JSON checked out on Windows. PNGs must match byte for byte.
        data = jar.read(path)
        if path.endswith(".json"):
            data = data.replace(b"\r\n", b"\n")
        return hashlib.sha256(data).hexdigest()

    scanner_boards = {
        "neutrino_scanner": "eb0a2b81d9eb5600a668b8b2756fec924454f6515bc87f83ffc066525aec553d",
        "ore_extraction_module": "4306b9cf5dd334e6fcbbfade23d860de7cb51ff5a336b41a0bcbca8c9d061c55",
    }
    for item_id, sha in scanner_boards.items():
        board = f"data/singulo/recipe/precision_assembler/{item_id}.json"
        require(board in recipes and rc2_digest(board) == sha,
                f"Missing or changed RC2 board: {item_id}")
        require(all(f"assets/singulo/{kind}/item/{item_id}.{ext}" in names
                    for kind, ext in (("models", "json"), ("textures", "png"))), f"Missing {item_id} assets")
    for asset, sha in (
        ("assets/singulo/models/item/ore_extraction_module.json", "73bde640f3fac9e1af09125233db21c8565c1e910315edc219cfbd3c20c1f7cf"),
        ("assets/singulo/textures/item/ore_extraction_module.png", "6c9e7fb2f0115c923eb3b99fcc123c6b8d751f1204aea1d5030360f1867c238f"),
    ):
        require(rc2_digest(asset) == sha, f"Changed RC2 module asset: {asset}")
    require(not any(name.startswith("station_module_recipes/") for name in names)
            and not recipes.intersection({f"data/singulo/recipe/precision_assembler/{part}.json" for part in (
                "mining_speed_module", "wireless_power_module", "antigravity_module", "discard_filter_module",
                "mass_pellet_module", "neutrino_scanner_module_2", "neutrino_scanner_module_3")}),
            "An unrelated module recipe or GameTest resource leaked")
    require(any(b"NeutrinoScannerItem" in body and b"registerOreExtraction" in body for body in entrypoints["main"])
            and any(b"ScanPayload" in body and b"NeutrinoOverlay" in body for body in entrypoints["client"])
            and all("io/github/genichimaruo/singulo/" + cls + ".class" in names
                    for cls in ("item/NeutrinoScannerItem", "network/ScanPayload", "client/NeutrinoOverlay",
                                "construction/StationModuleItem")), "Scanner entrypoints or bindings missing")
    expected_base_recipes += len(scanner_boards)
    actual_base_recipes = len(recipes - RUIN_RECIPES)
    require(actual_base_recipes == expected_base_recipes,
            f"Base recipe count: found {actual_base_recipes}, expected {expected_base_recipes}")
    require({f"data/singulo/recipe/{entry}.json" for entry in (
        "cryogenic_cooling_tower/liquid_nitrogen", "cryogenic_cooling_tower/superconducting_coil",
        "cryogenic_cooling_tower/packed_ice_from_water", "cryogenic_cooling_tower/obsidian_from_lava",
        "crafting/capacity_upgrade_1", "crafting/cooling_tower_controller", "crafting/precision_assembler", "precision_assembler/sealed_container_1",
    )} <= recipes, "Missing original cold-chain progression")
    require({f"data/singulo/recipe/{entry}.json" for entry in (
        "crafting/catalytic_reactor", "catalytic_reactor/copper_ingot_refined", "catalytic_reactor/quartz_from_sand", "catalytic_reactor/muon_catalyst",
        "kiln/meteoric_iron_ingot_from_kiln", "kiln/bismuth_crystal_block", "crafting/glowing_bismuth_crystal",
    )} <= recipes, "Missing original reactor/kiln progression")
    require({f"data/singulo/recipe/precision_assembler/{name}.json" for name in ANDROID_PARTS} <= recipes,
            "Missing original Android or cargo-drone part recipes")
    require({"data/singulo/recipe/crafting/cosmic_muon_collector.json",
             "data/singulo/loot_table/blocks/cosmic_muon_collector.json",
             "assets/singulo/blockstates/cosmic_muon_collector.json"} <= names,
            "Missing normal-profile Cosmic Muon Collector content")
    food_ids = ("food_cartridge", "nutrient_bar", "printed_steak", "spiral_pasta", "honeycomb_cake", "fruit_gel_cube")
    food_assets = {f"assets/singulo/models/item/{item}.json" for item in food_ids}
    food_assets |= {f"assets/singulo/textures/item/{item}.png" for item in (*food_ids, "food_cartridge_paste")}
    food_assets |= {f"data/singulo/tags/item/food_paste/{kind}.json" for kind in ("protein", "carb", "sweet")}
    food_assets.add("data/singulo/recipe/crafting/food_cartridge.json")
    food_source = Path(__file__).resolve().parents[1] / "src/main/resources"
    require(all(asset in names and jar.read(asset) == (food_source / asset).read_bytes() for asset in food_assets),
            "Food item recipe, assets or ingredient tags are missing or altered")
    upstream = Path(__file__).resolve().parents[2] / "src/generated/resources"
    for part in ("FieldWorkshop", "FieldMiningGoal", "FieldLocationCard", "FieldMenu"):
        require(f"io/github/genichimaruo/singulo/android/{part}.class" in names, f"Missing workshop {part}")
    require("io/github/genichimaruo/singulo/client/FieldScreen.class" in names, "Missing workshop screen")
    for field_asset in field_recipes:
        require(field_asset in recipes and jar.read(field_asset) == (upstream / field_asset).read_bytes(), f"Changed workshop recipe {field_asset}")
    for part in ("android_recipe_rack", "android_work_console", "android_delivery_port"):
        for field_asset in (f"data/singulo/loot_table/blocks/{part}.json", f"assets/singulo/textures/block/{part}_front.png"):
            require(field_asset in names and jar.read(field_asset) == (upstream / field_asset).read_bytes(), f"Missing workshop asset {field_asset}")
    for locale in ("ja_jp", "en_us", "ko_kr", "zh_cn", "zh_tw"):
        field_asset = f"assets/singulo/lang/{locale}.json"
        lang = json.loads(jar.read(field_asset))
        raw = json.loads((upstream / field_asset).read_bytes())
        for key in ("block.singulo.android_work_console", "block.singulo.android_delivery_port",
                    "block.singulo.android_recipe_rack", "item.singulo.procedure_card", "item.singulo.work_location_card",
                    "gui.singulo.work_console.start", "gui.singulo.work_console.cancel",
                    "gui.singulo.recipe_encoder.kind.mine", "gui.singulo.recipe_encoder.encode"):
            require(lang.get(key) == raw[key], f"Incorrect {locale} workshop label {key}")
    for asset in ("data/singulo/tags/block/scanner_tier_2.json", "data/singulo/tags/block/scanner_tier_3.json",
                  "assets/singulo/models/item/neutrino_scanner.json", "assets/singulo/textures/item/neutrino_scanner.png"):
        require(jar.read(asset) == (upstream / asset).read_bytes(), f"Changed scanner resource: {asset}")
    ruin_tag = "data/singulo/tags/block/ruin_blocks.json"
    targets = json.loads((upstream / ruin_tag).read_bytes())
    optional = {"singulo:seal_console", "singulo:guardian_core", "singulo:echo_projector",
                "singulo:factory_line", "singulo:anomaly_emitter"}
    targets["values"] = [{"id": name, "required": False} if name in optional else name for name in targets["values"]]
    require(json.loads(jar.read(ruin_tag)) == targets, "Wrong scanner ruin targets")
    recycling = "data/singulo/recipe/catalytic_reactor/muon_bundle_recycled.json"
    require(recycling in recipes and jar.read(recycling) == (upstream / recycling).read_bytes(),
            "Missing or altered original spent muon catalyst recycling recipe")
    for metal_asset in ("data/singulo/recipe/compressor/compressed_metal_block_1.json", "data/singulo/tags/item/metal_core.json"):
        require(metal_asset in names and jar.read(metal_asset) == (upstream / metal_asset).read_bytes(), f"Missing original metal compression data: {metal_asset}")
    for entry in (handbook_recipe, "assets/singulo/models/item/handbook.json",
                  "assets/singulo/textures/item/handbook.png", "assets/singulo/guide/advancements.json"):
        require(jar.read(entry) == (upstream / entry).read_bytes(), f"Changed Handbook asset: {entry}")
    observation_goals = ("root", "steel", "circuit", "archive", "ruin_observation", "records")
    advancements = {f"data/singulo/advancement/{goal}.json" for goal in observation_goals}
    power_goals = ("thermo", "compressor", "tower")
    advancements.update(f"data/singulo/advancement/{goal}.json" for goal in power_goals)
    require({name for name in names if name.startswith("data/singulo/advancement/") and name.endswith(".json")} == advancements,
            "Unexpected or missing observation, power or cooling advancement")
    for entry in (*advancements, "assets/singulo/textures/block/degenerate_furnace_frame.png"):
        require(jar.read(entry) == (upstream / entry).read_bytes(), f"Changed advancement asset: {entry}")
    guide = jar.read("assets/singulo/guide/chapters.json")
    require(guide == Path(__file__).with_name("handbook_chapters.json").read_bytes(), "Wrong Handbook chapters")
    require(all("io/github/genichimaruo/singulo/" + entry + ".class" in names for entry in
                ("item/HandbookItem", "client/HandbookScreen", "fabric/client/HandbookKeys"))
            and not any("ClientHandbookProbe" in name for name in names), "Wrong Handbook runtime classes")
    handbook_lang = json.loads(Path(__file__).with_name("handbook_lang.json").read_bytes())
    handbook_keys = {"item.singulo.handbook", "message.singulo.welcome", "key.singulo.handbook_lookup",
                     "key.categories.singulo", "gui.singulo.handbook.title", "gui.singulo.handbook.search"}
    for chapter in json.loads(guide)["chapters"]:
        handbook_keys.add("guide.singulo." + chapter["id"])
        for page in chapter["pages"]:
            handbook_keys.update("guide.singulo." + page + suffix for suffix in (".title", ".body"))
    for part in ("confinement_ring", "empty_black_hole_vessel"):
        for asset in (f"assets/singulo/models/item/{part}.json", f"assets/singulo/textures/item/{part}.png"):
            require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                    f"Missing or changed empty vessel asset: {asset}")
    for machine in ("cooling_tower_controller", "cosmic_muon_collector"):
        asset = f"assets/singulo/blockstates/{machine}.json"
        original = json.loads((upstream / asset).read_bytes())
        base = [part for part in original["multipart"] if "boosted" not in part.get("when", {})]
        require(len(base) == 8 and json.loads(jar.read(asset)) == {"multipart": base},
                f"Wrong Fabric blockstate for {machine}: expected all original facing/lit models, without boost overlay")
    void_class = b"io/github/genichimaruo/singulo/fabric/VoidCollector"
    require(void_class.decode() + ".class" in names and any(void_class in code for code in entrypoints["main"]),
            "Missing normal Void Collector registration")
    require(not any(name.rsplit("/", 1)[-1] == "void_collector.json" for name in recipes),
            "Void Collector assembly is gated until its original ingredients are available")
    void_state = "assets/singulo/blockstates/void_collector.json"
    original_void_state = json.loads((upstream / void_state).read_bytes())
    original_void_state["multipart"] = [part for part in original_void_state["multipart"]
                                        if "boosted" not in part.get("when", {})]
    require(json.loads(jar.read(void_state)) == original_void_state,
            "Void Collector is missing original facing or operating states")
    for asset in ("assets/singulo/models/block/void_collector.json",
                  "assets/singulo/models/block/void_collector_on.json",
                  "assets/singulo/models/item/void_collector.json", "assets/singulo/models/item/void_dust.json",
                  "assets/singulo/textures/block/void_collector_front.png",
                  "assets/singulo/textures/block/void_collector_front_on.png",
                  "assets/singulo/textures/block/void_collector_front_on.png.mcmeta",
                  "assets/singulo/textures/item/void_dust.png", "data/singulo/loot_table/blocks/void_collector.json"):
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or altered original Void Collector resource: {asset}")
    collection = "void_collector.collect"
    sound_defs = "assets/singulo/sounds.json"
    require(json.loads(jar.read(sound_defs)).get(collection) == json.loads((upstream / sound_defs).read_bytes())[collection],
            "Missing or altered Void Collector sound event")
    sound = "assets/singulo/sounds/machine/void_collector_collect.ogg"
    require(sound in names and jar.read(sound) == (upstream.parent.parent / "main/resources" / sound).read_bytes(),
            "Missing or altered Void Collector audio")
    pickaxes = json.loads(jar.read("data/minecraft/tags/block/mineable/pickaxe.json"))["values"]
    require({"singulo:void_collector", "singulo:deep_sea_collector"} <= set(pickaxes),
            "Missing original environmental collector harvest tag")
    rc1_boards = {f"data/singulo/recipe/precision_assembler/{name}.json"
                  for name in ("deep_sea_collector", "entanglement_synthesizer")}
    for board in rc1_boards:
        expected = json.loads((upstream / board).read_bytes()) | {"energy": 2_000}
        require(board in recipes and json.loads(jar.read(board)) == expected, f"Missing or altered RC1 board: {board}")
    sea_state = "assets/singulo/blockstates/deep_sea_collector.json"
    original_sea_state = json.loads((upstream / sea_state).read_bytes())
    original_sea_state["multipart"] = [part for part in original_sea_state["multipart"]
                                       if "boosted" not in part.get("when", {})]
    require(json.loads(jar.read(sea_state)) == original_sea_state,
            "Deep-sea collector is missing original facing or operating states")
    for asset in ("assets/singulo/models/block/deep_sea_collector.json",
                  "assets/singulo/models/block/deep_sea_collector_on.json",
                  "assets/singulo/models/item/deep_sea_collector.json", "assets/singulo/models/item/pressure_crystal.json",
                  "assets/singulo/textures/block/deep_sea_collector_front.png",
                  "assets/singulo/textures/block/deep_sea_collector_front_on.png",
                  "assets/singulo/textures/block/deep_sea_collector_front_on.png.mcmeta",
                  "assets/singulo/textures/item/pressure_crystal.png",
                  "data/singulo/loot_table/blocks/deep_sea_collector.json"):
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or altered original deep-sea collector resource: {asset}")
    sea_sound = "deep_sea_collector.collect"
    require(json.loads(jar.read(sound_defs)).get(sea_sound) == json.loads((upstream / sound_defs).read_bytes())[sea_sound],
            "Missing or altered original deep-sea collector sound event")
    require(names.isdisjoint({"data/singulo/structure/deep_sea_column.nbt", "data/singulo/structure/pressure_chain.nbt"}),
            "Deep-sea testing tanks must not be included in the production jar")
    pressure_palette = b"io/github/genichimaruo/singulo/ruin/PressurePalette"
    require(pressure_palette.decode() + ".class" in names
            and all(any(pressure_palette in entry for entry in entrypoints[kind]) for kind in ("main", "client")),
            "Missing normal pressure material registry or client render layer")
    frame_drag_package = "io/github/genichimaruo/singulo/ruin/"
    frame_drag_classes = ("FrameDragPalette", "FrameDragFloorBlock", "DragBrakeBlock")
    require(all(frame_drag_package + cls + ".class" in names for cls in frame_drag_classes)
            and any((frame_drag_package + "FrameDragPalette").encode() in entry for entry in entrypoints["main"]),
            "Missing normal registration of the frame-drag ring blocks")
    frame_drag_assets = (
        "blockstates/frame_drag_floor.json", "blockstates/drag_brake.json",
        "models/block/frame_drag_floor.json", "models/block/frame_drag_floor_active.json",
        "models/block/drag_brake.json", "models/block/drag_brake_engaged.json",
        "models/item/frame_drag_floor.json", "models/item/drag_brake.json",
        "textures/block/frame_drag_floor.png", "textures/block/frame_drag_floor_active.png",
        "textures/block/frame_drag_floor_side.png", "textures/block/drag_brake_side.png",
        "textures/block/drag_brake_side_engaged.png", "textures/block/drag_brake_top.png",
    )
    for suffix in frame_drag_assets:
        asset = f"assets/singulo/{suffix}"
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or altered original frame-drag resource: {asset}")
    require(not any(name.rsplit("/", 1)[-1] in {"frame_drag_floor.json", "drag_brake.json"} for name in recipes),
            "Frame-drag ruin blocks must not gain recipes")
    sky_package = "io/github/genichimaruo/singulo/sky/"
    require(any((sky_package + "ArtificialSkyBlocks").encode() in entry for entry in entrypoints["main"])
            and b"registerGravity" in jar.read(sky_package + "ArtificialSkyBlocks.class"),
            "Missing normal gravity panel registration")
    gravity_boards = set()
    for device in ("zero_gravity_block", "gravity_panel_receiver"):
        board = f"data/singulo/recipe/precision_assembler/{device}.json"
        gravity_boards.add(board)
        require(board in recipes, f"Missing RC2 board: {board}")
        for asset in (f"data/singulo/loot_table/blocks/{device}.json",
                      f"assets/singulo/blockstates/{device}.json",
                      f"assets/singulo/models/item/{device}.json"):
            require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                    f"Missing or altered original gravity resource: {asset}")
    lift = "data/singulo/recipe/precision_assembler/gravity_lift.json"
    require("data/singulo/recipe/crafting/gravity_lift.json" not in names,
            "Obsolete workbench recipe for Gravity Lift")
    # RC2 tools/infra_content.py keeps the old ingredients, centered on the 5x5 board.
    old = json.loads((upstream / "data/singulo/recipe/crafting/gravity_lift.json").read_bytes())
    expected = {"type": "singulo:machine", "station": "precision_assembler", "stage": 3,
                "time": 160, "energy": 2_000, "result": old["result"],
                "shape": ["     ", " ABA ", " CDC ", " EFE ", "     "],
                "ingredients": [{"ingredient": old["key"][key], "count": count}
                                for key, count in zip("GZCESB", (2, 1, 2, 1, 2, 1))]}
    require(lift in recipes and json.loads(jar.read(lift)) == expected, "Missing or altered RC2 Gravity Lift board")
    for asset in ("data/singulo/loot_table/blocks/gravity_lift.json",
                  "assets/singulo/blockstates/gravity_lift.json", "assets/singulo/models/item/gravity_lift.json"):
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or altered original Gravity Lift resource: {asset}")
    for device in ("ruin_relay", "bulkhead"):
        for kind in ("blockstates", "models/item"):
            asset = f"assets/singulo/{kind}/{device}.json"
            require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                    f"Missing or altered original facility resource: {asset}")
    pressure_blocks = ("pressure_hull", "pressure_glass", "welded_hatch")
    require(not names.intersection({f"data/singulo/{kind}/{site}.json"
                                    for kind in ("worldgen/structure", "worldgen/structure_set", "worldgen/template_pool/ruins")
                                    for site in ("sunken_reactor", "final_lab")}),
            "Pressure materials must not enable incomplete facility worldgen")
    for block in pressure_blocks:
        for pattern in ("assets/singulo/blockstates/{}.json", "assets/singulo/models/block/{}.json",
                        "assets/singulo/models/item/{}.json", "assets/singulo/textures/block/{}.png",
                        "data/singulo/loot_table/blocks/{}.json"):
            asset = pattern.format(block)
            require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                    f"Missing or altered original pressure material: {asset}")
    require(not any(name.rsplit("/", 1)[-1] in {f"{block}.json" for block in pressure_blocks}
                    for name in recipes), "Pressure materials must not gain recipes")
    for tag, expected in (("mineable/pickaxe", pressure_blocks), ("needs_iron_tool", pressure_blocks[:2]),
                          ("needs_diamond_tool", pressure_blocks[2:])):
        asset = f"data/minecraft/tags/block/{tag}.json"
        in_jar = set(json.loads(jar.read(asset))["values"])
        scoped = {f"singulo:{name}" for name in pressure_blocks}
        require(in_jar & scoped == {f"singulo:{name}" for name in expected},
                f"Wrong pressure material tags: {tag}")
    for asset in ("data/singulo/recipe/laser_cooler/restore_degraded_cold_atom_trap.json",
                  "data/singulo/recipe/laser_cooler/cold_atoms.json",
                  "data/singulo/recipe/laser_cooler/bose_condensate_catalyst.json",
                  "data/singulo/tags/item/muon_catalysts.json", "data/singulo/loot_table/blocks/laser_cooler.json"):
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or altered normal-profile laser cooling resource: {asset}")
    for asset in ("recipe/archive_terminal/data_card_quantum_fragment.json",
                  "recipe/precision_assembler/quantum_key.json",
                  "recipe/entanglement_synthesizer/entangled_element.json",
                  "recipe/entanglement_synthesizer/phase_sync_plate.json",
                  "recipe/entanglement_synthesizer/ender_pearl_from_entanglement.json",
                  "recipe/laser_cooler/optical_lattice_substrate.json",
                  "loot_table/blocks/entanglement_synthesizer.json"):
        asset = f"data/singulo/{asset}"
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or altered normal entanglement resource: {asset}")
    food_printer_recipe = "data/singulo/recipe/crafting/food_printer.json"
    require(food_printer_recipe in recipes and jar.read(food_printer_recipe) == (upstream / food_printer_recipe).read_bytes(),
            "Missing or altered original food printer crafting recipe")
    food_labels = json.loads(Path(__file__).with_name("food_resources.json").read_text(encoding="utf-8"))
    for locale, expected in food_labels.items():
        lang = json.loads(jar.read(f"assets/singulo/lang/{locale}.json"))
        require(all(lang.get(key) == value for key, value in expected.items()), f"Missing original food labels in {locale}")
    for asset in ("data/singulo/recipe/compressor/helium.json",
                  "data/singulo/recipe/cryogenic_cooling_tower/liquid_helium.json",
                  "data/singulo/tags/item/helium_bearing_stone.json"):
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or modified normal-profile helium resource: {asset}")
    fulgurite_drop = "data/singulo/loot_table/blocks/fulgurite_block.json"
    require(fulgurite_drop in names and jar.read(fulgurite_drop) == (upstream / fulgurite_drop).read_bytes()
            and "singulo:fulgurite_block" in json.loads(
                jar.read("data/minecraft/tags/block/mineable/pickaxe.json"))["values"]
            and any(b"Fulgurite" in jar.read(target.replace(".", "/") + ".class")
                    for target in mod["entrypoints"]["main"]),
            "Normal Fabric initialization or original Fulgurite harvest data is missing")
    vacuum_recipe = "data/singulo/recipe/crafting/vacuum_jacketed_pipe.json"
    require(vacuum_recipe in names and jar.read(vacuum_recipe) == (upstream / vacuum_recipe).read_bytes(),
            "The original vacuum-jacketed pipe crafting recipe is missing or modified")
    smes_recipe = "data/singulo/recipe/crafting/smes_cell.json"
    require(smes_recipe in names and jar.read(smes_recipe) == (upstream / smes_recipe).read_bytes(),
            "The original SMES Cell crafting recipe is missing or modified")
    for recipe in ("blaze_powder_cryo_milled", "bone_meal_cryo_milled", "string_cryo_milled"):
        asset = f"data/singulo/recipe/cryogenic_cooling_tower/{recipe}.json"
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or modified original cryogenic milling recipe: {asset}")
    for asset in ("data/singulo/recipe/cryogenic_cooling_tower/superconducting_wire.json",
                  "data/singulo/recipe/crafting/superconducting_cable.json",
                  "data/singulo/recipe/crafting/superconducting_cable_from_copper_wire.json",
                  "assets/singulo/models/item/superconducting_wire.json",
                  "assets/singulo/textures/item/superconducting_wire.png"):
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or modified original superconducting cable resource: {asset}")
    for cartridge in ("empty_coolant_cartridge", "coolant_cartridge", "helium_cartridge"):
        group = "crafting" if cartridge.startswith("empty_") else "cryogenic_cooling_tower"
        for asset in (f"data/singulo/recipe/{group}/{cartridge}.json",
                      f"assets/singulo/models/item/{cartridge}.json",
                      f"assets/singulo/textures/item/{cartridge}.png"):
            require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                    f"Missing or modified original coolant cartridge resource: {asset}")
    for label, original in (
        ("structure", "worldgen/structure"), ("structure_set", "worldgen/structure_set"),
        ("template_pool", "worldgen/template_pool/ruins"), ("biomes", "tags/worldgen/biome/has_structure"),
    ):
        inert = f"assets/singulo/port_prerequisites/research_{label}.json"
        source = upstream / "data/singulo" / original / "research_building.json"
        require(jar.read(inert) == source.read_bytes(), f"Original Research manifest changed: {label}")
    avoidance = json.loads(jar.read("assets/singulo/port_prerequisites/research_structure.json"))["avoid"]
    require([(entry["set"], entry["chunk_count"]) for entry in avoidance] == [
        ("minecraft:ancient_cities", 12), ("minecraft:trial_chambers", 12),
        ("singulo:sunken_reactor", 10), ("singulo:final_lab", 10), ("singulo:hangar", 10),
        ("singulo:android_lab", 10), ("singulo:culture_facility", 10),
    ], "Original Research avoidance list was edited or shortened")
    for name in ("white_panel", "white_light_panel", "white_panel_stairs", "white_panel_wall", "white_glass_panel", "white_star_glass_panel"):
        for template in (
            "assets/singulo/blockstates/{}.json", "assets/singulo/models/item/{}.json",
            "data/singulo/loot_table/blocks/{}.json", "data/singulo/recipe/crafting/{}.json",
        ):
            asset = template.format(name)
            require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                    f"Missing or changed original white panel resource: {asset}")
    require(not names.intersection({f"{prefix}/{block}.json"
                                    for prefix in ("assets/singulo/blockstates", "data/singulo/recipe/crafting",
                                                   "data/singulo/recipe/stonecutting")
                                    for block in ("white_glass_panel_slab", "black_reinforced_glass_slab",
                                                  "collapsar_reinforced_panel_slab", "mixed_panel_glass_slab",
                                                  "mixed_glass_slab", "mixed_collapsar_glass_slab")}),
            "Unimplemented mixed glass or Collapsar slab escaped the readiness gate")
    stock_slabs = ("white_panel_slab", "black_reinforced_panel_slab")
    for block in (*stock_slabs, "black_reinforced_panel"):
        for template in ("assets/singulo/blockstates/{}.json", "assets/singulo/models/item/{}.json",
                         "data/singulo/loot_table/blocks/{}.json", "data/singulo/recipe/crafting/{}.json"):
            asset = template.format(block)
            require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                    f"Missing or changed opaque panel material asset: {asset}")
    for block in stock_slabs:
        asset = f"data/singulo/recipe/stonecutting/{block}.json"
        require(asset in recipes and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing original opaque slab cutting recipe: {asset}")
    mixed_opaque = "assets/singulo/blockstates/mixed_panel_slab.json"
    upstream_mixed = json.loads((upstream / mixed_opaque).read_bytes())
    upstream_mixed["variants"] = {key: value for key, value in upstream_mixed["variants"].items()
                                  if "collapsar" not in key}
    require(json.loads(jar.read(mixed_opaque)) == upstream_mixed,
            "Mixed slab must keep the original White/Black states and their models")
    for model in ("mixed_panel_slab_white_black", "mixed_panel_slab_black_white"):
        asset = f"assets/singulo/models/block/{model}.json"
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or changed original mixed slab model: {asset}")
    mixed_loot = "data/singulo/loot_table/blocks/mixed_panel_slab.json"
    upstream_loot = json.loads((upstream / mixed_loot).read_bytes())
    for pool in upstream_loot["pools"]:
        for entry in pool["entries"]:
            entry["children"] = [child for child in entry["children"]
                                 if child["name"] != "singulo:collapsar_reinforced_panel_slab"]
    require(json.loads(jar.read(mixed_loot)) == upstream_loot
            and "assets/singulo/models/item/mixed_panel_slab.json" not in names,
            "Mixed slab must drop its two halves and have no inventory model")
    slab_ids = {f"singulo:{name}" for name in stock_slabs}
    for category in ("block", "item"):
        values = set(json.loads(jar.read(f"data/minecraft/tags/{category}/slabs.json"))["values"])
        require(slab_ids <= values and "singulo:mixed_panel_slab" not in values,
                f"Missing slab or erroneous double-slab membership in {category} tags")
    for tag in ("mineable/pickaxe", "needs_iron_tool"):
        values = set(json.loads(jar.read(f"data/minecraft/tags/block/{tag}.json"))["values"])
        require(slab_ids | {"singulo:black_reinforced_panel", "singulo:mixed_panel_slab"} <= values,
                f"Wrong opaque panel harvest tier: {tag}")
    fabric_resources = Path(__file__).resolve().parents[1] / "src/main/resources"
    # The RC1 flint recipe is bundled alongside the Fabric camera recipes.
    flint_recipe = "data/singulo/recipe/crafting/unfired_ceramic_from_flint.json"
    require(flint_recipe in recipes, "Missing flint ceramic recipe")
    panel_recipe = "data/singulo/recipe/crafting/soundproof_panel.json"
    require(panel_recipe in recipes, "Missing soundproof panel recipe")
    video_devices = ("camera_repeater", "video_cable", "camera_controller", "camera_monitor")
    video_recipes = {f"data/singulo/recipe/crafting/{name}.json" for name in video_devices}
    camera_recipes = {f"data/singulo/recipe/crafting/{name}.json" for name in ("security_camera", "panoramic_camera", "motion_camera")}
    require(camera_recipes <= recipes, "Missing original camera crafting recipes")
    for name in sorted((recipes - {panel_recipe} - camera_recipes - video_recipes - rc1_boards) | {*(f"data/singulo/loot_table/blocks/{name}.json" for name in ("meteorite_crust", "meteoric_iron_chunk", "stardust_cluster", "meteorite_core")), *(f"data/singulo/{folder}/meteor_crater.json" for folder in ("worldgen/structure", "worldgen/structure_set", "tags/worldgen/biome/has_structure")),"data/c/tags/item/plates/steel.json", "data/singulo/tags/item/carbon.json", "data/singulo/mass_values/default.json", "data/singulo/loot_table/ruins/observation_post.json"}):
        original = (fabric_resources if name in (flint_recipe, lift,
                    "data/singulo/recipe/precision_assembler/ore_extraction_module.json") else upstream) / name
        if name in gravity_boards:
            expected = json.loads(original.read_bytes()) | {"stage": 2}
            require(json.loads(jar.read(name)) == expected, f"Missing or altered RC2 board: {name}")
            continue
        require(original.is_file() and jar.read(name) == original.read_bytes(), f"Upstream data changed: {name}")
    for device in ("security_camera", "panoramic_camera", "motion_camera"):
        for template in ("assets/singulo/blockstates/{}.json", "assets/singulo/models/block/{}.json",
                         "assets/singulo/models/item/{}.json", "data/singulo/loot_table/blocks/{}.json",
                         "data/singulo/recipe/crafting/{}.json"):
            asset_path = template.format(device)
            require(asset_path in names and jar.read(asset_path) == (fabric_resources / asset_path).read_bytes(),
                    f"Changed camera asset: {asset_path}")
    for texture in ("panoramic_camera", "panoramic_camera_mount", "panoramic_camera_side"):
        texture_path = f"assets/singulo/textures/block/{texture}.png"
        require(texture_path in names and jar.read(texture_path) == (fabric_resources / texture_path).read_bytes(),
                f"Changed panoramic camera texture: {texture_path}")
    for device in video_devices:
        for template in ("assets/singulo/models/item/{}.json", "data/singulo/loot_table/blocks/{}.json",
                         "data/singulo/recipe/crafting/{}.json"):
            asset = template.format(device)
            require(asset in names and jar.read(asset) == (fabric_resources / asset).read_bytes(),
                    f"Missing or altered stock video device resource: {asset}")
    for asset in (*(f"assets/singulo/blockstates/{name}.json"
                    for name in ("camera_repeater", "camera_controller", "camera_monitor")),
                  *(f"assets/singulo/models/block/{name}.json"
                    for name in ("camera_repeater", "camera_controller", "camera_monitor")),
                  *(f"assets/singulo/models/block/video_cable_{part}.json" for part in ("arm", "core", "straight")),
                  *(f"assets/singulo/textures/block/{name}.png"
                    for name in ("camera_repeater", "camera_repeater_glow", "video_cable", "video_cable_end",
                                 "camera_controller", "camera_controller_glow", "camera_monitor"))):
        require(asset in names and jar.read(asset) == (fabric_resources / asset).read_bytes(),
                f"Missing or altered stock video device model: {asset}")
    video_state = "assets/singulo/blockstates/video_cable.json"
    require(video_state in names and jar.read(video_state) == (fabric_resources / video_state).read_bytes(),
            "Video cable should keep the original arms and only the supported frame state")
    camera_labels = json.loads(Path(__file__).with_name("camera_resources.json").read_text(encoding="utf-8"))
    for name in ("data/singulo/loot_table/sealed/tier_1.json",
                 "assets/singulo/models/block/sealed_container_1.json",
                 "assets/singulo/textures/block/sealed_container_base.png",
                 "assets/singulo/textures/block/sealed_container_lid_1.png"):
        require(jar.read(name) == (upstream / name).read_bytes(), f"Changed original seal content: {name}")
    sound = "assets/singulo/sounds/sealed/scan.ogg"
    require(jar.read(sound) == (upstream.parent.parent / "main/resources" / sound).read_bytes(),
            "Changed original seal scan sound")
    sounds = json.loads(jar.read("assets/singulo/sounds.json"))
    original_sounds = json.loads((upstream / "assets/singulo/sounds.json").read_text(encoding="utf-8"))
    for key in ("security_drone.sputter", "horizon_warden.bolt_hit", "android.power_down",
                "android.charge_start", "android.charged", "android.blade_cast"):
        require(sounds[key] == original_sounds[key], f"Changed original drone sound definition: {key}")
        for entry in sounds[key]["sounds"]:
            sound_path = "assets/singulo/sounds/" + entry["name"].split(":")[1] + ".ogg"
            require(jar.read(sound_path) == (upstream.parent.parent / "main/resources" / sound_path).read_bytes(),
                    f"Changed original drone sound: {sound_path}")
    require(sum(key.startswith("sealed_container.") for key in sounds) == 8, "Incomplete seal sound set")
    soundproof = json.loads(Path(__file__).with_name("soundproof_resources.json").read_text(encoding="utf-8"))
    for key, definition in soundproof["sounds"].items():
        require(sounds[key] == definition, f"Changed original seal cue: {key}")
        sound_path = "assets/singulo/sounds/" + definition["sounds"][0]["name"].split(":")[1] + ".ogg"
        require(jar.read(sound_path) == (fabric_resources / sound_path).read_bytes(),
                f"Missing or modified restored seal audio: {sound_path}")
    for name in (panel_recipe, "data/singulo/loot_table/blocks/soundproof_panel.json",
                 "assets/singulo/blockstates/soundproof_panel.json", "assets/singulo/models/block/soundproof_panel.json",
                 "assets/singulo/models/item/soundproof_panel.json", "assets/singulo/textures/block/soundproof_panel.png"):
        require(jar.read(name) == (fabric_resources / name).read_bytes(), f"Missing or modified panel asset: {name}")
    require("SoundproofPanelMixin" in json.loads(jar.read("singulo.fabric.mixins.json"))["client"],
            "Positional panel mixin missing from client mixin list")

    for entry in ("data/singulo/damage_type/tidal.json", "data/singulo/loot_table/entities/facility_drone.json",
                  "assets/singulo/textures/block/ruin_guard_dock.png", "assets/singulo/textures/block/ruin_guard_dock.png.mcmeta",
                  "assets/singulo/models/block/ruin_guard_dock.json", "assets/singulo/models/item/ruin_guard_dock.json",
                  "data/singulo/loot_table/blocks/ruin_guard_dock.json",
                  *(f"assets/singulo/models/item/{part}.json" for part in ("android_repair_kit", "drone_memory",
                    "drone_memory_jet", "drone_memory_gravity")),
                  "assets/singulo/models/item/security_drone_spawn_egg.json",
                  *(f"assets/singulo/textures/entity/security_drone{suffix}.png"
                    for suffix in ("", "_glow_1", "_glow_2", "_glow_3"))):
        require(jar.read(entry) == (upstream / entry).read_bytes(), f"Changed original drone asset: {entry}")
    require("data/singulo/recipe/crafting/android_repair_kit.json" in recipes,
            "Missing the original Android Repair Kit recipe")
    for observation_path in (
        "worldgen/structure/observation_post.json", "worldgen/structure_set/observation_post.json",
        "worldgen/template_pool/ruins/observation_post.json", "structure/ruins/observation_post.nbt",
        "tags/worldgen/biome/has_structure/observation_post.json",
    ):
        entry = f"data/singulo/{observation_path}"
        require(entry in names and jar.read(entry) == (upstream / entry).read_bytes(),
                f"Missing or modified original Observation Post data: {entry}")
    for clazz in ("android/AndroidLifecycle", "android/RuinAndroidRegistration", "android/AndroidUpgrades", "android/OwnedAndroidStation", "android/OwnedAndroidStationMenu", "android/OwnedAndroidStationMenus", "android/OwnedAndroidStationBlock", "client/OwnedAndroidStationScreen", "item/ShieldPermitItem", "fabric/RuinAndroidMemories", "android/RuinAndroid", "android/RuinAndroidKind",
                  "android/AndroidLaser", "android/SaberAndroid", "android/WhipAndroid", "android/AndroidCrescent", "client/AndroidCrescentRenderer", "android/BladeAndroid", "client/AndroidLaserRenderer", "client/BladeModel", "client/BladeRenderer", "client/RuinVariantRenderer", "client/ClipBuffers", "client/FxDraw",
                  "ruin/SecurityDrone", "ruin/HorizonBolt", "client/SecurityDroneRenderer", "client/HorizonBoltRenderer"):
        require(f"io/github/genichimaruo/singulo/{clazz}.class" in names, f"Missing drone class: {clazz}")
    meteor_compass = json.loads(jar.read("assets/singulo/models/item/meteor_compass.json"))
    for override in meteor_compass["overrides"]:
        model = "assets/singulo/models/" + override["model"].split(":", 1)[1] + ".json"
        require(jar.read(model) == (upstream / model).read_bytes(), f"Changed compass dial model: {model}")
        texture = "assets/singulo/textures/" + json.loads(jar.read(model))["textures"]["layer0"].split(":", 1)[1] + ".png"
        require(jar.read(texture) == (upstream / texture).read_bytes(), f"Changed compass dial texture: {texture}")
    require("assets/singulo/models/item/mass_pellet.json" in names, "Missing mass pellet item model")
    for name in ("models/item/fluid_canister.json", "textures/item/fluid_canister.png", "textures/item/fluid_canister_fluid.png"):
        entry_name = f"assets/singulo/{name}"
        require(entry_name in names and jar.read(entry_name) == (upstream / entry_name).read_bytes(), f"Changed original canister asset: {entry_name}")
    for name in ANDROID_PARTS:
        model = f"assets/singulo/models/item/{name}.json"
        require(jar.read(model) == (upstream / model).read_bytes(), f"Changed original Android part model: {model}")
    for name in ANDROID_ENCHANTMENT_TAGS:
        tag = f"data/minecraft/tags/item/enchantable/{name}.json"
        original = json.loads((upstream.parent.parent / "main/resources" / tag).read_bytes())
        available = {f"singulo:{part}" for part in ANDROID_PARTS}
        require(json.loads(jar.read(tag)) == {"replace": False,
            "values": [value for value in original["values"] if value in available]}, f"Invalid enchantment support: {tag}")
    for android in ("blade", "saber", "whip"):
        for rel in (f"models/item/android_memory_{android}.json", f"textures/item/android_memory_{android}.png"):
            entry = "assets/singulo/" + rel
            require(jar.read(entry) == (upstream / entry).read_bytes(), f"Changed original memory asset: {entry}")
        for suffix in ("", "_glow"):
            texture = f"assets/singulo/textures/entity/{android}_android{suffix}.png"
            require(jar.read(texture) == (upstream / texture).read_bytes(), f"Changed original android texture: {texture}")
    for entry in ("data/singulo/loot_table/entities/facility_android.json",
                  "assets/singulo/blockstates/ruin_android_fabricator.json",
                  "assets/singulo/models/block/ruin_android_fabricator.json",
                  "assets/singulo/models/item/ruin_android_fabricator.json",
                  "assets/singulo/textures/block/ruin_android_fabricator.png",
                  "assets/singulo/textures/block/ruin_android_fabricator_side.png",
                  "assets/singulo/textures/block/ruin_android_fabricator_top.png",
                  "assets/singulo/textures/block/ruin_android_fabricator_top.png.mcmeta"):
        require(jar.read(entry) == (upstream / entry).read_bytes(), f"Changed original fabricator asset or loot: {entry}")
    for entry in ("assets/singulo/models/item/shield_permit.json", "assets/singulo/textures/item/shield_permit.png"):
        require(jar.read(entry) == (upstream / entry).read_bytes(), f"Changed original permit asset: {entry}")
    ruin_loot = "data/singulo/loot_table/blocks/ruin_android_fabricator.json"
    pending = "assets/singulo/port_prerequisites/ruin_android_fabricator_loot.json"
    require(ruin_loot not in names and jar.read(pending) == (upstream / ruin_loot).read_bytes(),
            "Original ruin fabricator loot changed or loaded without an inventory item")
    for asset in ("data/singulo/recipe/precision_assembler/android_station.json",
                  "data/singulo/loot_table/blocks/android_station.json"):
        require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                f"Missing or modified original Android station data: {asset}")
    tools = json.loads(jar.read("data/minecraft/tags/block/mineable/pickaxe.json"))
    require("singulo:android_station" in tools["values"], "The Android station lost its pickaxe harvest tag")
    pump_labels = {
        "message.singulo.android_station.inserted", "message.singulo.android_station.full",
        "gui.singulo.android_station.mode.0", "gui.singulo.android_station.mode.1", "gui.singulo.android_station.mode.2",
        "block.singulo.android_station", "item.singulo.shield_permit", "gui.singulo.android_station.status.waiting",
        "block.singulo.ruin_android_fabricator",
        *(f"item.singulo.android_memory_{kind}" for kind in ("blade", "saber", "whip")),
        "entity.singulo.android_laser", "entity.singulo.blade_android", "gui.singulo.android.nickname.blade",
        "entity.singulo.saber_android", "gui.singulo.android.nickname.saber",
        "entity.singulo.whip_android", "gui.singulo.android.nickname.whip", "entity.singulo.android_crescent",
        *(f"subtitles.singulo.android.{cue}" for cue in ("power_down", "charge_start", "charged", "blade_cast")),
        *ANDROID_PART_LABELS,
        "item.singulo.security_drone_spawn_egg", "entity.singulo.security_drone", "block.singulo.ruin_guard_dock",
        *(f"item.singulo.{part}" for part in ("android_repair_kit", "drone_memory", "drone_memory_jet", "drone_memory_gravity")),
        "subtitles.singulo.security_drone.sputter", "subtitles.singulo.horizon_warden.bolt_hit",
        "death.attack.singulo.tidal", "death.attack.singulo.tidal.player",
        *(f"block.singulo.{name}" for name in (*RUIN_BLOCKS, *FACILITY_BLOCKS)),
        *(f"item.singulo.{name}" for name in RUIN_BLUEPRINTS), "item.singulo.blueprint.hint",
        "block.singulo.archive_terminal", "item.singulo.control_unit", "item.singulo.degraded_control_unit",
        "tooltip.singulo.uses", "tooltip.singulo.repairs", "tooltip.singulo.stage", "stage.singulo.1",
        "block.singulo.sealed_container_1", "item.singulo.overclock_chip", "message.singulo.sealed.need_key",
        "block.singulo.ruin_cache", "item.singulo.observation_log", "item.singulo.crystal_memory", "gui.singulo.cache.sealed",
        "block.singulo.meteorite_crust", "block.singulo.meteoric_iron_chunk", "block.singulo.stardust_cluster",
        "block.singulo.meteorite_core", "item.singulo.meteor_compass", "compass.singulo.meteor.mined",
        "item.singulo.raw_meteoric_iron", "item.singulo.meteoric_iron_ingot", "item.singulo.stardust",
        "item.singulo.blank_data_card", "item.singulo.data_card_observation_log", "item.singulo.decoded_record",
        "message.singulo.records_complete", "message.singulo.record_read", "record.singulo.r01.title",
        "item.singulo.fluid_canister", "item.singulo.fluid_canister.filled", "tooltip.singulo.fluid_canister.empty",
        "tooltip.singulo.fluid_canister.amount",
        "gui.singulo.mass_buffer", "gui.singulo.mode.normal", "gui.singulo.mode.mass", "gui.singulo.mode.hint",
        "block.singulo.compressed_block_1", "block.singulo.compressed_metal_block_1", "item.singulo.mass_pellet",
        "fluid_type.singulo.hydrogen", "fluid_type.singulo.oxygen", "fluid_type.singulo.liquid_nitrogen",
        "block.singulo.echo_projector", "block.singulo.guardian_core", "entity.singulo.echo_sentinel", "gui.singulo.boss.party",
                "item.singulo.sentinel_core", "item.singulo.quantum_key", "subtitles.singulo.echo_sentinel.emerge",
        "block.singulo.entanglement_synthesizer", "block.singulo.laser_cooler", "fluid_type.singulo.liquid_helium", "fluid_type.singulo.helium", "stage.singulo.3",
        *(f"item.singulo.{name}" for name in ("cold_atoms", "cold_atom_trap", "degraded_cold_atom_trap", "muon_catalyst",
                                        "spent_muon_catalyst", "bose_condensate_catalyst", "spent_bose_condensate_catalyst")),
        *(f"item.singulo.{name}" for name in ("quantum_data_fragment", "data_card_quantum_fragment", "superconducting_wire", "entangled_element")),
        "item.singulo.superconducting_coil", "gui.singulo.reactor.state.unformed",
        "item.singulo.bismuth_ingot", "block.singulo.bismuth_crystal_block", "block.singulo.glowing_bismuth_crystal",
        "block.singulo.catalytic_reactor",
        *(f"block.singulo.cooling_tower_{part}" for part in ("controller", "base", "casing", "glass", "heat_exchange_core", "coolant_band", "rim", "grate")),
        "block.singulo.hydrogen_fuel_cell", "message.singulo.fuel_cell.status", "message.singulo.fuel_cell.standby",
        "gui.singulo.device.pump.intake", "gui.singulo.device.pump.toggle",
        "gui.singulo.sides.face.top", "gui.singulo.sides.face.bottom",
        *("gui.singulo.sides.mode." + str(n) for n in range(3)),
        *("direction.singulo." + d for d in ("north", "south", "west", "east")),
    }
    station_labels = json.loads(Path(__file__).with_name("station_module_lang.json").read_bytes())
    for locale in ("en_us", "ja_jp", "ko_kr", "zh_cn", "zh_tw"):
        lang = f"assets/singulo/lang/{locale}.json"
        require(lang in names, f"Missing locale: {locale}")
        original = json.loads((upstream / lang).read_bytes())
        translated = json.loads(jar.read(lang))
        for key in ("item.singulo.neutrino_scanner", "gauntlet.singulo.no_energy", "gauntlet.singulo.charged",
                    "message.singulo.neutrino_scan", "message.singulo.neutrino_hidden", "tooltip.singulo.scanner_tier",
                    "tooltip.singulo.energy", "gui.singulo.shift_detail"):
            require(translated.get(key) == original[key], f"Wrong scanner text in {locale}: {key}")
        for key in ("item.singulo.ore_extraction_module", "tooltip.singulo.ore_extraction_module",
                    "tooltip.singulo.station_module.pit_slot"):
            require(translated.get(key) == station_labels[locale][key], f"Wrong extraction text in {locale}: {key}")
        for goal in (*observation_goals, *power_goals):
            for field in ("title", "description"):
                key = f"advancement.singulo.{goal}.{field}"
                require(translated.get(key) == original[key], f"Wrong advancement text in {locale}: {key}")
        for key in ("gui.singulo.make_free.on", "gui.singulo.make_free.off"):
            require(translated.get(key) == original[key], f"Wrong cooling tower switch text in {locale}: {key}")
        for key in ("gui.singulo.catalyst.loaded", "gui.singulo.catalyst.loaded_hint", "gui.singulo.catalyst.eject_hint",
                    "gui.singulo.slot.catalyst", "tooltip.singulo.seconds", "tooltip.singulo.minutes", "tooltip.singulo.min_sec"):
            require(translated.get(key) == original[key], f"Wrong catalyst label in {locale}: {key}")
        for key in ("gui.singulo.catalyst.remaining", "tooltip.singulo.ticks"):
            require(translated.get(key, "").count("%s") == 1, f"Missing catalyst time format in {locale}: {key}")
        handbook_source = original | handbook_lang[locale]
        require(all(k in handbook_source and translated.get(k) == handbook_source[k] for k in handbook_keys),
                f"Missing or changed Handbook text in {locale}")
        vessel_labels = ("block.singulo.topological_wire", "item.singulo.confinement_ring",
                         "item.singulo.empty_black_hole_vessel", "stage.singulo.5")
        require(all(k in original and translated.get(k) == original[k] for k in vessel_labels),
                f"Missing or changed empty vessel label: {locale}")
        collector_labels = ("block.singulo.void_collector", "desc.singulo.void_collector", "item.singulo.void_dust",
                            "stage.singulo.4", "subtitles.singulo.void_collector.collect",
                            "message.singulo.void_collector.idle", "message.singulo.void_collector.rate")
        require(all(k in original and translated.get(k) == original[k] for k in collector_labels),
                f"Missing or changed Void Collector label: {locale}")
        sea_labels = ("block.singulo.deep_sea_collector", "desc.singulo.deep_sea_collector",
                      "item.singulo.pressure_crystal", "subtitles.singulo.deep_sea_collector.collect",
                      "message.singulo.deep_sea_collector.idle", "message.singulo.deep_sea_collector.rate")
        require(all(k in original and translated.get(k) == original[k] for k in sea_labels),
                f"Missing or changed deep-sea collector label: {locale}")
        pressure_labels = (f"block.singulo.{name}" for name in pressure_blocks)
        require(all(k in original and translated.get(k) == original[k] for k in pressure_labels),
                f"Missing or changed pressure material label: {locale}")
        white_panel_labels = ("block.singulo." + name for name in
                              ("white_panel", "white_light_panel", "white_panel_stairs", "white_panel_wall", "white_glass_panel",
                               "white_star_glass_panel", *stock_slabs, "black_reinforced_panel"))
        require(all(k in original and translated.get(k) == original[k] for k in white_panel_labels),
                f"Missing or changed white panel labels: {locale}")
        for key in (*(f"block.singulo.{facility}" for facility in FACILITY_BLOCKS), *LAB_LOG_KEYS):
            require(key in original and translated.get(key) == original[key],
                    f"Missing or changed facility label: {locale}/{key}")
        for cartridge in ("empty_coolant_cartridge", "coolant_cartridge", "helium_cartridge"):
            key = f"item.singulo.{cartridge}"
            require(key in original and translated.get(key) == original[key],
                    f"Missing or changed coolant cartridge label: {locale}/{key}")
        require(all(translated.get(key) == value for key, value in camera_labels[locale].items()),
                f"Missing original camera labels: {locale}")
        require(translated.get("block.singulo.soundproof_panel") == soundproof["name"][locale],
                f"Missing or changed soundproof panel label: {locale}")
        require(all(k in original and translated.get(k) == original[k] for k in pump_labels),
                f"Missing or changed port label: {locale}")
    for machine in ("thermoelectric_generator", "smes_cell", "smes_module", "copper_wire",
                    "superconducting_cable", "topological_wire", "horizon_bus", "cover_frame", "kiln", "compressor", "peltier_cooler", "electrolyzer", "hydrogen_fuel_cell", "archive_terminal",
                    "fluid_pipe", "vacuum_jacketed_pipe", "superfluid_conduit", "horizon_duct", "fluid_pump", "compressed_block_1", "compressed_metal_block_1", "ruin_cache", "sealed_container_1", *RUIN_BLOCKS):
        require(f"assets/singulo/blockstates/{machine}.json" in names, f"Missing state file: {machine}")
        require(f"assets/singulo/models/item/{machine}.json" in names, f"Missing item model: {machine}")
        require(f"data/singulo/loot_table/blocks/{machine}.json" in names, f"Missing loot table: {machine}")
    require(FACILITY_RECIPES <= recipes, "Missing original facility lighting recipes")
    for facility in FACILITY_BLOCKS:
        for pattern in ("assets/singulo/blockstates/{}.json", "assets/singulo/models/item/{}.json",
                        "data/singulo/loot_table/blocks/{}.json"):
            asset = pattern.format(facility)
            require(asset in names and jar.read(asset) == (upstream / asset).read_bytes(),
                    f"Missing or changed original facility resource: {asset}")
    palette = "io/github/genichimaruo/singulo/fabric/LabFacilityPalette"
    require(palette + ".class" in names and palette.encode() in jar.read(
        "io/github/genichimaruo/singulo/fabric/RuinBuilding.class"), "Missing ordinary lab facility palette")
    for screen in ("ThermoelectricGeneratorScreen", "SmesScreen", "ProcessingMachineScreen", "FluidPumpScreen"):
        require(f"io/github/genichimaruo/singulo/client/{screen}.class" in names, f"Missing machine screen: {screen}")
    for entry in mod.get("jars", []):
        with zipfile.ZipFile(io.BytesIO(jar.read(entry["file"]))) as embedded:
            if json.loads(embedded.read("fabric.mod.json"))["id"] == "team_reborn_energy":
                break
    else:
        raise SystemExit("Missing bundled Team Reborn Energy dependency")
print(f"Verified {path.name}: metadata, entrypoints, content, and bundled energy dependency")
