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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import team.reborn.energy.api.EnergyStorage;

/** Original stage-three machine. Fragment acquisition and quantum keys remain separately gated. */
final class EntanglementSynthesizer {
    static BlockEntityType<ProcessingMachine> TYPE;
    private static Item fragment;

    private EntanglementSynthesizer() {}

    static Block register(List<Item> items) {
        var id = SinguloFabric.id("entanglement_synthesizer");
        var block = Registry.register(BuiltInRegistries.BLOCK, id, new ProcessingMachineBlock(
                BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F, 6).requiresCorrectToolForDrops()
                        .sound(SoundType.METAL).lightLevel(state -> state.getValue(ProcessingMachineBlock.LIT) ? 7 : 0),
                ProcessingStation.ENTANGLEMENT));
        items.add(Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties())));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(ProcessingMachine::new, block).build());
        fragment = material("quantum_data_fragment", 2);
        material("data_card_quantum_fragment", 3);
        material("entangled_element", 3);
        items.add(material("phase_sync_plate", 4));
        EnergyStorage.SIDED.registerForBlockEntity((machine, side) -> machine.energy(), TYPE);
        FluidStorage.SIDED.registerForBlockEntity((machine, side) -> side == null ? null : machine.fluidPort(), TYPE);
        ItemStorage.SIDED.registerForBlockEntity((machine, side) -> side == null ? null : InventoryStorage.of(machine.inventory(), side), TYPE);
        return block;
    }

    static void registerIsolatedQuantumKey() {
        material("quantum_key", 3);
    }

    private static Item material(String id, int stage) {
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new SinguloItem(new Item.Properties(), stage, false));
    }

    static boolean matches(ItemStack stack, String id, int count) {
        return stack.getCount() == count && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(SinguloFabric.id(id));
    }

    static boolean matchesFragment(Ingredient ingredient) {
        return fragment != null && ingredient.test(new ItemStack(fragment));
    }

    static boolean isFragment(ItemStack stack) { return fragment != null && stack.is(fragment); }

    private static UsesData fragmentUses(ItemStack stack) {
        return stack.getOrDefault(SinguloFabric.USES, new UsesData(0, 16, 0));
    }

    static boolean canSpendFragment(ItemStack stack, int amount) {
        return isFragment(stack) && amount > 0 && stack.getCount() == 1 && fragmentUses(stack).remaining() >= amount;
    }

    static ItemStack spendFragment(ItemStack stack, int amount) {
        if (!canSpendFragment(stack, amount)) throw new IllegalArgumentException("Unusable quantum fragment");
        var use = fragmentUses(stack);
        var copy = stack.copyWithCount(1);
        copy.set(SinguloFabric.USES, new UsesData(use.used() + amount, use.max(), use.repairs()));
        copy.set(DataComponents.MAX_STACK_SIZE, 1);
        return copy;
    }
}
