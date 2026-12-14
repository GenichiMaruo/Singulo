package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import team.reborn.energy.api.EnergyStorage;

/** Commit both sides together. A blocked or partial debit must not credit the destination. */
final class EnergyTransfer {
    private EnergyTransfer() {}

    static long move(EnergyStorage source, EnergyStorage destination, long limit) {
        if (limit <= 0 || destination == null || destination == source || !destination.supportsInsertion()) return 0;
        try (Transaction transaction = Transaction.openOuter()) {
            long accepted = destination.insert(Math.min(source.getAmount(), limit), transaction);
            if (accepted <= 0 || source.extract(accepted, transaction) != accepted) return 0;
            transaction.commit();
            return accepted;
        }
    }
}
