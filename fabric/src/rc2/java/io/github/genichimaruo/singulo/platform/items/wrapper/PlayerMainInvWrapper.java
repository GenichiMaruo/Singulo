package io.github.genichimaruo.singulo.platform.items.wrapper;

import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Exclude equipment and the offhand from player inventory automation. */
public final class PlayerMainInvWrapper extends InvWrapper {
    private final Inventory inventory;

    public PlayerMainInvWrapper(Inventory inventory) {
        super(inventory);
        this.inventory = inventory;
    }

    @Override public int getSlots() { return inventory.items.size(); }

    @Override public ItemStack insertItem(int index, ItemStack stack, boolean simulate) {
        var remaining = super.insertItem(index, stack, simulate);
        if (!simulate && remaining.getCount() < stack.getCount()) {
            TransferScope.committed(() -> {
                var inserted = getStackInSlot(index);
                if (inserted.isEmpty()) return;
                if (inventory.player.level().isClientSide) inserted.setPopTime(5);
                else if (inventory.player instanceof ServerPlayer player) player.containerMenu.broadcastChanges();
            });
        }
        return remaining;
    }
}
