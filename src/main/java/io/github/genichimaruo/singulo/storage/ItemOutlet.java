package io.github.genichimaruo.singulo.storage;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

/** 自動排出先を呼び出す間、別の面やポートからも排出中の枠だけを確保する。 */
public interface ItemOutlet extends IItemHandler {
    /** 搬入を試み、入らなかった分を返す。送った分の引き落としは呼び出し元が行う。 */
    ItemStack deliver(int slot, ItemStack offer, IItemHandler dest);

    class Inventory extends ItemStackHandler {
        private int sending = -1;

        public Inventory(int slots) {
            super(slots);
        }

        public ItemStack deliver(int slot, ItemStack offer, IItemHandler dest) {
            if (sending >= 0 || dest == this) return offer;
            sending = slot;
            try {
                return ItemHandlerHelper.insertItem(dest, offer, false);
            } finally {
                sending = -1;
            }
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return sending == slot ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return sending == slot ? stack : super.insertItem(slot, stack, simulate);
        }
    }
}
