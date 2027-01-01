package io.github.genichimaruo.singulo.fabric;

import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.world.level.block.entity.BlockEntity;
import team.reborn.energy.api.EnergyStorage;

/** One whole-FE ledger per machine, shared across faces. The machine owns its NBT and fractional work. */
final class MachineEnergy extends SnapshotParticipant<MachineEnergy.Snapshot> implements EnergyStorage {
    record Snapshot(int stored, int received, long tick) {}

    private final BlockEntity owner;
    private final IntSupplier capacity;
    private final int inputPerTick, outputPerCall;
    private int stored, received;
    private long receiptTick = Long.MIN_VALUE;

    MachineEnergy(BlockEntity owner, IntSupplier capacity, int inputPerTick, int outputPerCall) {
        this.owner = owner;
        this.capacity = capacity;
        this.inputPerTick = inputPerTick;
        this.outputPerCall = outputPerCall;
    }

    @Override public boolean supportsInsertion() { return inputPerTick > 0; }
    @Override public boolean supportsExtraction() { return outputPerCall > 0; }
    @Override public long getAmount() { return stored; }
    @Override public long getCapacity() { return capacity.getAsInt(); }

    @Override public long insert(long maximum, TransactionContext tx) {
        if (maximum <= 0 || !supportsInsertion() || owner.isRemoved()) return 0;
        var level = owner.getLevel();
        long tick = level == null ? 0 : level.getGameTime();
        int used = tick == receiptTick ? received : 0;
        long accepted = Math.min(maximum, Math.min(getCapacity() - stored, inputPerTick - used));
        if (accepted <= 0) return 0;
        updateSnapshots(tx);
        receiptTick = tick;
        received = used + (int) accepted;
        stored += (int) accepted;
        return accepted;
    }

    @Override public long extract(long maximum, TransactionContext tx) {
        long sent = Math.min(maximum, Math.min(stored, outputPerCall));
        if (sent <= 0 || owner.isRemoved()) return 0;
        updateSnapshots(tx);
        stored -= (int) sent;
        return sent;
    }

    int stored() { return stored; }

    // Internal work bypasses the external rate. The owner marks the completed job dirty.
    void spend(int cost) {
        if (cost < 0 || cost > stored) throw new IllegalArgumentException("Underfunded machine work");
        stored -= cost;
    }

    void generate(int generated, TransactionContext tx) {
        if (generated < 0 || generated > getCapacity() - stored) throw new IllegalArgumentException("Generator overflow");
        updateSnapshots(tx);
        stored += generated;
    }

    void restore(int saved, int savedLimit) {
        // A removed upgrade can leave a legal surplus above the current capacity.
        stored = Math.clamp(saved, 0, savedLimit);
        received = 0;
        receiptTick = Long.MIN_VALUE;
    }

    @Override protected Snapshot createSnapshot() { return new Snapshot(stored, received, receiptTick); }
    @Override protected void readSnapshot(Snapshot saved) {
        stored = saved.stored();
        received = saved.received();
        receiptTick = saved.tick();
    }
    @Override protected void onFinalCommit() { owner.setChanged(); }
}
