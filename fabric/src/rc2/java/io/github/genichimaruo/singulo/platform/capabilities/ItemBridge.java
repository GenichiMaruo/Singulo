package io.github.genichimaruo.singulo.platform.capabilities;

import io.github.genichimaruo.singulo.api.android.AndroidSharedStorage;
import io.github.genichimaruo.singulo.platform.items.IItemHandler;
import io.github.genichimaruo.singulo.platform.items.ItemHandlerHelper;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.Iterator;
import java.util.Objects;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedSlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SidedStorageBlockEntity;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Keep the original slot numbering, side restrictions and exact typed stack identity. */
final class ItemBridge implements SlottedStorage<ItemVariant> {
    private final Supplier<IItemHandler> source;

    ItemBridge(Supplier<IItemHandler> source) { this.source = source; }

    @Override public int getSlotCount() {
        var handler = source.get();
        return handler == null ? 0 : handler.getSlots();
    }

    @Override public SingleSlotStorage<ItemVariant> getSlot(int i) { return new Slot(Objects.checkIndex(i, getSlotCount())); }
    @Override public Iterator<StorageView<ItemVariant>> iterator() {
        return IntStream.range(0, getSlotCount()).<StorageView<ItemVariant>>mapToObj(Slot::new).iterator();
    }

    @Override public long insert(ItemVariant resource, long max, TransactionContext tx) {
        StoragePreconditions.notBlankNotNegative(resource, max);
        long moved = 0;
        int slots = getSlotCount();
        // Match ItemHandlerHelper: top up partial stacks first.
        for (int pass = 0; pass < 2 && moved < max; pass++) {
            for (int i = 0; i < slots && moved < max; i++) {
                Slot slot = new Slot(i);
                if (slot.isResourceBlank() == (pass == 1)) moved += slot.insert(resource, max - moved, tx);
            }
        }
        return moved;
    }

    @Override public long extract(ItemVariant resource, long max, TransactionContext tx) {
        StoragePreconditions.notBlankNotNegative(resource, max);
        long moved = 0;
        for (int i = 0, count = getSlotCount(); i < count && moved < max; i++) {
            moved += new Slot(i).extract(resource, max - moved, tx);
        }
        return moved;
    }

    private final class Slot implements SingleSlotStorage<ItemVariant> {
        private final int index;
        Slot(int index) { this.index = index; }

        private IItemHandler port() {
            IItemHandler current = source.get();
            return current == null || index >= current.getSlots() ? null : current;
        }

        private ItemStack stack() {
            IItemHandler handler = port();
            return handler == null ? ItemStack.EMPTY : handler.getStackInSlot(index);
        }

        @Override public ItemVariant getResource() { return ItemVariant.of(stack()); }
        @Override public boolean isResourceBlank() { return stack().isEmpty(); }
        @Override public long getAmount() {
            IItemHandler handler = port();
            return handler == null ? 0 : handler.getStoredAmount(index);
        }

        @Override public long getCapacity() {
            IItemHandler handler = port();
            return handler == null ? 0 : handler.getStorageCapacity(index);
        }

        @Override public long insert(ItemVariant resource, long max, TransactionContext tx) {
            StoragePreconditions.notBlankNotNegative(resource, max);
            IItemHandler handler = port();
            if (handler == null || max == 0) return 0;
            int offer = Math.clamp(max, 0, Math.max(1, handler.getSlotLimit(index)));
            return TransferScope.move(tx, max, () ->
                    (long) offer - handler.insertItem(index, resource.toStack(offer), false).getCount());
        }

        @Override public long extract(ItemVariant resource, long max, TransactionContext tx) {
            StoragePreconditions.notBlankNotNegative(resource, max);
            IItemHandler handler = port();
            if (handler == null || max == 0 || !resource.matches(handler.getStackInSlot(index))) return 0;
            int limit = (int) Math.min(Integer.MAX_VALUE, max);
            return TransferScope.move(tx, max, () -> {
                // A forwarding port can change controllers between the probe and extraction.
                // Fabric credits the requested variant, so a different result must roll back.
                var taken = handler.extractItem(index, limit, false);
                return resource.matches(taken) ? (long) taken.getCount() : 0L;
            });
        }
    }

    private static boolean paired(BlockState state) {
        return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE;
    }

