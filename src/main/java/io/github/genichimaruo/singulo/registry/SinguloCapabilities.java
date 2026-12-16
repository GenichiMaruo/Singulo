package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.api.machine.MachineReports;
import io.github.genichimaruo.singulo.cable.CableBlockEntity;
import io.github.genichimaruo.singulo.item.GravityGauntletItem;
import io.github.genichimaruo.singulo.machine.CatalystDeviceBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.multiblock.PortBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

public final class SinguloCapabilities {
    private SinguloCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        for (var entry : SinguloBlockEntities.REGISTER.getEntries()) {
            BlockEntityType<?> type = entry.get();
            event.registerBlockEntity(MachineReports.CAPABILITY, type,
                    (be, context) -> be instanceof MachineReport.Source source ? source : null);
        }
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.COSMIC_CHAMBER.get(),
                (be,side)->be.kind()==io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity.RESERVOIR?null:be.energyFor(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.COSMIC_CHAMBER.get(),
                (be,side)->be.kind()==io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity.ACCUMULATOR?null:be.fluidFor(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.COSMIC_CHAMBER.get(),
                (be,side)->be.kind()==io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity.SPINDLE?be.automation():null);
        machine(event, SinguloBlockEntities.MACHINE.get());
        machine(event, SinguloBlockEntities.COOLING_TOWER_CONTROLLER.get());
        machine(event, SinguloBlockEntities.ACCELERATOR_CONTROLLER.get());
        machine(event, SinguloBlockEntities.DEGENERATE_COMPACTOR_CONTROLLER.get());
        machine(event, SinguloBlockEntities.CASIMIR_CAVITY_CONTROLLER.get());
        machine(event, SinguloBlockEntities.TIME_CRYSTAL_INCUBATOR.get());

        // 冷却塔の搬入出口は、形成済みのコントローラの入出力をそのまま見せる
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.PORT.get(),
                (be, side) -> be.energyProxy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.PORT.get(),
                (be, side) -> be.itemProxy());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.PORT.get(),
                (be, side) -> be.fluidProxy());
        // マルチブロック搬入出ポートも同じ（出力の自動搬出はポート自身が行う）
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.MULTIBLOCK_PORT.get(),
                (be, side) -> be.energyProxy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.MULTIBLOCK_PORT.get(),
                (be, side) -> be.itemProxy());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.MULTIBLOCK_PORT.get(),
                (be, side) -> be.fluidProxy());

        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.THERMOELECTRIC_GENERATOR.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.CRYOGENIC_TURBINE.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.CRYOGENIC_TURBINE.get(),
                (be, side) -> be.tank());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.CRYOGENIC_TURBINE.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.HYDROGEN_FUEL_CELL.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.HYDROGEN_FUEL_CELL.get(),
                (be, side) -> be.fluids());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.MUON_FUSION_REACTOR.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.MUON_FUSION_REACTOR.get(),
                (be, side) -> be.tank());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.MUON_FUSION_REACTOR.get(),
                (be, side) -> be.automationItems());
        // 冷媒カートリッジは液体窒素100 mBの容器（バケツと同じく、装置を右クリックして注ぐ・汲む）
        event.registerItem(Capabilities.FluidHandler.ITEM, (stack, ctx) -> new io.github.genichimaruo.singulo.machine.CoolantCartridges.Handler(stack),
                io.github.genichimaruo.singulo.machine.CoolantCartridges.filled(), io.github.genichimaruo.singulo.machine.CoolantCartridges.empty(),
                io.github.genichimaruo.singulo.machine.CoolantCartridges.helium());
        // 液体キャニスターは、どの液体でも1,000 mBまでの容器
        event.registerItem(Capabilities.FluidHandler.ITEM, (stack, ctx) -> io.github.genichimaruo.singulo.item.FluidCanisterItem.handler(stack),
                SinguloItems.FLUID_CANISTER.get());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.SMES_CELL.get(),
                (be, side) -> be.energyFor(side));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.ANDROID_DELIVERY_PORT.get(), (be, side) -> be.handler());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.ANDROID_WORK_CONSOLE.get(), (be, side) -> be.outboxHandler());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.COSMIC_MUON_COLLECTOR.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.STRANGE_MATTER_COLLECTOR.get(),
                (be, side) -> be.automationItems());
        catalystDevice(event, SinguloBlockEntities.WORLDLINE_ANCHOR.get());
        catalystDevice(event, SinguloBlockEntities.INERTIAL_STABILIZER.get());
        catalystDevice(event, SinguloBlockEntities.QUANTUM_HEAT_ENGINE.get());
        catalystDevice(event, SinguloBlockEntities.DEGENERATE_FURNACE.get());
        catalystDevice(event, SinguloBlockEntities.PROBE_STATION.get());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.DRONE_STATION.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.DRONE_STATION.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.DRONE_PORT.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.DRONE_PORT.get(),
                (be, side) -> be.sidedItems(side));
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.FOOD_PRINTER.get(), (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.FOOD_PRINTER.get(), (be, side) -> be.automation());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.HORIZON_VAULT.get(),
                (be, side) -> be.items());
        event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, be, side) ->
                net.neoforged.neoforge.fluids.capability.templates.VoidFluidHandler.INSTANCE, SinguloBlocks.CREATIVE_FLUID_TRASH.get());
        event.registerItem(Capabilities.FluidHandler.ITEM, (stack, context) ->
                new io.github.genichimaruo.singulo.item.CreativeFluidTrashItem.Handler(stack), SinguloBlocks.CREATIVE_FLUID_TRASH.get());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.FLUID_PIPE.get(), (be, side) -> be.inlet(side));
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.FLUID_PUMP.get(), (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.FLUID_PUMP.get(), (be, side) -> be.outlet(side));
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.FLUID_DRONE_PORT.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.FLUID_DRONE_PORT.get(),
                (be, side) -> be.sidedItems(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.FLUID_DRONE_PORT.get(),
                (be, side) -> be.sidedFluids(side));
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.ANDROID_STATION.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.ANDROID_STATION.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.ANDROID_UPGRADE_BENCH.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.BEAM_TURRET.get(), (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.JAMMER_TOWER.get(), (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.ANTI_AIR_LASER_TOWER.get(), (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.ANDROID_UPGRADE_BENCH.get(),
                (be, side) -> be.automationItems());
        catalystDevice(event, SinguloBlockEntities.WORLDLINE_ANCHOR_ADVANCED.get());
        catalystDevice(event, SinguloBlockEntities.SHIELD_TOWER.get());
        catalystDevice(event, SinguloBlockEntities.TIPLER_CYLINDER.get());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.GENESIS_CORE.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.GENESIS_CORE.get(),
                (be, side) -> be.items());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.CREATIVE_ENERGY.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.PENROSE_REACTOR.get(),
                (be, side) -> be.darkMatterInput());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.HALO_COLLECTOR.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.HALO_COLLECTOR.get(),
                (be, side) -> be.automationFluids());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.CONTAINMENT_TANK.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.CONTAINMENT_TANK.get(),
                (be, side) -> be.tank());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.WORMHOLE_GENERATOR.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.WORMHOLE_GENERATOR.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.JET_FORGE.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.CONSTRUCTION_SCANNER.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.CONSTRUCTION_STATION.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.CONSTRUCTION_STATION.get(),
                (be, side) -> be.input());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.OPEN_PIT_STATION.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.OPEN_PIT_STATION.get(),
                (be, side) -> be.output());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.BLACK_HOLE_CHARGE.get(),
                (be, side) -> be.pipes());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.OBSERVATORY.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.GRAVITY_LIFT.get(),
                (be, side) -> be.energy());
        // 制御ターミナル: ブロックエンティティは下の段だけにあるので、電力は下の段のどの面からでも入る
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.FACTORY_CONTROLLER.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.STANDBY_DOCK.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.JET_FORGE.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.JET_FORGE.get(),
                (be, side) -> be.coolant());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.WORMHOLE_STABILIZER.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.WORMHOLE_STABILIZER.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.WORMHOLE_MOUTH.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.WORMHOLE_PORT.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.WORMHOLE_PORT.get(),
                (be, side) -> be.items());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, SinguloBlockEntities.WORMHOLE_PORT.get(),
                (be, side) -> be.fluids());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.GRAVITY_RECEIVER.get(),
                (be, side) -> be.energy());
        // 衝撃発電パネルは取り出すだけ（ケーブルへ送り出す）
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.IMPACT_GENERATOR.get(),
                (be, side) -> be.output());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.DEEP_SEA_COLLECTOR.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.VOID_COLLECTOR.get(),
                (be, side) -> be.automationItems());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.KERAUNOS_TOWER.get(),
                (be, side) -> be.energy());
        // 遺構保管庫と封印コンテナの中身は、ホッパーやパイプからは出し入れできない（空の入れ物に見せる）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.RUIN_CACHE.get(),
                (be, side) -> net.neoforged.neoforge.items.wrapper.EmptyItemHandler.INSTANCE);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.SEALED_CONTAINER.get(),
                (be, side) -> net.neoforged.neoforge.items.wrapper.EmptyItemHandler.INSTANCE);
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.SMES_MODULE.get(),
                (be, side) -> be.energyFor(side));
        // SMES の充電の枠（ホッパーなどで、入れる枠へ入れ、充電済みの物を取り出す）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.SMES_CELL.get(), (be, side) -> be.chargeAutomation());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.SMES_MODULE.get(), (be, side) -> be.chargeAutomation());
        event.registerItem(Capabilities.EnergyStorage.ITEM, (stack, ctx) -> io.github.genichimaruo.singulo.android.AndroidChargerItem.energy(stack),
                SinguloItems.ANDROID_CHARGER.get(), SinguloItems.ANDROID_CHARGER_2.get(), SinguloItems.ANDROID_CHARGER_3.get());
        event.registerItem(Capabilities.EnergyStorage.ITEM,
                (stack, ctx) -> io.github.genichimaruo.singulo.android.PortableAndroidPrinterItem.energy(stack),
                SinguloItems.PORTABLE_ANDROID_PRINTER.get(), SinguloItems.PORTABLE_ANDROID_PRINTER_2.get());
        event.registerItem(Capabilities.EnergyStorage.ITEM, (stack, ctx) -> GravityGauntletItem.energy(stack),
                SinguloItems.INERTIAL_CONTROL_GAUNTLET.get(), SinguloItems.GRAVITON_MANIPULATOR.get());
        event.registerItem(Capabilities.EnergyStorage.ITEM,
                (stack, ctx) -> io.github.genichimaruo.singulo.item.NeutrinoScannerItem.energy(stack), SinguloItems.NEUTRINO_SCANNER.get());
        event.registerItem(Capabilities.EnergyStorage.ITEM,
                (stack, ctx) -> io.github.genichimaruo.singulo.item.PortableJammerItem.energy(stack), SinguloItems.PORTABLE_JAMMER.get());

        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.NEUTRINO_OBSERVATORY.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.GRAVITATIONAL_WAVE_DETECTOR.get(),
                (be, side) -> be.energy());

        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.PENROSE_REACTOR.get(),
                (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SinguloBlockEntities.PENROSE_REACTOR.get(),
                (be, side) -> be.automationItems());

        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SinguloBlockEntities.CABLE.get(),
                CableBlockEntity::energyFor);
    }

    private static <T extends MachineBlockEntity> void machine(RegisterCapabilitiesEvent event, BlockEntityType<T> type) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, type, (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, type, (be, side) -> be.itemsFor(side));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, type, (be, side) -> be.fluidsFor(side));
    }

    private static <T extends CatalystDeviceBlockEntity> void catalystDevice(RegisterCapabilitiesEvent event,
                                                                          BlockEntityType<T> type) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, type, (be, side) -> be.energy());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, type, (be, side) -> be.automationItems());
    }

}
