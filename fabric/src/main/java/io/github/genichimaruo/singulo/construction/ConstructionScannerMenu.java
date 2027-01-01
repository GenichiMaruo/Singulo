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
    public static final int START = 0, STOP = 1, WRITE = 2, CONTROLLER = 52, SET_SIZE = 95;
    private static final int TABLE = 0, STATUS = 1, TICKS = 2, TOTAL = 3, KIND = 9, SOURCE = 10, SIZE = 11, READY = 12,
            ENERGY = 13, COST = 14, CAPACITY = 15, DATA = 16;

    private final Player viewer;
    private final BlockPos pos;
    private final ConstructionScannerBlockEntity scanner;
    private final BlueprintTableBlockEntity table;
    private final Inventory inventory;
    private final SyncedInts values;
    private ConstructionDesign design;

    static MenuType<ConstructionScannerMenu> registerIsolated() {
        final class TypeHolder { MenuType<ConstructionScannerMenu> type; }
        var holder = new TypeHolder();
        holder.type = Registry.register(BuiltInRegistries.MENU, SinguloFabric.id("construction_scanner"),
                new ExtendedScreenHandlerType<>((id, inv, pos) -> new ConstructionScannerMenu(holder.type, id, inv, pos, null, null),
                        BlockPos.STREAM_CODEC));
        return holder.type;
    }

    ConstructionScannerMenu(MenuType<?> type, int id, Inventory inv, ConstructionScannerBlockEntity scanner) {
        this(type, id, inv, scanner.getBlockPos(), scanner, null);
    }

    ConstructionScannerMenu(MenuType<?> type, int id, Inventory inv, BlueprintTableBlockEntity table) {
        this(type, id, inv, table.getBlockPos(), null, table);
    }

    private ConstructionScannerMenu(MenuType<?> type, int id, Inventory inv, BlockPos pos,
                                  ConstructionScannerBlockEntity scanner, BlueprintTableBlockEntity table) {
        super(type, id);
        this.viewer = inv.player;
        this.pos = pos.immutable();
        this.scanner = scanner;
        this.table = table;
        this.inventory = inv;
        values = scanner == null && table == null ? SyncedInts.client(DATA) : SyncedInts.server(DATA, i -> switch (i) {
            case TABLE -> table == null ? 0 : 1;
            case STATUS -> scanner == null || !scanner.busy() ? 0 : scanner.scansFor(viewer) ? 2 : 1;
            case TICKS -> scanner == null ? 0 : scanner.scanTicks();
            case TOTAL -> scanner == null ? 0 : scanner.scanTotalTicks();
            case ENERGY -> scanner == null ? 0 : (int) scanner.power().getAmount();
            case COST -> scanner == null ? 0 : scanner.scanCost();
            case CAPACITY -> scanner == null ? 0 : (int) scanner.power().getCapacity();
            case KIND -> design == null ? 0 : 1; // Original Cooling Tower enum ordinal + 1.
            case SOURCE -> design == null ? 0 : design.source + 1;
            case SIZE -> design == null ? 0 : design.size();
            case READY -> design != null && design.ready(inventory, card()) ? 1 : 0;
            default -> 0;
        });
        addDataSlots(values);
        int x = GuiFrame.inventoryX(WIDTH);
        for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, x + i % 9 * 18, GuiFrame.inventoryY(HEIGHT) + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, x + i * 18, GuiFrame.hotbarY(HEIGHT)));
        addSlot(new Slot(inv, Inventory.SLOT_OFFHAND, 14, GuiFrame.hotbarY(HEIGHT)));
        addSlot(new CardSlot());
        if (table != null && !chooseController(inv.selected) && !chooseController(Inventory.SLOT_OFFHAND)) {
            for (int i = 0; i < 36; i++) if (chooseController(i)) break;
        }
    }

    public ItemStack card() { return getSlot(CARD_SLOT).getItem(); }
    public boolean table() { return values.getInt(TABLE) != 0; }
    public int designSize() { return values.getInt(SIZE); }
    public int controllerSlot() { return values.getInt(SOURCE) - 1; }
    public boolean canWrite() { return values.getInt(READY) != 0; }

    private boolean chooseController(int slot) {
        if (!(slot >= 0 && slot < 36 || slot == Inventory.SLOT_OFFHAND)
                || !ConstructionDesign.controller(inventory.getItem(slot))) return false;
        design = new ConstructionDesign(slot, inventory, card());
        return true;
    }

    public int energy() { return values.getInt(ENERGY); }
    public int capacity() { return values.getInt(CAPACITY); }
    public int scanCost() { return values.getInt(COST); }
    public boolean busy() { return values.getInt(STATUS) != 0; }
    public boolean ownScan() { return values.getInt(STATUS) == 2; }
    public float progress() { return values.getInt(TICKS) / (float) Math.max(1, values.getInt(TOTAL)); }

    @Override public boolean stillValid(Player player) {
        return player == viewer && (scanner != null ? scanner.allowed(player)
                : table != null ? table.allowed(player)
                : viewer.level().isClientSide && viewer.distanceToSqr(Vec3.atCenterOf(pos)) <= 64);
    }

    private boolean active(Player player) {
        return player.containerMenu == this && stillValid(player);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!active(player)) return false;
        if (scanner != null) return switch (button) {
            case START -> scanner.start(player);
            case STOP -> scanner.cancel(player);
            default -> false;
        };
        if (table == null) return false;
        if (button >= SET_SIZE) return design != null && design.resize(button - SET_SIZE);
        if (button >= CONTROLLER) return chooseController(button - CONTROLLER);
        if (button != WRITE || design == null || !design.ready(inventory, card())) return false;
        design.write(card());
        getSlot(CARD_SLOT).setChanged();
        return true;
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

        @Override public ItemStack getItem() { return scanner != null ? scanner.menuCard() : table != null ? table.menuCard() : super.getItem(); }

        @Override public void set(ItemStack stack) {
            if (scanner == null && table == null) super.set(stack);
            else if (active(viewer)) {
                if (scanner != null) scanner.setMenuCard(viewer, stack);
                else table.setMenuCard(viewer, stack);
                setChanged();
            }
        }

        @Override public ItemStack remove(int amount) {
            if (scanner == null && table == null) return super.remove(amount);
            if (amount <= 0 || !active(viewer)) return ItemStack.EMPTY;
            var result = scanner != null ? scanner.take(viewer) : table.take(viewer);
            setChanged();
            return result;
        }

        @Override public void setChanged() {
            if (!active(viewer) || busy()) return;
            if (scanner != null) scanner.setChanged();
            if (table != null) {
                table.setChanged();
                if (design != null) design.select(getItem());
            }
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return active(viewer) && !busy() && stack.getItem() instanceof ConstructionBlueprintItem;
        }
        @Override public boolean mayPickup(Player player) { return active(player) && !busy(); }
        @Override public int getMaxStackSize() { return 1; }
    }
}