    // Vanilla's double inventory lookup asks the world for its second half. Do not
    // let a machine at a chunk border load a chunk just by asking for a slot.
    static boolean canQuery(Level level, BlockPos pos, BlockState state) {
        return !paired(state) || LoadedChunks.at(level, pos.relative(ChestBlock.getConnectedDirection(state)));
    }

    static IItemHandler external(Storage<ItemVariant> port, LoadedChunks.Target target) {
        if (!(port instanceof SlottedStorage<?>)) {
            if (!(port instanceof AndroidSharedStorage shared)) return new Unslotted(port, target);
            class SharedUnslotted extends Unslotted implements AndroidSharedStorage {
                SharedUnslotted() { super(port, target); }
                @Override public long sharedStorageKey() { return shared.sharedStorageKey(); }
            }
            return new SharedUnslotted();
        }
        if (!(port instanceof AndroidSharedStorage shared)) return new External(port, target);
        class Shared extends External implements AndroidSharedStorage {
            Shared() { super(port, target); }
            @Override public long sharedStorageKey() { return shared.sharedStorageKey(); }
        }
        return new Shared();
    }

    /** Fabric views are not physical slots. Visit them once, in order, without keeping any past the transaction. */
    private static class Unslotted extends External implements ItemHandlerHelper.Unslotted {
        Unslotted(Storage<ItemVariant> storage, LoadedChunks.Target source) { super(storage, source); }

        @Override public ItemStack insertDirect(ItemStack stack, boolean simulate) {
            if (stack.isEmpty() || !connected() || !storage.supportsInsertion()) return stack;
            return insertInto(storage, stack, simulate);
        }

        @Override public void visitStacks(boolean extractableOnly, IntPredicate selected, ItemHandlerHelper.StackVisitor visitor) {
            if (TransferScope.closing() || !connected() || extractableOnly && !storage.supportsExtraction()) return;
            try (var scan = TransferScope.open()) {
                int index = 0;
                for (var view : storage) {
                    int slot = index++;
                    if (!connected()) return;
                    if (!selected.test(slot) || view.isResourceBlank()) continue;
                    var resource = view.getResource();
                    long amount = view.getAmount();
                    if (amount <= 0) continue;
                    if (extractableOnly) {
                        // Match the Android's one-item extraction probe. Abort before visiting
                        // the next view, including when a native store repeats a resource.
                        try (var probe = scan.openNested()) {
                            if (view.extract(resource, 1, probe) != 1) continue;
                        }
                    }
                    if (!connected()) return;
                    visitor.accept(slot, resource.toStack((int) Math.min(amount, Integer.MAX_VALUE)), amount);
                }
            }
        }
    }

    /** Slotted storage delegates to that exact slot. Non-slotted storage gets a virtual insertion slot. */
    static class External implements IItemHandler {
        final Storage<ItemVariant> storage;
        private final LoadedChunks.Target source;
        private final BlockEntity owner;
        private final BlockEntity partner;

        External(Storage<ItemVariant> storage, LoadedChunks.Target source) {
            this.storage = storage;
            this.source = source;
            this.owner = source.entity();
            partner = owner instanceof ChestBlockEntity && paired(owner.getBlockState()) && owner.getLevel() != null
                    ? LoadedChunks.blockEntity(owner.getLevel(), owner.getBlockPos().relative(
                            ChestBlock.getConnectedDirection(owner.getBlockState()))) : null;
        }

        boolean fixedInventory() {
            return owner instanceof Container local && !(owner instanceof WorldlyContainer)
                    && !(owner instanceof SidedStorageBlockEntity) && ItemStorage.SIDED.getProvider(source.state().getBlock()) == null
                    && storage instanceof InventoryStorage && storage == InventoryStorage.of(local, null);
        }

        final boolean connected() {
            if (!Capabilities.connected(source)) return false;
            if (!(owner instanceof ChestBlockEntity)) return true;
            var state = owner.getBlockState();
            if (!paired(state)) return partner == null;
            if (partner == null || !Capabilities.connected(partner)) return false;
            var other = partner.getBlockState();
            return state.getBlock() == other.getBlock() && paired(other)
                    && state.getValue(ChestBlock.FACING) == other.getValue(ChestBlock.FACING)
                    && owner.getBlockPos().relative(ChestBlock.getConnectedDirection(state)).equals(partner.getBlockPos())
                    && partner.getBlockPos().relative(ChestBlock.getConnectedDirection(other)).equals(owner.getBlockPos());
        }

