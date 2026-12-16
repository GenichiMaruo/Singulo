package io.github.genichimaruo.singulo.android;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Menu-side guard for the original memory and kit slots. Not bound to a public menu ID. */
public final class OwnedAndroidStationMenu extends AbstractContainerMenu {
    private final OwnedAndroidStation station;
    private final Player viewer;

    public OwnedAndroidStationMenu(MenuType<?> type, int id, Inventory inventory, OwnedAndroidStation station) {
        super(type, id);
        this.station = station;
        this.viewer = inventory.player;
        addSlot(new InputSlot(OwnedAndroidStation.MEMORY, 44));
        addSlot(new InputSlot(OwnedAndroidStation.KIT, 62));
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 8 + col * 18, 142));
    }

    @Override public boolean stillValid(Player player) { return player == viewer && station.mayOperate(player); }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (stillValid(player) && (slot == -999 || slot >= 0 && slot < slots.size())) super.clicked(slot, button, type, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack original = stack.copy();
        if (index < 2) {
            if (!moveItemStackTo(stack, 2, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            int input = OwnedAndroidStation.accepts(OwnedAndroidStation.MEMORY, stack) ? OwnedAndroidStation.MEMORY : OwnedAndroidStation.KIT;
            if (!OwnedAndroidStation.accepts(input, stack) || !moveItemStackTo(stack, input, input + 1, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }

    private final class InputSlot extends Slot {
        private final int input;
        InputSlot(int index, int x) { super(station.slots(), index, x, 35); input = index; }
        @Override public boolean mayPlace(ItemStack stack) { return stillValid(viewer) && OwnedAndroidStation.accepts(input, stack); }
        @Override public boolean mayPickup(Player player) { return stillValid(player); }
        @Override public int getMaxStackSize() { return input == OwnedAndroidStation.MEMORY ? 1 : 64; }
    }
}
