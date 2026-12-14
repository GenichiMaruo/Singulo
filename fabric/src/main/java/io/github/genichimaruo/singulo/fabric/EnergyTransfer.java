package io.github.genichimaruo.singulo.fabric;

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
}
