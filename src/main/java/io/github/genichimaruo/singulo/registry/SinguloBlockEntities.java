package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cable.CableBlockEntity;
import io.github.genichimaruo.singulo.cable.CoveredConduitBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraRepeaterBlockEntity;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlockEntity;
import io.github.genichimaruo.singulo.camera.SurveillanceServerBlockEntity;
import io.github.genichimaruo.singulo.machine.CosmicMuonCollectorBlockEntity;
import io.github.genichimaruo.singulo.machine.CryogenicTurbineBlockEntity;
import io.github.genichimaruo.singulo.machine.DegenerateFurnaceBlockEntity;
import io.github.genichimaruo.singulo.machine.InertialStabilizerBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.ProbeStationBlockEntity;
import io.github.genichimaruo.singulo.machine.QuantumHeatEngineBlockEntity;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorBlockEntity;
import io.github.genichimaruo.singulo.machine.TimeCrystalIncubatorBlockEntity;
import io.github.genichimaruo.singulo.machine.WorldlineAnchorBlockEntity;
import io.github.genichimaruo.singulo.multiblock.AcceleratorControllerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.StrangeMatterCollectorBlockEntity;
import io.github.genichimaruo.singulo.multiblock.CoolingTowerControllerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.FixedShapeControllerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.PortBlockEntity;
import io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity;
import io.github.genichimaruo.singulo.ruin.GravitationalWaveDetectorBlockEntity;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import io.github.genichimaruo.singulo.ruin.SealConsoleBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.DeferredRegister;

