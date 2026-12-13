package io.github.genichimaruo.singulo.construction;

import java.util.function.BooleanSupplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

/** 設計図台とスキャナーで共通の原本。読み込み中は取り出しも禁止する。 */
final class BlueprintSlot extends ItemStackHandler {
    private final Runnable changed;
    private final BooleanSupplier locked;

    BlueprintSlot(Runnable changed, BooleanSupplier locked) {
        super(1);
        this.changed = changed;
        this.locked = locked;
    }

    @Override public int getSlotLimit(int slot) { return 1; }
    @Override protected void onContentsChanged(int slot) { changed.run(); }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        var fixed = tag.copy();
        fixed.putInt("Size", 1);
        super.deserializeNBT(provider, fixed);
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return !locked.getAsBoolean() && stack.getItem() instanceof ConstructionBlueprintItem;
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return locked.getAsBoolean() ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
    }
}
