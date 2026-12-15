package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.Slot;

/** Sync intake, valve mask and original whole-mB/FE display without changing transport precision. */
public final class FluidPumpMenu extends AbstractContainerMenu {
    public static final int WIDTH = 212, HEIGHT = 206, CONTENT_X = (WIDTH - 200) / 2;
    static final int INTAKE = 0, CLOSED = 1, ACTIVE = 2, FLOW = 3, POWER = 5, COUNT = 7;
    private final BlockPos pos;
    private final FluidPump source;
    private final SyncedInts data;

    FluidPumpMenu(int id, Inventory inventory, BlockPos pos, FluidPump source, SyncedInts data) {
        super(SinguloFabric.FLUID_PUMP_MENU, id);
        this.pos = pos.immutable();
        this.source = source;
        this.data = data;
        int x = GuiFrame.inventoryX(WIDTH), y = GuiFrame.inventoryY(HEIGHT);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, row * 9 + col + 9, x + col * 18, y + row * 18));
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, x + col * 18, GuiFrame.hotbarY(HEIGHT)));
        }
        addDataSlots(data);
    }

    static FluidPumpMenu client(int id, Inventory inventory, BlockPos pos) {
        return new FluidPumpMenu(id, inventory, pos, null, SyncedInts.client(COUNT));
    }

    public Direction intake() { return Direction.from3DDataValue(data.getInt(INTAKE)); }
    public boolean open(Direction face) { return face != intake() && (data.getInt(CLOSED) & (1 << face.get3DDataValue())) == 0; }
    public boolean active() { return data.getInt(ACTIVE) != 0; }
    public long flowMb() { return readLong(FLOW); }
    public long powerFe() { return readLong(POWER); }
    private long readLong(int lo) { return Integer.toUnsignedLong(data.getInt(lo)) | ((long) data.getInt(lo + 1) << 32); }

    @Override public boolean stillValid(Player player) {
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64
                && (player.level().isClientSide || source != null && !source.isRemoved()
                && player.level() == source.getLevel() && player.level().isLoaded(pos)
                && player.level().getBlockEntity(pos) == source);
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (id < 0 || id >= 6 || player.level().isClientSide || player.containerMenu != this || !stillValid(player)) return false;
        Direction face = Direction.from3DDataValue(id);
        return source.setOpen(face, !source.open(face));
    }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
