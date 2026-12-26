package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.storage.ItemOutlet;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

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

    /** ホッパーや配管に見せる窓口。搬出中・撤去後の扱いは {@link #handler} と同じ。 */
    final ResourceHandler<ItemResource> transferItems = new ResourceHandler<>() {
        private final ResourceHandler<ItemResource> slots = VanillaContainerWrapper.of(DeliveryBox.this);

        @Override public int size() { return slots.size(); }
        @Override public ItemResource getResource(int slot) { return slots.getResource(slot); }
        @Override public long getAmountAsLong(int slot) { return slots.getAmountAsLong(slot); }
        @Override public long getCapacityAsLong(int slot, ItemResource resource) { return slots.getCapacityAsLong(slot, resource); }
        @Override public boolean isValid(int slot, ItemResource resource) { return slots.isValid(slot, resource); }
        @Override public int insert(int slot, ItemResource resource, int amount, TransactionContext tx) {
            return locked(slot) ? 0 : slots.insert(slot, resource, amount, tx);
        }
        @Override public int extract(int slot, ItemResource resource, int amount, TransactionContext tx) {
            return locked(slot) ? 0 : slots.extract(slot, resource, amount, tx);
        }
    };

    void pushOut(Level level) {
        if (broken || exporting || owner.isRemoved() || isEmpty()) return;
        exporting = true;
        try {
            var targets = new ArrayList<ItemOutlet.Target>();
            var seen = new HashSet<BlockPos>();
            SupplyPortBlockEntity.visitAdjacentStores(level, owner.getBlockPos(), (pos, store) -> {
                if (seen.add(store.key())) targets.add(ItemOutlet.Target.at(level, pos, store.handler()));
            });
            if (targets.isEmpty()) return;
            for (int slot = 0; slot < getContainerSize() && !broken && !owner.isRemoved(); slot++) {
                var stack = getItem(slot);
                if (stack.isEmpty()) continue;
                var rest = stack.copy();
                sending = slot;
                try {
                    for (var target : targets) {
                        rest = sendTo(target, rest);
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

    private boolean connected(ItemOutlet.Target target) {
        return !broken && !owner.isRemoved() && target.connected().getAsBoolean();
    }

    /** 同じ品の枠を先に埋め、残りを空き枠に入れる。途中でどちらかが壊れたら、次の枠には触らない。 */
    private ItemStack sendTo(ItemOutlet.Target target, ItemStack rest) {
        if (!connected(target)) return rest;
        var handler = target.handler();
        int slots = handler.getSlots();
        boolean stackable = rest.isStackable();
        for (int pass = 0; pass < (stackable ? 2 : 1); pass++) {
            for (int i = 0; i < slots; i++) {
                if (!connected(target)) return rest;
                if (stackable) {
                    var current = handler.getStackInSlot(i);
                    if (pass == 0 ? !ItemStack.isSameItemSameComponents(current, rest) : !current.isEmpty()) continue;
                    if (!connected(target)) return rest;
                }
                rest = handler.insertItem(i, rest, false);
                if (rest.isEmpty()) return rest;
            }
        }
        return rest;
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
