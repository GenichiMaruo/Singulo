package io.github.genichimaruo.singulo.platform.items.wrapper;

import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;
import io.github.genichimaruo.singulo.platform.items.IItemHandlerModifiable;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

public class InvWrapper implements IItemHandlerModifiable {
    protected final Container container;
    public InvWrapper(Container container) { this.container = container; }
    protected int slot(int index) { return index >= 0 && index < getSlots() ? index : -1; }

    @Override public int getSlots() { return container.getContainerSize(); }
    @Override public ItemStack getStackInSlot(int index) {
        int slot = slot(index);
        return slot < 0 ? ItemStack.EMPTY : container.getItem(slot);
    }

    @Override public int getSlotLimit(int index) { return slot(index) < 0 ? 0 : container.getMaxStackSize(); }

    @Override public boolean isItemValid(int index, ItemStack stack) {
        int slot = slot(index);
        return slot >= 0 && container.canPlaceItem(slot, stack);
    }

    private void remember(int slot) {
        if (!TransferScope.active()) return;
        ItemStack old = container.getItem(slot).copy();
        int count = old.getCount();
        TransferScope.rollback(() -> {
            container.setItem(slot, old);
            // SimpleContainer.setItem can clamp a pre-existing oversized stack.
            if (!old.isEmpty() && container.getItem(slot) == old && old.getCount() != count) old.setCount(count);
        });
    }

    @Override public void setStackInSlot(int index, ItemStack stack) {
        int slot = slot(index);
        if (slot < 0) return;
        remember(slot);
        container.setItem(slot, stack);
        TransferScope.committed(container::setChanged);
    }

    protected int insertLimit(int index, ItemStack stack) {
        return Math.min(getSlotLimit(index), container.getMaxStackSize(stack));
    }

    @Override public ItemStack insertItem(int index, ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !isItemValid(index, stack)) return stack;
        ItemStack current = getStackInSlot(index);
        if (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, stack)) return stack;
        int add = Math.min(stack.getCount(), insertLimit(index, stack) - current.getCount());
        if (add <= 0) return stack;
        if (!simulate) setStackInSlot(index, stack.copyWithCount(current.getCount() + add));
        return stack.copyWithCount(stack.getCount() - add);
    }

    @Override public ItemStack extractItem(int index, int amount, boolean simulate) {
        int slot = slot(index);
        if (slot < 0 || amount <= 0) return ItemStack.EMPTY;
        ItemStack current = container.getItem(slot);
        if (current.isEmpty()) return ItemStack.EMPTY;
        int take = Math.min(amount, current.getCount());
        if (simulate) return current.copyWithCount(take);
        remember(slot);
        ItemStack removed = container.removeItem(slot, take);
        TransferScope.committed(container::setChanged);
        return removed;
    }
}