public final class SinguloBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> REGISTER =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Singulo.MODID);
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity>> COSMIC_CHAMBER =
            REGISTER.register("cosmic_chamber", () -> build(io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity::new,
                    SinguloBlocks.SUSPENSION_RESERVOIR.get(), SinguloBlocks.PASTA_ACCUMULATOR.get(), SinguloBlocks.TIDAL_SPINDLE.get()));

    /** 汎用加工装置すべてで共有する。種類はブロック側の MachineType で決まる。 */
    public static final Supplier<BlockEntityType<MachineBlockEntity>> MACHINE = REGISTER.register("machine",
            () -> build(MachineBlockEntity::new,
                    SinguloBlocks.MACHINES.values().stream().map(b -> (Block) b.get()).toArray(Block[]::new)));

    public static final Supplier<BlockEntityType<CoolingTowerControllerBlockEntity>> COOLING_TOWER_CONTROLLER =
            REGISTER.register("cooling_tower_controller", () -> build(CoolingTowerControllerBlockEntity::new,
                    SinguloBlocks.CONTROLLERS.get(MachineType.CRYOGENIC_COOLING_TOWER).get()));

    public static final Supplier<BlockEntityType<AcceleratorControllerBlockEntity>> ACCELERATOR_CONTROLLER =
            REGISTER.register("accelerator_controller", () -> build(AcceleratorControllerBlockEntity::new,
                    SinguloBlocks.CONTROLLERS.get(MachineType.PARTICLE_ACCELERATOR).get()));
    public static final Supplier<BlockEntityType<StrangeMatterCollectorBlockEntity>> STRANGE_MATTER_COLLECTOR =
            REGISTER.register("strange_matter_collector", () -> build(StrangeMatterCollectorBlockEntity::new,
                    SinguloBlocks.STRANGE_MATTER_COLLECTOR.get()));

    public static final Supplier<BlockEntityType<FixedShapeControllerBlockEntity.Compactor>> DEGENERATE_COMPACTOR_CONTROLLER =
            REGISTER.register("degenerate_compactor_controller", () -> build(FixedShapeControllerBlockEntity.Compactor::new,
                    SinguloBlocks.CONTROLLERS.get(MachineType.DEGENERATE_COMPACTOR).get()));

    public static final Supplier<BlockEntityType<FixedShapeControllerBlockEntity.Cavity>> CASIMIR_CAVITY_CONTROLLER =
            REGISTER.register("casimir_cavity_controller", () -> build(FixedShapeControllerBlockEntity.Cavity::new,
                    SinguloBlocks.CONTROLLERS.get(MachineType.CASIMIR_CAVITY).get()));

    public static final Supplier<BlockEntityType<TimeCrystalIncubatorBlockEntity>> TIME_CRYSTAL_INCUBATOR =
            REGISTER.register("time_crystal_incubator", () -> build(TimeCrystalIncubatorBlockEntity::new,
                    SinguloBlocks.MACHINES.get(MachineType.TIME_CRYSTAL_INCUBATOR).get()));

    public static final Supplier<BlockEntityType<DegenerateFurnaceBlockEntity>> DEGENERATE_FURNACE =
            REGISTER.register("degenerate_furnace_controller", () -> build(DegenerateFurnaceBlockEntity::new,
                    SinguloBlocks.DEGENERATE_FURNACE_CONTROLLER.get()));

    public static final Supplier<BlockEntityType<ProbeStationBlockEntity>> PROBE_STATION =
            REGISTER.register("probe_station", () -> build(ProbeStationBlockEntity::new, SinguloBlocks.PROBE_STATION.get()));

    public static final Supplier<BlockEntityType<SmesCellBlockEntity.Module>> SMES_MODULE =
            REGISTER.register("smes_module", () -> build(SmesCellBlockEntity.Module::new, SinguloBlocks.SMES_MODULE.get()));

    public static final Supplier<BlockEntityType<PortBlockEntity>> PORT = REGISTER.register("port",
            () -> build(PortBlockEntity::new, SinguloBlocks.EXTRACTION_PORT.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity>> MULTIBLOCK_PORT =
            REGISTER.register("multiblock_port", () -> build(io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity::new,
                    SinguloBlocks.MULTIBLOCK_PORT.get(), SinguloBlocks.WORMHOLE_GENERATOR_PORT.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.reactor.RogueBlackHoleBlockEntity>> ROGUE_BLACK_HOLE =
            REGISTER.register("rogue_black_hole", () -> build(io.github.genichimaruo.singulo.reactor.RogueBlackHoleBlockEntity::new,
                    SinguloBlocks.ROGUE_BLACK_HOLE.get()));

    public static final Supplier<BlockEntityType<PenroseReactorBlockEntity>> PENROSE_REACTOR = REGISTER.register(
            "reactor_core_controller", () -> build(PenroseReactorBlockEntity::new, SinguloBlocks.CORE_CONTROLLER.get()));

    public static final Supplier<BlockEntityType<ThermoelectricGeneratorBlockEntity>> THERMOELECTRIC_GENERATOR =
            REGISTER.register("thermoelectric_generator", () -> build(ThermoelectricGeneratorBlockEntity::new,
                    SinguloBlocks.THERMOELECTRIC_GENERATOR.get()));

    public static final Supplier<BlockEntityType<CryogenicTurbineBlockEntity>> CRYOGENIC_TURBINE =
            REGISTER.register("cryogenic_turbine", () -> build(CryogenicTurbineBlockEntity::new,
                    SinguloBlocks.CRYOGENIC_TURBINE.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.TeacupBlockEntity>> TEACUP =
            REGISTER.register("teacup", () -> build(io.github.genichimaruo.singulo.android.TeacupBlockEntity::new, SinguloBlocks.TEACUP.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.machine.HydrogenFuelCellBlockEntity>> HYDROGEN_FUEL_CELL =
            REGISTER.register("hydrogen_fuel_cell", () -> build(io.github.genichimaruo.singulo.machine.HydrogenFuelCellBlockEntity::new,
                    SinguloBlocks.HYDROGEN_FUEL_CELL.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.machine.MuonFusionReactorBlockEntity>> MUON_FUSION_REACTOR =
            REGISTER.register("muon_fusion_reactor", () -> build(io.github.genichimaruo.singulo.machine.MuonFusionReactorBlockEntity::new,
                    SinguloBlocks.MUON_FUSION_REACTOR.get()));

    public static final Supplier<BlockEntityType<SmesCellBlockEntity>> SMES_CELL =
            REGISTER.register("smes_cell", () -> build(SmesCellBlockEntity::new, SinguloBlocks.SMES_CELL.get()));

    public static final Supplier<BlockEntityType<CosmicMuonCollectorBlockEntity>> COSMIC_MUON_COLLECTOR =
            REGISTER.register("cosmic_muon_collector", () -> build(CosmicMuonCollectorBlockEntity::new,
                    SinguloBlocks.COSMIC_MUON_COLLECTOR.get()));

    public static final Supplier<BlockEntityType<WorldlineAnchorBlockEntity>> WORLDLINE_ANCHOR =
            REGISTER.register("worldline_anchor", () -> build(WorldlineAnchorBlockEntity::new,
                    SinguloBlocks.WORLDLINE_ANCHOR_SMALL.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.machine.AdvancedWorldlineAnchorBlockEntity>>
            WORLDLINE_ANCHOR_ADVANCED = REGISTER.register("advanced_worldline_anchor", () -> build(
                    io.github.genichimaruo.singulo.machine.AdvancedWorldlineAnchorBlockEntity::new, SinguloBlocks.WORLDLINE_ANCHOR_ADVANCED.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity>> SHIELD_TOWER =
            REGISTER.register("shield_tower_core", () -> build(io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity::new,
                    SinguloBlocks.SHIELD_TOWER_CORE.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.machine.TiplerCylinderBlockEntity>> TIPLER_CYLINDER =
            REGISTER.register("tipler_core", () -> build(io.github.genichimaruo.singulo.machine.TiplerCylinderBlockEntity::new,
                    SinguloBlocks.TIPLER_CORE.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.darkmatter.HaloCollectorBlockEntity>> HALO_COLLECTOR =
            REGISTER.register("halo_collector", () -> build(io.github.genichimaruo.singulo.darkmatter.HaloCollectorBlockEntity::new, SinguloBlocks.HALO_COLLECTOR.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity>> CONTAINMENT_TANK =
            REGISTER.register("gravitational_containment_tank", () -> build(io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity::new,
                    SinguloBlocks.CONTAINMENT_TANK.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.wormhole.WormholeGeneratorBlockEntity>> WORMHOLE_GENERATOR =
            REGISTER.register("wormhole_generator_core", () -> build(io.github.genichimaruo.singulo.wormhole.WormholeGeneratorBlockEntity::new,
                    SinguloBlocks.WORMHOLE_GENERATOR_CORE.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.forge.JetForgeBlockEntity>> JET_FORGE =
            REGISTER.register("jet_forge_core", () -> build(io.github.genichimaruo.singulo.forge.JetForgeBlockEntity::new,
                    SinguloBlocks.JET_FORGE_CORE.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.wormhole.WormholeStabilizerBlockEntity>> WORMHOLE_STABILIZER =
            REGISTER.register("wormhole_stabilizer", () -> build(io.github.genichimaruo.singulo.wormhole.WormholeStabilizerBlockEntity::new,
                    SinguloBlocks.WORMHOLE_STABILIZER.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity>> WORMHOLE_MOUTH =
            REGISTER.register("wormhole_mouth", () -> build(io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity::new, SinguloBlocks.WORMHOLE_MOUTH.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity>> WORMHOLE_PORT =
            REGISTER.register("wormhole_port", () -> build(io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity::new, SinguloBlocks.WORMHOLE_PORT.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.gravity.GravityReceiverBlockEntity>> GRAVITY_RECEIVER =
            REGISTER.register("gravity_panel_receiver", () -> build(io.github.genichimaruo.singulo.gravity.GravityReceiverBlockEntity::new,
                    SinguloBlocks.GRAVITY_PANEL_RECEIVER.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.gravity.ZeroGravityControllerBlockEntity>> ZERO_GRAVITY_CONTROLLER =
            REGISTER.register("zero_gravity_controller", () -> build(io.github.genichimaruo.singulo.gravity.ZeroGravityControllerBlockEntity::new,
                    SinguloBlocks.ZERO_GRAVITY_CONTROLLER.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.construction.ConstructionScaffoldBlock.Anchor>> CONSTRUCTION_SCAFFOLD =
            REGISTER.register("construction_scaffold", () -> build(io.github.genichimaruo.singulo.construction.ConstructionScaffoldBlock.Anchor::new,
                    SinguloBlocks.CONSTRUCTION_SCAFFOLD.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity>> CONSTRUCTION_STATION =
            REGISTER.register("construction_station", () -> build(io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity::new,
                    SinguloBlocks.CONSTRUCTION_STATION.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity>> OPEN_PIT_STATION =
            REGISTER.register("open_pit_station", () -> build(io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity::new,
                    SinguloBlocks.OPEN_PIT_STATION.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlockEntity>> BLACK_HOLE_CHARGE =
            REGISTER.register("black_hole_charge", () -> build(io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlockEntity::new,
                    SinguloBlocks.BLACK_HOLE_CHARGE.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.construction.ConstructionScannerBlockEntity>> CONSTRUCTION_SCANNER =
            REGISTER.register("construction_scanner", () -> build(io.github.genichimaruo.singulo.construction.ConstructionScannerBlockEntity::new,
                    SinguloBlocks.CONSTRUCTION_SCANNER.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.construction.BlueprintTableBlockEntity>> BLUEPRINT_TABLE =
            REGISTER.register("blueprint_table", () -> build(io.github.genichimaruo.singulo.construction.BlueprintTableBlockEntity::new,
                    SinguloBlocks.BLUEPRINT_TABLE.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.StandbyDockBlockEntity>> STANDBY_DOCK =
            REGISTER.register("standby_dock", () -> build(io.github.genichimaruo.singulo.android.StandbyDockBlockEntity::new,
                    SinguloBlocks.STANDBY_DOCK.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity>> GRAVITY_LIFT =
            REGISTER.register("gravity_lift", () -> build(io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity::new,
                    SinguloBlocks.GRAVITY_LIFT.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity>> HOLO_SIGN =
            REGISTER.register("holo_sign", () -> build(io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity::new,
                    SinguloBlocks.HOLO_SIGN.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.nature.DeepSeaCollectorBlockEntity>> DEEP_SEA_COLLECTOR =
            REGISTER.register("deep_sea_collector", () -> build(io.github.genichimaruo.singulo.nature.DeepSeaCollectorBlockEntity::new,
                    SinguloBlocks.DEEP_SEA_COLLECTOR.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.nature.VoidCollectorBlockEntity>> VOID_COLLECTOR =
            REGISTER.register("void_collector", () -> build(io.github.genichimaruo.singulo.nature.VoidCollectorBlockEntity::new,
                    SinguloBlocks.VOID_COLLECTOR.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.nature.KeraunosTowerBlockEntity>> KERAUNOS_TOWER =
            REGISTER.register("keraunos_tower", () -> build(io.github.genichimaruo.singulo.nature.KeraunosTowerBlockEntity::new,
                    SinguloBlocks.KERAUNOS_TOWER.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.gravity.ImpactGeneratorBlockEntity>> IMPACT_GENERATOR =
            REGISTER.register("impact_generator_panel", () -> build(io.github.genichimaruo.singulo.gravity.ImpactGeneratorBlockEntity::new,
                    SinguloBlocks.IMPACT_GENERATOR.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.hazard.StrangeletBlockEntity>> STRANGELET =
            REGISTER.register("strangelet", () -> build(io.github.genichimaruo.singulo.hazard.StrangeletBlockEntity::new,
                    SinguloBlocks.STRANGELET.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.machine.CreativeEnergyBlockEntity>> CREATIVE_ENERGY =
            REGISTER.register("creative_energy_source", () -> build(io.github.genichimaruo.singulo.machine.CreativeEnergyBlockEntity::new,
                    SinguloBlocks.CREATIVE_ENERGY_SOURCE.get()));

    public static final Supplier<BlockEntityType<QuantumHeatEngineBlockEntity>> QUANTUM_HEAT_ENGINE =
            REGISTER.register("quantum_heat_engine", () -> build(QuantumHeatEngineBlockEntity::new,
                    SinguloBlocks.QUANTUM_HEAT_ENGINE.get()));

    public static final Supplier<BlockEntityType<InertialStabilizerBlockEntity>> INERTIAL_STABILIZER =
            REGISTER.register("inertial_stabilizer", () -> build(InertialStabilizerBlockEntity::new,
                    SinguloBlocks.INERTIAL_STABILIZER.get()));

    public static final Supplier<BlockEntityType<RuinCacheBlockEntity>> RUIN_CACHE = REGISTER.register("ruin_cache",
            () -> build(RuinCacheBlockEntity::new, SinguloBlocks.RUIN_CACHE.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity>> SEALED_CONTAINER =
            REGISTER.register("sealed_container", () -> build(io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity::new,
                    SinguloBlocks.SEALED_CONTAINERS.stream().map(b -> (Block) b.get()).toArray(Block[]::new)));

    public static final Supplier<BlockEntityType<GuardDockBlockEntity>> GUARD_DOCK = REGISTER.register("ruin_guard_dock",
            () -> build(GuardDockBlockEntity::new, SinguloBlocks.RUIN_GUARD_DOCK.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.ruin.RuinRelayBlockEntity>> RUIN_RELAY = REGISTER.register("ruin_relay",
            () -> build(io.github.genichimaruo.singulo.ruin.RuinRelayBlockEntity::new, SinguloBlocks.RUIN_RELAY.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.ruin.AnomalyEmitterBlockEntity>> ANOMALY_EMITTER = REGISTER.register("anomaly_emitter",
            () -> build(io.github.genichimaruo.singulo.ruin.AnomalyEmitterBlockEntity::new, SinguloBlocks.ANOMALY_EMITTER.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.AndroidStationBlockEntity>> ANDROID_STATION =
            REGISTER.register("android_station", () -> build(io.github.genichimaruo.singulo.android.AndroidStationBlockEntity::new,
                    SinguloBlocks.ANDROID_STATION.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.drone.DroneStationBlockEntity>> DRONE_STATION =
            REGISTER.register("drone_station", () -> build(io.github.genichimaruo.singulo.drone.DroneStationBlockEntity::new,
                    SinguloBlocks.DRONE_STATION.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.drone.DronePortBlockEntity>> DRONE_PORT =
            REGISTER.register("drone_port", () -> build(io.github.genichimaruo.singulo.drone.DronePortBlockEntity::new,
                    SinguloBlocks.DRONE_PORT.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity>> HORIZON_VAULT =
            REGISTER.register("horizon_vault", () -> build(io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity::new,
                    SinguloBlocks.HORIZON_VAULT.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.drone.FluidDronePortBlockEntity>> FLUID_DRONE_PORT =
            REGISTER.register("fluid_drone_port", () -> build(io.github.genichimaruo.singulo.drone.FluidDronePortBlockEntity::new,
                    SinguloBlocks.FLUID_DRONE_PORT.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity>> ANDROID_WORK_CONSOLE =
            REGISTER.register("android_work_console", () -> build(io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity::new, SinguloBlocks.ANDROID_WORK_CONSOLE.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity>> ANDROID_SUPPLY_PORT =
            REGISTER.register("android_supply_port", () -> build(io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity::new, SinguloBlocks.ANDROID_SUPPLY_PORT.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.dye.RgbDyeStationBlockEntity>> RGB_DYE_STATION =
            REGISTER.register("rgb_dye_station", () -> build(io.github.genichimaruo.singulo.dye.RgbDyeStationBlockEntity::new, SinguloBlocks.RGB_DYE_STATION.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.tailor.TailoringTableBlockEntity>> ANDROID_TAILORING_TABLE =
            REGISTER.register("android_tailoring_table", () -> build(io.github.genichimaruo.singulo.tailor.TailoringTableBlockEntity::new, SinguloBlocks.ANDROID_TAILORING_TABLE.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.AndroidUpgradeBenchBlockEntity>> ANDROID_UPGRADE_BENCH =
            REGISTER.register("android_upgrade_bench", () -> build(io.github.genichimaruo.singulo.android.AndroidUpgradeBenchBlockEntity::new, SinguloBlocks.ANDROID_UPGRADE_BENCH.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity>> LURE_BEACON =
            REGISTER.register("lure_beacon", () -> build(io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity::new, SinguloBlocks.LURE_BEACON.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity>> BEAM_TURRET =
            REGISTER.register("beam_turret", () -> build(io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity::turret, SinguloBlocks.BEAM_TURRET.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.raid.GravityWellTrapBlockEntity>> GRAVITY_WELL_TRAP =
            REGISTER.register("gravity_well_trap", () -> build(io.github.genichimaruo.singulo.raid.GravityWellTrapBlockEntity::new, SinguloBlocks.GRAVITY_WELL_TRAP.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity>> JAMMER_TOWER =
            REGISTER.register("jammer_tower", () -> build(io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity::jammer, SinguloBlocks.JAMMER_TOWER.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.control.FactoryControllerBlockEntity>> FACTORY_CONTROLLER =
            REGISTER.register("factory_controller", () -> build(io.github.genichimaruo.singulo.control.FactoryControllerBlockEntity::new,
                    SinguloBlocks.FACTORY_CONTROLLER.get()));
    /** 机のモニターの記録（0.26.0）。 */
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity>> FACTORY_MONITOR =
            REGISTER.register("factory_monitor", () -> build(io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity::new,
                    SinguloBlocks.DESK_MONITOR.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity>> ANTI_AIR_LASER_TOWER =
            REGISTER.register("anti_air_laser_tower", () -> build(io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity::antiAir,
                    SinguloBlocks.ANTI_AIR_LASER_TOWER.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.food.FoodPrinterBlockEntity>> FOOD_PRINTER =
            REGISTER.register("food_printer", () -> build(io.github.genichimaruo.singulo.food.FoodPrinterBlockEntity::new, SinguloBlocks.FOOD_PRINTER.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity>> ANDROID_DELIVERY_PORT =
            REGISTER.register("android_delivery_port", () -> build(io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity::new, SinguloBlocks.ANDROID_DELIVERY_PORT.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity>> ANDROID_WORKBENCH =
            REGISTER.register("android_workbench", () -> build(io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity::new, SinguloBlocks.ANDROID_WORKBENCH.get(),
                    SinguloBlocks.ADVANCED_ANDROID_WORKBENCH.get(), SinguloBlocks.QUANTUM_ANDROID_WORKBENCH.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity>> ANDROID_RECIPE_RACK =
            REGISTER.register("android_recipe_rack", () -> build(io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity::new, SinguloBlocks.ANDROID_RECIPE_RACK.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.ruin.lab.SlidingDoorBlockEntity>> SLIDING_DOOR =
            REGISTER.register("sliding_door", () -> build(io.github.genichimaruo.singulo.ruin.lab.SlidingDoorBlockEntity::new,
                    SinguloBlocks.LAB_DOOR.get(), SinguloBlocks.WHITE_SLIDING_DOOR.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity>> ANDROID_FABRICATOR =
            REGISTER.register("ruin_android_fabricator", () -> build(io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity::new,
                    SinguloBlocks.RUIN_ANDROID_FABRICATOR.get()));

    public static final Supplier<BlockEntityType<SealConsoleBlockEntity>> SEAL_CONSOLE = REGISTER.register("seal_console",
            () -> build(SealConsoleBlockEntity::new, SinguloBlocks.SEAL_CONSOLE.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.ruin.GuardianCoreBlockEntity>> GUARDIAN_CORE =
            REGISTER.register("guardian_core", () -> build(io.github.genichimaruo.singulo.ruin.GuardianCoreBlockEntity::new,
                    SinguloBlocks.GUARDIAN_CORE.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.ruin.EchoProjectorBlockEntity>> ECHO_PROJECTOR =
            REGISTER.register("echo_projector", () -> build(io.github.genichimaruo.singulo.ruin.EchoProjectorBlockEntity::new,
                    SinguloBlocks.ECHO_PROJECTOR.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.ruin.FactoryLineBlockEntity>> FACTORY_LINE =
            REGISTER.register("factory_line", () -> build(io.github.genichimaruo.singulo.ruin.FactoryLineBlockEntity::new,
                    SinguloBlocks.FACTORY_LINE.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.ruin.lab.ReactorConsoleBlockEntity>> REACTOR_CONSOLE =
            REGISTER.register("lab_reactor_console", () -> build(io.github.genichimaruo.singulo.ruin.lab.ReactorConsoleBlockEntity::new,
                    SinguloBlocks.REACTOR_CONSOLE.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.machine.NeutrinoObservatoryBlockEntity>> NEUTRINO_OBSERVATORY =
            REGISTER.register("neutrino_observatory", () -> build(io.github.genichimaruo.singulo.machine.NeutrinoObservatoryBlockEntity::new,
                    SinguloBlocks.NEUTRINO_OBSERVATORY.get()));

    public static final Supplier<BlockEntityType<GravitationalWaveDetectorBlockEntity>> GRAVITATIONAL_WAVE_DETECTOR =
            REGISTER.register("gravitational_wave_detector", () -> build(GravitationalWaveDetectorBlockEntity::new,
                    SinguloBlocks.GRAVITATIONAL_WAVE_DETECTOR.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity>> GENESIS_CORE =
            REGISTER.register("genesis_core", () -> build(io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity::new,
                    SinguloBlocks.GENESIS_CORE.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlockEntity>> GALAXY_PROJECTOR =
            REGISTER.register("galaxy_projector", () -> build(io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlockEntity::new,
                    SinguloBlocks.GALAXY_PROJECTOR.get(), SinguloBlocks.GRAND_GALAXY_PROJECTOR.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity>> OBSERVATORY =
            REGISTER.register("observatory_core", () -> build(io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity::new,
                    SinguloBlocks.OBSERVATORY_CORE.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.pipe.CreativeFluidTrashBlock.Sink>> CREATIVE_FLUID_TRASH =
            REGISTER.register("creative_fluid_trash", () -> build(io.github.genichimaruo.singulo.pipe.CreativeFluidTrashBlock.Sink::new,
                    SinguloBlocks.CREATIVE_FLUID_TRASH.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.pipe.FluidPumpBlockEntity>> FLUID_PUMP =
            REGISTER.register("fluid_pump", () -> build(io.github.genichimaruo.singulo.pipe.FluidPumpBlockEntity::new, SinguloBlocks.FLUID_PUMP.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.pipe.FluidPipeBlockEntity>> FLUID_PIPE = REGISTER.register("fluid_pipe",
            () -> build(io.github.genichimaruo.singulo.pipe.FluidPipeBlockEntity::new, SinguloBlocks.FLUID_PIPE.get(),
                    SinguloBlocks.VACUUM_JACKETED_PIPE.get(), SinguloBlocks.SUPERFLUID_CONDUIT.get(), SinguloBlocks.HORIZON_DUCT.get()));
    public static final Supplier<BlockEntityType<CableBlockEntity>> CABLE = REGISTER.register("cable",
            () -> build(CableBlockEntity::new, SinguloBlocks.COPPER_WIRE.get(), SinguloBlocks.SUPERCONDUCTING_CABLE.get(),
                    SinguloBlocks.TOPOLOGICAL_WIRE.get(), SinguloBlocks.HORIZON_BUS.get()));

    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlockEntity>> RAYLEIGH_PANEL =
            REGISTER.register("rayleigh_panel", () -> build(io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlockEntity::new,
                    SinguloBlocks.LAB_RAYLEIGH_PANEL.get(), SinguloBlocks.RAYLEIGH_PANEL.get()));
    public static final Supplier<BlockEntityType<io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlockEntity>> ARTIFICIAL_SKY_PANEL =
            REGISTER.register("artificial_sky_panel", () -> build(io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlockEntity::new,
                    SinguloBlocks.ARTIFICIAL_SKY_PANEL.get()));
    public static final Supplier<BlockEntityType<CameraBlockEntity>> SECURITY_CAMERA =
            REGISTER.register("security_camera", () -> build(CameraBlockEntity::create,
                    SinguloBlocks.SECURITY_CAMERA.get(), SinguloBlocks.PANORAMIC_CAMERA.get(), SinguloBlocks.MOTION_CAMERA.get()));
    public static final Supplier<BlockEntityType<CoveredConduitBlockEntity>> SIGNAL_CABLE =
            REGISTER.register("signal_cable", () -> build(CoveredConduitBlockEntity::new,
                    SinguloBlocks.SKY_PANEL_CABLE.get(), SinguloBlocks.VIDEO_CABLE.get()));
    public static final Supplier<BlockEntityType<CameraRepeaterBlockEntity>> CAMERA_REPEATER =
            REGISTER.register("camera_repeater", () -> build(CameraRepeaterBlockEntity::new, SinguloBlocks.CAMERA_REPEATER.get()));
    public static final Supplier<BlockEntityType<SplitMonitorBlockEntity>> SPLIT_MONITOR =
            REGISTER.register("split_monitor", () -> build(SplitMonitorBlockEntity::new, SinguloBlocks.SPLIT_MONITOR.get()));
    public static final Supplier<BlockEntityType<SurveillanceServerBlockEntity>> SURVEILLANCE_SERVER =
            REGISTER.register("surveillance_server", () -> build(SurveillanceServerBlockEntity::new, SinguloBlocks.SURVEILLANCE_SERVER.get()));
    public static final Supplier<BlockEntityType<CameraControllerBlockEntity>> CAMERA_CONTROLLER =
            REGISTER.register("camera_controller", () -> build(CameraControllerBlockEntity::new,
                    SinguloBlocks.CAMERA_CONTROLLER.get(), SinguloBlocks.SKY_PANEL_CONTROLLER.get()));
    public static final Supplier<BlockEntityType<CameraMonitorBlockEntity>> CAMERA_MONITOR =
            REGISTER.register("camera_monitor", () -> build(CameraMonitorBlockEntity::new, SinguloBlocks.CAMERA_MONITOR.get()));

    @SuppressWarnings("DataFlowIssue")
    private static <T extends BlockEntity> BlockEntityType<T> build(BlockEntityType.BlockEntitySupplier<T> factory, Block... blocks) {
        return BlockEntityType.Builder.of(factory, blocks).build(null);
    }

    private SinguloBlockEntities() {}
}
