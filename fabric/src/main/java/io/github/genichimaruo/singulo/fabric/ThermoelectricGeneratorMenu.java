package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Vanilla data slots carry every upstream gauge and its full precision to the Fabric client. */
public final class ThermoelectricGeneratorMenu extends AbstractContainerMenu {
    private final BlockPos pos;
    private final ThermoelectricGenerator source;
    private final SyncedInts data;

    ThermoelectricGeneratorMenu(int containerId, BlockPos pos, ThermoelectricGenerator source, SyncedInts data) {
        super(SinguloFabric.THERMOELECTRIC_MENU, containerId);
        this.pos = pos.immutable();
        this.source = source;
        this.data = data;
        addDataSlots(data);
    }

    static ThermoelectricGeneratorMenu client(int id, Inventory inventory, BlockPos pos) {
        return new ThermoelectricGeneratorMenu(id, pos, null, SyncedInts.client(ThermoelectricGenerator.COUNT));
    }

    public double rate() {
        double exact = data.getDouble(ThermoelectricGenerator.D_RATE);
        return exact != 0 ? exact : data.getInt(ThermoelectricGenerator.D_RATE_X100) / 100.0;
    }

    public int value(int index) { return data.getInt(index); }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player player) {
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64) return false;
        if (player.level().isClientSide) return true;
        if (!player.level().isLoaded(pos)) return false;
        BlockEntity current = player.level().getBlockEntity(pos);
        return current != null && current == source;
    }
}
