package io.github.genichimaruo.singulo.platform.items;

import net.minecraft.world.item.ItemStack;

/** Ordered item ports shared by automation, station jobs and machine menus. */
public interface IItemHandler {
    /** Whether this face enumerates the exact indices of WorldlyContainer.getSlotsForFace. */
    default boolean usesSidedInventorySlots() { return false; }

    int getSlots();
    ItemStack getStackInSlot(int slot);
    /** Fabric storage views can represent counts larger than a Minecraft ItemStack. */
    default long getStoredAmount(int slot) { return getStackInSlot(slot).getCount(); }
    default long getStorageCapacity(int slot) { return Math.max(getSlotLimit(slot), getStoredAmount(slot)); }
    ItemStack insertItem(int slot, ItemStack stack, boolean simulate);
    ItemStack extractItem(int slot, int amount, boolean simulate);
    int getSlotLimit(int slot);
    boolean isItemValid(int slot, ItemStack stack);
}