        @Override public boolean usesSidedInventorySlots() { return storage instanceof InventoryStorage; }

        private StorageView<ItemVariant> view(int index) {
            if (index < 0 || !connected()) return null;
            if (storage instanceof SlottedStorage<ItemVariant> slots) {
                return index < slots.getSlotCount() ? slots.getSlot(index) : null;
            }
            for (var view : storage) if (index-- == 0) return view;
            return null;
        }

        @Override public int getSlots() {
            if (!connected()) return 0;
            if (storage instanceof SlottedStorage<ItemVariant> slots) return slots.getSlotCount();
            int count = storage.supportsInsertion() ? 1 : 0;
            for (var ignored : storage) count++;
            return count;
        }

        @Override public ItemStack getStackInSlot(int index) {
            var slot = view(index);
            return slot == null || slot.isResourceBlank() ? ItemStack.EMPTY
                    : slot.getResource().toStack(Math.clamp(slot.getAmount(), 0, Integer.MAX_VALUE));
        }

        @Override public long getStoredAmount(int index) {
            var slot = view(index);
            return slot == null ? 0 : slot.getAmount();
        }

        @Override public long getStorageCapacity(int index) {
            var slot = view(index);
            return slot == null ? 64 : Math.max(slot.getAmount(), slot.getCapacity());
        }

        @Override public int getSlotLimit(int index) {
            var slot = view(index);
            return slot == null ? 64 : Math.clamp(slot.getCapacity(), 0, Integer.MAX_VALUE);
        }

        @Override public boolean isItemValid(int index, ItemStack stack) {
            return !stack.isEmpty() && connected() && storage.supportsInsertion()
                    && insertItem(index, stack, true).getCount() < stack.getCount();
        }

        @Override public ItemStack insertItem(int index, ItemStack stack, boolean simulate) {
            if (index < 0 || stack.isEmpty() || !connected() || !storage.supportsInsertion()) return stack;
            Storage<ItemVariant> destination;
            if (storage instanceof SlottedStorage<ItemVariant> slots) {
                if (index >= slots.getSlotCount()) return stack;
                destination = slots.getSlot(index);
            } else {
                // The last index is the sole insertion port. Counting each view as writable can overbook.
                if (index != getSlots() - 1) return stack;
                destination = storage;
            }
            return insertInto(destination, stack, simulate);
        }

        final ItemStack insertInto(Storage<ItemVariant> destination, ItemStack stack, boolean simulate) {
            if (TransferScope.closing() || !connected()) return stack;
            try (var tx = TransferScope.open()) {
                long accepted = destination.insert(ItemVariant.of(stack), stack.getCount(), tx);
                if (accepted <= 0 || accepted > stack.getCount() || !connected()) return stack;
                if (!simulate) tx.commit();
                return stack.copyWithCount(stack.getCount() - (int) accepted);
            }
        }

        @Override public ItemStack extractItem(int index, int amount, boolean simulate) {
            if (amount <= 0 || TransferScope.closing() || !connected() || !storage.supportsExtraction()) return ItemStack.EMPTY;
            var slot = view(index);
            if (slot == null || slot.isResourceBlank()) return ItemStack.EMPTY;
            var type = slot.getResource();
            if ((storage instanceof InventoryStorage || owner instanceof ChestBlockEntity
                    && storage instanceof CombinedSlottedStorage<?, ?>) && slot.getAmount() > slot.getCapacity()) {
                return extractOversized(index, slot, type, amount, simulate);
            }
            try (var tx = TransferScope.open()) {
                long taken = slot.extract(type, amount, tx);
                if (taken <= 0 || taken > amount || !connected()) return ItemStack.EMPTY;
                if (!simulate) tx.commit();
                return type.toStack((int) taken);
            }
        }

        private record NativeSlot(Container inventory, int index, Container other) {
            void changed() {
                inventory.setChanged();
                if (other != null) other.setChanged();
            }

