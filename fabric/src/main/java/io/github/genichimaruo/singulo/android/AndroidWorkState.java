package io.github.genichimaruo.singulo.android;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Reuses upstream work keys. Unsupported backpack/escrow contents remain opaque and are never reassigned. */
final class AndroidWorkState {
    private static final String[] CUSTODY = {"items", "work_console", "work_order", "work_state",
            "escrow_request", "escrow_owner", "escrow_dimension", "work_personal", "mining_station", "mining_dimension"};
    private static final int CARRY_START = 5, BASE_CARRY_SLOTS = 5;
    private CompoundTag legacy = new CompoundTag();
    boolean enabled = true;
    int personalMask;
    private boolean legacyProgram;

    boolean hasOtherWork() {
        return legacyProgram || legacy.contains("escrow_request") || legacy.contains("escrow_owner")
                || legacy.contains("escrow_dimension") || legacy.contains("work_console")
                || legacy.contains("mining_station");
    }

    int occupiedBaseMask() {
        int mask = 0;
        for (Tag raw : legacy.getCompound("items").getList("Items", Tag.TAG_COMPOUND)) {
            if (raw instanceof CompoundTag entry) {
                int slot = Byte.toUnsignedInt(entry.getByte("Slot")) - CARRY_START;
                if (slot >= 0 && slot < BASE_CARRY_SLOTS) mask |= 1 << slot;
            }
        }
        return mask;
    }

    boolean freeBaseSlot() { return Integer.bitCount(occupiedBaseMask()) < BASE_CARRY_SLOTS; }

    void load(CompoundTag tag) {
        enabled = !tag.contains("work") || tag.getBoolean("work");
        legacyProgram = tag.getInt("mode") == 4;
        legacy = new CompoundTag();
        for (String key : CUSTODY) {
            Tag entry = tag.get(key);
            if (entry != null) legacy.put(key, entry.copy());
        }
        personalMask = tag.contains("construction_personal", Tag.TAG_INT)
                ? Math.max(0, tag.getInt("construction_personal")) : occupiedBaseMask();
    }

    void save(CompoundTag tag, boolean assigned) {
        tag.putBoolean("work", enabled);
        if (legacyProgram) tag.putInt("mode", 4);
        for (String key : CUSTODY) {
            Tag entry = legacy.get(key);
            if (entry != null) tag.put(key, entry.copy());
        }
        if (assigned) tag.putInt("construction_personal", personalMask);
    }
}
