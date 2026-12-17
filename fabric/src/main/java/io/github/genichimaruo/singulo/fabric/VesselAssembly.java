package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

/** Original Stage-5 vessel parts, only available in the isolated recipe profile. */
final class VesselAssembly {
    static Item CONFINEMENT_RING, EMPTY_VESSEL, FILLED_VESSEL, CAPACITY_UPGRADE;
    static net.minecraft.world.level.block.entity.BlockEntityType<ProcessingMachine> ENCAPSULATOR_TYPE;
    static ProcessingMachineBlock ENCAPSULATOR;
    static void registerIsolated() {
        CONFINEMENT_RING = register("confinement_ring");
        EMPTY_VESSEL = register("empty_black_hole_vessel");
        FILLED_VESSEL = register("micro_black_hole_vessel");
        CAPACITY_UPGRADE = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("capacity_upgrade_1"),
                new SinguloItem(new Item.Properties(), 2, false));
        var id = SinguloFabric.id("singularity_encapsulator");
        ENCAPSULATOR = Registry.register(BuiltInRegistries.BLOCK, id, new ProcessingMachineBlock(
                net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().strength(5, 12)
                        .requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.METAL),
                ProcessingStation.ENCAPSULATOR));
        Registry.register(BuiltInRegistries.ITEM, id, new net.minecraft.world.item.BlockItem(ENCAPSULATOR, new Item.Properties()));
        ENCAPSULATOR_TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.create(ProcessingMachine::new, ENCAPSULATOR).build());
        team.reborn.energy.api.EnergyStorage.SIDED.registerForBlockEntity((machine, side) -> machine.energy(), ENCAPSULATOR_TYPE);
        net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.registerForBlockEntity((machine, side) ->
                side == null ? null : net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage.of(machine.inventory(), side), ENCAPSULATOR_TYPE);
    }
    private static Item register(String id) {
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new SinguloItem(new Item.Properties(), 5, false));
    }
    private VesselAssembly() {}
}
