package io.github.genichimaruo.singulo.platform.capabilities;

import com.google.common.math.LongMath;
import io.github.genichimaruo.singulo.api.android.AndroidSharedStorage;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.platform.fluids.SimpleFluidContent;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandlerItem;
import io.github.genichimaruo.singulo.platform.fluids.capability.templates.FluidHandlerItemStack;
import io.github.genichimaruo.singulo.platform.fluids.capability.templates.VoidFluidHandler;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.Iterator;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.Direction;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/** Fabric transfer amounts are droplets. Machine operations accept only exact multiples of one mB. */
public class FluidBridge implements Storage<FluidVariant> {
    private static final long MB = FluidStack.MB;
    private final Supplier<IFluidHandler> source;

    public FluidBridge(Supplier<IFluidHandler> source) { this.source = source; }

    /** Taking fluid can switch the receiving connector to a different native network. */
    public static IFluidHandler forTransfer(IFluidHandler quoted, Direction receivingSide) {
        if (!(quoted instanceof External port) || port.owner == null || port.fixedCauldron()) return quoted;
        var owner = port.owner;
        if (!connected(owner)) return null;
        return LoadedChunks.capability(owner.level(), owner.pos(), Capabilities.FluidHandler.BLOCK, receivingSide);
    }

    /** A real cauldron can change block type during a transfer. Other tanks must retain their owner. */
    public static boolean connected(LoadedChunks.Target owner) {
        if (owner.entity() != null || CauldronFluidContent.getForBlock(owner.state().getBlock()) == null)
            return Capabilities.connected(owner);
        var state = LoadedChunks.state(owner.level(), owner.pos());
        return state != null && CauldronFluidContent.getForBlock(state.getBlock()) != null;
    }

    private static int whole(long droplets) { return Math.clamp(droplets / MB, 0, Integer.MAX_VALUE); }

    @Override public long insert(FluidVariant resource, long max, TransactionContext tx) { return move(resource, max, tx, true, -1); }
    @Override public long extract(FluidVariant resource, long max, TransactionContext tx) { return move(resource, max, tx, false, -1); }

    long move(FluidVariant resource, long max, TransactionContext tx, boolean insert, int tank) {
        StoragePreconditions.notBlankNotNegative(resource, max);
        if (max == 0) return 0;
        return TransferScope.move(tx, max, () -> {
            IFluidHandler handler = source.get();
            if (handler == null) return 0L;
            // The dedicated creative sink stores nothing, so it can dispose of the last droplet too.
            if (insert && handler instanceof VoidFluidHandler) return max;
            if (max < MB) return 0L;
            var stack = new FluidStack(resource, whole(max));
            if (insert) return MB * handler.fill(stack, FluidAction.EXECUTE);
            var drained = tank < 0 ? handler.drain(stack, FluidAction.EXECUTE)
                    : handler.drainFrom(tank, stack, FluidAction.EXECUTE);
            return drained.variant().equals(resource) ? MB * drained.getAmount() : 0L;
        });
    }

    @Override public Iterator<StorageView<FluidVariant>> iterator() {
        var handler = source.get();
        int count = handler == null ? 0 : handler.getTanks();
        return IntStream.range(0, count).<StorageView<FluidVariant>>mapToObj(View::new).iterator();
    }

    private final class View implements StorageView<FluidVariant> {
        private final int index;
        View(int index) { this.index = index; }

        private IFluidHandler handler() {
            var current = source.get();
            return current == null || index >= current.getTanks() ? null : current;
        }

        private SimpleFluidContent contents() {
            var current = handler();
            if (current == null) return SimpleFluidContent.EMPTY;
            if (current instanceof FluidHandlerItemStack canister) return canister.content();
            return SimpleFluidContent.copyOf(current.getFluidInTank(index));
        }

        @Override public boolean isResourceBlank() { return contents().isEmpty(); }
        @Override public FluidVariant getResource() { return contents().fluid(); }
        @Override public long getAmount() { return contents().droplets(); }
        @Override public long getCapacity() {
            var current = handler();
            return current == null ? 0 : Math.max(getAmount(), current.getTankCapacity(index) * MB);
        }

        @Override public long extract(FluidVariant resource, long max, TransactionContext tx) {
            StoragePreconditions.notBlankNotNegative(resource, max);
            var content = contents();
            return content.fluid().equals(resource)
                    ? move(resource, Math.min(max, content.droplets()), tx, false, index) : 0;
        }
    }

