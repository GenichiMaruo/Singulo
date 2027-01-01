package io.github.genichimaruo.singulo.construction;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/** One original card, with upstream one-slot ItemStackHandler save layout. */
final class BlueprintCardNbt {
    private BlueprintCardNbt() { }
    static boolean accepts(ItemStack card) {
        return card.isEmpty() || card.getCount() == 1 && card.getItem() instanceof ConstructionBlueprintItem;
    }
    static CompoundTag write(ItemStack card, HolderLookup.Provider registries) {
        var inventory = new CompoundTag();
        inventory.putInt("Size", 1);
        var items = new ListTag();
        if (!card.isEmpty()) {
            var item = (CompoundTag) card.save(registries);
            item.putInt("Slot", 0);
            items.add(item);
        }
        inventory.put("Items", items);
        return inventory;
    }
    static ItemStack read(CompoundTag inventory, HolderLookup.Provider registries) {
        for (Tag item : inventory.getList("Items", Tag.TAG_COMPOUND)) {
            if (item instanceof CompoundTag entry && entry.getInt("Slot") == 0) {
                var card = ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY);
                return accepts(card) ? card : ItemStack.EMPTY;
            }
        }
        return ItemStack.EMPTY;
    }
}
