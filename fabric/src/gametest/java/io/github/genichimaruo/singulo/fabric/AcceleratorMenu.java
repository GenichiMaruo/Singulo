package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.GuiFrame;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Isolated wire type: the ordinary machine payload requires a registered ProcessingStation. */
public final class AcceleratorMenu extends AbstractContainerMenu {
    public static MenuType<AcceleratorMenu> type, compactorType;
    static final int WORDS = 24, PLAYER_START = 6;
    public static final int UPGRADE = Accelerator.UPGRADE, BUFFER = Accelerator.BUFFER;

    public int upgradeIndex() { return compactor() ? DegenerateCompactor.UPGRADE : UPGRADE; }
    public int bufferIndex() { return compactor() ? DegenerateCompactor.BUFFER : BUFFER; }
    public double liningFactor() { return DegenerateCompactor.liningFactor(value(15)); }

    public ItemStack hint(int index) {
        return new ItemStack(index == upgradeIndex() ? Accelerator.upgrade : SinguloFabric.CAPACITY_UPGRADE_1);
    }

    private final SyncedInts data;
    private final BlockPos pos;

    static void register() {
        type = Registry.register(BuiltInRegistries.MENU,
                ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", "accelerator"),
                new ExtendedScreenHandlerType<>(AcceleratorMenu::client, BlockPos.STREAM_CODEC));
    }

    static void registerCompactor() {
        compactorType = Registry.register(BuiltInRegistries.MENU,
                ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", "degenerate_compactor"),
                new ExtendedScreenHandlerType<>(AcceleratorMenu::compactorClient, BlockPos.STREAM_CODEC));
    }

    public boolean compactor() { return getType() == compactorType; }

    private static AcceleratorMenu compactorClient(int id, Inventory inventory, BlockPos pos) {
        return new AcceleratorMenu(id, inventory.player, null, pos, compactorType);
    }

    static AcceleratorMenu forCompactor(int id, Player player, DegenerateCompactor machine) {
        var menu = new AcceleratorMenu(id, player, machine, machine.getBlockPos(), compactorType);
        return menu.stillValid(player) ? menu : null;
    }

    static InteractionResult open(Level world, BlockPos part, Player player) {
        if (player instanceof ServerPlayer server) {
            var a = controller(world, part);
            if (a == null) return InteractionResult.PASS;
            server.openMenu(a);
        }
        return InteractionResult.sidedSuccess(world.isClientSide);
    }

    public int value(int word) { return data.getInt(word); }

    private static AcceleratorMenu client(int id, Inventory inventory, BlockPos pos) {
        return new AcceleratorMenu(id, inventory.player, null, pos, type);
    }

    private static final int REACH = 8 + Accelerator.MAX + 2;
    private static final int COMPACTOR_REACH = 8 + 5 + 1; // Blueprints.menuReach
    private final BlockEntity machine;
    private final int playerStart;
    private final Player viewer;

    private static AcceleratorPort.Host controller(Level level, BlockPos part) {
        if (!level.hasChunkAt(part)) return null;
        var be = level.getBlockEntity(part);
        var target = be instanceof AcceleratorPort port ? port.owner() : be;
        return target instanceof AcceleratorPort.Host c ? c : null;
    }

    static AcceleratorMenu at(int id, Player player, BlockPos part) {
        var a = controller(player.level(), part);
        if (a instanceof DegenerateCompactor c) return forCompactor(id, player, c);
        if (!(a instanceof Accelerator accelerator)) return null;
        var menu = new AcceleratorMenu(id, player, accelerator, accelerator.getBlockPos(), type);
        return menu.stillValid(player) ? menu : null;
    }

    private AcceleratorMenu(int id, Player player, BlockEntity be, BlockPos pos, MenuType<AcceleratorMenu> kind) {
        super(kind, id);
        machine = be;
        viewer = player;
        this.pos = pos;
        if (compactor()) {
            var c = (DegenerateCompactor) be;
            data = c == null ? SyncedInts.client(WORDS) : SyncedInts.server(WORDS, c::menuValue);
            var process = c == null ? new SimpleContainer(DegenerateCompactor.BUFFER + 1) : c.slots;
            for (int i = 0; i < 4; i++)
                addSlot(new Slot(process, i, 60 + 18 * (i % 2), 35 + 18 * (i / 2)));
            addSlot(new Slot(process, 4, 128, 44) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            });
            upgradeSlots(process);
        } else {
            var a = (Accelerator) be;
            data = a == null ? SyncedInts.client(WORDS) : SyncedInts.server(WORDS, a::menuValue);
            acceleratorSlots(a == null ? new SimpleContainer(PLAYER_START) : a.slots);
        }
        addDataSlots(data);
        playerStart = slots.size();
        playerSlots(player);
    }

    private void acceleratorSlots(SimpleContainer process) {
        // MachineLayout: one tank, two inputs and two vertically stacked products (176 x 184).
        for (int i = 0; i < 2; i++) addSlot(new Slot(process, i, 60 + 18 * i, 44));
        for (int i = 0; i < 2; i++) addSlot(new Slot(process, 2 + i, 128, 35 + 18 * i) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        upgradeSlots(process);
    }

    private void upgradeSlots(SimpleContainer process) {
        int rail = GuiFrame.railSlotX(176);
        addSlot(new Slot(process, upgradeIndex(), rail, GuiFrame.railSlotY(GuiFrame.RAIL_UPGRADE)) {
            @Override public boolean mayPlace(ItemStack stack) { return Accelerator.acceptsUpgrade(stack); }
            @Override public int getMaxStackSize() { return 1; }
        });
        addSlot(new Slot(process, bufferIndex(), rail, GuiFrame.railSlotY(GuiFrame.RAIL_AUTOMATION)) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(SinguloFabric.CAPACITY_UPGRADE_1); }
            @Override public int getMaxStackSize() { return 1; }
        });
    }

    private void playerSlots(Player player) {
        var inventory = player.getInventory();
        int x = GuiFrame.inventoryX(176), y = GuiFrame.inventoryY(184);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col + row * 9 + 9, x + col * 18, y + row * 18));
        for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, col, x + col * 18, GuiFrame.hotbarY(184)));
    }

    @Override public boolean stillValid(Player player) {
        if (machine == null) return player == viewer && player.level().isClientSide;
        var level = player.level();
        int reach = compactor() ? COMPACTOR_REACH : REACH;
        return player == viewer && level == machine.getLevel() && !machine.isRemoved()
                && level.hasChunkAt(pos) && level.getBlockEntity(pos) == machine
                && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= reach * reach;
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (machine == null || id != ProcessingMachineMenu.TOGGLE_POWER || player.containerMenu != this || !stillValid(player)) return false;
        if (machine instanceof DegenerateCompactor c) c.togglePower();
        else ((Accelerator) machine).togglePower();
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (player.containerMenu != this || !stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        if (index < playerStart) {
            if (!moveItemStackTo(stack, playerStart, slots.size(), true)) return ItemStack.EMPTY;
        } else if (Accelerator.acceptsUpgrade(stack)) {
            int target = upgradeIndex();
            if (getSlot(target).hasItem() || !moveItemStackTo(stack, target, target + 1, false)) return ItemStack.EMPTY;
        } else {
            int target = bufferIndex();
            boolean equipped = stack.is(SinguloFabric.CAPACITY_UPGRADE_1) && !getSlot(target).hasItem()
                    && moveItemStackTo(stack, target, target + 1, false);
            if (!equipped && !moveItemStackTo(stack, 0, compactor() ? 4 : 2, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }
}
