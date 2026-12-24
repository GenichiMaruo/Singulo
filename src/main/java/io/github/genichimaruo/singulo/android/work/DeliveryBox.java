package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.HashSet;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** 指令台と納品口の共通の箱。自動搬出中は、返事が来るまで送り出した枠だけを確保する。 */
final class DeliveryBox extends SimpleContainer {
    private final BlockEntity owner;
    private boolean exporting;
    private boolean broken;
    private int sending = -1;

    DeliveryBox(BlockEntity owner, int size) {
        super(size);
        this.owner = owner;
    }

    @Override
    public void setChanged() {
        super.setChanged();
        owner.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        var level = owner.getLevel();
        var pos = owner.getBlockPos();
        return !broken && level != null && LoadedChunks.blockEntity(level, pos) == owner
                && player.distanceToSqr(pos.getCenter()) < 8 * 8;
    }

    private boolean locked(int slot) {
        return broken || owner.isRemoved() || sending == slot;
    }

    final IItemHandler handler = new InvWrapper(this) {
        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return locked(slot) ? stack : super.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return locked(slot) ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            if (!locked(slot)) super.setStackInSlot(slot, stack);
        }
    };

    void pushOut(Level level) {
        if (broken || exporting || owner.isRemoved() || isEmpty()) return;
        exporting = true;
        try {
            var targets = new ArrayList<IItemHandler>();
            SupplyPortBlockEntity.collect(level, owner.getBlockPos(), new HashSet<>(), targets);
            if (targets.isEmpty()) return;
            for (int slot = 0; slot < getContainerSize() && !broken && !owner.isRemoved(); slot++) {
                var stack = getItem(slot);
                if (stack.isEmpty()) continue;
                var rest = stack.copy();
                sending = slot;
                try {
                    for (var target : targets) {
                        rest = ItemHandlerHelper.insertItemStacked(target, rest, false);
                        if (rest.isEmpty() || broken || owner.isRemoved()) break;
                    }
                } finally {
                    if (rest.getCount() != stack.getCount()) setItem(slot, rest);
                    sending = -1;
                }
            }
        } finally {
            sending = -1;
            exporting = false;
            if (broken) dropRemaining(level);
        }
    }

    void onBroken(Level level) {
        if (broken) return;
        broken = true;
        // 搬出先の処理中に壊れたときは、受け取られた数を引いてから残りを落とす。
        if (!exporting) dropRemaining(level);
    }

    private void dropRemaining(Level level) {
        for (int i = 0; i < getContainerSize(); i++) {
            Block.popResource(level, owner.getBlockPos(), removeItemNoUpdate(i));
        }
    }
}
