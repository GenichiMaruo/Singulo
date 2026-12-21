package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.item.UsesData;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.MapColor;
import team.reborn.energy.api.EnergyStorage;

/** Normal helium fluids and the cold-atom station (the station itself remains isolated). */
final class LaserCooler {
    static BlockEntityType<ProcessingMachine> TYPE;
    static Fluid HELIUM, LIQUID_HELIUM;
    private static Item trap, worn;
    private static PortCatalystItem muon;

    private LaserCooler() {}

    static void registerFluids() {
        HELIUM = Registry.register(BuiltInRegistries.FLUID, SinguloFabric.id("helium"), new ContainedGas());
        LIQUID_HELIUM = Registry.register(BuiltInRegistries.FLUID, SinguloFabric.id("liquid_helium"), new ContainedGas());
    }

    static Block registerIsolated() {
        var id = SinguloFabric.id("laser_cooler");
        var block = Registry.register(BuiltInRegistries.BLOCK, id, new ProcessingMachineBlock(
                BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F, 6).requiresCorrectToolForDrops()
                        .sound(SoundType.METAL).lightLevel(state -> state.getValue(ProcessingMachineBlock.LIT) ? 7 : 0),
                ProcessingStation.LASER_COOLER));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(ProcessingMachine::new, block).build());
        trap = material("cold_atom_trap", 2);
        worn = material("degraded_cold_atom_trap", 2);
        material("cold_atoms", 3);
        material("optical_lattice_substrate", 3);
        muon = PortCatalystItem.registerIsolated("muon_catalyst", 2, 24_000);
        PortCatalystItem.registerIsolated("bose_condensate_catalyst", 3, 36_000);
        EnergyStorage.SIDED.registerForBlockEntity((machine, side) -> machine.energy(), TYPE);
        FluidStorage.SIDED.registerForBlockEntity((machine, side) -> side == null ? null : machine.fluidPort(), TYPE);
        ItemStorage.SIDED.registerForBlockEntity((machine, side) -> side == null ? null : InventoryStorage.of(machine.inventory(), side), TYPE);
        return block;
    }

    private static Item material(String id, int stage) {
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new SinguloItem(new Item.Properties(), stage, false));
    }

    static boolean activeMuon(ItemStack stack) { return muon != null && stack.is(muon) && muon.data(stack).remaining() > 0; }
    static boolean isTrap(ItemStack stack) { return trap != null && stack.is(trap); }
    static boolean isWornTrap(ItemStack stack) { return worn != null && stack.is(worn); }
    static boolean matchesTrap(Ingredient ingredient) { return trap != null && ingredient.test(new ItemStack(trap)); }

    private static UsesData trapUses(ItemStack stack) {
        return stack.getOrDefault(SinguloFabric.USES, new UsesData(0, 32, 0));
    }

    static boolean canSpendTrap(ItemStack stack, int amount) {
        return isTrap(stack) && stack.getCount() == 1 && amount > 0 && trapUses(stack).remaining() >= amount;
    }

    static ItemStack spendTrap(ItemStack stack, int amount) {
        if (!canSpendTrap(stack, amount)) throw new IllegalArgumentException("Unavailable cold atom trap use");
        var use = trapUses(stack);
        var next = use.used() + amount;
        var out = next >= use.max() ? new ItemStack(worn) : stack.copyWithCount(1);
        out.set(SinguloFabric.USES, next >= use.max() ? new UsesData(0, 0, use.repairs() + 1)
                : new UsesData(next, use.max(), use.repairs()));
        out.set(DataComponents.MAX_STACK_SIZE, 1);
        return out;
    }
}
