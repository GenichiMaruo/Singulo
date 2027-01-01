package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.energy.EnergyText;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import team.reborn.energy.api.EnergyStorage;

final class HydrogenFuelCell extends BlockEntity implements MachinePorts {
    static final int CAPACITY = 50_000, OUTPUT = 240, EXPORT = 2_000;
    static final long MB = FluidConstants.BUCKET / 1_000;
    // Two hydrogen droplets yield 16/135 FE (4.8 FE per mB). Keep this
    // rational balance exact across small deliveries, headroom and restarts.
    private static final int UNITS_PER_FE = 135, UNITS_PER_PAIR = 16;
    private final MachineTank hydrogen = new MachineTank(this, this::setChanged, 16_000 * MB,
            FluidVariant.of(SinguloFabric.HYDROGEN), true);
    private final MachineTank oxygen = new MachineTank(this, this::setChanged, 8_000 * MB,
            FluidVariant.of(SinguloFabric.OXYGEN), true);
    private final Storage<FluidVariant> fluids = new CombinedStorage<>(List.of(hydrogen, oxygen));
    private final MachineEnergy energy = new MachineEnergy(this, () -> CAPACITY, 0, EXPORT);
    private int fraction, rate;
    private boolean standby;

    HydrogenFuelCell(BlockPos pos, BlockState state) {
        super(SinguloFabric.FUEL_CELL_ENTITY, pos, state);
    }

    @Override public EnergyStorage energyPort(Direction face) { return energy; }
    @Override public Storage<FluidVariant> fluidPort(Direction face) { return face == null ? null : fluids; }

    Storage<FluidVariant> fluids() { return fluids; }
    EnergyStorage energy() { return energy; }

    static void tick(Level level, BlockPos pos, BlockState state, HydrogenFuelCell cell) {
        cell.generate();
        EnergyTransfer.pushToNeighbors(level, pos, cell.energy, EXPORT);
        boolean active = cell.rate > 0;
        if (state.getValue(BlockStateProperties.LIT) != active) {
            level.setBlock(pos, state.setValue(BlockStateProperties.LIT, active), Block.UPDATE_ALL);
        }
    }

    private void generate() {
        rate = 0;
        boolean idle = standby ? energy.stored() >= 37_500 : energy.stored() >= 49_000;
        if (standby != idle) {
            standby = idle;
            setChanged();
        }
        if (standby) return;
        long available = Math.min(hydrogen.getAmount() / 2, oxygen.getAmount());
        long headroom = (CAPACITY - energy.stored()) * UNITS_PER_FE - fraction;
        long pairs = Math.min(available, Math.min(headroom, OUTPUT * UNITS_PER_FE) / UNITS_PER_PAIR);
        if (pairs <= 0) return;
        int generated = (int) pairs * UNITS_PER_PAIR;
        int total = fraction + generated;
        try (var tx = Transaction.openOuter()) {
            if (!hydrogen.consume(hydrogen.accepted, 2 * pairs, tx)
                    || !oxygen.consume(oxygen.accepted, pairs, tx)) return;
            energy.generate(total / UNITS_PER_FE, tx);
            tx.commit();
        }
        rate = generated;
        fraction = total % UNITS_PER_FE;
    }

    void showStatus(ServerPlayer player) {
        var status = standby ? Component.translatable("message.singulo.fuel_cell.standby")
                : Component.translatable("gui.singulo.energy_rate", EnergyText.of((double) rate / UNITS_PER_FE));
        player.displayClientMessage(Component.translatable("message.singulo.fuel_cell.status",
                hydrogen.getAmount() / MB, hydrogen.getCapacity() / MB, oxygen.getAmount() / MB, oxygen.getCapacity() / MB,
                energy.stored(), CAPACITY, status), true);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registry) {
        super.saveAdditional(tag, registry);
        tag.putInt("energy", energy.stored());
        tag.putLong("hydrogen_droplets", hydrogen.getAmount());
        tag.putLong("oxygen_droplets", oxygen.getAmount());
        tag.putInt("generation_fraction_units", fraction);
        tag.putBoolean("standby", standby);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registry) {
        super.loadAdditional(tag, registry);
        energy.restore(tag.getInt("energy"), CAPACITY);
        hydrogen.restore(tag.getLong("hydrogen_droplets"));
        oxygen.restore(tag.getLong("oxygen_droplets"));
        fraction = energy.stored() < CAPACITY ? Math.clamp(tag.getInt("generation_fraction_units"), 0, UNITS_PER_FE - 1) : 0;
        standby = tag.getBoolean("standby");
        rate = 0;
    }
}