    static final class ItemPort extends FluidBridge {
        private final ContainerItemContext context;
        private final Function<ItemStack, IFluidHandlerItem> lookup;

        ItemPort(ContainerItemContext context, Function<ItemStack, IFluidHandlerItem> lookup) {
            super(() -> lookup.apply(context.getItemVariant().toStack()));
            this.context = context;
            this.lookup = lookup;
        }

        @Override long move(FluidVariant resource, long max, TransactionContext tx, boolean insert, int tank) {
            StoragePreconditions.notBlankNotNegative(resource, max);
            if (max == 0 || tank > 0 || context.getItemVariant().isBlank()) return 0;
            var handler = lookup.apply(context.getItemVariant().toStack());
            if (handler == null) return 0;
            long amount;
            if (insert && handler instanceof VoidFluidHandler) {
                amount = max;
            } else if (handler instanceof FluidHandlerItemStack canister) {
                // A canister is also a native Fabric container. Preserve fractional mB across interactions.
                var old = canister.content();
                if (!old.isEmpty() && !old.fluid().equals(resource)) return 0;
                amount = Math.min(max, insert ? canister.getTankCapacity(0) * MB - old.droplets() : old.droplets());
                if (amount <= 0) return 0;
                canister.setContent(new SimpleFluidContent(resource, old.droplets() + (insert ? amount : -amount)));
            } else {
                if (max < MB) return 0;
                var stack = new FluidStack(resource, whole(max));
                amount = MB * (insert ? handler.fill(stack, FluidAction.EXECUTE)
                        : handler.drain(stack, FluidAction.EXECUTE).getAmount());
            }
            if (amount <= 0 || amount > max) return 0;
            return context.exchange(ItemVariant.of(handler.getContainer()), 1, tx) == 1 ? amount : 0;
        }
    }

    static IFluidHandlerItem foreignItem(ItemStack stack) {
        // A bare item lookup owns no additional slot for a changed container. Only the
        // player interaction or a machine that has already split a single item may replace it.
        var slot = new SimpleContainer(stack.copy());
        var context = ContainerItemContext.ofSingleSlot(InventoryStorage.of(slot, null).getSlot(0));
        var storage = context.find(FluidStorage.ITEM);
        return storage == null ? null : new ExternalItem(storage, slot);
    }

    private static final class ExternalItem extends External implements IFluidHandlerItem {
        private final SimpleContainer slot;
        ExternalItem(Storage<FluidVariant> storage, SimpleContainer slot) {
            super(storage);
            this.slot = slot;
        }
        @Override public ItemStack getContainer() { return slot.getItem(0); }
        @Override boolean available() { return getContainer().getCount() == 1; }
    }

    static IFluidHandler external(Storage<FluidVariant> port, LoadedChunks.Target target) {
        if (!(port instanceof AndroidSharedStorage shared)) return new External(port, target);
        class Shared extends External implements AndroidSharedStorage {
            Shared() { super(port, target); }
            @Override public long sharedStorageKey() { return shared.sharedStorageKey(); }
        }
        return new Shared();
    }

    /** An external tank may accept a non-integral number of mB. Re-offer only the whole part. */
    static class External implements IFluidHandler {
        private final Storage<FluidVariant> storage;
        private final boolean cauldron;
        private final LoadedChunks.Target owner;

        External(Storage<FluidVariant> storage) { this(storage, null); }

        External(Storage<FluidVariant> storage, LoadedChunks.Target owner) {
            this.storage = storage;
            this.owner = owner;
            this.cauldron = owner != null && CauldronFluidContent.getForBlock(owner.state().getBlock()) != null;
        }

        @Override public int getTanks() {
            if (!connected()) return 0;
            int count = 0;
            for (var ignored : storage) count++;
            return Math.max(storage.supportsInsertion() ? 1 : 0, count);
        }

        private StorageView<FluidVariant> view(int tank) {
            if (!connected()) return null;
            for (var view : storage) if (tank-- == 0) return view;
            return null;
        }

        @Override public FluidStack getFluidInTank(int tank) {
            var view = view(tank);
            return view == null ? FluidStack.EMPTY : new FluidStack(view.getResource(), whole(view.getAmount()));
        }

        @Override public int getTankCapacity(int tank) {
            var view = view(tank);
            if (view != null) return whole(view.getCapacity());
            if (!connected()) return 0;
            return tank == 0 && storage.supportsInsertion() ? Integer.MAX_VALUE : 0;
        }

