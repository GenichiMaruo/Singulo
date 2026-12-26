package io.github.genichimaruo.singulo.storage;

import io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** 自動排出先を呼び出す間、別の面やポートからも排出中の枠だけを確保する。 */
public interface ItemOutlet extends IItemHandler {
    /** 見積もった物を送り、受け取られた分を送り元で引き落とす。 */
    void deliver(int slot, ItemStack offer, ItemOutlet.Target dest);

    /** 受け入れ中に相手が撤去されたら、同じ束の残りも次の搬出枠も渡さない。 */
    record Target(IItemHandler handler, BooleanSupplier connected) {
        public static Target at(Level level, BlockPos pos, IItemHandler handler) {
            var receiver = LoadedChunks.blockEntity(level, pos);
            if (receiver != null) return new Target(handler, () -> !receiver.isRemoved());
            var state = LoadedChunks.state(level, pos);
            return new Target(handler, () -> state != null && LoadedChunks.state(level, pos) == state);
        }

        public ItemStack insert(ItemStack stack) {
            if (!connected.getAsBoolean()) return stack;
            int slots = handler.getSlots();
            for (int i = 0; i < slots && !stack.isEmpty() && connected.getAsBoolean(); i++) {
                stack = handler.insertItem(i, stack, false);
            }
            return stack;
        }
    }

    class Inventory extends TransactionalItemStackHandler {
        private final BlockEntity owner;
        private int sending = -1;
        private Runnable pendingRemoval;

        public Inventory(BlockEntity owner, int slots) {
            super(slots);
            this.owner = owner;
        }

        /** 搬出の返事を待つ間に壊されたら、残数を確定してから一度だけ撤去処理を行う。 */
        public boolean deferRemoval(Runnable removal) {
            if (sending < 0) return false;
            if (pendingRemoval == null) pendingRemoval = removal;
            return true;
        }

        public void deliver(int slot, ItemStack offer, ItemOutlet.Target dest) {
            if (sending >= 0 || owner.isRemoved() || dest.handler() == this || offer.isEmpty()) return;
            var stack = getStackInSlot(slot);
            int offered = offer.getCount();
            if (offered > stack.getCount() || !ItemStack.isSameItemSameComponents(offer, stack)) return;
            sending = slot;
            try {
                var rest = dest.insert(offer);
                int moved = offered - rest.getCount();
                if (moved > 0) setStackInSlot(slot, stack.copyWithCount(stack.getCount() - moved));
            } finally {
                sending = -1;
                if (pendingRemoval != null) {
                    var removal = pendingRemoval;
                    pendingRemoval = null;
                    removal.run();
                }
            }
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return sending == slot || owner.isRemoved() ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return sending == slot || owner.isRemoved() ? stack : super.insertItem(slot, stack, simulate);
        }

        @Override
        public int extract(int slot, ItemResource resource, int amount, TransactionContext tx) {
            return sending == slot || owner.isRemoved() ? 0 : super.extract(slot, resource, amount, tx);
        }

        @Override
        public int insert(int slot, ItemResource resource, int amount, TransactionContext tx) {
            return sending == slot || owner.isRemoved() ? 0 : super.insert(slot, resource, amount, tx);
        }
    }
}
