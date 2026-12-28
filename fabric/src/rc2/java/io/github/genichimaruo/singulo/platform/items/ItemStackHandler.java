package io.github.genichimaruo.singulo.platform.items;

import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Slot layout is owned by the machine. Untrusted saved sizes cannot grow the inventory. */
public class ItemStackHandler implements IItemHandlerModifiable {
    protected final NonNullList<ItemStack> stacks;

    public ItemStackHandler() { this(1); }

    public ItemStackHandler(int size) {
        stacks = NonNullList.withSize(size, ItemStack.EMPTY);
    }

    @Override public int getSlots() { return stacks.size(); }
    @Override public ItemStack getStackInSlot(int slot) { return stacks.get(slot); }
    @Override public boolean isItemValid(int slot, ItemStack stack) { return true; }
    // A component may raise the item's vanilla limit above the default stack size.
    // Individual machines and getStackLimit still enforce their narrower limits.
    @Override public int getSlotLimit(int slot) { return Item.ABSOLUTE_MAX_STACK_SIZE; }

    protected int getStackLimit(int slot, ItemStack stack) {
        return Math.min(getSlotLimit(slot), stack.getMaxStackSize());
    }

    @Override public void setStackInSlot(int slot, ItemStack stack) {
        if (TransferScope.active()) {
            ItemStack old = stacks.get(slot).copy();
            TransferScope.rollback(() -> stacks.set(slot, old));
        }
        stacks.set(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
        TransferScope.committed(() -> onContentsChanged(slot));
    }

    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (!isItemValid(slot, stack)) return stack;
        ItemStack current = getStackInSlot(slot);
        if (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, stack)) return stack;
        int add = Math.min(stack.getCount(), getStackLimit(slot, stack) - current.getCount());
        if (add <= 0) return stack;
        if (!simulate) setStackInSlot(slot, stack.copyWithCount(current.getCount() + add));
        return stack.copyWithCount(stack.getCount() - add);
    }

    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (amount <= 0) return ItemStack.EMPTY;
        ItemStack current = getStackInSlot(slot);
        if (current.isEmpty()) return ItemStack.EMPTY;
        int take = Math.min(amount, Math.min(current.getCount(), current.getMaxStackSize()));
        // Moving a whole stack transfers ownership of the actual item (e.g. the
        // scanner's installed blueprint). Simulations must never expose that item.
        if (!simulate && take == current.getCount()) {
            setStackInSlot(slot, ItemStack.EMPTY);
            return current;
        }
        if (!simulate) setStackInSlot(slot, current.copyWithCount(current.getCount() - take));
        return current.copyWithCount(take);
    }

    protected void onContentsChanged(int slot) {}

    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Size", getSlots());
        ListTag list = new ListTag();
        for (int i = 0; i < getSlots(); i++) {
            ItemStack stack = getStackInSlot(i);
            if (stack.isEmpty()) continue;
            CompoundTag entry = new CompoundTag();
            entry.putInt("Slot", i);
            list.add(stack.save(registries, entry));
        }
        tag.put("Items", list);
        return tag;
    }

    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        stacks.clear();
        for (Tag entry : tag.getList("Items", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) entry;
            int slot = saved.getInt("Slot");
            if (slot < 0 || slot >= getSlots() || !saved.contains("Slot", Tag.TAG_ANY_NUMERIC)) continue;
            ItemStack.parse(registries, saved).ifPresent(stack -> stacks.set(slot, stack));
        }
    }
}
