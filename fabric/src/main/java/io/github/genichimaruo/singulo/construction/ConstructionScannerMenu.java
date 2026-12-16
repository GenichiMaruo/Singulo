package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Original scanner half of the shared menu. Server mutation always checks the currently open menu. */
public final class ConstructionScannerMenu extends AbstractContainerMenu {
    public static final int WIDTH = 248, HEIGHT = 240, CARD_SLOT = 37;
    public static final int START = 0, STOP = 1;
    private static final int STATUS = 1, TICKS = 2, TOTAL = 3, ENERGY = 13, COST = 14, CAPACITY = 15, DATA = 16;

    private final Player viewer;
    private final BlockPos pos;
    private final ConstructionScannerBlockEntity scanner;
    private final SyncedInts values;

    static MenuType<ConstructionScannerMenu> registerIsolated() {
        final class TypeHolder { MenuType<ConstructionScannerMenu> type; }
        var holder = new TypeHolder();
        holder.type = Registry.register(BuiltInRegistries.MENU, SinguloFabric.id("construction_scanner"),
                new ExtendedScreenHandlerType<>((id, inv, pos) -> new ConstructionScannerMenu(holder.type, id, inv, pos, null),
                        BlockPos.STREAM_CODEC));
        return holder.type;
    }

    ConstructionScannerMenu(MenuType<?> type, int id, Inventory inv, ConstructionScannerBlockEntity scanner) {
        this(type, id, inv, scanner.getBlockPos(), scanner);
    }

    private ConstructionScannerMenu(MenuType<?> type, int id, Inventory inv, BlockPos pos, ConstructionScannerBlockEntity scanner) {
        super(type, id);
        this.viewer = inv.player;
        this.pos = pos.immutable();
        this.scanner = scanner;
        values = scanner == null ? SyncedInts.client(DATA) : SyncedInts.server(DATA, i -> switch (i) {
            case STATUS -> !scanner.busy() ? 0 : scanner.scansFor(viewer) ? 2 : 1;
            case TICKS -> scanner.scanTicks();
            case TOTAL -> scanner.scanTotalTicks();
            case ENERGY -> (int) scanner.power().getAmount();
            case COST -> scanner.scanCost();
            case CAPACITY -> (int) scanner.power().getCapacity();
            default -> 0;
        });
        addDataSlots(values);
        int x = GuiFrame.inventoryX(WIDTH);
        for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, x + i % 9 * 18, GuiFrame.inventoryY(HEIGHT) + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, x + i * 18, GuiFrame.hotbarY(HEIGHT)));
        addSlot(new Slot(inv, Inventory.SLOT_OFFHAND, 14, GuiFrame.hotbarY(HEIGHT)));
        addSlot(new CardSlot());
    }

    public int energy() { return values.getInt(ENERGY); }
    public int capacity() { return values.getInt(CAPACITY); }
    public int scanCost() { return values.getInt(COST); }
    public boolean busy() { return values.getInt(STATUS) != 0; }
    public boolean ownScan() { return values.getInt(STATUS) == 2; }
    public float progress() { return values.getInt(TICKS) / (float) Math.max(1, values.getInt(TOTAL)); }

    @Override public boolean stillValid(Player player) {
        return player == viewer && (scanner != null ? scanner.allowed(player)
                : viewer.level().isClientSide && viewer.distanceToSqr(Vec3.atCenterOf(pos)) <= 64);
    }

    private boolean active(Player player) {
        return player.containerMenu == this && stillValid(player);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (scanner == null || !active(player)) return false;
        return switch (button) {
            case START -> scanner.start(player);
            case STOP -> scanner.cancel(player);
            default -> false;
        };
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (active(player) && (slot == -999 || slot >= 0 && slot < slots.size()))
            super.clicked(slot, button, type, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!active(player) || busy() || index < 0 || index > CARD_SLOT) return ItemStack.EMPTY;
        var slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        if (index == CARD_SLOT) {
            if (!moveItemStackTo(stack, 0, 36, true)) return ItemStack.EMPTY;
        } else if (!getSlot(CARD_SLOT).mayPlace(stack) || !moveItemStackTo(stack, CARD_SLOT, CARD_SLOT + 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }

    private final class CardSlot extends Slot {
        CardSlot() { super(new SimpleContainer(1), 0, 10, 25); }

        @Override public ItemStack getItem() { return scanner == null ? super.getItem() : scanner.menuCard(); }

        @Override public void set(ItemStack stack) {
            if (scanner == null) super.set(stack);
            else if (active(viewer)) scanner.setMenuCard(viewer, stack);
        }

        @Override public ItemStack remove(int amount) {
            if (scanner == null) return super.remove(amount);
            return amount > 0 && active(viewer) ? scanner.take(viewer) : ItemStack.EMPTY;
        }

        @Override public void setChanged() {
            if (scanner != null && active(viewer) && !scanner.busy()) scanner.setChanged();
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return active(viewer) && !busy() && stack.getItem() instanceof ConstructionBlueprintItem;
        }
        @Override public boolean mayPickup(Player player) { return active(player) && !busy(); }
        @Override public int getMaxStackSize() { return 1; }
    }
}
