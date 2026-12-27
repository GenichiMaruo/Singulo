package io.github.genichimaruo.singulo.platform.items;

import net.minecraft.world.item.ItemStack;

public final class ItemHandlerHelper {
    private ItemHandlerHelper() {}

    public static ItemStack insertItem(IItemHandler handler, ItemStack stack, boolean simulate) {
        if (handler == null || stack.isEmpty()) return stack;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            stack = handler.insertItem(slot, stack, simulate);
            if (stack.isEmpty()) return ItemStack.EMPTY;
        }
        return stack;
    }

    /** Fill matching stacks before occupying any free slot. */
    public static ItemStack insertItemStacked(IItemHandler handler, ItemStack stack, boolean simulate) {
        if (handler == null || stack.isEmpty()) return stack;
        // A vault may accept another identical tool even though it cannot stack in a normal slot.
        if (!stack.isStackable()) return insertItem(handler, stack, simulate);
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack current = handler.getStackInSlot(slot);
                if (pass == 0 ? !ItemStack.isSameItemSameComponents(current, stack) : !current.isEmpty()) continue;
                stack = handler.insertItem(slot, stack, simulate);
                if (stack.isEmpty()) return ItemStack.EMPTY;
            }
        }
        return stack;
    }
}
