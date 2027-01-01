package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Single-variant buffer in Fabric droplets, with separate automation and machine-side access. */
final class MachineTank extends SingleFluidStorage {
    final FluidVariant accepted;
    private final long capacity;
    private final boolean input;
    private final List<FluidVariant> alternatives;
    private final BlockEntity owner;
    private final Runnable changed;

    MachineTank(BlockEntity owner, Runnable changed, long capacity, FluidVariant accepted, boolean input,
                FluidVariant... alternatives) {
        this.owner = owner;
        this.changed = changed;
        this.capacity = capacity;
        this.accepted = accepted;
        this.input = input;
        this.alternatives = List.of(alternatives);
    }

    @Override protected long getCapacity(FluidVariant variant) { return capacity; }
    @Override public boolean supportsInsertion() { return input; }
    @Override public boolean supportsExtraction() { return !input; }
    @Override protected boolean canInsert(FluidVariant variant) {
        return input && !owner.isRemoved() && (accepted.equals(variant) || alternatives.contains(variant));
    }
    @Override protected boolean canExtract(FluidVariant variant) { return !input && !owner.isRemoved(); }
    @Override protected void onFinalCommit() { changed.run(); }

    void restore(long saved) { restore(saved, accepted); }

    void restore(long saved, FluidVariant kind) {
        if (saved > 0 && !accepted.equals(kind) && !alternatives.contains(kind))
            throw new IllegalArgumentException("Wrong saved fluid for machine tank");
        amount = Math.clamp(saved, 0, capacity);
        variant = amount == 0 ? FluidVariant.blank() : kind;
    }

    boolean canProduce(long droplets) {
        return !input && droplets > 0 && droplets <= capacity - amount;
    }

    boolean produce(long droplets, TransactionContext tx) {
        if (!canProduce(droplets)) return false;
        updateSnapshots(tx);
        variant = accepted;
        amount += droplets;
        return true;
    }

    boolean consume(FluidVariant expected, long droplets, TransactionContext tx) {
        // The tower reuses its own product. The input flag only gates external insertion.
        if (droplets <= 0 || droplets > amount || !expected.equals(variant)) return false;
        updateSnapshots(tx);
        amount -= droplets;
        if (amount == 0) variant = FluidVariant.blank();
        return true;
    }
}
