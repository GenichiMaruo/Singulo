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

    /** この入れ物の1枠に重ねられる数（1.20.1 の getMaxStackSize は品物を受け取らない）。 */
    private int limit(ItemStack item) {
        return Math.min(getMaxStackSize(), item.getMaxStackSize());
    }

    int room(int[] slots, ItemStack item) {
        int room = 0;
        int limit = limit(item);
        for (int slot : slots) {
            ItemStack held = getItem(slot);
            if (held.isEmpty() || ItemStack.isSameItemSameTags(held, item)) {
                room += Math.max(0, limit - held.getCount());
            }
        }
        return room;
    }

    /** Merge into like stacks first, then split across empty slots. The source stack stays with its caller. */
    ItemStack insertCargo(int[] slots, ItemStack source, boolean pickedUp) {
        int left = source.getCount();
        if (left == 0) return ItemStack.EMPTY;
        int limit = limit(source);
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int slot : slots) {
                ItemStack held = getItem(slot);
                if (held.isEmpty() != (pass == 1)) continue;
                if (!held.isEmpty() && !ItemStack.isSameItemSameTags(held, source)) continue;
                int moved = Math.min(left, limit - held.getCount());
                if (moved <= 0) continue;
                int collected = pickedUp ? moved : 0;
                if (held.isEmpty()) {
                    setItem(slot, source.copyWithCount(moved));
                    setPickups(slot, collected);
                } else {
                    growCargo(slot, moved, collected);
                }
                left -= moved;
                if (left == 0) break;
            }
        }
        if (left != source.getCount()) setChanged();
        return left == 0 ? ItemStack.EMPTY : source.copyWithCount(left);
    }

    /** 空き枠の数と、同じ種類を重ねられる余地だけで見積もる。元のスタックには触れない。 */
    boolean fits(int[] slots, Iterable<ItemStack> items) {
        if (items instanceof java.util.List<ItemStack> list) {
            if (list.isEmpty()) return true;
            if (list.size() == 1) return room(slots, list.get(0)) >= list.get(0).getCount();
        }
        int empty = 0, partial = 0;
        ItemStack[] kinds = new ItemStack[slots.length];
        int[] space = new int[slots.length];
        for (int slot : slots) {
            ItemStack held = getItem(slot);
            if (held.isEmpty()) {
                empty++;
            } else if (held.getCount() < limit(held)) {
                kinds[partial] = held;
                space[partial++] = limit(held) - held.getCount();
            }
        }
        for (ItemStack item : items) {
            int left = item.getCount();
            for (int i = 0; i < partial && left > 0; i++) {
                if (space[i] <= 0 || !ItemStack.isSameItemSameTags(kinds[i], item)) continue;
                int moved = Math.min(left, space[i]);
                space[i] -= moved;
                left -= moved;
            }
            if (left <= 0) continue;
            int limit = limit(item);
            if (limit <= 0) return false;
            empty -= 1 + (left - 1) / limit;
            if (empty < 0) return false;
            if (left % limit != 0) {
                kinds[partial] = item;
                space[partial++] = limit - left % limit;
            }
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
