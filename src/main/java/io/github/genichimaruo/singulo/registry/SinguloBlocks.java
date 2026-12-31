package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.generated.ServerConfig;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.block.MixedGlassSlab;
import io.github.genichimaruo.singulo.cable.CableBlock;
import io.github.genichimaruo.singulo.camera.CameraBlock;
import io.github.genichimaruo.singulo.camera.CameraControllerBlock;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlock;
import io.github.genichimaruo.singulo.camera.CameraRepeaterBlock;
import io.github.genichimaruo.singulo.camera.MotionCameraBlock;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlock;
import io.github.genichimaruo.singulo.camera.SurveillanceServerBlock;
import io.github.genichimaruo.singulo.camera.VideoCableBlock;
import io.github.genichimaruo.singulo.generated.GeneratedContent;
import io.github.genichimaruo.singulo.generated.GeneratedContent.BlockDef;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.CatalystDeviceBlockEntity;
import io.github.genichimaruo.singulo.machine.CosmicMuonCollectorBlockEntity;
import io.github.genichimaruo.singulo.multiblock.StrangeMatterCollectorBlockEntity;
import io.github.genichimaruo.singulo.machine.CryogenicTurbineBlockEntity;
import io.github.genichimaruo.singulo.machine.DegenerateFurnaceBlockEntity;
import io.github.genichimaruo.singulo.machine.InertialStabilizerBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlock;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.ProbeStationBlockEntity;
import io.github.genichimaruo.singulo.machine.QuantumHeatEngineBlockEntity;
import io.github.genichimaruo.singulo.machine.SimpleMachineBlock;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorBlock;
import io.github.genichimaruo.singulo.machine.WorldlineAnchorBlockEntity;
import io.github.genichimaruo.singulo.multiblock.GlassPartBlock;
import io.github.genichimaruo.singulo.multiblock.MultiblockControllerBlock;
import io.github.genichimaruo.singulo.multiblock.MultiblockPart;
import io.github.genichimaruo.singulo.multiblock.PartBlock;
import io.github.genichimaruo.singulo.multiblock.PortBlock;
import io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity;
import io.github.genichimaruo.singulo.ruin.GravitationalWaveDetectorBlockEntity;
import io.github.genichimaruo.singulo.ruin.GuardDockBlock;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlock;
import io.github.genichimaruo.singulo.ruin.SealConsoleBlock;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SinguloBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Singulo.MODID);

    /** 圧縮ブロックなど、ただ置けるだけのブロック（生成表から）。 */
    public static final Map<String, DeferredBlock<Block>> SIMPLE = new LinkedHashMap<>();

    static {
        for (BlockDef def : GeneratedContent.BLOCKS) {
            SIMPLE.put(def.id(), BLOCKS.registerSimpleBlock(def.id(), () -> BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE).strength(5.0F, 12.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.NETHERITE_BLOCK)));
        }
    }

    /** 汎用加工装置（1マス）。 */
    public static final Map<MachineType, DeferredBlock<MachineBlock>> MACHINES = new EnumMap<>(MachineType.class);
    /** マルチブロックのコントローラ。 */
    public static final Map<MachineType, DeferredBlock<MultiblockControllerBlock>> CONTROLLERS = new EnumMap<>(MachineType.class);

    static {
        for (MachineType type : MachineType.values()) {
            if (!type.isMultiblock()) {
                MACHINES.put(type, BLOCKS.register(type.id(), registryId -> new MachineBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), type)));
            }
        }
        CONTROLLERS.put(MachineType.CRYOGENIC_COOLING_TOWER, BLOCKS.register("cooling_tower_controller",
                registryId -> new MultiblockControllerBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), MachineType.CRYOGENIC_COOLING_TOWER)));
        CONTROLLERS.put(MachineType.PARTICLE_ACCELERATOR, BLOCKS.register("accelerator_controller",
                registryId -> new MultiblockControllerBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), MachineType.PARTICLE_ACCELERATOR)));
        CONTROLLERS.put(MachineType.DEGENERATE_COMPACTOR, BLOCKS.register("degenerate_compactor_controller",
                registryId -> new MultiblockControllerBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), MachineType.DEGENERATE_COMPACTOR)));
        CONTROLLERS.put(MachineType.CASIMIR_CAVITY, BLOCKS.register("casimir_cavity_controller",
                registryId -> new MultiblockControllerBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), MachineType.CASIMIR_CAVITY)));
    }

    // ---- マルチブロックの部品（決まった形のもの。形は multiblock/Shapes）
    public static final DeferredBlock<PartBlock> COOLING_TOWER_BASE = part("cooling_tower_base", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> COOLING_TOWER_CASING = part("cooling_tower_casing", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<GlassPartBlock> COOLING_TOWER_GLASS = glassPart("cooling_tower_glass");
    public static final DeferredBlock<PartBlock> COOLING_TOWER_COOLANT_BAND = part("cooling_tower_coolant_band", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> COOLING_TOWER_RIM = part("cooling_tower_rim", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<GlassPartBlock> COOLING_TOWER_GRATE = glassPart("cooling_tower_grate");
    public static final DeferredBlock<PartBlock> HEAT_EXCHANGE_CORE = part("cooling_tower_heat_exchange_core", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> DEGENERATE_COMPACTOR_FRAME = part("degenerate_compactor_frame", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> DEGENERATE_COMPACTOR_PLATE = part("degenerate_compactor_plate", MultiblockPart.Role.STRUCTURE);
    /** コラプサー内張り（加工するマルチブロックの外装板の位置に置くと速くなる。{@link io.github.genichimaruo.singulo.multiblock.CollapsarLining}）。 */
    public static final DeferredBlock<PartBlock> COLLAPSAR_LINING = part("collapsar_lining", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> DEGENERATE_COMPACTOR_RAM = part("degenerate_compactor_ram", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> DEGENERATE_COMPACTOR_ANVIL = part("degenerate_compactor_anvil", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> DEGENERATE_COMPACTOR_VENT = part("degenerate_compactor_vent", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<GlassPartBlock> DEGENERATE_COMPACTOR_WINDOW = glassPart("degenerate_compactor_window");
    public static final DeferredBlock<PartBlock> CASIMIR_CAVITY_FRAME = part("casimir_cavity_frame", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> CASIMIR_CAVITY_PUMP = part("casimir_cavity_pump", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> MIRROR_PLATE = part("casimir_cavity_mirror_plate", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> CASIMIR_CAVITY_WALL = part("casimir_cavity_wall", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> CASIMIR_CAVITY_SHIELD = part("casimir_cavity_shield", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<GlassPartBlock> CASIMIR_CAVITY_WINDOW = glassPart("casimir_cavity_window");
    public static final DeferredBlock<PartBlock> DEGENERATE_FURNACE_FRAME = part("degenerate_furnace_frame", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> DEGENERATE_FURNACE_SHELL = part("degenerate_furnace_shell", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> DEGENERATE_FURNACE_PISTON = part("degenerate_furnace_piston", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> DEGENERATE_FURNACE_FIN = part("degenerate_furnace_fin", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> DEGENERATE_FURNACE_TUBE = part("degenerate_furnace_tube", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<GlassPartBlock> DEGENERATE_FURNACE_WINDOW = glassPart("degenerate_furnace_window");
    public static final DeferredBlock<PartBlock> SHIELD_TOWER_PLINTH = part("shield_tower_plinth", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> SHIELD_TOWER_COIL = part("shield_tower_coil", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> SHIELD_TOWER_BODY = part("shield_tower_body", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<GlassPartBlock> SHIELD_TOWER_WAVEGUIDE = glassPart("shield_tower_waveguide");
    public static final DeferredBlock<PartBlock> SHIELD_TOWER_CROWN = part("shield_tower_crown", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> TIPLER_FRAME = part("tipler_frame", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> TIPLER_HOUSING = part("tipler_housing", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> TIPLER_BEARING = part("tipler_bearing", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<GlassPartBlock> TIPLER_WINDOW = glassPart("tipler_window");
    public static final DeferredBlock<PartBlock> TIPLER_HOLDER = part("tipler_holder", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> WORMHOLE_GENERATOR_SHELL = part("wormhole_generator_shell", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> WORMHOLE_GENERATOR_COIL = part("wormhole_generator_coil", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> WORMHOLE_GENERATOR_FOCUSER = part("wormhole_generator_focuser", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<GlassPartBlock> WORMHOLE_GENERATOR_WINDOW = glassPart("wormhole_generator_window");
    // 降着ジェット鍛造炉（形は forge.JetForgeLayout）
    public static final DeferredBlock<PartBlock> JET_FORGE_FOUNDATION = part("jet_forge_foundation", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> JET_FORGE_CONFINEMENT_COIL = part("jet_forge_confinement_coil", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> JET_FORGE_COLLIMATOR = part("jet_forge_collimator", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> JET_FORGE_HEAT_SINK = part("jet_forge_heat_sink", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> JET_FORGE_TRUSS = part("jet_forge_truss", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> JET_FORGE_LEVITATOR = part("jet_forge_levitator", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> JET_FORGE_COLLECTOR = part("jet_forge_collector", MultiblockPart.Role.STRUCTURE);
    // 粒子加速器・ペンローズ・リアクター
    public static final DeferredBlock<PartBlock> ACCELERATOR_TUBE = BLOCKS.register("accelerator_tube", registryId -> new io.github.genichimaruo.singulo.multiblock.AcceleratorPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), MultiblockPart.Role.ACCELERATOR_TUBE));
    public static final DeferredBlock<PartBlock> FOCUSING_MAGNET = BLOCKS.register("accelerator_focusing_magnet", registryId -> new io.github.genichimaruo.singulo.multiblock.AcceleratorPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), MultiblockPart.Role.FOCUSING_MAGNET));
    public static final DeferredBlock<PartBlock> REACTOR_SHELL = part("reactor_shell", MultiblockPart.Role.REACTOR_SHELL);
    public static final DeferredBlock<PartBlock> GYRO_DRIVE = part("reactor_gyro_drive", MultiblockPart.Role.GYRO_DRIVE);
    public static final DeferredBlock<PortBlock> EXTRACTION_PORT = BLOCKS.register("reactor_extraction_port",
            registryId -> new PortBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), MultiblockPart.Role.EXTRACTION_PORT));
    public static final DeferredBlock<PartBlock> REACTOR_STABILIZER = part("reactor_stabilizer", MultiblockPart.Role.REACTOR_STABILIZER);
    /** 炉心質量警報器（炉殻の代わりにどこにでも置ける。質量が上限に達すると赤石信号を出す）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.multiblock.SignalPartBlock> REACTOR_MASS_ALARM = BLOCKS.register(
            "reactor_mass_alarm", registryId -> new io.github.genichimaruo.singulo.multiblock.SignalPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    MultiblockPart.Role.MASS_ALARM));
    /** マルチブロック搬入出ポート（どのマルチブロックでも、外装板の代わりに置ける。加速器はコントローラの左右）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.multiblock.MultiblockPortBlock> MULTIBLOCK_PORT =
            BLOCKS.register("multiblock_port", registryId -> new io.github.genichimaruo.singulo.multiblock.MultiblockPortBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    /** ワームホール生成器ポート（生成器の外殻の代わりに置く受電・搬出口。働きはマルチブロック搬入出ポートと同じ）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.multiblock.MultiblockPortBlock> WORMHOLE_GENERATOR_PORT =
            BLOCKS.register("wormhole_generator_port", registryId -> new io.github.genichimaruo.singulo.multiblock.MultiblockPortBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));

    /** 野良ブラックホール（リアクターが崩壊したあとに残る。壊せない）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.reactor.RogueBlackHoleBlock> ROGUE_BLACK_HOLE = BLOCKS.register(
            "rogue_black_hole", registryId -> new io.github.genichimaruo.singulo.reactor.RogueBlackHoleBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))
                    .mapColor(MapColor.COLOR_BLACK).strength(-1.0F, 3_600_000.0F).noLootTable().noCollision().noOcclusion()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** 炉心制御装置（ペンローズ・リアクターのコントローラ）。 */
    public static final DeferredBlock<SimpleMachineBlock<PenroseReactorBlockEntity>> CORE_CONTROLLER = BLOCKS.register(
            "reactor_core_controller", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.PENROSE_REACTOR, PenroseReactorBlockEntity::new, PenroseReactorBlockEntity::serverTick));

    // ---- 1マスの装置（汎用加工装置以外）
    public static final DeferredBlock<ThermoelectricGeneratorBlock> THERMOELECTRIC_GENERATOR = BLOCKS.register(
            "thermoelectric_generator", registryId -> new ThermoelectricGeneratorBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<SimpleMachineBlock<CryogenicTurbineBlockEntity>> CRYOGENIC_TURBINE = BLOCKS.register(
            "cryogenic_turbine", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.CRYOGENIC_TURBINE, CryogenicTurbineBlockEntity::new, CryogenicTurbineBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.machine.MuonFusionReactorBlockEntity>> MUON_FUSION_REACTOR = BLOCKS.register(
            "muon_fusion_reactor", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.MUON_FUSION_REACTOR,
                    io.github.genichimaruo.singulo.machine.MuonFusionReactorBlockEntity::new,
                    io.github.genichimaruo.singulo.machine.MuonFusionReactorBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.machine.HydrogenFuelCellBlockEntity>> HYDROGEN_FUEL_CELL = BLOCKS.register(
            "hydrogen_fuel_cell", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.HYDROGEN_FUEL_CELL,
                    io.github.genichimaruo.singulo.machine.HydrogenFuelCellBlockEntity::new,
                    io.github.genichimaruo.singulo.machine.HydrogenFuelCellBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<SmesCellBlockEntity>> SMES_CELL = BLOCKS.register(
            "smes_cell", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.SMES_CELL, SmesCellBlockEntity::new, SmesCellBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<CosmicMuonCollectorBlockEntity>> COSMIC_MUON_COLLECTOR = BLOCKS.register(
            "cosmic_muon_collector", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.COSMIC_MUON_COLLECTOR, CosmicMuonCollectorBlockEntity::new,
                    CosmicMuonCollectorBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<StrangeMatterCollectorBlockEntity>> STRANGE_MATTER_COLLECTOR = BLOCKS.register(
            "strange_matter_collector", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.STRANGE_MATTER_COLLECTOR, StrangeMatterCollectorBlockEntity::new,
                    StrangeMatterCollectorBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<QuantumHeatEngineBlockEntity>> QUANTUM_HEAT_ENGINE = BLOCKS.register(
            "quantum_heat_engine", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.QUANTUM_HEAT_ENGINE, QuantumHeatEngineBlockEntity::new, CatalystDeviceBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<InertialStabilizerBlockEntity>> INERTIAL_STABILIZER = BLOCKS.register(
            "inertial_stabilizer", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.INERTIAL_STABILIZER, InertialStabilizerBlockEntity::new, CatalystDeviceBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<DegenerateFurnaceBlockEntity>> DEGENERATE_FURNACE_CONTROLLER =
            BLOCKS.register("degenerate_furnace_controller", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.DEGENERATE_FURNACE, DegenerateFurnaceBlockEntity::new, CatalystDeviceBlockEntity::serverTick));
    /** アンドロイド組立ステーション（護衛のアンドロイドを印刷する）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.android.AndroidStationBlock> ANDROID_STATION = BLOCKS.register(
            "android_station", registryId -> new io.github.genichimaruo.singulo.android.AndroidStationBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    /** ドローン輸送: ドローン・ステーション（印刷して待機させる）と発着ポート（梱包して送る・受け取る）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.drone.DroneBlocks.Station> DRONE_STATION = BLOCKS.register(
            "drone_station", registryId -> new io.github.genichimaruo.singulo.drone.DroneBlocks.Station(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.drone.DroneBlocks.Port> DRONE_PORT = BLOCKS.register(
            "drone_port", registryId -> new io.github.genichimaruo.singulo.drone.DroneBlocks.Port(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    /** ワームホール航路標識: ワームホールの両方の口のそばに置くと、ドローンが口をくぐって別の次元のポートへ荷物を届け、同じ口で帰ってくる。 */
    public static final DeferredBlock<Block> WORMHOLE_DRONE_BEACON = BLOCKS.register("wormhole_drone_beacon",
            registryId -> new Block(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion().lightLevel(s -> 10)));
    /** 事象の地平線倉庫（1種類の物を中の小さなブラックホールに約10億個まで）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.storage.HorizonVaultBlock> HORIZON_VAULT = BLOCKS.register(
            "horizon_vault", registryId -> new io.github.genichimaruo.singulo.storage.HorizonVaultBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()));
    /** 液体のドローン発着ポート（液体カプセルに詰めて送る・受け取る）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.drone.DroneBlocks.FluidPort> FLUID_DRONE_PORT = BLOCKS.register(
            "fluid_drone_port", registryId -> new io.github.genichimaruo.singulo.drone.DroneBlocks.FluidPort(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    /** アンドロイドの作業（自動化）: 作業指令台（資材口とレシピの記録を兼ねる）・資材口・納品口・レシピ棚。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.android.work.WorkConsoleBlock> ANDROID_WORK_CONSOLE = BLOCKS.register(
            "android_work_console", registryId -> new io.github.genichimaruo.singulo.android.work.WorkConsoleBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity>> ANDROID_SUPPLY_PORT = BLOCKS.register(
            "android_supply_port", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.ANDROID_SUPPLY_PORT,
                    io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity::new, (l, p, s, be) -> be.eyes().tick(l, p, s)));
    /** RGB染色台（0.18.0）。好きな色に染める。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.dye.RgbDyeStationBlockEntity>> RGB_DYE_STATION = BLOCKS.register(
            "rgb_dye_station", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.RGB_DYE_STATION,
                    io.github.genichimaruo.singulo.dye.RgbDyeStationBlockEntity::new,
                    io.github.genichimaruo.singulo.dye.RgbDyeStationBlockEntity::serverTick));
    /** アンドロイド仕立て台（1.0.0）。アンドロイドの装飾と服を作る。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.tailor.TailoringTableBlockEntity>> ANDROID_TAILORING_TABLE = BLOCKS.register(
            "android_tailoring_table", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.ANDROID_TAILORING_TABLE,
                    io.github.genichimaruo.singulo.tailor.TailoringTableBlockEntity::new, null));
    /** アンドロイドメモリ改良台（0.24.0）。メモリの改良を1段ずつ上げる。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.android.AndroidUpgradeBenchBlockEntity>> ANDROID_UPGRADE_BENCH = BLOCKS.register(
            "android_upgrade_bench", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.ANDROID_UPGRADE_BENCH,
                    io.github.genichimaruo.singulo.android.AndroidUpgradeBenchBlockEntity::new,
                    io.github.genichimaruo.singulo.android.AndroidUpgradeBenchBlockEntity::serverTick));
    /** 誘引ビーコン（0.25.0）。遺構の部隊を呼んで防衛戦をする。防衛戦の間は壊せず、爆発にも壊されない。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.raid.LureBeaconBlock> LURE_BEACON = BLOCKS.register(
            "lure_beacon", registryId -> new io.github.genichimaruo.singulo.raid.LureBeaconBlock(
                    machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion().explosionResistance(3_600_000F)));
    /** 守りの設備（0.25.0）: 粒子ビーム砲台と待ち伏せジャマー塔（電力）、自己修復の装甲壁、重力井戸の罠。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity>> BEAM_TURRET = BLOCKS.register(
            "beam_turret", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), SinguloBlockEntities.BEAM_TURRET,
                    io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity::turret,
                    io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity>> JAMMER_TOWER = BLOCKS.register(
            "jammer_tower", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), SinguloBlockEntities.JAMMER_TOWER,
                    io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity::jammer,
                    io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity::serverTick));
    /** 制御ターミナル（0.26.0）: プログラムで工場と拠点を見張り、信号・装置・注文・アンドロイドへの指令を出す。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.control.FactoryControllerBlock> FACTORY_CONTROLLER = BLOCKS.register(
            "factory_controller", registryId -> new io.github.genichimaruo.singulo.control.FactoryControllerBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()
                    // 2ブロックの装置: ピストンで片方だけ動かされないようにする（上の段はブロックエンティティを持たない）
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** 対空レーザー塔（0.26.0）: 空の敵だけを撃つ。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity>> ANTI_AIR_LASER_TOWER = BLOCKS.register(
            "anti_air_laser_tower", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), SinguloBlockEntities.ANTI_AIR_LASER_TOWER,
                    io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity::antiAir,
                    io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity::serverTick));
    public static final DeferredBlock<io.github.genichimaruo.singulo.raid.RaidArmorWallBlock> REGENERATING_ARMOR_WALL = BLOCKS.register(
            "regenerating_armor_wall", registryId -> new io.github.genichimaruo.singulo.raid.RaidArmorWallBlock(
                    machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).strength(8.0F, 1200F).noOcclusion()));
    public static final DeferredBlock<io.github.genichimaruo.singulo.raid.GravityWellTrapBlock> GRAVITY_WELL_TRAP = BLOCKS.register(
            "gravity_well_trap", registryId -> new io.github.genichimaruo.singulo.raid.GravityWellTrapBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()));
    /** 防衛戦の架橋係が置くホログラムの足場（アイテムなし。防衛戦が終わると消える）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.raid.RaidHologramBlock> RAID_HOLOGRAM = BLOCKS.register(
            "raid_hologram", registryId -> new io.github.genichimaruo.singulo.raid.RaidHologramBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))
                    .mapColor(net.minecraft.world.level.material.MapColor.COLOR_LIGHT_BLUE).strength(0.3F).sound(net.minecraft.world.level.block.SoundType.AMETHYST)
                    .lightLevel(s -> 7).noOcclusion().noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)
                    .isValidSpawn((s, l, p, t) -> false).isRedstoneConductor((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));
    /** フードプリンター（0.18.0）。食材から宇宙食を印刷する。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.food.FoodPrinterBlock> FOOD_PRINTER = BLOCKS.register(
            "food_printer", registryId -> new io.github.genichimaruo.singulo.food.FoodPrinterBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity>> ANDROID_DELIVERY_PORT = BLOCKS.register(
            "android_delivery_port", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.ANDROID_DELIVERY_PORT,
                    io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity::new,
                    io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity>> ANDROID_WORKBENCH = BLOCKS.register(
            "android_workbench", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.ANDROID_WORKBENCH,
                    io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity::new, (l, p, s, be) -> be.eyes().tick(l, p, s)));
    /** 上位のアンドロイド作業台（段階3・4。速く作り、預かり箱が大きい）。同じブロックエンティティで、段階はブロックで決まる。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity>> ADVANCED_ANDROID_WORKBENCH = BLOCKS.register(
            "advanced_android_workbench", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.ANDROID_WORKBENCH,
                    io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity::new, (l, p, s, be) -> be.eyes().tick(l, p, s)));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity>> QUANTUM_ANDROID_WORKBENCH = BLOCKS.register(
            "quantum_android_workbench", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.ANDROID_WORKBENCH,
                    io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity::new, (l, p, s, be) -> be.eyes().tick(l, p, s)));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity>> ANDROID_RECIPE_RACK = BLOCKS.register(
            "android_recipe_rack", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.ANDROID_RECIPE_RACK,
                    io.github.genichimaruo.singulo.android.work.RecipeRackBlockEntity::new, (l, p, s, be) -> be.eyes().tick(l, p, s)));
    public static final DeferredBlock<SimpleMachineBlock<ProbeStationBlockEntity>> PROBE_STATION = BLOCKS.register(
            "probe_station", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.PROBE_STATION, ProbeStationBlockEntity::new, CatalystDeviceBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<SmesCellBlockEntity.Module>> SMES_MODULE = BLOCKS.register(
            "smes_module", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.SMES_MODULE, SmesCellBlockEntity.Module::new, SmesCellBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<WorldlineAnchorBlockEntity>> WORLDLINE_ANCHOR_SMALL = BLOCKS.register(
            "worldline_anchor", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.WORLDLINE_ANCHOR, WorldlineAnchorBlockEntity::new, CatalystDeviceBlockEntity::serverTick));

    // ---- 段階5の特異点技術
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.machine.AdvancedWorldlineAnchorBlockEntity>>
            WORLDLINE_ANCHOR_ADVANCED = BLOCKS.register("advanced_worldline_anchor", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.WORLDLINE_ANCHOR_ADVANCED,
                    io.github.genichimaruo.singulo.machine.AdvancedWorldlineAnchorBlockEntity::new, CatalystDeviceBlockEntity::serverTick));
    /** イベントホライズン・シールド発生塔のコア（塔の底の中央に置く）。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity>> SHIELD_TOWER_CORE =
            BLOCKS.register("shield_tower_core", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.SHIELD_TOWER, io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity::new,
                    CatalystDeviceBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.darkmatter.HaloCollectorBlockEntity>> HALO_COLLECTOR =
            BLOCKS.register("halo_collector", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.HALO_COLLECTOR, io.github.genichimaruo.singulo.darkmatter.HaloCollectorBlockEntity::new, io.github.genichimaruo.singulo.darkmatter.HaloCollectorBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity>> CONTAINMENT_TANK =
            BLOCKS.register("gravitational_containment_tank", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.CONTAINMENT_TANK, io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity::new,
                    io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity::serverTick));
    /** 降着ジェット鍛造炉の制御核（土台の手前の枝の先に置く）。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.forge.JetForgeBlockEntity>> JET_FORGE_CORE =
            BLOCKS.register("jet_forge_core", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.JET_FORGE, io.github.genichimaruo.singulo.forge.JetForgeBlockEntity::new,
                    io.github.genichimaruo.singulo.forge.JetForgeBlockEntity::serverTick,
                    io.github.genichimaruo.singulo.forge.JetForgeBlockEntity::clientTick));
    /** ワームホール生成器のコア（3×3×3 の底の中央に置く）。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.wormhole.WormholeGeneratorBlockEntity>> WORMHOLE_GENERATOR_CORE =
            BLOCKS.register("wormhole_generator_core", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.WORMHOLE_GENERATOR, io.github.genichimaruo.singulo.wormhole.WormholeGeneratorBlockEntity::new,
                    io.github.genichimaruo.singulo.wormhole.WormholeGeneratorBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.wormhole.WormholeStabilizerBlockEntity>> WORMHOLE_STABILIZER =
            BLOCKS.register("wormhole_stabilizer", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.WORMHOLE_STABILIZER, io.github.genichimaruo.singulo.wormhole.WormholeStabilizerBlockEntity::new,
                    io.github.genichimaruo.singulo.wormhole.WormholeStabilizerBlockEntity::serverTick));
    /** ワームホールの口（固定化した口を置いたもの）。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity>> WORMHOLE_MOUTH =
            BLOCKS.register("wormhole_mouth", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(),
                    SinguloBlockEntities.WORMHOLE_MOUTH, io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity::new, io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity>> WORMHOLE_PORT =
            BLOCKS.register("wormhole_port", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.WORMHOLE_PORT, io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity::new,
                    io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity::serverTick));
    public static final DeferredBlock<io.github.genichimaruo.singulo.pipe.CreativeFluidTrashBlock> CREATIVE_FLUID_TRASH =
            BLOCKS.register("creative_fluid_trash", registryId -> new io.github.genichimaruo.singulo.pipe.CreativeFluidTrashBlock(
                    machineProperties().strength(-1.0F, 3_600_000.0F).noLootTable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));

    /** クリエイティブ電源（クリエイティブ専用）。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.machine.CreativeEnergyBlockEntity>> CREATIVE_ENERGY_SOURCE =
            BLOCKS.register("creative_energy_source", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).strength(-1.0F, 3_600_000.0F),
                    SinguloBlockEntities.CREATIVE_ENERGY, io.github.genichimaruo.singulo.machine.CreativeEnergyBlockEntity::new,
                    io.github.genichimaruo.singulo.machine.CreativeEnergyBlockEntity::serverTick));
    /** ストレンジレット（危険。壊せず、磁気瓶で取り除く）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.hazard.StrangeletBlock> STRANGELET = BLOCKS.register("strangelet",
            registryId -> new io.github.genichimaruo.singulo.hazard.StrangeletBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_PURPLE)
                    .strength(-1.0F, 3_600_000.0F).noLootTable().lightLevel(s -> 10).sound(SoundType.SCULK)));
    /** ティプラー・シリンダーのコア（底の中央に置く）。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.machine.TiplerCylinderBlockEntity>> TIPLER_CORE =
            BLOCKS.register("tipler_core", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.TIPLER_CYLINDER, io.github.genichimaruo.singulo.machine.TiplerCylinderBlockEntity::new,
                    CatalystDeviceBlockEntity::serverTick, io.github.genichimaruo.singulo.machine.TiplerCylinderBlockEntity::clientTick));

    // ---- 遺構（作れない。遺構の建材と、壊せない保管庫・警備機ドック）
    public static final DeferredBlock<Block> RUIN_PANEL = ruinPanel("ruin_panel");
    public static final DeferredBlock<Block> CRACKED_RUIN_PANEL = ruinPanel("cracked_ruin_panel");
    public static final DeferredBlock<Block> MOSSY_RUIN_PANEL = ruinPanel("mossy_ruin_panel");
    /** 割れた遺構ガラスと遺構ガラス（透けて見える。硬さ・爆発への強さ・音は遺構パネルと同じ）。 */
    public static final DeferredBlock<TransparentBlock> RUIN_GLASS = glass("broken_ruin_glass", MapColor.NONE, 4.0F, 9.0F, SoundType.STONE);
    public static final DeferredBlock<TransparentBlock> INTACT_RUIN_GLASS = glass("intact_ruin_glass", MapColor.NONE, 4.0F, 9.0F,
            SoundType.STONE);
    /** 強化遺構ガラス（沈んだ炉心区画の封じ込め柱の窓。とても硬く、爆発では壊れない）。 */
    public static final DeferredBlock<TransparentBlock> REINFORCED_RUIN_GLASS = glass("reinforced_ruin_glass", MapColor.NONE, 25.0F,
            1200.0F, SoundType.GLASS);
    public static final DeferredBlock<Block> RUIN_LAMP = BLOCKS.registerSimpleBlock("ruin_lamp",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(2.0F).sound(SoundType.GLASS).lightLevel(s -> 12));
    public static final DeferredBlock<Block> RUIN_LAMP_AMBER = ruinLamp("ruin_lamp_amber");
    public static final DeferredBlock<Block> RUIN_LAMP_VERDANT = ruinLamp("ruin_lamp_verdant");
    public static final DeferredBlock<Block> RUIN_LAMP_VIOLET = ruinLamp("ruin_lamp_violet");
    public static final DeferredBlock<Block> RUIN_LAMP_CRIMSON = ruinLamp("ruin_lamp_crimson");
    // 遺構パネルの変わり種（朽ちたもの）
    public static final DeferredBlock<Block> TILED_RUIN_PANEL = ruinPanel("tiled_ruin_panel");
    public static final DeferredBlock<Block> VENTED_RUIN_PANEL = ruinPanel("vented_ruin_panel");
    public static final DeferredBlock<Block> STRIPED_RUIN_PANEL = ruinPanel("striped_ruin_panel");
    public static final DeferredBlock<Block> SCORCHED_RUIN_PANEL = ruinPanel("scorched_ruin_panel");
    // 深い遺構に残る、朽ちていない白い建材（硬く、鉄以上のツルハシで掘る）
    public static final DeferredBlock<Block> PRISTINE_RUIN_PANEL = pristine("pristine_ruin_panel", 0);
    public static final DeferredBlock<Block> PRISTINE_RUIN_TILES = pristine("pristine_ruin_tiles", 0);
    /** 柱は原木のように、置く向きで縦・横に倒れる。 */
    public static final DeferredBlock<net.minecraft.world.level.block.RotatedPillarBlock> PRISTINE_RUIN_PILLAR = BLOCKS.register(
            "pristine_ruin_pillar", registryId -> new net.minecraft.world.level.block.RotatedPillarBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))
                    .mapColor(MapColor.SNOW).strength(8.0F, 30.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)));
    public static final DeferredBlock<Block> PRISTINE_RUIN_LIGHT = pristine("pristine_ruin_light", 11);

    // ---- 自分で作れる建材（遺構の建材とは別の、新しい白いパネル）
    public static final DeferredBlock<Block> WHITE_PANEL = BLOCKS.registerSimpleBlock("white_panel",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(3.0F, 9.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.METAL));
    public static final DeferredBlock<Block> WHITE_LIGHT_PANEL = BLOCKS.registerSimpleBlock("white_light_panel",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(3.0F, 9.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.GLASS).lightLevel(s -> 15));
    /** 置いたティーカップ（アイテムはアンドロイドの装飾のティーカップ。ブロック用のアイテムは作らない）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.android.TeacupBlock> TEACUP = BLOCKS.register("teacup",
            registryId -> new io.github.genichimaruo.singulo.android.TeacupBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.SNOW)
                    .strength(0.3F).sound(SoundType.DECORATED_POT).noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    /** ビスマス結晶ブロック（溶かしたビスマスが冷えてできる、階段状の虹色の骸晶）と、その光るもの。 */
    public static final DeferredBlock<Block> BISMUTH_CRYSTAL_BLOCK = BLOCKS.registerSimpleBlock("bismuth_crystal_block",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(3.0F, 6.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.AMETHYST));
    public static final DeferredBlock<Block> GLOWING_BISMUTH_CRYSTAL = BLOCKS.registerSimpleBlock("glowing_bismuth_crystal",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(3.0F, 6.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.AMETHYST).lightLevel(s -> 12));
    /** 黒色強化パネル（黒曜石なみに爆発に強い）。 */
    public static final DeferredBlock<Block> BLACK_REINFORCED_PANEL = BLOCKS.registerSimpleBlock("black_reinforced_panel",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(20.0F, 1200.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.NETHERITE_BLOCK));
    /**
     * コラプサー強化パネル（0.23.0）: 爆発ではまず壊れず（岩盤なみの爆発への強さ）、ウィザーとエンダードラゴンにも壊されない
     * （タグ minecraft:wither_immune・dragon_immune）。ダイヤ以上のツルハシで、黒曜石なみに時間をかけて掘る。
     */
    public static final DeferredBlock<Block> COLLAPSAR_REINFORCED_PANEL = BLOCKS.registerSimpleBlock("collapsar_reinforced_panel",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(50.0F, 3_600_000.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.NETHERITE_BLOCK));
    /** 発光コラプサー強化パネル（0.23.0。コラプサー強化パネルと同じ硬さ・強さで、明るさ15）。 */
    public static final DeferredBlock<Block> COLLAPSAR_REINFORCED_LIGHT_PANEL = BLOCKS.registerSimpleBlock("collapsar_reinforced_light_panel",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(50.0F, 3_600_000.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.NETHERITE_BLOCK).lightLevel(s -> 15));
    /** 発光黒色強化パネル（0.20.0。黒色強化パネルと同じ硬さで、明るさ15）。 */
    public static final DeferredBlock<Block> BLACK_REINFORCED_LIGHT_PANEL = BLOCKS.registerSimpleBlock("black_reinforced_light_panel",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(20.0F, 1200.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.NETHERITE_BLOCK).lightLevel(s -> 15));

    /** 透けるパネル（ホワイトパネルと黒色強化パネルの系統と、四芒星の模様入り）。音はそれぞれのパネルと同じ。 */
    public static final DeferredBlock<TransparentBlock> WHITE_GLASS_PANEL = joinedGlass("white_glass_panel", MapColor.SNOW, 3.0F, 9.0F,
            SoundType.METAL);
    public static final DeferredBlock<TransparentBlock> WHITE_STAR_GLASS_PANEL = glass("white_star_glass_panel", MapColor.SNOW, 3.0F, 9.0F,
            SoundType.METAL);
    public static final DeferredBlock<TransparentBlock> BLACK_REINFORCED_GLASS = joinedGlass("black_reinforced_glass", MapColor.COLOR_BLACK,
            20.0F, 1200.0F, SoundType.NETHERITE_BLOCK);
    /** コラプサー強化ガラス（0.23.0）: コラプサー強化パネルと同じ硬さ・強さの透けるガラス。同じガラスの階段・ハーフブロックとの境目を描かない。 */
    public static final DeferredBlock<TransparentBlock> COLLAPSAR_REINFORCED_GLASS = joinedGlass("collapsar_reinforced_glass", MapColor.COLOR_BLACK,
            50.0F, 3_600_000.0F, SoundType.NETHERITE_BLOCK);
    /** 四芒星コラプサー強化ガラス（0.23.0）: 四芒星の模様が入ったコラプサー強化ガラス。強さはコラプサー強化ガラスと同じ。 */
    public static final DeferredBlock<TransparentBlock> COLLAPSAR_STAR_GLASS = glass("collapsar_star_glass", MapColor.COLOR_BLACK,
            50.0F, 3_600_000.0F, SoundType.NETHERITE_BLOCK);
    public static final DeferredBlock<TransparentBlock> BLACK_STAR_GLASS = glass("black_star_glass", MapColor.COLOR_BLACK,
            20.0F, 1200.0F, SoundType.NETHERITE_BLOCK);

    /** 白・黒・コラプサーのパネルのうち違う2つのハーフブロックを上下に重ねたもの（0.23.0。アイテムはなく、元のハーフブロックで置く）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.block.MixedPanelSlab> MIXED_PANEL_SLAB = BLOCKS.register(
            "mixed_panel_slab", registryId -> new io.github.genichimaruo.singulo.block.MixedPanelSlab(
                    BlockBehaviour.Properties.ofLegacyCopy(BLACK_REINFORCED_PANEL.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(
                            state -> state.getValue(io.github.genichimaruo.singulo.block.MixedPanelSlab.UPPER)
                                    == io.github.genichimaruo.singulo.block.MixedPanelSlab.Panel.WHITE ? MapColor.SNOW : MapColor.COLOR_BLACK)));

    /**
     * 白・黒・コラプサーのガラスのハーフブロックと、白・黒・コラプサーのパネルのハーフブロックを上下に重ねたもの（0.23.0。
     * アイテムはなく、元のハーフブロックで置く）。半分が透けるので隣を隠さない。
     */
    public static final DeferredBlock<io.github.genichimaruo.singulo.block.MixedPanelGlassSlab> MIXED_PANEL_GLASS_SLAB = BLOCKS.register(
            "mixed_panel_glass_slab", registryId -> new io.github.genichimaruo.singulo.block.MixedPanelGlassSlab(
                    BlockBehaviour.Properties.ofLegacyCopy(BLACK_REINFORCED_PANEL.get()).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()
                            .isRedstoneConductor((s, level, pos) -> false).isViewBlocking((s, level, pos) -> false)
                            .mapColor(state -> state.getValue(io.github.genichimaruo.singulo.block.MixedPanelGlassSlab.PANEL)
                                    == io.github.genichimaruo.singulo.block.MixedPanelSlab.Panel.WHITE ? MapColor.SNOW : MapColor.COLOR_BLACK)));

    public static final DeferredBlock<MixedGlassSlab> MIXED_GLASS_SLAB = BLOCKS.register(
            "mixed_glass_slab", registryId -> new MixedGlassSlab(
                    glassProperties(MapColor.SNOW, 3.0F, 9.0F, SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(
                            state -> state.getValue(MixedGlassSlab.BLACK_ON_TOP)
                                    ? MapColor.COLOR_BLACK : MapColor.SNOW)));
    /** コラプサー強化ガラスと、白か黒のガラスのハーフブロックを重ねたもの（0.23.0。アイテムはなく、元のハーフブロックで置く）。 */
    public static final DeferredBlock<MixedGlassSlab.Collapsar> MIXED_COLLAPSAR_GLASS_SLAB = BLOCKS.register(
            "mixed_collapsar_glass_slab", registryId -> new MixedGlassSlab.Collapsar(
                    glassProperties(MapColor.COLOR_BLACK, 3.0F, 9.0F, SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(
                            state -> !state.getValue(MixedGlassSlab.Collapsar.COLLAPSAR_ON_TOP)
                                    && state.getValue(MixedGlassSlab.Collapsar.OTHER) == MixedGlassSlab.Glass.WHITE
                                    ? MapColor.SNOW : MapColor.COLOR_BLACK)));

    /** アンドロイド用のガラス（遮断: アンドロイドだけ通れない、透過: アンドロイドだけ通れる。無地は隣とつながる）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.android.AndroidGlassBlock> ANDROID_BARRIER_GLASS = BLOCKS.register(
            "android_barrier_glass", registryId -> new io.github.genichimaruo.singulo.android.AndroidGlassBlock(androidGlassProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), false, true));
    public static final DeferredBlock<io.github.genichimaruo.singulo.android.AndroidGlassBlock> ANDROID_BARRIER_GLASS_PATTERNED = BLOCKS.register(
            "android_barrier_glass_patterned", registryId -> new io.github.genichimaruo.singulo.android.AndroidGlassBlock(androidGlassProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), false, false));
    public static final DeferredBlock<io.github.genichimaruo.singulo.android.AndroidGlassBlock> ANDROID_GATE_GLASS = BLOCKS.register(
            "android_gate_glass", registryId -> new io.github.genichimaruo.singulo.android.AndroidGlassBlock(androidGlassProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), true, true));
    public static final DeferredBlock<io.github.genichimaruo.singulo.android.AndroidGlassBlock> ANDROID_GATE_GLASS_PATTERNED = BLOCKS.register(
            "android_gate_glass_patterned", registryId -> new io.github.genichimaruo.singulo.android.AndroidGlassBlock(androidGlassProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), true, false));

    // ---- 隕石クレーター（地表の小さな構造物）と、雷ガラス
    /** 隕石の溶融殻（クレーターに最初からあるものだけ、星屑の結晶を育てる）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.nature.MeteoriteCrustBlock> METEORITE_CRUST = BLOCKS.register(
            "meteorite_crust", registryId -> new io.github.genichimaruo.singulo.nature.MeteoriteCrustBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))
                    .mapColor(MapColor.COLOR_BLACK).strength(5.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.BASALT)
                    .randomTicks()));
    /** 隕鉄塊（掘ると隕鉄の原石が出る。鉄以上のツルハシ）。 */
    public static final DeferredBlock<Block> METEORIC_IRON_CHUNK = BLOCKS.registerSimpleBlock("meteoric_iron_chunk",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(6.0F, 9.0F).requiresCorrectToolForDrops()
                    .sound(SoundType.ANCIENT_DEBRIS));
    /** 星屑の結晶（隕石の溶融殻の表面に育つ。壊すと星屑）。 */
    public static final DeferredBlock<net.minecraft.world.level.block.AmethystClusterBlock> STARDUST_CLUSTER = BLOCKS.register(
            "stardust_cluster", registryId -> new net.minecraft.world.level.block.AmethystClusterBlock(7.0F, 3.0F, BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))
                    .mapColor(MapColor.COLOR_LIGHT_BLUE).strength(1.5F).sound(SoundType.AMETHYST_CLUSTER).noOcclusion()
                    .lightLevel(s -> 6).forceSolidOn().pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));
    /** 隕石の核（隕石の芯に1つだけ。隕石コンパスが指す。掘ると隕鉄の原石と星屑。鉄以上のツルハシ）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.nature.MeteoriteCoreBlock> METEORITE_CORE = BLOCKS.register(
            "meteorite_core", registryId -> new io.github.genichimaruo.singulo.nature.MeteoriteCoreBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))
                    .mapColor(MapColor.COLOR_LIGHT_BLUE).strength(8.0F, 12.0F).requiresCorrectToolForDrops().sound(SoundType.ANCIENT_DEBRIS)
                    .lightLevel(s -> 7)));
    /** 雷ガラス塊（雷が落ちた砂が溶けて固まったもの。壊すと雷ガラス）。 */
    public static final DeferredBlock<Block> FULGURITE_BLOCK = BLOCKS.registerSimpleBlock("fulgurite_block",
            () -> BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(0.8F).sound(SoundType.GLASS));
    /** 深海圧力収集器と虚空捕集器（その場所に置かないと動かない）。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.nature.DeepSeaCollectorBlockEntity>> DEEP_SEA_COLLECTOR =
            BLOCKS.register("deep_sea_collector", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.DEEP_SEA_COLLECTOR, io.github.genichimaruo.singulo.nature.DeepSeaCollectorBlockEntity::new,
                    io.github.genichimaruo.singulo.nature.EnvironmentCollectorBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.nature.VoidCollectorBlockEntity>> VOID_COLLECTOR =
            BLOCKS.register("void_collector", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.VOID_COLLECTOR, io.github.genichimaruo.singulo.nature.VoidCollectorBlockEntity::new,
                    io.github.genichimaruo.singulo.nature.EnvironmentCollectorBlockEntity::serverTick));
    /** ケラウノス放電塔（人工の雷を避雷針へ撃つ）。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.nature.KeraunosTowerBlockEntity>> KERAUNOS_TOWER =
            BLOCKS.register("keraunos_tower", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(),
                    SinguloBlockEntities.KERAUNOS_TOWER, io.github.genichimaruo.singulo.nature.KeraunosTowerBlockEntity::new,
                    io.github.genichimaruo.singulo.nature.KeraunosTowerBlockEntity::serverTick));

    // ---- 重力パネル（電力の届いたパネルに乗ると、次の着地まで重力が変わる）
    public static final DeferredBlock<io.github.genichimaruo.singulo.gravity.GravityPanelBlock> LOW_GRAVITY_PANEL = BLOCKS.register(
            "low_gravity_panel", registryId -> new io.github.genichimaruo.singulo.gravity.GravityPanelBlock(gravityProperties(MapColor.SNOW).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    io.github.genichimaruo.singulo.gravity.GravityPanelBlock.Kind.LOW));
    public static final DeferredBlock<io.github.genichimaruo.singulo.gravity.GravityPanelBlock> HIGH_GRAVITY_PANEL = BLOCKS.register(
            "high_gravity_panel", registryId -> new io.github.genichimaruo.singulo.gravity.GravityPanelBlock(gravityProperties(MapColor.COLOR_BLACK).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    io.github.genichimaruo.singulo.gravity.GravityPanelBlock.Kind.HIGH));
    /** 無重力ブロック（働いている間、上の空間が無重力になる。高さは無重力コントロールボックスで変える）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.gravity.GravityPanelBlock> ZERO_GRAVITY_BLOCK = BLOCKS.register(
            "zero_gravity_block", registryId -> new io.github.genichimaruo.singulo.gravity.GravityPanelBlock(gravityProperties(MapColor.COLOR_PURPLE).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    io.github.genichimaruo.singulo.gravity.GravityPanelBlock.Kind.ZERO));
    public static final DeferredBlock<io.github.genichimaruo.singulo.gravity.ZeroGravityControllerBlock> ZERO_GRAVITY_CONTROLLER = BLOCKS.register(
            "zero_gravity_controller", registryId -> new io.github.genichimaruo.singulo.gravity.ZeroGravityControllerBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.construction.ConstructionStationBlock> CONSTRUCTION_STATION = BLOCKS.register(
            "construction_station", registryId -> new io.github.genichimaruo.singulo.construction.ConstructionStationBlock(machineProperties().noOcclusion().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.construction.OpenPitStationBlock> OPEN_PIT_STATION = BLOCKS.register(
            "open_pit_station", registryId -> new io.github.genichimaruo.singulo.construction.OpenPitStationBlock(machineProperties().noOcclusion().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    /** 設置型ブラックホール爆弾（0.29.0）。貼り付けた場所で解除・回収できるよう、道具がなくても落とし、爆発では壊れない。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlock> BLACK_HOLE_CHARGE = BLOCKS.register(
            "black_hole_charge", registryId -> new io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))
                    .mapColor(MapColor.COLOR_BLACK).strength(1.5F, 3_600_000F).sound(SoundType.NETHERITE_BLOCK).noOcclusion()
                    .lightLevel(s -> s.getValue(AbstractMachineBlock.LIT) ? 11 : 5)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.construction.ConstructionScannerBlock> CONSTRUCTION_SCANNER = BLOCKS.register(
            "construction_scanner", registryId -> new io.github.genichimaruo.singulo.construction.ConstructionScannerBlock(machineProperties().noOcclusion().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.construction.BlueprintTableBlock> BLUEPRINT_TABLE = BLOCKS.register(
            "blueprint_table", registryId -> new io.github.genichimaruo.singulo.construction.BlueprintTableBlock(machineProperties().noOcclusion().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.construction.ConstructionScaffoldBlock> CONSTRUCTION_SCAFFOLD = BLOCKS.register(
            "construction_scaffold", registryId -> new io.github.genichimaruo.singulo.construction.ConstructionScaffoldBlock(
                    net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().noOcclusion().noLootTable()
                            .strength(0.3F).lightLevel(s -> 5).sound(net.minecraft.world.level.block.SoundType.AMETHYST)
                            .isValidSpawn((s, l, p, t) -> false).isRedstoneConductor((s, l, p) -> false)
                            .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)
                            .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    /** アンドロイド待機ドック（0.26.0。紐づけた護衛が手の空いたときに戻って、充電しながら待つ台）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.android.StandbyDockBlock> STANDBY_DOCK = BLOCKS.register(
            "standby_dock", registryId -> new io.github.genichimaruo.singulo.android.StandbyDockBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()));
    /** 重力リフト（0.26.0。置いた面の向きへ光の昇降路を伸ばし、中のものを運ぶ）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.gravity.GravityLiftBlock> GRAVITY_LIFT = BLOCKS.register(
            "gravity_lift", registryId -> new io.github.genichimaruo.singulo.gravity.GravityLiftBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()
                    .lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.gravity.GravityLiftBlock.LIT) ? 9 : 0)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.gravity.GravityReceiverBlock> GRAVITY_PANEL_RECEIVER = BLOCKS.register(
            "gravity_panel_receiver", registryId -> new io.github.genichimaruo.singulo.gravity.GravityReceiverBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    /** 衝撃発電パネル（上に落ちても落下ダメージを受けず、落ちた高さに応じてわずかに発電し、重力パネルへ配る）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.gravity.ImpactGeneratorBlock> IMPACT_GENERATOR = BLOCKS.register(
            "impact_generator_panel", registryId -> new io.github.genichimaruo.singulo.gravity.ImpactGeneratorBlock(gravityProperties(MapColor.SNOW).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    /** 封印コンテナ（段階1〜4の鍵で開く）。開いていれば普通に壊せ、封印中はとても硬い（SealedContainerBlock）。 */
    public static final java.util.List<DeferredBlock<io.github.genichimaruo.singulo.ruin.SealedContainerBlock>> SEALED_CONTAINERS =
            java.util.stream.IntStream.rangeClosed(1, 4).mapToObj(tier -> BLOCKS.register("sealed_container_" + tier,
                    registryId -> new io.github.genichimaruo.singulo.ruin.SealedContainerBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))
                            .mapColor(MapColor.SNOW).strength(5.0F, 1200.0F).requiresCorrectToolForDrops()
                            .sound(SoundType.NETHERITE_BLOCK).noOcclusion(), tier))).toList();
    public static final DeferredBlock<RuinCacheBlock> RUIN_CACHE = BLOCKS.register("ruin_cache",
            registryId -> new RuinCacheBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion().lightLevel(s -> 6)));
    public static final DeferredBlock<GuardDockBlock> RUIN_GUARD_DOCK = BLOCKS.register("ruin_guard_dock",
            registryId -> new GuardDockBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    /** 遺構の印刷台（アンドロイドを印刷して出す）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.android.AndroidFabricatorBlock> RUIN_ANDROID_FABRICATOR = BLOCKS.register(
            "ruin_android_fabricator", registryId -> new io.github.genichimaruo.singulo.android.AndroidFabricatorBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).lightLevel(s -> 7)));
    public static final DeferredBlock<SealConsoleBlock> SEAL_CONSOLE = BLOCKS.register("seal_console",
            registryId -> new SealConsoleBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).lightLevel(s -> 10)));
    /**
     * ホログラムの床。最後の記録者が現れたとき、ボス部屋の床の欠けた所を埋める仮の床（赤い半透明の投影）。
     * 壊せず、何も落とさず、アイテムもない。戦いが終わると消える。
     */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.ArenaHologramBlock> ARENA_HOLOGRAM = BLOCKS.register("arena_hologram",
            registryId -> new io.github.genichimaruo.singulo.ruin.ArenaHologramBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_RED)
                    .strength(-1.0F, 3_600_000.0F).noLootTable().sound(SoundType.AMETHYST).lightLevel(s -> 6).noOcclusion()
                    .isValidSpawn((s, l, p, e) -> false).isRedstoneConductor((s, l, p) -> false).isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** 創世炉の核（GenesisCoreBlock）。動き出したらサバイバルでは壊せない。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.genesis.GenesisCoreBlock> GENESIS_CORE = BLOCKS.register("genesis_core",
            registryId -> new io.github.genichimaruo.singulo.genesis.GenesisCoreBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_BLACK)
                    .strength(8.0F, 1200.0F).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK).lightLevel(s -> 12)));
    /** 銀河ホロ投影台（卓上型・大型。0.26.0）: 創世炉が生んだ銀河を選んで、上に立体の像を映す。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlock> GALAXY_PROJECTOR = BLOCKS.register(
            "galaxy_projector", registryId -> new io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()
                    .lightLevel(s -> 7), false));
    public static final DeferredBlock<io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlock> GRAND_GALAXY_PROJECTOR = BLOCKS.register(
            "grand_galaxy_projector", registryId -> new io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()
                    .lightLevel(s -> 10), true));
    /** 天文観測所（0.26.0）: 晴れた夜に空と創世炉の銀河を観測して宇宙の記録を集め、記録した銀河の形にちなんだ効果をまわりに与える。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity>> OBSERVATORY_CORE =
            BLOCKS.register("observatory_core", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), SinguloBlockEntities.OBSERVATORY,
                    io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity::new, io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity::serverTick));
    /** 天文観測所の部品。形ができると見えなくなり、コアの描き手がひと続きのパラボラアンテナとして描く（{@link io.github.genichimaruo.singulo.astro.DishPartBlock}）。 */
    public static final DeferredBlock<PartBlock> OBSERVATORY_DECK = BLOCKS.register("observatory_deck",
            registryId -> new io.github.genichimaruo.singulo.astro.DishPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), MultiblockPart.Role.STRUCTURE));
    public static final DeferredBlock<PartBlock> INTERFEROMETER_ARM = BLOCKS.register("interferometer_arm",
            registryId -> new io.github.genichimaruo.singulo.astro.DishPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), MultiblockPart.Role.STRUCTURE));
    public static final DeferredBlock<PartBlock> TELESCOPE_MOUNT = BLOCKS.register("telescope_mount",
            registryId -> new io.github.genichimaruo.singulo.astro.DishPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), MultiblockPart.Role.STRUCTURE,
                    net.minecraft.world.phys.shapes.Shapes.or(Block.box(1, 0, 1, 15, 3, 15), Block.box(5, 3, 5, 11, 9, 11),
                            Block.box(2, 9, 2, 14, 12, 14), Block.box(2, 12, 6, 4, 16, 10), Block.box(12, 12, 6, 14, 16, 10))));
    public static final DeferredBlock<PartBlock> TELESCOPE_TUBE = BLOCKS.register("telescope_tube",
            registryId -> new io.github.genichimaruo.singulo.astro.DishPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), MultiblockPart.Role.STRUCTURE,
                    net.minecraft.world.phys.shapes.Shapes.or(Block.box(5, 0, 5, 11, 2, 11), Block.box(6, 2, 6, 10, 14, 10),
                            Block.box(5, 14, 5, 11, 16, 11))));
    public static final DeferredBlock<PartBlock> TELESCOPE_OBJECTIVE = BLOCKS.register("telescope_objective",
            registryId -> new io.github.genichimaruo.singulo.astro.DishPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), MultiblockPart.Role.STRUCTURE,
                    net.minecraft.world.phys.shapes.Shapes.or(Block.box(6, 0, 6, 10, 2, 10), Block.box(4, 2, 4, 12, 6, 12),
                            Block.box(5, 6, 5, 11, 12, 11), Block.box(3, 12, 3, 13, 14, 13), Block.box(7, 14, 7, 9, 16, 9))));
    /** 番人の封印核（研究棟・封鎖培養施設のボス部屋の床。壊せない）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.GuardianCoreBlock> GUARDIAN_CORE = BLOCKS.register("guardian_core",
            registryId -> new io.github.genichimaruo.singulo.ruin.GuardianCoreBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).lightLevel(s -> 9)));
    /** 残響投影器（素手でも壊せ、何も落とさない）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.EchoProjectorBlock> ECHO_PROJECTOR = BLOCKS.register("echo_projector",
            registryId -> new io.github.genichimaruo.singulo.ruin.EchoProjectorBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.DIAMOND)
                    .strength(1.5F, 6.0F).sound(SoundType.AMETHYST).lightLevel(s -> 8).noOcclusion()));
    /** 製造ライン（廃アンドロイド工場のボス部屋の仕掛け。素手でも壊せ、何も落とさない）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.FactoryLineBlock> FACTORY_LINE = BLOCKS.register("factory_line",
            registryId -> new io.github.genichimaruo.singulo.ruin.FactoryLineBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_ORANGE)
                    .strength(1.5F, 6.0F).sound(SoundType.NETHERITE_BLOCK).lightLevel(s -> 7).noOcclusion()));
    /** 工場のコンベア（動いている間は、上に乗ったものを流す）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.FactoryConveyorBlock> FACTORY_CONVEYOR = BLOCKS.register("factory_conveyor",
            registryId -> new io.github.genichimaruo.singulo.ruin.FactoryConveyorBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_GRAY)
                    .strength(2.0F, 6.0F).sound(SoundType.METAL)));
    // ---- 最終実験施設・沈んだ炉心区画の前室（どれも壊せない）
    /** 遺構の中継器（施設の中継器をすべて起動すると、ボス部屋の前の隔壁が開く）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.RuinRelayBlock> RUIN_RELAY = BLOCKS.register("ruin_relay",
            registryId -> new io.github.genichimaruo.singulo.ruin.RuinRelayBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()
                    .lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.ruin.RuinRelayBlock.ACTIVE) ? 13 : 5)));
    /** 異常場の発生器（上の空間に重力・時間の場を張る）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.AnomalyEmitterBlock> ANOMALY_EMITTER = BLOCKS.register("anomaly_emitter",
            registryId -> new io.github.genichimaruo.singulo.ruin.AnomalyEmitterBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).lightLevel(s -> 8)));
    /** 回転流の床（上に乗ったものを流す）と、その区画を止める制動器。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.FrameDragFloorBlock> FRAME_DRAG_FLOOR = BLOCKS.register("frame_drag_floor",
            registryId -> new io.github.genichimaruo.singulo.ruin.FrameDragFloorBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.ruin.FrameDragFloorBlock.ACTIVE) ? 4 : 0)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.DragBrakeBlock> DRAG_BRAKE = BLOCKS.register("drag_brake",
            registryId -> new io.github.genichimaruo.singulo.ruin.DragBrakeBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.ruin.DragBrakeBlock.ENGAGED) ? 10 : 3)));
    // ---- 地下アンドロイド研究所（白い建材は硬く、鉄以上のツルハシで掘る）。建材・照明・調度品は、研究所で見つかる設計図から作れる
    public static final DeferredBlock<Block> LAB_PANEL = pristine("lab_panel", 0);
    public static final DeferredBlock<Block> LAB_PANEL_LINED = pristine("lab_panel_lined", 0);
    public static final DeferredBlock<Block> LAB_TILES = pristine("lab_tiles", 0);
    public static final DeferredBlock<Block> CONTROL_CABINET = pristine("control_cabinet", 0);
    public static final DeferredBlock<Block> COOLANT_CLADDING = pristine("coolant_cladding", 0);
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.InstrumentPanelBlock> DIAL_PANEL =
            instrumentPanel("dial_panel", 2);
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.InstrumentPanelBlock> MIMIC_PANEL =
            instrumentPanel("mimic_panel", 4);
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock> ANNUNCIATOR_PANEL =
            controlFitting("annunciator_panel", net.minecraft.world.phys.shapes.Shapes.block(), 4);
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock> OPERATOR_DESK =
            controlFitting("operator_desk", Block.box(0, 0, 0, 16, 14, 16), 1);
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock> OPERATOR_CHAIR =
            controlFitting("operator_chair", Block.box(2, 0, 2, 14, 9, 14), 0);

    private static DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock> controlFitting(
            String id, net.minecraft.world.phys.shapes.VoxelShape shape, int light) {
        return BLOCKS.register(id, registryId -> new io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock(
                decor(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).requiresCorrectToolForDrops().lightLevel(s -> light), shape, null, null));
    }

    private static DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.InstrumentPanelBlock> instrumentPanel(String id, int light) {
        return BLOCKS.register(id, registryId -> new io.github.genichimaruo.singulo.ruin.lab.InstrumentPanelBlock(
                decor(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).requiresCorrectToolForDrops().lightLevel(s -> light)));
    }
    public static final DeferredBlock<Block> LAB_FRAME = BLOCKS.registerSimpleBlock("lab_frame", () -> BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY).strength(8.0F, 30.0F).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK));
    public static final DeferredBlock<TransparentBlock> LAB_GLASS = glass("lab_glass", MapColor.NONE, 4.0F, 9.0F, SoundType.GLASS);
    /** 施設灯（電力で白く光る）・非常灯（電力がない間だけ赤く光る）・炉心（電力で強く光る）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock> FACILITY_LIGHT = BLOCKS.register("facility_light",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.SNOW)
                    .strength(3.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.GLASS)
                    .lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock.POWERED) ? 15 : 0), true));
    /** 居室灯（個室の天井灯。レバーなどのレッドストーンの信号で点く）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.RoomLightBlock> ROOM_LIGHT = BLOCKS.register("room_light",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.RoomLightBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.SNOW)
                    .strength(3.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.GLASS)
                    .lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.ruin.lab.RoomLightBlock.LIT) ? 15 : 0)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock> EMERGENCY_LIGHT = BLOCKS.register("emergency_light",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_RED)
                    .strength(3.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.GLASS)
                    .lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock.POWERED) ? 0 : 7)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock> REACTOR_CORE = BLOCKS.register("lab_reactor_core",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .strength(8.0F, 30.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
                    .lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock.POWERED) ? 15 : 3)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock> POWER_CONDUIT = BLOCKS.register("power_conduit",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_CYAN)
                    .strength(8.0F, 30.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
                    .lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.ruin.lab.LabPoweredBlock.POWERED) ? 10 : 0), true));
    /** 耐圧殻（封じられている間は壊せない。黒曜石より硬い。爆発では壊れない）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock> PRESSURE_HULL = BLOCKS.register("pressure_hull",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_GRAY)
                    .strength(75.0F, 3600000.0F).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** 耐圧ガラス（遺構のボス部屋の観測窓。封じられている間は壊せない。爆発では壊れない）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.PressureGlassBlock> PRESSURE_GLASS = BLOCKS.register("pressure_glass",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.PressureGlassBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.NONE)
                    .strength(75.0F, 3600000.0F).requiresCorrectToolForDrops().sound(SoundType.GLASS).noOcclusion()
                    .isValidSpawn((s, l, p, e) -> false).isRedstoneConductor((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** 溶接された蓋（搬入出の立坑をふさぐ。封じられている間は壊せない。封じが解けるとダイヤのツルハシで掘れる）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock> WELDED_HATCH = BLOCKS.register("welded_hatch",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.METAL)
                    .strength(20.0F, 3600000.0F).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** 隔壁（ボス部屋の出入口。壊せない。電力が戻ると開く）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock> BULKHEAD = BLOCKS.register("bulkhead",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    /** 動力炉の制御盤（壊せない）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.ReactorConsoleBlock> REACTOR_CONSOLE = BLOCKS.register("lab_reactor_console",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.ReactorConsoleBlock(unbreakable().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).lightLevel(s -> 5)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabFacingBlock> SERVER_RACK = BLOCKS.register("server_rack",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.LabFacingBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_BLACK)
                    .strength(4.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
                    .lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.ruin.lab.LabFacingBlock.POWERED) ? 4 : 0)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabTerminalBlock> LAB_TERMINAL = BLOCKS.register("lab_terminal",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.LabTerminalBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.SNOW)
                    .strength(4.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(s -> 4)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.AndroidCapsuleBlock> ANDROID_CAPSULE = BLOCKS.register("android_capsule",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.AndroidCapsuleBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.SNOW)
                    .strength(3.0F, 9.0F).sound(SoundType.GLASS).noOcclusion()));
    /** 研究所の小物（机のモニター・コーヒーメーカー・書類の山・ごみ箱・自販機）。 */
    /** 机のモニター（0.21.0 から、使うと工場モニターを開く）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.monitor.FactoryMonitorBlock> DESK_MONITOR = BLOCKS.register("desk_monitor",
            registryId -> new io.github.genichimaruo.singulo.monitor.FactoryMonitorBlock(decor(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).lightLevel(s -> 3), Block.box(2, 0, 2, 14, 12, 14)));
    /** 状態表示灯（0.26.0。付けた先の装置の様子を色と明滅で示す）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.monitor.StatusLampBlock> STATUS_LAMP = BLOCKS.register("status_lamp",
            registryId -> new io.github.genichimaruo.singulo.monitor.StatusLampBlock(decor(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))
                    .lightLevel(s -> s.getValue(io.github.genichimaruo.singulo.monitor.StatusLampBlock.STATUS).light())));
    /** ホログラム看板（0.26.0。短い名前と、付けた先の装置の様子を空間表示する）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.monitor.HoloSignBlock> HOLO_SIGN = BLOCKS.register("holo_sign",
            registryId -> new io.github.genichimaruo.singulo.monitor.HoloSignBlock(decor(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).lightLevel(s -> 6)));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.CoffeeMakerBlock> COFFEE_MAKER = BLOCKS.register("coffee_maker",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.CoffeeMakerBlock(decor(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock> PAPER_STACK = BLOCKS.register("paper_stack",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock(decor(SoundType.WOOL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).strength(0.3F), Block.box(3, 0, 3, 13, 5, 13), null, null));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock> TRASH_BIN = BLOCKS.register("trash_bin",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock(decor(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), Block.box(4, 0, 4, 12, 10, 12), null, null));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.VendingMachineBlock> VENDING_MACHINE = BLOCKS.register("vending_machine",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.VendingMachineBlock(decor(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).strength(3.0F, 9.0F).lightLevel(s -> 6)));

    /**
     * レイリー散乱パネル（天井の空の投影板）。研究所の天井のものは研究所の電力で点き、壊すと何も残らない（作れない）。
     * 作れるものは FE で点く。点いている間は真下を真昼の日差しで照らす（明るさ15）。
     */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock> LAB_RAYLEIGH_PANEL = BLOCKS.register(
            "lab_rayleigh_panel", registryId -> new io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock(rayleigh().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noLootTable(), true));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock> RAYLEIGH_PANEL = BLOCKS.register(
            "rayleigh_panel", registryId -> new io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock(rayleigh().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), false));
    public static final DeferredBlock<io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock> ARTIFICIAL_SKY_PANEL = BLOCKS.register(
            "artificial_sky_panel", registryId -> new io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock(rayleigh().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.gravity.SkyPanelCableBlock> SKY_PANEL_CABLE = BLOCKS.register(
            "sky_panel_cable", registryId -> new io.github.genichimaruo.singulo.gravity.SkyPanelCableBlock(
                    cableProperties(SoundType.COPPER).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_LIGHT_BLUE)));
    public static final DeferredBlock<Block> SOUNDPROOF_PANEL = BLOCKS.register("soundproof_panel",
            registryId -> new Block(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_GRAY).strength(1.5F, 6.0F)
                    .requiresCorrectToolForDrops().sound(SoundType.WOOL)));
    public static final DeferredBlock<CameraBlock> SECURITY_CAMERA = BLOCKS.register("security_camera",
            registryId -> new CameraBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), false));
    public static final DeferredBlock<CameraBlock> PANORAMIC_CAMERA = BLOCKS.register("panoramic_camera",
            registryId -> new CameraBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), true));
    public static final DeferredBlock<CameraControllerBlock> CAMERA_CONTROLLER = BLOCKS.register("camera_controller",
            registryId -> new CameraControllerBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), false));
    public static final DeferredBlock<CameraControllerBlock> SKY_PANEL_CONTROLLER = BLOCKS.register("sky_panel_controller",
            registryId -> new CameraControllerBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), true));
    public static final DeferredBlock<CameraMonitorBlock> CAMERA_MONITOR = BLOCKS.register("camera_monitor",
            registryId -> new CameraMonitorBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<MotionCameraBlock> MOTION_CAMERA = BLOCKS.register("motion_camera",
            registryId -> new MotionCameraBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion()));
    public static final DeferredBlock<SplitMonitorBlock> SPLIT_MONITOR = BLOCKS.register("split_monitor",
            registryId -> new SplitMonitorBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<CameraRepeaterBlock> CAMERA_REPEATER = BLOCKS.register("camera_repeater",
            registryId -> new CameraRepeaterBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<VideoCableBlock> VIDEO_CABLE = BLOCKS.register("video_cable",
            registryId -> new VideoCableBlock(cableProperties(SoundType.COPPER).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.COLOR_BLUE)));
    public static final DeferredBlock<SurveillanceServerBlock> SURVEILLANCE_SERVER = BLOCKS.register("surveillance_server",
            registryId -> new SurveillanceServerBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));

    private static BlockBehaviour.Properties rayleigh() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE).strength(3.0F, 9.0F).requiresCorrectToolForDrops()
                .sound(SoundType.GLASS);
    }

    /** 研究所のスライドドア（作れない）と、それに似せた作れるスライドドア。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.SlidingDoorBlock> LAB_DOOR = BLOCKS.register("lab_door",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.SlidingDoorBlock(slidingDoor().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.ruin.lab.SlidingDoorBlock> WHITE_SLIDING_DOOR = BLOCKS.register("white_sliding_door",
            registryId -> new io.github.genichimaruo.singulo.ruin.lab.SlidingDoorBlock(slidingDoor().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));

    private static BlockBehaviour.Properties slidingDoor() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(5.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
                .noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK);
    }

    private static BlockBehaviour.Properties decor(SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(1.0F, 3.0F).sound(sound).noOcclusion();
    }

    /** ニュートリノ観測所（設置型のニュートリノ・スキャナー）。 */
    public static final DeferredBlock<SimpleMachineBlock<io.github.genichimaruo.singulo.machine.NeutrinoObservatoryBlockEntity>> NEUTRINO_OBSERVATORY =
            BLOCKS.register("neutrino_observatory", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.NEUTRINO_OBSERVATORY, io.github.genichimaruo.singulo.machine.NeutrinoObservatoryBlockEntity::new,
                    io.github.genichimaruo.singulo.machine.NeutrinoObservatoryBlockEntity::serverTick));
    public static final DeferredBlock<SimpleMachineBlock<GravitationalWaveDetectorBlockEntity>> GRAVITATIONAL_WAVE_DETECTOR =
            BLOCKS.register("gravitational_wave_detector", registryId -> new SimpleMachineBlock<>(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    SinguloBlockEntities.GRAVITATIONAL_WAVE_DETECTOR, GravitationalWaveDetectorBlockEntity::new, (l, p, s, be) -> {}));

    // ---- ケーブル
    public static final DeferredBlock<CableBlock> COPPER_WIRE = BLOCKS.register("copper_wire",
            registryId -> new CableBlock(cableProperties(SoundType.COPPER).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), () -> PackBalance.value(ServerConfig.COPPER_CABLE_RATE), () -> PackBalance.value(ServerConfig.COPPER_CABLE_LOSS),
                    io.github.genichimaruo.singulo.cable.CableProfile.COPPER));
    public static final DeferredBlock<CableBlock> SUPERCONDUCTING_CABLE = BLOCKS.register("superconducting_cable",
            registryId -> new CableBlock(cableProperties(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), () -> PackBalance.value(ServerConfig.SUPERCONDUCTING_CABLE_RATE), () -> PackBalance.value(ServerConfig.SUPERCONDUCTING_CABLE_LOSS),
                    io.github.genichimaruo.singulo.cable.CableProfile.SUPERCONDUCTING));
    public static final DeferredBlock<CableBlock> TOPOLOGICAL_WIRE = BLOCKS.register("topological_wire",
            registryId -> new CableBlock(cableProperties(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), () -> PackBalance.value(ServerConfig.TOPOLOGICAL_CABLE_RATE), () -> PackBalance.value(ServerConfig.TOPOLOGICAL_CABLE_LOSS),
                    io.github.genichimaruo.singulo.cable.CableProfile.TOPOLOGICAL));
    /** 上限なし。mod の装置どうしは int（約 2.1 GFE/t）を超えて受け渡す（ほかの mod の装置へは1台あたり int まで）。 */
    public static final DeferredBlock<CableBlock> HORIZON_BUS = BLOCKS.register("horizon_bus",
            registryId -> new CableBlock(cableProperties(SoundType.NETHERITE_BLOCK).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), () -> PackBalance.value(ServerConfig.HORIZON_CABLE_RATE), () -> PackBalance.value(ServerConfig.HORIZON_CABLE_LOSS),
                    io.github.genichimaruo.singulo.cable.CableProfile.HORIZON));

    /** 置いたカバーの枠（あとからケーブル・パイプを入れられる）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.cable.CoverFrameBlock> COVER_FRAME = BLOCKS.register("cover_frame",
            registryId -> new io.github.genichimaruo.singulo.cable.CoverFrameBlock(cableProperties(SoundType.CHAIN).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));

    // ---- 液体パイプ
    public static final DeferredBlock<io.github.genichimaruo.singulo.pipe.FluidPumpBlock> FLUID_PUMP =
            BLOCKS.register("fluid_pump", registryId -> new io.github.genichimaruo.singulo.pipe.FluidPumpBlock(machineProperties().noOcclusion().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));

    public static final DeferredBlock<io.github.genichimaruo.singulo.pipe.FluidPipeBlock> FLUID_PIPE = BLOCKS.register("fluid_pipe",
            registryId -> new io.github.genichimaruo.singulo.pipe.FluidPipeBlock(cableProperties(SoundType.COPPER).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), () -> PackBalance.value(ServerConfig.COPPER_PIPE_RATE),
                    io.github.genichimaruo.singulo.pipe.PipeProfile.COPPER));
    public static final DeferredBlock<io.github.genichimaruo.singulo.pipe.FluidPipeBlock> VACUUM_JACKETED_PIPE = BLOCKS.register(
            "vacuum_jacketed_pipe", registryId -> new io.github.genichimaruo.singulo.pipe.FluidPipeBlock(cableProperties(SoundType.METAL).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    () -> PackBalance.value(ServerConfig.VACUUM_PIPE_RATE),
                    io.github.genichimaruo.singulo.pipe.PipeProfile.VACUUM));
    public static final DeferredBlock<io.github.genichimaruo.singulo.pipe.FluidPipeBlock> SUPERFLUID_CONDUIT = BLOCKS.register(
            "superfluid_conduit", registryId -> new io.github.genichimaruo.singulo.pipe.FluidPipeBlock(cableProperties(SoundType.GLASS).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    () -> PackBalance.value(ServerConfig.SUPERFLUID_PIPE_RATE),
                    io.github.genichimaruo.singulo.pipe.PipeProfile.SUPERFLUID));
    /** 上限なし（1つの口の1回の受け渡しは int まで）。 */
    public static final DeferredBlock<io.github.genichimaruo.singulo.pipe.FluidPipeBlock> HORIZON_DUCT = BLOCKS.register(
            "horizon_duct", registryId -> new io.github.genichimaruo.singulo.pipe.FluidPipeBlock(cableProperties(SoundType.NETHERITE_BLOCK).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)),
                    () -> PackBalance.value(ServerConfig.HORIZON_PIPE_RATE),
                    io.github.genichimaruo.singulo.pipe.PipeProfile.HORIZON));

    private static DeferredBlock<Block> ruinLamp(String id) {
        return BLOCKS.registerSimpleBlock(id, () -> BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(2.0F)
                .sound(SoundType.GLASS).lightLevel(s -> 12));
    }

    private static DeferredBlock<Block> ruinPanel(String id) {
        return BLOCKS.registerSimpleBlock(id, () -> BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                .strength(4.0F, 9.0F).requiresCorrectToolForDrops().sound(SoundType.STONE));
    }

    /** 朽ちていない遺構の建材: 硬く（鉄以上のツルハシ）、爆発にも強い。 */
    private static DeferredBlock<Block> pristine(String id, int light) {
        return BLOCKS.registerSimpleBlock(id, () -> BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                .strength(8.0F, 30.0F).requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(s -> light));
    }

    /**
     * 透けるブロック（ガラスのように、同じブロックどうしの間の面は描かない）。ツルハシで掘る。
     * 0.23.0: この作品のほかのガラス（アンドロイド用を除く）との間の面も描かない（{@link io.github.genichimaruo.singulo.block.GlassJoin#inFamily}）。
     */
    private static DeferredBlock<TransparentBlock> glass(String id, MapColor color, float hardness, float resistance, SoundType sound) {
        return BLOCKS.register(id, registryId -> new io.github.genichimaruo.singulo.block.GlassJoin.Glass(glassProperties(color, hardness, resistance, sound).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    }

    /** 階段を持つガラス: 同じガラスの階段との間の面も描かない（{@link io.github.genichimaruo.singulo.block.GlassJoin}）。 */
    private static DeferredBlock<TransparentBlock> joinedGlass(String id, MapColor color, float hardness, float resistance, SoundType sound) {
        return BLOCKS.register(id, registryId -> new io.github.genichimaruo.singulo.block.GlassJoin.Glass(
                glassProperties(color, hardness, resistance, sound).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    }

    private static BlockBehaviour.Properties glassProperties(MapColor color, float hardness, float resistance, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(color)
                .strength(hardness, resistance).requiresCorrectToolForDrops().sound(sound).noOcclusion()
                .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false)
                .isValidSpawn((s, l, p, e) -> false);
    }

    private static BlockBehaviour.Properties androidGlassProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(1.5F, 6.0F).sound(SoundType.GLASS).noOcclusion()
                .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false)
                .isValidSpawn((s, l, p, e) -> false);
    }

    private static BlockBehaviour.Properties gravityProperties(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(4.0F, 12.0F).requiresCorrectToolForDrops()
                .sound(SoundType.METAL);
    }

    /** 壊せない（保管庫やドックを持ち帰って自動化されないように）。 */
    static BlockBehaviour.Properties unbreakable() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(-1.0F, 3_600_000.0F).noLootTable()
                .sound(SoundType.STONE);
    }

    private static DeferredBlock<PartBlock> part(String id, MultiblockPart.Role role) {
        return BLOCKS.register(id, registryId -> new PartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)), role));
    }

    /** 部品の窓（色つきの半透明ガラス。中が見える）。 */
    private static DeferredBlock<GlassPartBlock> glassPart(String id) {
        return BLOCKS.register(id, registryId -> new GlassPartBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).mapColor(MapColor.NONE).strength(3.0F, 6.0F)
                .sound(SoundType.GLASS).noOcclusion().isViewBlocking((s, l, p) -> false)
                .isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false)));
    }

    static BlockBehaviour.Properties partProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(3.0F, 6.0F)
                .requiresCorrectToolForDrops().sound(SoundType.METAL);
    }

    static BlockBehaviour.Properties cableProperties(SoundType sound) {
        // 隣を隠す形・光は ConduitCover（ブロック入りのカバーだけがふつうのブロックのようにふるまう。枠だけなら窒息しない・視界をさえぎらない）
        BlockBehaviour.StatePredicate covered = (s, level, pos) -> io.github.genichimaruo.singulo.cable.ConduitCover.of(s)
                == io.github.genichimaruo.singulo.cable.ConduitCover.State.BLOCK;
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(0.5F).sound(sound)
                .isSuffocating(covered).isViewBlocking(covered).isRedstoneConductor((s, level, pos) -> false);
    }

    static BlockBehaviour.Properties machineProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(3.5F, 6.0F)
                .requiresCorrectToolForDrops().sound(SoundType.METAL)
                .lightLevel(state -> state.hasProperty(AbstractMachineBlock.LIT) && state.getValue(AbstractMachineBlock.LIT) ? 7 : 0);
    }

    public static final DeferredBlock<PartBlock> COSMIC_FRAME = part("cosmic_frame", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> PASTA_LAMINATE = part("pasta_laminate", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> SUSPENSION_CROWN = part("suspension_crown", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> SUSPENSION_STRUT = BLOCKS.register("suspension_strut",
            registryId -> new io.github.genichimaruo.singulo.multiblock.ShapedPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), MultiblockPart.Role.STRUCTURE,
                    net.minecraft.world.phys.shapes.Shapes.or(Block.box(6, 0, 6, 10, 16, 10), Block.box(5, 6, 5, 11, 10, 11))));
    public static final DeferredBlock<PartBlock> PASTA_CONDUCTOR = BLOCKS.register("pasta_conductor",
            registryId -> new io.github.genichimaruo.singulo.multiblock.ShapedPartBlock(partProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId)).noOcclusion(), MultiblockPart.Role.STRUCTURE,
                    net.minecraft.world.phys.shapes.Shapes.or(Block.box(4, 0, 4, 12, 16, 12), Block.box(2, 2, 2, 14, 5, 14), Block.box(2, 11, 2, 14, 14, 14))));
    public static final DeferredBlock<PartBlock> TIDAL_DRAW_RING = part("tidal_draw_ring", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<PartBlock> SPINDLE_CRADLE = part("tidal_spindle_cradle", MultiblockPart.Role.STRUCTURE);
    public static final DeferredBlock<io.github.genichimaruo.singulo.cosmic.CosmicChamberBlock> SUSPENSION_RESERVOIR =
            BLOCKS.register("suspension_reservoir", registryId -> new io.github.genichimaruo.singulo.cosmic.CosmicChamberBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.cosmic.CosmicChamberBlock> PASTA_ACCUMULATOR =
            BLOCKS.register("pasta_accumulator", registryId -> new io.github.genichimaruo.singulo.cosmic.CosmicChamberBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));
    public static final DeferredBlock<io.github.genichimaruo.singulo.cosmic.CosmicChamberBlock> TIDAL_SPINDLE =
            BLOCKS.register("tidal_spindle", registryId -> new io.github.genichimaruo.singulo.cosmic.CosmicChamberBlock(machineProperties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId))));

    /**
     * 建材の階段・ハーフブロック・塀（GeneratedContent.BLOCK_VARIANTS。tools/building_variants.py）。
     * 元の建材と同じ硬さ・音・光・掘る道具。元の建材より後に登録するので、ここはクラスの最後に置く。
     */
    public static final Map<String, DeferredBlock<Block>> VARIANTS = new LinkedHashMap<>();

    static {
        for (GeneratedContent.BlockVariant v : GeneratedContent.BLOCK_VARIANTS) {
            VARIANTS.put(v.id(), BLOCKS.register(v.id(), registryId -> variant(v, registryId)));
        }
    }

    private static Block variant(GeneratedContent.BlockVariant v, net.minecraft.resources.Identifier registryId) {
        Block base = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(Singulo.id(v.base()));
        // ofFullCopy はドロップ（元の建材の落とす物）まで写すので、バニラの階段と同じ ofLegacyCopy
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.ofLegacyCopy(base).setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, registryId));
        return switch (v.shape()) {
            // ガラスの階段は、元のガラスや同じガラスの階段との境目を描かない
            case "stairs" -> base instanceof io.github.genichimaruo.singulo.android.AndroidGlassBlock
                    ? new io.github.genichimaruo.singulo.android.AndroidGlassStairs(() -> base, properties)
                    : base instanceof io.github.genichimaruo.singulo.block.GlassJoin.Glass
                    ? new io.github.genichimaruo.singulo.block.GlassJoin.Stairs(() -> base, properties)
                    : new net.minecraft.world.level.block.StairBlock(base.defaultBlockState(), properties);
            // ガラスのハーフブロック（0.21.0）も、元のガラスや同じガラスの階段・ハーフブロックとの境目を描かない
            case "slab" -> base instanceof io.github.genichimaruo.singulo.android.AndroidGlassBlock
                    ? new io.github.genichimaruo.singulo.android.AndroidGlassSlab(() -> base, properties)
                    // 白・黒・コラプサーのガラスのハーフブロックは、互いに同じマスへ重ねられる（コラプサーは 0.23.0）
                    : base == WHITE_GLASS_PANEL.get() || base == BLACK_REINFORCED_GLASS.get() || base == COLLAPSAR_REINFORCED_GLASS.get()
                    ? new io.github.genichimaruo.singulo.block.GlassJoin.PairSlab(() -> base, properties)
                    // 白いパネルと黒色強化パネルのハーフブロック（0.23.0）は、互いに同じマスへ重ねられる
                    : base == WHITE_PANEL.get() || base == BLACK_REINFORCED_PANEL.get() || base == COLLAPSAR_REINFORCED_PANEL.get()
                    ? new io.github.genichimaruo.singulo.block.MixedPanelSlab.PairSlab(() -> base, properties)
                    : new net.minecraft.world.level.block.SlabBlock(properties);
            // ガラスの塀（0.24.0）も、元のガラスや同じガラスの塀との境目を描かない
            case "wall" -> base instanceof io.github.genichimaruo.singulo.android.AndroidGlassBlock
                    ? new io.github.genichimaruo.singulo.android.AndroidGlassWall(() -> base, properties.forceSolidOn())
                    : base instanceof io.github.genichimaruo.singulo.block.GlassJoin.Glass
                    ? new io.github.genichimaruo.singulo.block.GlassJoin.Wall(() -> base, properties.forceSolidOn())
                    : new net.minecraft.world.level.block.WallBlock(properties.forceSolidOn());
            default -> throw new IllegalArgumentException("Unknown building variant shape: " + v.shape());
        };
    }

    private SinguloBlocks() {}
}
