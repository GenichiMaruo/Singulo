package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import team.reborn.energy.api.EnergyStorage;

/** The face belongs to the machine being queried. A null result disables that capability on that face. */
interface MachinePorts {
    EnergyStorage energyPort(Direction face);
    Storage<FluidVariant> fluidPort(Direction face);

    /** Ordered, precomputed outputs for active ejection. Passive extraction alone never enables pushing. */
    default List<MachineTank> autoOutputs(Direction face) { return List.of(); }

    static <T extends BlockEntity & MachinePorts> void register(BlockEntityType<T> type) {
        EnergyStorage.SIDED.registerForBlockEntity((machine, side) -> machine.energyPort(side), type);
        FluidStorage.SIDED.registerForBlockEntity((machine, side) -> machine.fluidPort(side), type);
    }
}
