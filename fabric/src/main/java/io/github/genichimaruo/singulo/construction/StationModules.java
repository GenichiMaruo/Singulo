package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.construction.StationModuleItem.Kind;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/** Six independent module slots, not part of either station's material inventory. */
final class StationModules {
    static final int SLOTS = 6, COLUMNS = 3;
    static final int SPEED_FE_PERCENT = 25, ORE_TICKS = 4, ORE_FE = 10;
    private static final int DEFAULT_SPEED_BONUS = 50;
    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private final boolean pit;
    private final Runnable changed;

    StationModules(boolean pit, Runnable changed) {
        this.pit = pit;
        this.changed = changed;
    }

    static int speedBonus() { return DEFAULT_SPEED_BONUS; }

    ItemStack item(int slot) { return items.get(slot).copy(); }

    boolean accepts(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOTS || !(stack.getItem() instanceof StationModuleItem module)
                || module.kind.pitOnly && !pit) return false;
        int rivals = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (i != slot && items.get(i).getItem() instanceof StationModuleItem other && other.kind.rivals(module.kind))
                rivals++;
        }
        return rivals < module.kind.limit;
    }

    /** Empty slots can be filled during work; removing or replacing an installed stack is separate. */
    boolean insert(int slot, ItemStack stack) {
        if (!accepts(slot, stack) || !items.get(slot).isEmpty()) return false;
        items.set(slot, stack.split(1));
        changed.run();
        return true;
    }

    ItemStack remove(int slot, boolean locked) {
        if (locked || slot < 0 || slot >= SLOTS || items.get(slot).isEmpty()) return ItemStack.EMPTY;
        var result = items.set(slot, ItemStack.EMPTY);
        changed.run();
        return result;
    }

    int count(Kind kind) {
        int count = 0;
        for (var stack : items)
            if (stack.getItem() instanceof StationModuleItem item && item.kind == kind) count++;
        return Math.min(count, kind.limit);
    }

    boolean wireless() { return count(Kind.WIRELESS_POWER) > 0; }
    boolean antigravity() { return count(Kind.ANTIGRAVITY) > 0; }
    boolean oresOnly() { return count(Kind.ORE_EXTRACTION) > 0; }
    boolean converts() { return count(Kind.MASS_PELLET) > 0; }

    boolean discards(ItemStack stack) {
        for (var module : items)
            if (module.getItem() instanceof StationModuleItem item && item.kind.filters())
                return DiscardFilter.of(module).discards(stack);
        return false;
    }

    int speedPercent() { return 100 + count(Kind.MINING_SPEED) * speedBonus(); }

    int miningFe(int base) {
        return (int) Math.min(Integer.MAX_VALUE, (long) base * (100 + count(Kind.MINING_SPEED) * SPEED_FE_PERCENT) / 100);
    }

    /** Match the upstream ItemStackHandler's separate modules compound and sparse slot indices. */
    void save(HolderLookup.Provider registries, CompoundTag root) {
        var modules = new CompoundTag();
        modules.putInt("Size", SLOTS);
        var entries = new ListTag();
        for (int slot = 0; slot < SLOTS; slot++) {
            if (items.get(slot).isEmpty()) continue;
            var entry = (CompoundTag) items.get(slot).save(registries);
            entry.putInt("Slot", slot);
            entries.add(entry);
        }
        modules.put("Items", entries);
        root.put("modules", modules);
    }

    void load(HolderLookup.Provider registries, CompoundTag root) {
        items.clear();
        for (Tag raw : root.getCompound("modules").getList("Items", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            int slot = entry.getInt("Slot");
            if (slot < 0 || slot >= SLOTS || !items.get(slot).isEmpty()) continue;
            var stack = ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY);
            if (stack.getItem() instanceof StationModuleItem) items.set(slot, stack);
        }
    }
}
