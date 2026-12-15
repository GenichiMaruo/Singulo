package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.energy.EnergyText;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.minecraft.core.BlockPos;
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
import team.reborn.energy.api.base.SimpleEnergyStorage;

final class HydrogenFuelCell extends BlockEntity {
    static final int CAPACITY = 50_000, OUTPUT = 240, EXPORT = 2_000;
    static final long MB = FluidConstants.BUCKET / 1_000;
    // Two hydrogen droplets yield 16/135 FE (4.8 FE per mB). Keep this
    // rational balance exact across small deliveries, headroom and restarts.
    private static final int UNITS_PER_FE = 135, UNITS_PER_PAIR = 16;
    private final Tank hydrogen = new Tank(FluidVariant.of(SinguloFabric.HYDROGEN), 16_000 * MB);
    private final Tank oxygen = new Tank(FluidVariant.of(SinguloFabric.OXYGEN), 8_000 * MB);
    private final Storage<FluidVariant> fluids = new CombinedStorage<>(List.of(hydrogen, oxygen));
    private final SimpleEnergyStorage energy = new SimpleEnergyStorage(CAPACITY, 0, EXPORT) {
        @Override protected void onFinalCommit() { setChanged(); }
    };
    private int fraction, rate;
    private boolean standby;

    HydrogenFuelCell(BlockPos pos, BlockState state) {
        super(SinguloFabric.FUEL_CELL_ENTITY, pos, state);
    }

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
        boolean idle = standby ? energy.amount >= 37_500 : energy.amount >= 49_000;
        if (standby != idle) {
            standby = idle;
            setChanged();
        }
        if (standby) return;
        long available = Math.min(hydrogen.amount / 2, oxygen.amount);
        long headroom = (CAPACITY - energy.amount) * UNITS_PER_FE - fraction;
        long pairs = Math.min(available, Math.min(headroom, OUTPUT * UNITS_PER_FE) / UNITS_PER_PAIR);
        if (pairs <= 0) return;
        hydrogen.consume(2 * pairs);
        oxygen.consume(pairs);
        rate = (int) pairs * UNITS_PER_PAIR;
        int total = fraction + rate;
        energy.amount += total / UNITS_PER_FE;
        fraction = total % UNITS_PER_FE;
        setChanged();
    }

    void showStatus(ServerPlayer player) {
        var status = standby ? Component.translatable("message.singulo.fuel_cell.standby")
                : Component.translatable("gui.singulo.energy_rate", EnergyText.of((double) rate / UNITS_PER_FE));
        player.displayClientMessage(Component.translatable("message.singulo.fuel_cell.status",
                hydrogen.amount / MB, hydrogen.capacity / MB, oxygen.amount / MB, oxygen.capacity / MB,
                energy.amount, CAPACITY, status), true);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registry) {
        super.saveAdditional(tag, registry);
        tag.putInt("energy", (int) energy.amount);
        tag.putLong("hydrogen_droplets", hydrogen.amount);
        tag.putLong("oxygen_droplets", oxygen.amount);
        tag.putInt("generation_fraction_units", fraction);
        tag.putBoolean("standby", standby);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registry) {
        super.loadAdditional(tag, registry);
        energy.amount = Math.clamp(tag.getInt("energy"), 0, CAPACITY);
        hydrogen.restore(tag.getLong("hydrogen_droplets"));
        oxygen.restore(tag.getLong("oxygen_droplets"));
        fraction = energy.amount < CAPACITY ? Math.clamp(tag.getInt("generation_fraction_units"), 0, UNITS_PER_FE - 1) : 0;
        standby = tag.getBoolean("standby");
        rate = 0;
    }

    private final class Tank extends SingleFluidStorage {
        private final FluidVariant gas;
        private final long capacity;
        Tank(FluidVariant gas, long capacity) {
            this.gas = gas;
            this.capacity = capacity;
        }
        @Override protected long getCapacity(FluidVariant variant) { return capacity; }
        @Override protected boolean canInsert(FluidVariant variant) { return gas.equals(variant); }
        @Override protected boolean canExtract(FluidVariant variant) { return false; }
        @Override public boolean supportsExtraction() { return false; }
        @Override protected void onFinalCommit() { setChanged(); }

        void restore(long stored) {
            amount = Math.clamp(stored, 0, capacity);
            variant = amount == 0 ? FluidVariant.blank() : gas;
        }

        void consume(long droplets) { restore(amount - droplets); }
    }
}
