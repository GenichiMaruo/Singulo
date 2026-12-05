package io.github.genichimaruo.singulo.storage;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Restore item entries into the slot layout owned by the block entity. */
public final class FixedInventory {
    private FixedInventory() {}

    public static void load(ItemStackHandler inventory, HolderLookup.Provider registries, CompoundTag saved) {
        if (saved.getInt("Size").isPresent() && saved.getIntOr("Size", 0) != inventory.getSlots()) {
            // ItemStackHandler allocates the saved Size before it checks the entries' slot indices.
            CompoundTag entries = new CompoundTag();
            entries.put("Items", saved.getListOrEmpty("Items"));
            saved = entries;
        }
        io.github.genichimaruo.singulo.compat.NbtCompat.deserialize(inventory, registries, saved);
    }
}
