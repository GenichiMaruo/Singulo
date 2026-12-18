package io.github.genichimaruo.singulo.construction;

import java.util.function.Predicate;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Vanilla two-row container protocol; the server treats the station's eighteen slots as output only. */
final class OpenPitOutputMenu extends AbstractContainerMenu {
    private static final int OUTPUT = 18;
    private final Predicate<Player> allowed;

    OpenPitOutputMenu(int id, Inventory inv, Container output, Predicate<Player> allowed) {
        super(MenuType.GENERIC_9x2, id);
        this.allowed = allowed;
        for (int slot = 0; slot < OUTPUT; slot++) {
            addSlot(new Slot(output, slot, 8 + slot % 9 * 18, 18 + slot / 9 * 18) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }
                @Override public boolean mayPickup(Player player) { return stillValid(player); }
            });
        }
        for (int slot = 0; slot < 27; slot++) addSlot(new Slot(inv, slot + 9, 8 + slot % 9 * 18, 67 + slot / 9 * 18));
        for (int slot = 0; slot < 9; slot++) addSlot(new Slot(inv, slot, 8 + slot * 18, 125));
    }

    @Override public boolean stillValid(Player player) { return allowed.test(player); }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (stillValid(player)) super.clicked(slot, button, type, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= OUTPUT) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (stack.isEmpty() || !moveItemStackTo(stack, OUTPUT, slots.size(), true)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