            // Register before any later native insert/extract snapshots at every depth.
            // Fabric restores those snapshots in reverse registration order. Registering
            // only as children commit can reverse that order again in the parent.
            void remember(TransactionContext tx, ItemStack original, int before) {
                var undo = new TransactionContext.CloseCallback() {
                    private boolean restored;

                    @Override public void onClose(TransactionContext transaction, TransactionContext.Result result) {
                        if (restored || !result.wasAborted()) return;
                        restored = true;
                        if (inventory.getItem(index) != original) {
                            // A slot setter may replace the stack reference and clamp its count.
                            original.setCount(1);
                            inventory.setItem(index, original);
                        }
                        inventory.getItem(index).setCount(before);
                    }
                };
                for (int depth = 0; depth <= tx.nestingDepth(); depth++) {
                    tx.getOpenTransaction(depth).addCloseCallback(undo);
                }
            }
        }

        // Resolve the actual backing slot only on the exceptional over-capacity path.
        // Never infer a double chest's order from the side the machine happens to touch.
        private NativeSlot nativeSlot(int index, StorageView<ItemVariant> slot) {
            if (!(owner instanceof Container local) || owner instanceof WorldlyContainer || owner.isRemoved()) return null;
            var level = owner.getLevel();
            var pos = owner.getBlockPos();
            var chunk = level == null ? null : LoadedChunks.get(level, pos);
            if (chunk == null || chunk.getBlockEntities().get(pos) != owner) return null;
            var state = owner.getBlockState();
            var own = InventoryStorage.of(local, null);
            if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
                return storage == own && slot == own.getSlot(index) ? new NativeSlot(local, index, null) : null;
            }
            if ((owner.getClass() != ChestBlockEntity.class && owner.getClass() != TrappedChestBlockEntity.class)
                    || !(storage instanceof CombinedSlottedStorage<?, ?> combined)
                    || storage.getClass() != CombinedSlottedStorage.class || combined.parts.size() != 2) return null;
            var next = pos.relative(ChestBlock.getConnectedDirection(state));
            var adjacentChunk = LoadedChunks.get(level, next);
            if (adjacentChunk == null || !(adjacentChunk.getBlockEntities().get(next) instanceof ChestBlockEntity partner)
                    || partner.isRemoved() || partner.getClass() != owner.getClass() || partner.getLevel() != level) return null;
            var adjacent = partner.getBlockState();
            if (adjacent.getBlock() != state.getBlock() || adjacent.getValue(ChestBlock.TYPE) == ChestType.SINGLE
                    || adjacent.getValue(ChestBlock.FACING) != state.getValue(ChestBlock.FACING)
                    || !next.relative(ChestBlock.getConnectedDirection(adjacent)).equals(pos)) return null;
            var other = InventoryStorage.of(partner, null);
            boolean localFirst = combined.parts.getFirst() == own;
            if (combined.parts.get(localFirst ? 0 : 1) != own || combined.parts.get(localFirst ? 1 : 0) != other) return null;
            int split = combined.parts.getFirst().getSlotCount();
            int offset = index < split ? index : index - split;
            boolean here = (index < split) == localFirst;
            if ((here ? own : other).getSlot(offset) != slot) return null;
            return here ? new NativeSlot(local, offset, partner) : new NativeSlot(partner, offset, local);
        }

        // InventoryStorage snapshots through Container.setItem, clamping an existing
        // oversized vanilla stack even on simulation. Adjust only its excess in place.
        private ItemStack extractOversized(int index, StorageView<ItemVariant> slot, ItemVariant type,
                                           int amount, boolean simulate) {
            var target = nativeSlot(index, slot);
            if (target == null) return ItemStack.EMPTY;
            var stack = target.inventory().getItem(target.index());
            if (!type.matches(stack) || stack.getCount() != slot.getAmount()) return ItemStack.EMPTY;
            int before = stack.getCount();
            int taken = Math.min(amount, before);
            if (!simulate) {
                try (var tx = TransferScope.open()) {
                    target.remember(tx, stack, before);
                    if (taken == before) {
                        // Let Fabric own the transition to empty. Its snapshot keeps a
                        // nonempty stack even if a different item is inserted afterwards.
                        stack.setCount(1);
                        if (slot.extract(type, 1, tx) != 1) return ItemStack.EMPTY;
                    } else {
                        stack.shrink(taken);
                        TransferScope.committed(tx, target::changed);
                    }
                    tx.commit();
                }
            }
            return type.toStack(taken);
        }
    }
}