        @Override public boolean isFluidValid(int tank, FluidStack stack) {
            if (tank < 0 || !connected() || !storage.supportsInsertion() || stack.isEmpty()) return false;
            if (cauldron) return tank == 0 && CauldronFluidContent.getForFluid(stack.getFluid()) != null
                    && stack.getComponentsPatch().isEmpty();
            var view = view(tank);
            return view == null ? tank == 0 : view.isResourceBlank() || view.getResource().equals(stack.variant());
        }

        @Override public int fill(FluidStack stack, FluidAction action) { return move(stack, action, true); }

        @Override public FluidStack drain(FluidStack stack, FluidAction action) {
            return stack.copyWithAmount(move(stack, action, false));
        }

        @Override public FluidStack drainFrom(int tank, FluidStack stack, FluidAction action) {
            if (stack.isEmpty() || TransferScope.closing() || !available()) return FluidStack.EMPTY;
            // A fractional first attempt may roll back. Keep the selected view valid
            // until the whole-mB retry has finished, even without a caller transaction.
            try (var scan = TransferScope.open()) {
                var slot = view(tank);
                if (slot == null || !slot.getResource().equals(stack.variant())) return FluidStack.EMPTY;
                int moved = move(stack, action, false, slot);
                if (moved <= 0 || !connected()) return FluidStack.EMPTY;
                if (action.execute()) scan.commit();
                return stack.copyWithAmount(moved);
            }
        }

        @Override public FluidStack drain(int amount, FluidAction action) {
            if (amount <= 0 || TransferScope.closing() || !available()) return FluidStack.EMPTY;
            // Storage.iterator() may expire at outer close, including an aborted
            // sub-mB probe. Move each candidate under this scan's own transaction.
            try (var scan = TransferScope.open()) {
                for (var view : storage.nonEmptyViews()) {
                    var result = drain(new FluidStack(view.getResource(), amount), action);
                    if (!connected()) return FluidStack.EMPTY;
                    if (result.isEmpty()) continue;
                    if (action.execute()) scan.commit();
                    return result;
                }
            }
            return FluidStack.EMPTY;
        }

        // Fabric's cauldron temporarily sets a different block even on an aborted
        // transfer. Compute a pure quote so a pump's own probe cannot invalidate
        // the route. Actual state changes still go through the Fabric transaction.
        private long cauldronQuote(FluidStack stack, boolean insert) {
            var content = CauldronFluidContent.getForFluid(stack.getFluid());
            var current = view(0);
            if (content == null || content.amountPerLevel <= 0 || current == null
                    || !stack.getComponentsPatch().isEmpty()
                    || !current.isResourceBlank() && !current.getResource().equals(stack.variant())) return 0;
            long perLevel = content.amountPerLevel;
            long storedLevels = current.getAmount() / perLevel;
            long available = insert ? content.maxLevel - storedLevels : storedLevels;
            long levels = Math.min(available, stack.getAmount() * MB / perLevel);
            // Three water levels together make an exact 1000 mB. Never round a bottle.
            long step = MB / LongMath.gcd(MB, perLevel);
            return Math.max(0, levels / step * step * perLevel);
        }

        private int move(FluidStack stack, FluidAction action, boolean insert) {
            return move(stack, action, insert, null);
        }

        private boolean connected() {
            return owner == null || FluidBridge.connected(owner);
        }
        boolean fixedCauldron() { return cauldron && owner.entity() == null; }
        boolean available() { return connected(); }

        private int move(FluidStack stack, FluidAction action, boolean insert, StorageView<FluidVariant> slot) {
            if (stack.isEmpty() || TransferScope.closing() || !available()) return 0;
            long limit = cauldron ? cauldronQuote(stack, insert) : stack.getAmount() * MB;
            if (cauldron && action.simulate()) return whole(limit);
            for (int attempt = 0; attempt < 2 && limit > 0; attempt++) {
                try (var tx = TransferScope.open()) {
                    long moved = insert ? storage.insert(stack.variant(), limit, tx)
                            : slot == null ? storage.extract(stack.variant(), limit, tx) : slot.extract(stack.variant(), limit, tx);
                    if (moved <= 0 || moved > limit || !connected()) return 0;
                    if (moved % MB == 0) {
                        if (action.execute()) tx.commit();
                        return whole(moved);
                    }
                    limit = moved - moved % MB;
                }
            }
            return 0;
        }
    }
}
