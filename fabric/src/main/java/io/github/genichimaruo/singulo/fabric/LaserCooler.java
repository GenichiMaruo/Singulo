package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.item.UsesData;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.MapColor;
import team.reborn.energy.api.EnergyStorage;

/** Normal-profile laser cooling and original, finite cold-atom traps. */
final class LaserCooler {
    // Enabled exclusively by the disposable client probe and the GameTest initializer.
    static boolean menuEnabled;
    static BlockEntityType<ProcessingMachine> TYPE;
    static Fluid HELIUM, LIQUID_HELIUM;
    private static final int TRAP_USES = 32, MAX_REPAIRS = 3;
    private static final double REPAIR_WEAR = 0.75;
    private static Item trap, worn;
    private static PortCatalystItem muon;

    private LaserCooler() {}

    static void registerFluids() {
        HELIUM = Registry.register(BuiltInRegistries.FLUID, SinguloFabric.id("helium"), new ContainedGas());
        LIQUID_HELIUM = Registry.register(BuiltInRegistries.FLUID, SinguloFabric.id("liquid_helium"), new ContainedGas());
    }

    static void register(List<Item> items) {
        var id = SinguloFabric.id("laser_cooler");
        var block = Registry.register(BuiltInRegistries.BLOCK, id, new ProcessingMachineBlock(
                BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F, 6).requiresCorrectToolForDrops()
                        .sound(SoundType.METAL).lightLevel(state -> state.getValue(ProcessingMachineBlock.LIT) ? 7 : 0),
                ProcessingStation.LASER_COOLER));
        items.add(Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties())));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(ProcessingMachine::new, block).build());
        trap = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("cold_atom_trap"), new TrapItem());
        worn = material("degraded_cold_atom_trap", 2);
        items.add(trap);
        items.add(worn);
        items.add(material("cold_atoms", 3));
        items.add(material("optical_lattice_substrate", 3));
        muon = PortCatalystItem.registerIsolated("muon_catalyst", 2, 24_000);
        items.add(PortCatalystItem.registerIsolated("bose_condensate_catalyst", 3, 36_000));
        EnergyStorage.SIDED.registerForBlockEntity((machine, side) -> machine.energy(), TYPE);
        FluidStorage.SIDED.registerForBlockEntity((machine, side) -> side == null ? null : machine.fluidPort(), TYPE);
        ItemStorage.SIDED.registerForBlockEntity((machine, side) -> side == null ? null : InventoryStorage.of(machine.inventory(), side), TYPE);
    }

    private static Item material(String id, int stage) {
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new SinguloItem(new Item.Properties(), stage, false));
    }

    static boolean activeMuon(ItemStack stack) { return muon != null && stack.is(muon) && muon.data(stack).remaining() > 0; }
    static boolean isTrap(ItemStack stack) { return trap != null && stack.is(trap); }
    static boolean isWornTrap(ItemStack stack) { return worn != null && stack.is(worn); }
    static boolean matchesTrap(Ingredient ingredient) { return trap != null && ingredient.test(new ItemStack(trap)); }
    static boolean matchesWornTrap(Ingredient ingredient) { return worn != null && ingredient.test(new ItemStack(worn)); }

    private static UsesData trapUses(ItemStack stack) {
        return stack.getOrDefault(SinguloFabric.USES, new UsesData(0, TRAP_USES, 0));
    }

    static boolean canRestoreTrap(ItemStack stack) {
        if (!isWornTrap(stack) || stack.isEmpty()) return false;
        int repairs = ControlUnitItem.repairs(stack);
        return repairs >= 0 && repairs <= MAX_REPAIRS;
    }

    static ItemStack restoreTrap(ItemStack wornStack, ItemStack result) {
        int repairs = ControlUnitItem.repairs(wornStack);
        var out = result.copyWithCount(1);
        int max = Math.max(1, (int) Math.floor(TRAP_USES * Math.pow(REPAIR_WEAR, repairs)));
        out.set(SinguloFabric.USES, new UsesData(0, max, repairs));
        out.set(DataComponents.MAX_STACK_SIZE, 1);
        return out;
    }

    private static final class TrapItem extends SinguloItem {
        TrapItem() { super(new Properties().stacksTo(1), 2, false); }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            super.appendHoverText(stack, context, tooltip, flag);
            var uses = trapUses(stack);
            tooltip.add(Component.translatable("tooltip.singulo.uses", uses.remaining(), uses.max()));
            if (uses.repairs() > 0) tooltip.add(Component.translatable("tooltip.singulo.repairs", uses.repairs(), MAX_REPAIRS));
        }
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
