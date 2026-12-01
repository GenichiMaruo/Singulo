package io.github.genichimaruo.singulo.android;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/** How many items in each cargo stack the guard picked up and may deposit automatically. */
final class AndroidCargoInventory extends SimpleContainer {
    private final int[] pickups = new int[RuinAndroid.PACK_START + RuinAndroid.PACK_SLOTS];
    private final int[] lastSize = new int[pickups.length];
    private boolean addingByDrag;

    AndroidCargoInventory() {
        super(RuinAndroid.INVENTORY_SIZE);
    }

    int room(int[] slots, ItemStack item) {
        int room = 0;
        for (int slot : slots) {
            ItemStack held = getItem(slot);
            if (held.isEmpty() || ItemStack.isSameItemSameTags(held, item)) {
                room += Math.max(0, Math.min(getMaxStackSize(), item.getMaxStackSize()) - held.getCount());
            }
        }
        return room;
    }

    /** Merge into like stacks first, then split across empty slots. The source stack stays with its caller. */
    ItemStack insertCargo(int[] slots, ItemStack source, boolean pickedUp) {
        ItemStack rest = source.copy();
        for (int pass = 0; pass < 2 && !rest.isEmpty(); pass++) {
            for (int slot : slots) {
                ItemStack held = getItem(slot);
                if (held.isEmpty() != (pass == 1)) continue;
                if (!held.isEmpty() && !ItemStack.isSameItemSameTags(held, rest)) continue;
                int moved = Math.min(rest.getCount(), Math.min(getMaxStackSize(), rest.getMaxStackSize()) - held.getCount());
                if (moved <= 0) continue;
                int collected = pickedUp ? moved : 0;
                if (held.isEmpty()) {
                    setItem(slot, rest.copyWithCount(moved));
                    setPickups(slot, collected);
                } else {
                    growCargo(slot, moved, collected);
                }
                rest.shrink(moved);
                if (rest.isEmpty()) break;
            }
        }
        if (rest.getCount() != source.getCount()) setChanged();
        return rest;
    }

    boolean fits(int[] slots, Iterable<ItemStack> items) {
        AndroidCargoInventory copy = new AndroidCargoInventory();
        for (int slot : slots) copy.setItem(slot, getItem(slot).copy());
        for (ItemStack item : items) {
            if (!copy.insertCargo(slots, item, false).isEmpty()) return false;
        }
        return true;
    }

    int pickups(int slot) {
        int size = getItem(slot).getCount();
        // Treat withdrawals from a mixed stack as removing pickups first. Later additions are personal.
        pickups[slot] = Math.max(0, pickups[slot] - Math.max(0, lastSize[slot] - size));
        lastSize[slot] = size;
        return pickups[slot];
    }

    void growCargo(int slot, int amount, int pickedUp) {
        int previous = pickups(slot);
        getItem(slot).grow(amount);
        setPickups(slot, previous + pickedUp);
    }

    void setPickups(int slot, int count) {
        lastSize[slot] = getItem(slot).getCount();
        pickups[slot] = io.github.genichimaruo.singulo.compat.Legacy.clamp(count, 0, lastSize[slot]);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot >= RuinAndroid.CARRY_START && slot < pickups.length && pickups[slot] > 0 && getItem(slot) != stack) {
            ItemStack old = getItem(slot);
            // Vanilla drag distribution writes a new, larger stack even though the old items have stayed in place.
            pickups[slot] = addingByDrag && stack.getCount() >= old.getCount() && ItemStack.isSameItemSameTags(old, stack)
                    ? pickups(slot) : 0;
        }
        super.setItem(slot, stack);
    }

    void addByDrag(Runnable distribute) {
        addingByDrag = true;
        try {
            distribute.run();
        } finally {
            addingByDrag = false;
        }
    }

    @Override
    public void setChanged() {
        for (int slot = RuinAndroid.CARRY_START; slot < pickups.length; slot++) {
            if (pickups[slot] > 0) pickups(slot);
        }
        super.setChanged();
    }

    int[] savePickups() {
        for (int slot = RuinAndroid.CARRY_START; slot < pickups.length; slot++) pickups(slot);
        return pickups.clone();
    }

    void loadPickups(int[] saved) {
        for (int slot = RuinAndroid.CARRY_START; slot < pickups.length; slot++) {
            setPickups(slot, slot < saved.length ? saved[slot] : 0);
        }
    }
}
