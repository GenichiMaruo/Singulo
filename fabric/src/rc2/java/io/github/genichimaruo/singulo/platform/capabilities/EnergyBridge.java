package io.github.genichimaruo.singulo.platform.capabilities;

import io.github.genichimaruo.singulo.energy.LongEnergyStorage;
import io.github.genichimaruo.singulo.platform.energy.IEnergyStorage;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import team.reborn.energy.api.EnergyStorage;

/** All integer FE stay whole. Large RC2 ports keep their long transfer limits. */
class EnergyBridge implements EnergyStorage {
    private final Supplier<IEnergyStorage> source;

    EnergyBridge(Supplier<IEnergyStorage> source) { this.source = source; }

    @Override public boolean supportsInsertion() { var port = source.get(); return port != null && port.canReceive(); }
    @Override public boolean supportsExtraction() { var port = source.get(); return port != null && port.canExtract(); }
    @Override public long getAmount() { var port = source.get(); return port == null ? 0 : port.getStoredLong(); }
    @Override public long getCapacity() { var port = source.get(); return port == null ? 0 : port.getCapacityLong(); }

    @Override public long insert(long max, TransactionContext tx) { return move(max, tx, true); }
    @Override public long extract(long max, TransactionContext tx) { return move(max, tx, false); }

    long move(long max, TransactionContext tx, boolean insert) {
        StoragePreconditions.notNegative(max);
        IEnergyStorage port = source.get();
        if (max == 0 || port == null || !(insert ? port.canReceive() : port.canExtract())) return 0;
        return TransferScope.move(tx, max, () -> {
            if (insert) return LongEnergyStorage.receive(port, max, false);
            if (port instanceof LongEnergyStorage large) return large.extractLong(max, false);
            return (long) port.extractEnergy((int) Math.min(max, Integer.MAX_VALUE), false);
        });
    }

    /** Edit a detached stack and exchange exactly one item in the same transaction. */
    static final class ItemPort extends EnergyBridge {
        private final ContainerItemContext context;
        private final Function<ItemStack, IEnergyStorage> lookup;

        ItemPort(ContainerItemContext context, Function<ItemStack, IEnergyStorage> lookup) {
            super(() -> lookup.apply(context.getItemVariant().toStack()));
            this.context = context;
            this.lookup = lookup;
        }

        @Override long move(long max, TransactionContext tx, boolean insert) {
            StoragePreconditions.notNegative(max);
            if (max == 0 || context.getItemVariant().isBlank()) return 0;
            ItemStack stack = context.getItemVariant().toStack();
            var port = lookup.apply(stack);
            if (port == null || !(insert ? port.canReceive() : port.canExtract())) return 0;
            long changed = insert ? LongEnergyStorage.receive(port, max, false)
                    : port instanceof LongEnergyStorage large ? large.extractLong(max, false)
                    : port.extractEnergy((int) Math.min(max, Integer.MAX_VALUE), false);
            return changed > 0 && changed <= max && context.exchange(ItemVariant.of(stack), 1, tx) == 1 ? changed : 0;
        }
    }

    static IEnergyStorage foreignItem(ItemStack stack) {
        // The simulation API receives an ItemStack, not its original slot. Never replace its identity.
        if (stack.getCount() != 1) return null;
        SimpleContainer slot = new SimpleContainer(stack.copy());
        var context = ContainerItemContext.ofSingleSlot(InventoryStorage.of(slot, null).getSlot(0));
        var foreign = context.find(EnergyStorage.ITEM);
        if (foreign == null) return null;
        return new External(foreign) {
            @Override boolean accept() {
                ItemStack updated = slot.getItem(0);
                if (!updated.is(stack.getItem()) || updated.getCount() != 1) return false;
                if (TransferScope.active()) {
                    ItemStack previous = stack.copy();
                    TransferScope.rollback(() -> replaceComponents(previous));
                }
                replaceComponents(updated);
                return true;
            }

            private void replaceComponents(ItemStack source) {
                for (var key : List.copyOf(stack.getComponents().keySet())) {
                    if (!source.has(key)) stack.remove(key);
                }
                stack.applyComponents(source.getComponents());
            }
        };
    }

    static class External implements LongEnergyStorage {
        private final EnergyStorage storage;
        private final LoadedChunks.Target owner;
        External(EnergyStorage storage) { this(storage, null); }
        External(EnergyStorage storage, LoadedChunks.Target owner) {
            this.storage = storage;
            this.owner = owner;
        }

        private boolean connected() { return owner == null || Capabilities.connected(owner); }
        @Override public boolean canReceive() { return connected() && storage.supportsInsertion(); }
        @Override public boolean canExtract() { return connected() && storage.supportsExtraction(); }
        @Override public long getStoredLong() { return connected() ? storage.getAmount() : 0; }
        @Override public long getCapacityLong() { return connected() ? storage.getCapacity() : 0; }
        @Override public int getEnergyStored() { return Math.clamp(getStoredLong(), 0, Integer.MAX_VALUE); }
        @Override public int getMaxEnergyStored() { return Math.clamp(getCapacityLong(), 0, Integer.MAX_VALUE); }
        @Override public int receiveEnergy(int amount, boolean simulate) { return (int) receiveLong(amount, simulate); }
        @Override public int extractEnergy(int amount, boolean simulate) { return (int) extractLong(amount, simulate); }
        @Override public long receiveLong(long amount, boolean simulate) { return move(amount, simulate, true); }
        @Override public long extractLong(long amount, boolean simulate) { return move(amount, simulate, false); }

        boolean accept() { return true; }

        private long move(long amount, boolean simulate, boolean insert) {
            if (amount <= 0 || TransferScope.closing() || !connected()) return 0;
            try (var tx = TransferScope.open()) {
                long accepted = insert ? storage.insert(amount, tx) : storage.extract(amount, tx);
                if (accepted < 0 || accepted > amount || !connected()) return 0;
                if (!simulate && accepted > 0) {
                    // Detached item components must also roll back when only a native
                    // Fabric transaction (rather than a machine route) surrounds this call.
                    if (!TransferScope.with(tx, this::accept)) return 0;
                    tx.commit();
                }
                return accepted;
            }
        }
    }
}
