package io.github.genichimaruo.singulo.platform.items;

import java.util.function.IntPredicate;
import net.minecraft.world.item.ItemStack;

public final class ItemHandlerHelper {
    private ItemHandlerHelper() {}

    /** A Fabric Storage has one insertion operation, regardless of the number of visible resources. */
    public interface Unslotted extends IItemHandler {
        ItemStack insertDirect(ItemStack stack, boolean simulate);
        void visitStacks(boolean extractableOnly, IntPredicate selected, StackVisitor visitor);
    }

    @FunctionalInterface
    public interface StackVisitor {
        void accept(int index, ItemStack stack, long amount);
    }

    public static ItemStack insertItem(IItemHandler handler, ItemStack stack, boolean simulate) {
        if (handler == null || stack.isEmpty()) return stack;
        if (handler instanceof Unslotted storage) return storage.insertDirect(stack, simulate);
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            stack = handler.insertItem(slot, stack, simulate);
            if (stack.isEmpty()) return ItemStack.EMPTY;
        }
        return stack;
    }

    /** Fill matching stacks before occupying any free slot. */
    public static ItemStack insertItemStacked(IItemHandler handler, ItemStack stack, boolean simulate) {
        if (handler == null || stack.isEmpty()) return stack;
        if (handler instanceof Unslotted storage) return storage.insertDirect(stack, simulate);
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
