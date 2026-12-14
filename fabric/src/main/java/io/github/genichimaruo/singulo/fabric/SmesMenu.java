package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class SmesMenu extends AbstractContainerMenu {
    public static final int D_STORED = 0, D_CAPACITY = 1, D_IN = 2, D_OUT = 3, D_RATE = 4, COUNT = 5;
    public static final int WIDTH = 176, HEIGHT = 190;
    private final BlockPos pos;
    private final SmesStorage source;
    private final SyncedInts data;

    SmesMenu(int id, Inventory inventory, BlockPos pos, SmesStorage source, SmesStorage.ChargeSlots charge, SyncedInts data) {
        super(SinguloFabric.SMES_MENU, id);
        this.pos = pos.immutable();
        this.source = source;
        this.data = data;
        addDataSlots(data);
        addSlot(new Slot(charge, SmesStorage.IN, 52, 70) {
            @Override public boolean mayPlace(ItemStack stack) { return charge.canPlaceItem(SmesStorage.IN, stack); }
        });
        addSlot(new Slot(charge, SmesStorage.OUT, 108, 70) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        int x = GuiFrame.inventoryX(WIDTH), y = GuiFrame.inventoryY(HEIGHT);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, x + col * 18, y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, x + col * 18, GuiFrame.hotbarY(HEIGHT)));
        }
    }

    static SmesMenu client(int id, Inventory inventory, BlockPos pos) {
        return new SmesMenu(id, inventory, pos, null, new SmesStorage.ChargeSlots(null), SyncedInts.client(COUNT));
    }

    public int value(int index) { return data.getInt(index); }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), copy = stack.copy();
        boolean moved = index < 2 ? moveItemStackTo(stack, 2, slots.size(), true) : moveItemStackTo(stack, 0, 1, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override public boolean stillValid(Player player) {
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64) return false;
        if (player.level().isClientSide) return true;
        return player.level().isLoaded(pos) && source != null && player.level().getBlockEntity(pos) == source;
    }
}
