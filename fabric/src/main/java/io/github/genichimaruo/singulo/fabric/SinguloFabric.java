package io.github.genichimaruo.singulo.fabric;

import java.util.ArrayList;
import java.util.List;
import io.github.genichimaruo.singulo.cable.CableProfile;
import io.github.genichimaruo.singulo.pipe.PipeProfile;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.reborn.energy.api.EnergyStorage;

public final class SinguloFabric implements ModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("singulo");
    private static final String GENERATOR_ID = "thermoelectric_generator";
    public static final ThermoelectricBlock GENERATOR = Registry.register(BuiltInRegistries.BLOCK, id(GENERATOR_ID),
            new ThermoelectricBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
                    .lightLevel(state -> state.getValue(ThermoelectricBlock.LIT) ? 7 : 0)));
    public static final BlockEntityType<ThermoelectricGenerator> GENERATOR_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, id(GENERATOR_ID),
            FabricBlockEntityTypeBuilder.create(ThermoelectricGenerator::new, GENERATOR).build());

    public static final Block FUEL_CELL = Registry.register(BuiltInRegistries.BLOCK, id("hydrogen_fuel_cell"),
            new HydrogenFuelCellBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
                    .lightLevel(state -> state.getValue(HydrogenFuelCellBlock.LIT) ? 7 : 0)));
    public static final BlockEntityType<HydrogenFuelCell> FUEL_CELL_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, id("hydrogen_fuel_cell"),
            FabricBlockEntityTypeBuilder.create(HydrogenFuelCell::new, FUEL_CELL).build());

    public static final MenuType<ThermoelectricGeneratorMenu> THERMOELECTRIC_MENU = Registry.register(
            BuiltInRegistries.MENU, id(GENERATOR_ID),
            new ExtendedScreenHandlerType<>(ThermoelectricGeneratorMenu::client, BlockPos.STREAM_CODEC));

    public static final SmesBlock SMES_CELL = registerSmesBlock("smes_cell");
    public static final SmesBlock SMES_MODULE = registerSmesBlock("smes_module");
    public static final BlockEntityType<SmesStorage> SMES_CELL_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            id("smes_cell"), FabricBlockEntityTypeBuilder.create(SmesStorage::new, SMES_CELL).build());
    public static final BlockEntityType<SmesStorage.Module> SMES_MODULE_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            id("smes_module"), FabricBlockEntityTypeBuilder.create(SmesStorage.Module::new, SMES_MODULE).build());
    public static final MenuType<SmesMenu> SMES_MENU = Registry.register(BuiltInRegistries.MENU, id("smes"),
            new ExtendedScreenHandlerType<>(SmesMenu::client, BlockPos.STREAM_CODEC));

    static final net.minecraft.world.level.material.Fluid HYDROGEN = Registry.register(BuiltInRegistries.FLUID, id("hydrogen"), new ContainedGas());
    static final net.minecraft.world.level.material.Fluid OXYGEN = Registry.register(BuiltInRegistries.FLUID, id("oxygen"), new ContainedGas());
    static final net.minecraft.world.level.material.Fluid NITROGEN = Registry.register(BuiltInRegistries.FLUID, id("liquid_nitrogen"), new ContainedGas());
    static final net.minecraft.core.component.DataComponentType<FluidCanister.Contents> CANISTER_FLUID = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, id("canister_fluid"),
            net.minecraft.core.component.DataComponentType.<FluidCanister.Contents>builder()
                    .persistent(FluidCanister.Contents.CODEC).networkSynchronized(FluidCanister.Contents.STREAM_CODEC).build());
    // Test and product entrypoints can load in either order. Both share the same module.
    public static final io.github.genichimaruo.singulo.construction.StationModuleItem ORE_EXTRACTION_MODULE =
            io.github.genichimaruo.singulo.construction.StationModuleItem.registerOreExtraction();
    public static final Item FLUID_CANISTER = Registry.register(BuiltInRegistries.ITEM, id("fluid_canister"), new FluidCanister());
    static final net.minecraft.core.component.DataComponentType<io.github.genichimaruo.singulo.item.UsesData> USES =
            Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("uses"),
                    net.minecraft.core.component.DataComponentType.<io.github.genichimaruo.singulo.item.UsesData>builder()
                            .persistent(io.github.genichimaruo.singulo.item.UsesData.CODEC)
                            .networkSynchronized(io.github.genichimaruo.singulo.item.UsesData.STREAM_CODEC).build());
    static final Item DEGRADED_CONTROL_UNIT = Registry.register(BuiltInRegistries.ITEM, id("degraded_control_unit"),
            new Item(new Item.Properties().stacksTo(1)));
    static final Item CONTROL_UNIT = Registry.register(BuiltInRegistries.ITEM, id("control_unit"), new ControlUnitItem());
    public static final Item CAPACITY_UPGRADE_1 = Registry.register(BuiltInRegistries.ITEM, id("capacity_upgrade_1"),
            new io.github.genichimaruo.singulo.item.SinguloItem(new Item.Properties(), 2, false));
    public static final Item OVERCLOCK_CHIP = Registry.register(BuiltInRegistries.ITEM, id("overclock_chip"),
            new io.github.genichimaruo.singulo.item.SinguloItem(new Item.Properties(), 2, false) {
                @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip,
                        net.minecraft.world.item.TooltipFlag flag) {
                    super.appendHoverText(stack, context, tooltip, flag);
                    tooltip.add(Component.translatable("tooltip.singulo.overclock_rates",
                            ProcessingMachine.OVERCLOCK_SPEED, ProcessingMachine.OVERCLOCK_POWER));
                }
            });
    public static final Block PRECISION_ASSEMBLER = registerProcessingMachine(ProcessingStation.PRECISION_ASSEMBLER);
    public static final Block ARCHIVE_TERMINAL = registerProcessingMachine(ProcessingStation.ARCHIVE_TERMINAL);
    public static final Block ELECTROLYZER = registerProcessingMachine(ProcessingStation.ELECTROLYZER);
    public static final Block KILN = registerProcessingMachine(ProcessingStation.KILN);
    public static final net.minecraft.core.component.DataComponentType<Boolean> MIXED_SOURCE = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, id("mixed_source"),
            net.minecraft.core.component.DataComponentType.<Boolean>builder()
                    .persistent(com.mojang.serialization.Codec.BOOL).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL).build());
    public static final Block SECURITY_CAMERA = Registry.register(BuiltInRegistries.BLOCK, id("security_camera"),
            new io.github.genichimaruo.singulo.camera.CameraBlock(cameraProperties(), false));
    public static final Block PANORAMIC_CAMERA = Registry.register(BuiltInRegistries.BLOCK, id("panoramic_camera"),
            new io.github.genichimaruo.singulo.camera.CameraBlock(cameraProperties(), true));
    public static final Block MOTION_CAMERA = Registry.register(BuiltInRegistries.BLOCK, id("motion_camera"),
            new io.github.genichimaruo.singulo.camera.MotionCameraBlock(cameraProperties()));
    public static final BlockEntityType<io.github.genichimaruo.singulo.camera.CameraBlockEntity> CAMERA_ENTITY =
            Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("security_camera"),
                    FabricBlockEntityTypeBuilder.create(io.github.genichimaruo.singulo.camera.CameraBlockEntity::create,
                            SECURITY_CAMERA, PANORAMIC_CAMERA, MOTION_CAMERA).build());

    public static final io.github.genichimaruo.singulo.camera.CameraRepeaterBlock CAMERA_REPEATER =
            Registry.register(BuiltInRegistries.BLOCK, id("camera_repeater"),
                    new io.github.genichimaruo.singulo.camera.CameraRepeaterBlock(cameraPartProperties()));
    public static final BlockEntityType<io.github.genichimaruo.singulo.camera.CameraRepeaterBlockEntity> CAMERA_REPEATER_ENTITY =
            Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera_repeater"),
                    FabricBlockEntityTypeBuilder.create(io.github.genichimaruo.singulo.camera.CameraRepeaterBlockEntity::new,
                            CAMERA_REPEATER).build());
    public static final io.github.genichimaruo.singulo.camera.VideoCableBlock VIDEO_CABLE =
            Registry.register(BuiltInRegistries.BLOCK, id("video_cable"),
                    new io.github.genichimaruo.singulo.camera.VideoCableBlock(cableProperties(SoundType.COPPER).mapColor(MapColor.COLOR_BLUE)));

    private static BlockBehaviour.Properties cameraPartProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(3.0F, 6.0F)
                .requiresCorrectToolForDrops().sound(SoundType.METAL);
    }

    private static BlockBehaviour.Properties cameraProperties() {
        return cameraPartProperties().noOcclusion();
    }

    public static final Block SOUNDPROOF_PANEL = Registry.register(BuiltInRegistries.BLOCK, id("soundproof_panel"),
            new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F, 6.0F)
                    .requiresCorrectToolForDrops().sound(SoundType.WOOL)));
    public static final Block COMPRESSED_BLOCK_1 = Registry.register(BuiltInRegistries.BLOCK, id("compressed_block_1"),
            new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(5.0F, 12.0F)
                    .requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK)));
    public static final Block COMPRESSED_METAL_BLOCK_1 = Registry.register(BuiltInRegistries.BLOCK, id("compressed_metal_block_1"),
            new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(5.0F, 12.0F)
                    .requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK)));
    public static final Block COMPRESSOR = registerProcessingMachine(ProcessingStation.COMPRESSOR);
    public static final Block PELTIER_COOLER = registerProcessingMachine(ProcessingStation.PELTIER_COOLER);
    public static final Block CATALYTIC_REACTOR = registerProcessingMachine(ProcessingStation.CATALYTIC_REACTOR);
    public static final Block BISMUTH_CRYSTAL = registerBismuthCrystal("bismuth_crystal_block", 0);
    public static final Block GLOWING_BISMUTH_CRYSTAL = registerBismuthCrystal("glowing_bismuth_crystal", 12);
    public static final Block COOLING_TOWER_CONTROLLER = registerProcessingMachine(ProcessingStation.COOLING_TOWER);
    public static final BlockEntityType<ProcessingMachine> COOLING_TOWER_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, id("cooling_tower_controller"),
            FabricBlockEntityTypeBuilder.create(ProcessingMachine::new, COOLING_TOWER_CONTROLLER).build());
    public static final BlockEntityType<ProcessingMachine> MACHINE_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, id("machine"),
            FabricBlockEntityTypeBuilder.create(ProcessingMachine::new, KILN, COMPRESSOR, PELTIER_COOLER, ELECTROLYZER, ARCHIVE_TERMINAL, PRECISION_ASSEMBLER, CATALYTIC_REACTOR).build());
    public static final MenuType<ProcessingMachineMenu> MACHINE_MENU = Registry.register(BuiltInRegistries.MENU, id("machine"),
            new ExtendedScreenHandlerType<>(ProcessingMachineMenu::client, ProcessingMachineMenu.Opening.STREAM_CODEC));
    static final RecipeType<ProcessingMachineRecipe> MACHINE_RECIPE = Registry.register(BuiltInRegistries.RECIPE_TYPE, id("machine"), new RecipeType<ProcessingMachineRecipe>() {
                @Override public String toString() { return "singulo:machine"; }
            });
    static final ProcessingMachineRecipe.Serializer MACHINE_SERIALIZER = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER,
            id("machine"), new ProcessingMachineRecipe.Serializer());

    public static final CableBlock COPPER_WIRE = registerCable("copper_wire", 2_000L, 0.001, CableProfile.COPPER, SoundType.COPPER);
    public static final CableBlock SUPERCONDUCTING_CABLE = registerCable("superconducting_cable", 1_000_000L, 0,
            CableProfile.SUPERCONDUCTING, SoundType.METAL);
    public static final CableBlock TOPOLOGICAL_WIRE = registerCable("topological_wire", 100_000_000L, 0,
            CableProfile.TOPOLOGICAL, SoundType.METAL);
    public static final CableBlock HORIZON_BUS = registerCable("horizon_bus", Long.MAX_VALUE, 0,
            CableProfile.HORIZON, SoundType.NETHERITE_BLOCK);
    public static final Block COVER_FRAME = Registry.register(BuiltInRegistries.BLOCK, id("cover_frame"),
            new CoverFrameBlock(cableProperties(SoundType.CHAIN)));

    public static final BlockEntityType<CableBlockEntity> CABLE_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, id("cable"), FabricBlockEntityTypeBuilder.create(
                    CableBlockEntity::new, COPPER_WIRE, SUPERCONDUCTING_CABLE, TOPOLOGICAL_WIRE, HORIZON_BUS).build());

    public static final FluidPipeBlock FLUID_PIPE = registerPipe("fluid_pipe", 2_000, PipeProfile.COPPER, SoundType.COPPER);
    public static final FluidPipeBlock VACUUM_JACKETED_PIPE = registerPipe("vacuum_jacketed_pipe", 32_000, PipeProfile.VACUUM, SoundType.METAL);
    public static final FluidPipeBlock SUPERFLUID_CONDUIT = registerPipe("superfluid_conduit", 512_000, PipeProfile.SUPERFLUID, SoundType.GLASS);
    public static final FluidPipeBlock HORIZON_DUCT = registerPipe("horizon_duct", Long.MAX_VALUE, PipeProfile.HORIZON, SoundType.NETHERITE_BLOCK);
    public static final BlockEntityType<FluidPipe> FLUID_PIPE_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            id("fluid_pipe"), FabricBlockEntityTypeBuilder.create(
                    FluidPipe::new, FLUID_PIPE, VACUUM_JACKETED_PIPE, SUPERFLUID_CONDUIT, HORIZON_DUCT).build());

    public static final FluidPumpBlock FLUID_PUMP = Registry.register(BuiltInRegistries.BLOCK, id("fluid_pump"),
            new FluidPumpBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()));
    public static final BlockEntityType<FluidPump> FLUID_PUMP_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            id("fluid_pump"), FabricBlockEntityTypeBuilder.create(FluidPump::new, FLUID_PUMP).build());
    public static final MenuType<FluidPumpMenu> FLUID_PUMP_MENU = Registry.register(BuiltInRegistries.MENU, id("fluid_pump"),
            new ExtendedScreenHandlerType<>(FluidPumpMenu::client, BlockPos.STREAM_CODEC));


    private static FluidPipeBlock registerPipe(String name, long rate, PipeProfile profile, SoundType sound) {
        return Registry.register(BuiltInRegistries.BLOCK, id(name), new FluidPipeBlock(cableProperties(sound), rate, profile));
    }

    private static Block registerBismuthCrystal(String name, int emission) {
        return Registry.register(BuiltInRegistries.BLOCK, id(name),
                new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                        .strength(3.0F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.AMETHYST).lightLevel(state -> emission)));
    }

    private static Block registerProcessingMachine(ProcessingStation station) {
        return Registry.register(BuiltInRegistries.BLOCK, id(station.coolingTower() ? "cooling_tower_controller" : station.getSerializedName()),
                new ProcessingMachineBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                        .strength(3.5F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
                        .lightLevel(state -> state.getValue(ProcessingMachineBlock.LIT) ? 7 : 0), station));
    }

    private static CableBlock registerCable(String name, long rate, double loss, CableProfile profile, SoundType sound) {
        return Registry.register(BuiltInRegistries.BLOCK, id(name), new CableBlock(cableProperties(sound), rate, loss, profile));
    }

    private static BlockBehaviour.Properties cableProperties(SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(0.5F).sound(sound)
                .isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos) -> false)
                .isRedstoneConductor((state, level, pos) -> false);
    }

    private static SmesBlock registerSmesBlock(String path) {
        return Registry.register(BuiltInRegistries.BLOCK, id(path),
                new SmesBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                        .strength(3.5F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
                        .lightLevel(state -> state.getValue(SmesBlock.LIT) ? 7 : 0)));
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("singulo", path);
    }

    public static io.github.genichimaruo.singulo.food.FoodPrinterBlock FOOD_PRINTER;

    @Override
    public void onInitialize() {
        io.github.genichimaruo.singulo.camera.CameraTransportNetworking.register();
        LaserCooler.registerFluids();
        io.github.genichimaruo.singulo.construction.ConstructionComponents.register();
        ServerLifecycleEvents.SERVER_STARTING.register(PumpBalance::start);
        ServerLifecycleEvents.SERVER_STOPPED.register(PumpBalance::stop);
        var generatorItem = Registry.register(BuiltInRegistries.ITEM, id(GENERATOR_ID), new BlockItem(GENERATOR, new Item.Properties()));
        List<Item> items = new ArrayList<>();
        items.add(io.github.genichimaruo.singulo.item.HandbookItem.register());
        CosmicMuonCollector.register(items);
        VoidCollector.register(items);
        io.github.genichimaruo.singulo.food.FoodItems.register(items);
        io.github.genichimaruo.singulo.camera.CameraControllerRegistration.registerItems(items);
        FOOD_PRINTER = io.github.genichimaruo.singulo.food.FoodPrinterBlock.register();
        items.add(FOOD_PRINTER.asItem());
        items.add(PortCatalystItem.registerIsolated("muon_catalyst", 2, 24_000));
        LaserCooler.register(items);
        EntanglementSynthesizer.register(items);
        RuinBuilding.register(items);
        io.github.genichimaruo.singulo.sky.ArtificialSkyBlocks.registerGravity(items);
        io.github.genichimaruo.singulo.gravity.FabricGravityLiftBlock.register(items);
        io.github.genichimaruo.singulo.ruin.PressurePalette.register(items);
        io.github.genichimaruo.singulo.ruin.RuinRelayBlockEntity.register(items);
        io.github.genichimaruo.singulo.ruin.FrameDragPalette.register(items);
        RuinCaches.register(items);
        OrbitalRuins.register(items);
        SealedContainers.register(items);
        FacilityEntities.register(items);
        DockMaterials.register(items);
        RuinAndroidMemories.register();
        items.add(io.github.genichimaruo.singulo.android.OwnedAndroidStationMenus.block().asItem());
        AndroidParts.register(items);
        items.add(io.github.genichimaruo.singulo.item.NeutrinoScannerItem.register());
        items.add(ORE_EXTRACTION_MODULE);
        MeteorMaterials.registerItems(items);
        io.github.genichimaruo.singulo.nature.Fulgurite.register(items);
        io.github.genichimaruo.singulo.ruin.RuinDiscovery.register();
        items.add(FLUID_CANISTER);
        items.add(CONTROL_UNIT);
        items.add(OVERCLOCK_CHIP);
        items.add(CAPACITY_UPGRADE_1);
        items.add(DEGRADED_CONTROL_UNIT);
        CoolingTower.PARTS.forEach((name, block) -> items.add(Registry.register(BuiltInRegistries.ITEM, id(name),
                new BlockItem(block, new Item.Properties()))));
        items.add(Registry.register(BuiltInRegistries.ITEM, id("smes_cell"), new BlockItem(SMES_CELL, new Item.Properties())));
        items.add(Registry.register(BuiltInRegistries.ITEM, id("smes_module"), new BlockItem(SMES_MODULE, new Item.Properties())));
        for (Block block : List.of(KILN, COMPRESSOR, PELTIER_COOLER, ELECTROLYZER, ARCHIVE_TERMINAL, PRECISION_ASSEMBLER, COOLING_TOWER_CONTROLLER, CATALYTIC_REACTOR, BISMUTH_CRYSTAL, GLOWING_BISMUTH_CRYSTAL, FUEL_CELL, COMPRESSED_BLOCK_1, COMPRESSED_METAL_BLOCK_1, SOUNDPROOF_PANEL, SECURITY_CAMERA, PANORAMIC_CAMERA, MOTION_CAMERA, CAMERA_REPEATER, VIDEO_CABLE, COPPER_WIRE, SUPERCONDUCTING_CABLE, TOPOLOGICAL_WIRE, HORIZON_BUS, COVER_FRAME,
                FLUID_PIPE, VACUUM_JACKETED_PIPE, SUPERFLUID_CONDUIT, HORIZON_DUCT, FLUID_PUMP)) {
            var key = BuiltInRegistries.BLOCK.getKey(block);
            BlockItem item = block == COMPRESSOR ? new BlockItem(block, new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip,
                                            net.minecraft.world.item.TooltipFlag flag) {
                    super.appendHoverText(stack, context, tooltip, flag);
                    io.github.genichimaruo.singulo.item.SinguloItem.addStageLine(tooltip, 1);
                }
            } : new BlockItem(block, new Item.Properties());
            items.add(Registry.register(BuiltInRegistries.ITEM, key, item));
        }
        for (String item : List.of("thermocouple_module", "basic_circuit", "basic_frame", "white_ceramic_composite",
                "unfired_ceramic", "steel_ingot", "steel_blend", "limestone_powder", "steel_plate",
                "ceramic_substrate", "unfired_teacup", "android_teacup",
                "carbon_dust", "zinc_dust", "zinc_ingot", "unfired_phosphor", "mass_pellet", "magnetic_key", "superconducting_coil", "bismuth_ingot")) {
            items.add(Registry.register(BuiltInRegistries.ITEM, id(item), new Item(new Item.Properties())));
        }
        for (String stageTwo : List.of("empty_coolant_cartridge", "coolant_cartridge", "superconducting_wire")) {
            items.add(Registry.register(BuiltInRegistries.ITEM, id(stageTwo),
                    new io.github.genichimaruo.singulo.item.SinguloItem(new Item.Properties(), 2, false)));
        }
        items.add(Registry.register(BuiltInRegistries.ITEM, id("helium_cartridge"),
                new io.github.genichimaruo.singulo.item.SinguloItem(new Item.Properties(), 3, false)));
        for (String part : List.of("confinement_ring", "empty_black_hole_vessel")) {
            items.add(Registry.register(BuiltInRegistries.ITEM, id(part),
                    new io.github.genichimaruo.singulo.item.SinguloItem(new Item.Properties(), 5, false)));
        }
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("singulo"), FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.singulo")).icon(() -> new ItemStack(generatorItem))
                .displayItems((parameters, output) -> {
                    output.accept(generatorItem);
                    items.forEach(item -> output.accept(item));
                }).build());
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(ThermalData.INSTANCE);
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(MassValues.INSTANCE);
        EnergyStorage.SIDED.registerForBlockEntity((generator, side) -> generator.energy(), GENERATOR_ENTITY);
        EnergyStorage.SIDED.registerForBlockEntity((cell, side) -> cell.energy(), FUEL_CELL_ENTITY);
        FluidStorage.SIDED.registerForBlockEntity((cell, side) -> side == null ? null : cell.fluids(), FUEL_CELL_ENTITY);
        EnergyStorage.SIDED.registerForBlockEntity(SmesStorage::port, SMES_CELL_ENTITY);
        EnergyStorage.SIDED.registerForBlockEntity(SmesStorage.Module::port, SMES_MODULE_ENTITY);
        ItemStorage.SIDED.registerForBlockEntity((smes, side) -> side == null ? null : InventoryStorage.of(smes.chargeSlots(), side),
                SMES_CELL_ENTITY);
        ItemStorage.SIDED.registerForBlockEntity((smes, side) -> side == null ? null : InventoryStorage.of(smes.chargeSlots(), side),
                SMES_MODULE_ENTITY);
        EnergyStorage.SIDED.registerForBlockEntity(CableBlockEntity::energyFor, CABLE_ENTITY);
        EnergyStorage.SIDED.registerForBlockEntity((machine, side) -> machine.energy(), MACHINE_ENTITY);
        ItemStorage.SIDED.registerForBlockEntity((machine, side) -> side == null || machine.inventory().getContainerSize() == 0 ? null : machine.inventory().itemPort(side),
                MACHINE_ENTITY);
        FluidStorage.SIDED.registerForBlockEntity((machine, side) -> side == null ? null : machine.fluidPort(), MACHINE_ENTITY);
        EnergyStorage.SIDED.registerForBlockEntity((machine, side) -> machine.energy(), COOLING_TOWER_ENTITY);
        ItemStorage.SIDED.registerForBlockEntity((machine, side) -> side == null ? null : InventoryStorage.of(machine.inventory(), side),
                COOLING_TOWER_ENTITY);
        FluidStorage.SIDED.registerForBlockEntity((machine, side) -> side == null ? null : machine.fluidPort(), COOLING_TOWER_ENTITY);
        FluidStorage.SIDED.registerForBlockEntity(FluidPipe::inlet, FLUID_PIPE_ENTITY);
        FluidStorage.SIDED.registerForBlockEntity(FluidPump::outlet, FLUID_PUMP_ENTITY);
        EnergyStorage.SIDED.registerForBlockEntity((pump, side) -> pump.energy(), FLUID_PUMP_ENTITY);
        ConduitChunkLifecycle.register();
        ConduitFrame.register();
        FluidCanister.registerInteractions();
        ServerLifecycleEvents.SERVER_STARTING.register(CableBalance::start);
        ServerLifecycleEvents.SERVER_STOPPED.register(CableBalance::stop);
        ServerTickEvents.END_SERVER_TICK.register(EnergyNetwork::onServerTick);
        ServerWorldEvents.UNLOAD.register(EnergyNetwork::onLevelUnload);
        LOGGER.info("Singulo Fabric experiment: thermoelectric generation, SMES storage, cables, fluid pipes and pumps, kiln, compressor and Peltier cooler processing. Use a fresh test world.");
    }
}
