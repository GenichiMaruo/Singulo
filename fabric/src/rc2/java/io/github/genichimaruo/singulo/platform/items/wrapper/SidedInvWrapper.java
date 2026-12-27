package io.github.genichimaruo.singulo.platform.items.wrapper;

import net.minecraft.core.Direction;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;

public final class SidedInvWrapper extends InvWrapper {
    private final WorldlyContainer inventory;
    private final Direction side;

    public SidedInvWrapper(WorldlyContainer inventory, Direction side) {
        super(inventory);
        this.inventory = inventory;
        this.side = side;
    }

    public static int getSlot(WorldlyContainer inventory, int index, Direction side) {
        if (index < 0) return -1;
        if (side == null) return index < inventory.getContainerSize() ? index : -1;
        int[] slots = inventory.getSlotsForFace(side);
        return index < slots.length ? slots[index] : -1;
    }

    @Override public boolean usesSidedInventorySlots() { return side != null; }
    @Override protected int slot(int index) { return getSlot(inventory, index, side); }
    @Override public int getSlots() {
        return side == null ? inventory.getContainerSize() : inventory.getSlotsForFace(side).length;
    }

    @Override public int getSlotLimit(int index) {
        int slot = slot(index);
        if (slot < 0) return 0;
        return inventory instanceof BrewingStandBlockEntity && slot < 3 ? 1 : inventory.getMaxStackSize();
    }

    @Override protected int insertLimit(int index, ItemStack stack) {
        if (inventory instanceof AbstractFurnaceBlockEntity && slot(index) == 1 && stack.is(Items.BUCKET)) return 1;
        return super.insertLimit(index, stack);
    }

    @Override public ItemStack insertItem(int index, ItemStack stack, boolean simulate) {
        int slot = slot(index);
        if (slot < 0 || stack.isEmpty() || side != null && !inventory.canPlaceItemThroughFace(slot, stack, side)) return stack;
        return super.insertItem(index, stack, simulate);
    }

    @Override public ItemStack extractItem(int index, int amount, boolean simulate) {
        int slot = slot(index);
        if (slot < 0 || amount <= 0) return ItemStack.EMPTY;
        var current = inventory.getItem(slot);
        if (current.isEmpty() || side != null && !inventory.canTakeItemThroughFace(slot, current, side)) return ItemStack.EMPTY;
        return super.extractItem(index, amount, simulate);
    }
}
