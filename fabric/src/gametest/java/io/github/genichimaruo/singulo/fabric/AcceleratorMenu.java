package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Server half only. Never send this fixture as the normal machine menu's opening payload. */
final class AcceleratorMenu extends AbstractContainerMenu {
    static final int WORDS = 18;
    private static final int REACH = 8 + Accelerator.MAX + 2;
    private final Accelerator machine;
    private final Player viewer;

    static AcceleratorMenu at(int id, Player player, BlockPos part) {
        var level = player.level();
        if (!level.hasChunkAt(part)) return null;
        var be = level.getBlockEntity(part);
        Accelerator a = be instanceof AcceleratorPort port ? port.owner() : be instanceof Accelerator c ? c : null;
        if (a == null) return null;
        var menu = new AcceleratorMenu(id, player, a);
        return menu.stillValid(player) ? menu : null;
    }

    private AcceleratorMenu(int id, Player player, Accelerator a) {
        super(null, id);
        machine = a;
        viewer = player;
        addDataSlots(SyncedInts.server(WORDS, a::menuValue));
        // MachineLayout: one tank, two inputs and two vertically stacked products (176 x 184).
        for (int i = 0; i < 2; i++) addSlot(new Slot(a.slots, i, 60 + 18 * i, 44));
        for (int i = 0; i < 2; i++) addSlot(new Slot(a.slots, 2 + i, 128, 35 + 18 * i) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        var inventory = player.getInventory();
        int x = GuiFrame.inventoryX(176), y = GuiFrame.inventoryY(184);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col + row * 9 + 9, x + col * 18, y + row * 18));
        for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col, x + col * 18, GuiFrame.hotbarY(184)));
    }

    @Override public boolean stillValid(Player player) {
        var pos = machine.getBlockPos();
        var level = player.level();
        return player == viewer && level == machine.getLevel() && !machine.isRemoved()
                && level.hasChunkAt(pos) && level.getBlockEntity(pos) == machine
                && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= REACH * REACH;
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (id != ProcessingMachineMenu.TOGGLE_POWER || player.containerMenu != this || !stillValid(player)) return false;
        machine.togglePower();
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (player.containerMenu != this || !stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        if (index < 4 ? !moveItemStackTo(stack, 4, slots.size(), true) : !moveItemStackTo(stack, 0, 2, false))
            return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }
}
