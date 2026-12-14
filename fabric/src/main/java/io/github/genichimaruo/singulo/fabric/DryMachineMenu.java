package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class DryMachineMenu extends AbstractContainerMenu {
    public static final int WIDTH = 176, HEIGHT = 176;
    public static final int ENERGY = 0, PROGRESS = 1, DURATION = 2, STATUS = 3, COUNT = 4;
    public static final int CAPACITY = DryMachine.CAPACITY;
    private final BlockPos pos;
    private final DryMachine source;
    private final SyncedInts data;

    DryMachineMenu(int id, Inventory inventory, BlockPos pos, DryMachine source, DryMachine.Slots items, SyncedInts data) {
        super(SinguloFabric.MACHINE_MENU, id);
        this.pos = pos.immutable();
        this.source = source;
        this.data = data;
        addDataSlots(data);
        addSlot(new Slot(items, 0, 40, 56));
        addSlot(new Slot(items, 1, 61, 56));
        addSlot(new Slot(items, DryMachine.OUT, 121, 56) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        int x = GuiFrame.inventoryX(WIDTH), y = GuiFrame.inventoryY(HEIGHT);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col + row * 9 + 9, x + col * 18, y + row * 18));
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, x + col * 18, GuiFrame.hotbarY(HEIGHT)));
        }
    }

    static DryMachineMenu client(int id, Inventory inventory, BlockPos pos) {
        return new DryMachineMenu(id, inventory, pos, null, new DryMachine.Slots(null), SyncedInts.client(COUNT));
    }

    public int value(int i) { return data.getInt(i); }
    public String statusKey() {
        return "gui.singulo.status." + switch (value(STATUS)) {
            case DryMachine.RUNNING -> "running";
            case DryMachine.OUTPUT_FULL -> "output_full";
            case DryMachine.NO_POWER -> "no_power";
            default -> "idle";
        };
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), copy = stack.copy();
        int machineSlots = DryMachine.OUT + 1;
        boolean moved = index < machineSlots ? moveItemStackTo(stack, machineSlots, slots.size(), true)
                : moveItemStackTo(stack, 0, DryMachine.OUT, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return copy;
    }

    @Override public boolean stillValid(Player player) {
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64) return false;
        return player.level().isClientSide || (source != null && player.level().isLoaded(pos)
                && player.level().getBlockEntity(pos) == source);
    }
}
