package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Original frame and implemented input slots; every server-side mutation rechecks live authority. */
public final class OwnedAndroidStationMenu extends AbstractContainerMenu {
    public static final int WIDTH = 248, HEIGHT = 240, INPUTS = 3;
    private static final int STORED = 0, STATUS = 1, DELAY = 2, PERMISSIONS = 3, MODE = 4, RETREAT = 5, ESCORT = 6, COUNT = 7;
    private final OwnedAndroidStation station;
    private final Player viewer;
    private final BlockPos pos;
    private final SimpleContainer items;
    private final SyncedInts values;

    public OwnedAndroidStationMenu(MenuType<?> type, int id, Inventory inventory, OwnedAndroidStation station) {
        this(type, id, inventory, station.getBlockPos(), station);
    }

    public static OwnedAndroidStationMenu client(MenuType<?> type, int id, Inventory inventory, BlockPos pos) {
        return new OwnedAndroidStationMenu(type, id, inventory, pos, null);
    }

    private OwnedAndroidStationMenu(MenuType<?> type, int id, Inventory inventory, BlockPos pos, OwnedAndroidStation station) {
        super(type, id);
        this.station = station;
        this.viewer = inventory.player;
        this.pos = pos.immutable();
        this.items = station == null ? new SimpleContainer(OwnedAndroidStation.PINNED_SLOT_COUNT) : station.slots();
        values = station == null ? SyncedInts.client(COUNT) : SyncedInts.server(COUNT, n -> switch (n) {
            case STORED -> (int) station.powerInput().getAmount();
            case STATUS -> station.menuStatus();
            case DELAY -> station.menuDelay();
            case PERMISSIONS -> station.mayEditPermit(viewer) ? 3 : station.mayOperate(viewer) ? 1 : 0;
            case MODE -> station.menuMode();
            case RETREAT -> station.menuRetreat();
            case ESCORT -> station.menuEscort() ? 1 : 0;
            default -> 0;
        });
        addSlot(new InputSlot(OwnedAndroidStation.MEMORY, 18, 24));
        addSlot(new InputSlot(OwnedAndroidStation.KIT, 8, 46));
        addSlot(new InputSlot(OwnedAndroidStation.PERMIT, GuiFrame.railSlotX(WIDTH), GuiFrame.railSlotY(GuiFrame.RAIL_UPGRADE)));
        int x = GuiFrame.inventoryX(WIDTH), y = GuiFrame.inventoryY(HEIGHT);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col + row * 9 + 9, x + col * 18, y + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, x + col * 18, GuiFrame.hotbarY(HEIGHT)));
        addDataSlots(values);
    }

    public int energy() { return values.getInt(STORED); }
    public int status() { return values.getInt(STATUS); }
    public int delay() { return values.getInt(DELAY); }
    public int mode() { return values.getInt(MODE); }
    public int retreat() { return values.getInt(RETREAT); }
    public boolean escort() { return values.getInt(ESCORT) != 0; }

    @Override public boolean clickMenuButton(Player player, int id) {
        return station != null && !player.level().isClientSide && player.containerMenu == this
                && stillValid(player) && station.control(player, id);
    }
    public boolean mayEditPermit() {
        return station == null ? viewer.level().isClientSide && (values.getInt(PERMISSIONS) & 2) != 0
                : station.mayEditPermit(viewer);
    }

    @Override public boolean stillValid(Player player) {
        return player == viewer && (station != null ? station.mayOperate(player)
                : player.level().isClientSide && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)) <= 64);
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (stillValid(player) && (slot == -999 || slot >= 0 && slot < slots.size())) super.clicked(slot, button, type, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack original = stack.copy();
        if (index < INPUTS) {
            if (!moveItemStackTo(stack, INPUTS, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            int input = -1;
            for (int i = 0; i < INPUTS; i++) if (slots.get(i).mayPlace(stack)) { input = i; break; }
            if (input < 0 || !moveItemStackTo(stack, input, input + 1, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }

    private final class InputSlot extends Slot {
        private final int input;
        InputSlot(int index, int x, int y) { super(items, index, x, y); input = index; }
        @Override public boolean mayPlace(ItemStack stack) {
            return stillValid(viewer) && (input != OwnedAndroidStation.PERMIT || mayEditPermit()) && OwnedAndroidStation.accepts(input, stack);
        }
        @Override public boolean mayPickup(Player player) {
            return stillValid(player) && (input != OwnedAndroidStation.PERMIT || mayEditPermit());
        }
        @Override public int getMaxStackSize() { return input == OwnedAndroidStation.KIT ? 64 : 1; }
    }
}
