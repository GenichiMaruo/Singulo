package io.github.genichimaruo.singulo.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.EnergyStorageUtil;

/** Commit both sides together. A blocked or partial debit must not credit the destination. */
final class EnergyTransfer {
    private EnergyTransfer() {}

    static long move(EnergyStorage source, EnergyStorage destination, long limit) {
        if (limit <= 0 || destination == null || destination == source || !destination.supportsInsertion()) return 0;
        // Probe the remaining extractable amount, not the amount stored. The API
        // rolls back that probe, then commits the agreed amount on both sides.
        return EnergyStorageUtil.move(source, destination, limit, null);
    }

    static void pushToNeighbors(Level level, BlockPos pos, EnergyStorage energy, long perFace) {
        java.util.List<Direction> pumps = null;
        for (Direction face : Direction.values()) {
            if (energy.getAmount() <= 0) return;
            var target = MachineTransfer.neighbor(EnergyStorage.SIDED, level, pos, face);
            if (target instanceof FluidPump.PowerInput) {
                if (pumps == null) pumps = new java.util.ArrayList<>();
                pumps.add(face);
            } else {
                move(energy, target, perFace);
            }
        }
        if (pumps != null) for (Direction face : pumps) {
            if (energy.getAmount() <= 0) break;
            var pump = MachineTransfer.neighbor(EnergyStorage.SIDED, level, pos, face);
            if (pump instanceof FluidPump.PowerInput) move(energy, pump, perFace);
        }
    }

}
