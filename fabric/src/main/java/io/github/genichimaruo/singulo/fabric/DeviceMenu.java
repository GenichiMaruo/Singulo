package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;

/** RC2 DeviceMenu geometry. Device slots precede the player's inventory on both sides. */
public abstract class DeviceMenu extends AbstractContainerMenu {
    public static final int WIDTH = 212, HEIGHT = 206, CONTENT_X = (WIDTH - 200) / 2;

    DeviceMenu(MenuType<?> type, int id) {
        super(type, id);
    }

    protected final void addPlayerSlots(Inventory inventory) {
        int x = GuiFrame.inventoryX(WIDTH), y = GuiFrame.inventoryY(HEIGHT);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, row * 9 + col + 9, x + col * 18, y + row * 18));
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, x + col * 18, GuiFrame.hotbarY(HEIGHT)));
        }
    }
}
