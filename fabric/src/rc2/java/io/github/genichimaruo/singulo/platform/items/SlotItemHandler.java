package io.github.genichimaruo.singulo.platform.items;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** A menu slot delegates all reads and writes to its machine-owned slot. */
public class SlotItemHandler extends Slot {
    private final IItemHandler handler;
    // Slot.index is the menu index. Machine logic always uses the local slot index.
    protected final int index;

    public SlotItemHandler(IItemHandler handler, int index, int x, int y) {
        super(new SimpleContainer(0), index, x, y);
        this.handler = handler;
        this.index = index;
    }

    public IItemHandler getItemHandler() { return handler; }
    public int getSlotIndex() { return index; }

    @Override public boolean mayPlace(ItemStack stack) { return !stack.isEmpty() && handler.isItemValid(index, stack); }
    @Override public ItemStack getItem() { return handler.getStackInSlot(index); }
    @Override public boolean mayPickup(Player player) { return !handler.extractItem(index, 1, true).isEmpty(); }
    @Override public ItemStack remove(int amount) { return handler.extractItem(index, amount, false); }
    @Override public int getMaxStackSize() { return handler.getSlotLimit(index); }

    @Override public int getMaxStackSize(ItemStack stack) {
        int limit = Math.min(stack.getMaxStackSize(), getMaxStackSize());
        return handler instanceof ItemStackHandler inventory
                ? Math.min(limit, inventory.getStackLimit(index, stack)) : limit;
    }

    @Override public void set(ItemStack stack) {
        ((IItemHandlerModifiable) handler).setStackInSlot(index, stack);
        setChanged();
    }
}
