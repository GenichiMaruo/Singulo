package io.github.genichimaruo.singulo.platform.items;

import com.google.common.collect.MapMaker;
import java.util.Map;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** A menu slot delegates all reads and writes to its machine-owned slot. */
public class SlotItemHandler extends Slot {
    // Shift-double-click groups slots by container identity. Share a marker only
    // within a handler, never with a separate upgrade, permit or sample inventory.
    private static final Map<IItemHandler, SimpleContainer> CONTAINERS = new MapMaker().weakKeys().makeMap();
    private final IItemHandler handler;
    // Slot.index is the menu index. Machine logic always uses the local slot index.
    protected final int index;
    private ItemStack observed = ItemStack.EMPTY;
    private int observedCount;

    public SlotItemHandler(IItemHandler handler, int index, int x, int y) {
        super(CONTAINERS.computeIfAbsent(handler, ignored -> new SimpleContainer(0)), index, x, y);
        this.handler = handler;
        this.index = index;
    }

    public IItemHandler getItemHandler() { return handler; }
    public int getSlotIndex() { return index; }

    @Override public boolean mayPlace(ItemStack stack) { return !stack.isEmpty() && handler.isItemValid(index, stack); }
    @Override public ItemStack getItem() {
        observed = handler.getStackInSlot(index);
        observedCount = observed.getCount();
        return observed;
    }
    @Override public boolean mayPickup(Player player) { return !handler.extractItem(index, 1, true).isEmpty(); }
    @Override public ItemStack remove(int amount) { return handler.extractItem(index, amount, false); }
    @Override public int getMaxStackSize() { return handler.getSlotLimit(index); }

    @Override public int getMaxStackSize(ItemStack stack) {
        int limit = Math.min(stack.getMaxStackSize(), getMaxStackSize());
        return handler instanceof ItemStackHandler inventory
                ? Math.min(limit, inventory.getStackLimit(index, stack)) : limit;
    }

    @Override public void set(ItemStack stack) {
        observed = ItemStack.EMPTY;
        observedCount = 0;
        ((IItemHandlerModifiable) handler).setStackInSlot(index, stack);
        setChanged();
    }

    @Override public void setChanged() {
        // Vanilla quick moves can shrink or merge a live stack without calling set().
        // Forward only that edit. Replacements already notified their owner, and a
        // changed quantity on a detached stack no longer belongs to this slot.
        if (observedCount != observed.getCount() && handler.getStackInSlot(index) == observed
                && handler instanceof IItemHandlerModifiable inventory) {
            observedCount = observed.getCount();
            inventory.setStackInSlot(index, observed);
        }
        super.setChanged();
    }
}
