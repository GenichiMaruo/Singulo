package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Isolated RC1 DeviceMenu.Forge. The manual cassette rail follows the six port-accessible slots. */
public final class JetForgeMenu extends AbstractContainerMenu {
    public static MenuType<JetForgeMenu> type;
    public static final class Forge {
        public static final int PHASE = 0, ELAPSED = 1, TOTAL = 2, HOLD = 3, FORMED = 4, CORE = 5, COOLANT = 6, BUFFER_MFE = 7,
                CAPACITY_MFE = 8, INTAKE_MFE = 9, DEMAND_MFE = 10, BH = 11, SEED = 12, IGNITION_PCT = 13, IGNITION_SECS = 14,
                IGNITION_GFE = 15, BATCH = 16, PHASE_TICK = 17, IRRADIATE_FE = 18, FIRST_DURATION = 19,
                PAYMENT_FE = FIRST_DURATION + 6, COUNT = PAYMENT_FE + 1;
        /** 画面のボタン: 点火。 */
        public static final int BUTTON_IGNITE = 0;
        public static final int SLOT_CORE = 0, SLOT_OUT = 4, SLOT_EMPTY = 5, SLOT_CASSETTE = 6;
    }
    public static final int WIDTH = 212;
    public static final int HEIGHT = 206;
    /** 中身は幅200で設計してあり、枠の中央に置くために右へずらす量。 */
    public static final int CONTENT_X = (WIDTH - 200) / 2;
    public static final int INV_X = GuiFrame.inventoryX(WIDTH);
    public static final int INV_Y = GuiFrame.inventoryY(HEIGHT);
    public static final int HOTBAR_Y = GuiFrame.hotbarY(HEIGHT);

    public static int[][] slotPos() {
        return new int[][]{{CONTENT_X + 54, 84}, {CONTENT_X + 12, 30}, {CONTENT_X + 12, 50},
                {CONTENT_X + 12, 70}, {CONTENT_X + 160, 36}, {CONTENT_X + 160, 68},
                {GuiFrame.railSlotX(WIDTH), GuiFrame.railSlotY(GuiFrame.RAIL_UPGRADE)}};
    }

    private final JetForge machine;
    private final Player viewer;
    private final SyncedInts data;
    private static final int PLAYER = Forge.SLOT_CASSETTE + 1;

    static void register() {
        type = Registry.register(BuiltInRegistries.MENU, ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", "jet_forge"),
                new ExtendedScreenHandlerType<>((id, inv, pos) -> new JetForgeMenu(id, inv, null), BlockPos.STREAM_CODEC));
    }

    JetForgeMenu(int id, Inventory inventory, JetForge forge) {
        super(type, id);
        machine = forge;
        viewer = inventory.player;
        data = forge == null ? SyncedInts.client(Forge.COUNT) : SyncedInts.server(Forge.COUNT, forge::menuValue);
        var slots = forge == null ? new SimpleContainer(PLAYER) : forge.items;
        var at = slotPos();
        for (int i = 0; i < PLAYER; i++) {
            addSlot(new Slot(slots, i, at[i][0], at[i][1]) {
                private boolean locked() { return getContainerSlot() == Forge.SLOT_CORE && value(Forge.BH) == JetForge.IGNITING; }
                @Override public boolean mayPickup(Player player) { return !locked() && super.mayPickup(player); }
                @Override public boolean mayPlace(ItemStack stack) {
                    int index = getContainerSlot();
                    if (index == Forge.SLOT_CASSETTE) return stack.is(JetForge.cassette);
                    if (index == Forge.SLOT_CORE) return !locked() && JetForge.core(stack);
                    return index < Forge.SLOT_OUT && JetForge.feed(viewer.level(), stack);
                }
                @Override public int getMaxStackSize() {
                    return getContainerSlot() == Forge.SLOT_CORE || getContainerSlot() == Forge.SLOT_CASSETTE ? 1 : super.getMaxStackSize();
                }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, INV_X + col * 18, HOTBAR_Y));
        addDataSlots(data);
    }

    public int value(int index) { return data.getInt(index); }

    @Override public boolean stillValid(Player player) {
        if (player != viewer) return false;
        if (machine == null) return player.level().isClientSide;
        var pos = machine.getBlockPos();
        int reach = 8 + JetForgeLayout.W;
        return player.level() == machine.getLevel() && !machine.isRemoved() && player.level().hasChunkAt(pos)
                && player.level().getBlockEntity(pos) == machine
                && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= reach * reach;
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        return id == Forge.BUTTON_IGNITE && player instanceof ServerPlayer && player.containerMenu == this
                && machine != null && stillValid(player) && machine.ignite();
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (player.containerMenu != this || !stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        if (index < PLAYER) {
            if (!moveItemStackTo(stack, PLAYER, slots.size(), true)) return ItemStack.EMPTY;
        } else if (stack.is(JetForge.cassette)) {
            if (getSlot(Forge.SLOT_CASSETTE).hasItem()
                    || !moveItemStackTo(stack, Forge.SLOT_CASSETTE, PLAYER, false)) return ItemStack.EMPTY;
        } else if (JetForge.core(stack)) {
            if (getSlot(0).hasItem() || !getSlot(0).mayPlace(stack) || !moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
        } else if (!getSlot(1).mayPlace(stack) || !moveItemStackTo(stack, 1, Forge.SLOT_OUT, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }
}
