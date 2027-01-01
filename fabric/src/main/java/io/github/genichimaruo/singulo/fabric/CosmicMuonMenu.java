package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** One extract-only slot followed by the standard player inventory. */
public final class CosmicMuonMenu extends DeviceMenu {
    private final Container output;
    private final SyncedInts data;

    CosmicMuonMenu(int id, Inventory inventory, Container output, SyncedInts data) {
        super(CosmicMuonCollector.MENU, id);
        this.output = output;
        this.data = data;
        addSlot(new Slot(output, 0, CONTENT_X + 150, 60) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        addPlayerSlots(inventory);
        addDataSlots(data);
    }

    static CosmicMuonMenu client(int id, Inventory inventory, BlockPos pos) {
        return new CosmicMuonMenu(id, inventory, new SimpleContainer(1), SyncedInts.client(4));
    }
    public int rate() { return data.getInt(0); }
    public int altitude() { return data.getInt(1); }
    public boolean sky() { return data.getInt(2) != 0; }
    public int progress() { return data.getInt(3); }
    @Override public boolean stillValid(Player player) {
        return !(output instanceof CosmicMuonCollector collector)
                || player.level() == collector.getLevel() && !collector.isRemoved() && output.stillValid(player);
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index != 0 || !stillValid(player)) return ItemStack.EMPTY;
        Slot slot = slots.getFirst();
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), copy = stack.copy();
        if (!moveItemStackTo(stack, 1, slots.size(), true)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return copy;
    }
}
