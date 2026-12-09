package io.github.genichimaruo.singulo.energy;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** Transactional input for machines whose own tick logic consumes the stored energy. */
public final class MachineEnergyInput extends SnapshotJournal<Integer> implements LongEnergyHandler {
    private final IntSupplier read;
    private final IntConsumer write;
    private final Runnable changed;
    private final BooleanSupplier enabled;
    private final int capacity;
    private final int limit;

    public MachineEnergyInput(IntSupplier read, IntConsumer write, Runnable changed, BooleanSupplier enabled, int capacity, int limit) {
        this.read = read;
        this.write = write;
        this.changed = changed;
        this.enabled = enabled;
        this.capacity = capacity;
        this.limit = limit;
    }

    @Override protected Integer createSnapshot() { return read.getAsInt(); }
    @Override protected void revertToSnapshot(Integer previous) { write.accept(previous); }
    @Override protected void onRootCommit(Integer previous) { if (read.getAsInt() != previous) changed.run(); }

    @Override public long insertLong(long amount, TransactionContext transaction) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy insertion");
        if (!canReceive()) return 0;
        int stored = read.getAsInt();
        int accepted = (int) Math.max(0, Math.min(Math.min(amount, limit), (long) capacity - stored));
        if (accepted > 0) {
            updateSnapshots(transaction);
            write.accept(stored + accepted);
        }
        return accepted;
    }

    @Override public long extractLong(long amount, TransactionContext transaction) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy extraction");
        return 0;
    }
    @Override public long getAmountAsLong() { return read.getAsInt(); }
    @Override public long getCapacityAsLong() { return capacity; }
    @Override public boolean canExtract() { return false; }
    @Override public boolean canReceive() { return enabled.getAsBoolean(); }
}
