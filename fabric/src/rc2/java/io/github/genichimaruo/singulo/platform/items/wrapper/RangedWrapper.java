package io.github.genichimaruo.singulo.platform.items.wrapper;

import io.github.genichimaruo.singulo.platform.items.IItemHandlerModifiable;
import java.util.Objects;
import net.minecraft.world.item.ItemStack;

public class RangedWrapper implements IItemHandlerModifiable {
    private final IItemHandlerModifiable inventory;
    private final int from, size;

    public RangedWrapper(IItemHandlerModifiable inventory, int from, int to) {
        Objects.checkFromToIndex(from, to, inventory.getSlots());
        this.inventory = inventory;
        this.from = from;
        this.size = to - from;
    }

    private int slot(int index) { return from + Objects.checkIndex(index, size); }
    @Override public int getSlots() { return size; }
    @Override public ItemStack getStackInSlot(int i) { return inventory.getStackInSlot(slot(i)); }
    @Override public void setStackInSlot(int i, ItemStack stack) { inventory.setStackInSlot(slot(i), stack); }
    @Override public ItemStack insertItem(int i, ItemStack stack, boolean simulate) { return inventory.insertItem(slot(i), stack, simulate); }
    @Override public ItemStack extractItem(int i, int amount, boolean simulate) { return inventory.extractItem(slot(i), amount, simulate); }
    @Override public int getSlotLimit(int i) { return inventory.getSlotLimit(slot(i)); }
    @Override public boolean isItemValid(int i, ItemStack stack) { return inventory.isItemValid(slot(i), stack); }
}
