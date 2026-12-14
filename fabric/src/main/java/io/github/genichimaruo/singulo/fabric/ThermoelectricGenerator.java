package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

public final class ThermoelectricGenerator extends BlockEntity implements ExtendedScreenHandlerFactory<BlockPos> {
    public static final int D_HOT = 0, D_COLD = 1, D_RATE_X100 = 2, D_ENERGY = 3, D_CAPACITY = 4, D_TOLERANCE = 5,
            D_MELTING = 6, D_FLUID = 7, D_RATE_WHOLE = 8, D_RATE = 9, COUNT = 11;

    static final int CAPACITY = 20_000;
    private static final int PUSH_PER_FACE = 2_000;
    private static final int SCAN_INTERVAL = 10;
    private static final int MELT_THRESHOLD = 120_000;
    private static final double DEFAULT_COEFFICIENT = 0.10;

    private final SimpleEnergyStorage energy = new SimpleEnergyStorage(CAPACITY, 0, PUSH_PER_FACE) {
        @Override protected void onFinalCommit() { setChanged(); }
    };
    private boolean scanned;
    private int hot, cold, tolerance;
    private BlockPos coldPos;
    private double rate, fraction, meltProgress;

    ThermoelectricGenerator(BlockPos position, BlockState state) {
        super(SinguloFabric.GENERATOR_ENTITY, position, state);
    }

    EnergyStorage energy() { return energy; }

    static void tick(Level level, BlockPos pos, BlockState state, ThermoelectricGenerator generator) {
        if (!generator.scanned || level.getGameTime() % SCAN_INTERVAL == 0) generator.scan(level, pos);
        if (generator.rate > 0) {
            generator.generate();
            generator.melt(level);
        }
        generator.push(level, pos);
        boolean active = generator.rate > 0;
        if (state.getValue(ThermoelectricBlock.LIT) != active) {
            level.setBlock(pos, state.setValue(ThermoelectricBlock.LIT, active), Block.UPDATE_ALL);
        }
    }

    private void scan(Level level, BlockPos pos) {
        scanned = true;
        int bestHot = 0;
        int bestCold = Integer.MAX_VALUE;
        int bestTolerance = 0;
        BlockPos bestColdPos = null;
        for (Direction face : Direction.values()) {
            BlockPos relative = pos.relative(face);
            if (!level.isLoaded(relative)) continue;
            BlockState state = level.getBlockState(relative);
            var warmer = ThermalData.INSTANCE.hot(state);
            if (warmer != null) bestHot = Math.max(bestHot, warmer.temperature());
            var cooler = ThermalData.INSTANCE.cold(state);
            if (cooler != null && cooler.temperature() < bestCold) {
                bestCold = cooler.temperature();
                bestTolerance = cooler.tolerance();
                bestColdPos = relative;
            }
        }
        if (bestColdPos == null || !bestColdPos.equals(coldPos)) {
            if (meltProgress != 0 || coldPos != null || bestColdPos != null) setChanged();
            meltProgress = 0;
        }
        coldPos = bestColdPos;
        hot = bestHot;
        cold = coldPos == null ? 0 : bestCold;
        tolerance = bestTolerance;
        rate = delta() * DEFAULT_COEFFICIENT;
    }

    private int delta() {
        return hot > 0 && coldPos != null ? Math.clamp((long) hot - cold, 0, Integer.MAX_VALUE) : 0;
    }

    private void generate() {
        if (energy.amount >= energy.capacity) return;
        double pending = rate + fraction;
        long whole = (long) pending;
        energy.amount += Math.min(whole, energy.capacity - energy.amount);
        fraction = pending - whole;
        setChanged();
    }

    private void melt(Level level) {
        if (coldPos == null || !level.isLoaded(coldPos)) return;
        long excess = (long) delta() - tolerance;
        if (excess <= 0) return;
        meltProgress += excess * (level.dimensionType().ultraWarm() ? 2.0 : 1.0);
        setChanged();
        if (meltProgress < MELT_THRESHOLD) return;
        meltProgress = 0;
        var cooler = ThermalData.INSTANCE.cold(level.getBlockState(coldPos));
        if (cooler != null) {
            Block next = cooler.becomes();
            if (next == Blocks.WATER && level.dimensionType().ultraWarm()) next = Blocks.AIR;
            level.setBlock(coldPos, next.defaultBlockState(), Block.UPDATE_ALL);
        }
        scan(level, worldPosition);
    }

    private void push(Level level, BlockPos pos) {
        java.util.List<EnergyStorage> pumps = null;
        for (Direction face : Direction.values()) {
            if (energy.amount <= 0) return;
            BlockPos neighbor = pos.relative(face);
            if (!level.isLoaded(neighbor)) continue;
            var target = EnergyStorage.SIDED.find(level, neighbor, face.getOpposite());
            if (target instanceof FluidPump.PowerInput) {
                if (pumps == null) pumps = new java.util.ArrayList<>();
                pumps.add(target);
            } else {
                EnergyTransfer.move(energy, target, PUSH_PER_FACE);
            }
        }
        if (pumps != null) for (EnergyStorage pump : pumps) {
            if (energy.amount <= 0) break;
            EnergyTransfer.move(energy, pump, PUSH_PER_FACE);
        }
    }

    SyncedInts syncData() {
        return SyncedInts.server(COUNT, i -> switch (i) {
            case D_HOT -> hot;
            case D_COLD -> cold;
            case D_RATE_X100 -> Math.clamp(Math.round(rate * 100), 0, Integer.MAX_VALUE);
            case D_RATE_WHOLE -> (int) rate;
            case D_RATE, D_RATE + 1 -> SyncedInts.doubleWord(rate, i - D_RATE);
            case D_ENERGY -> Math.toIntExact(energy.amount);
            case D_CAPACITY -> CAPACITY;
            case D_TOLERANCE -> tolerance;
            case D_MELTING -> coldPos != null && delta() > tolerance ? 1 : 0;
            case D_FLUID -> -1;
            default -> 0;
        });
    }

    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }

    @Override public BlockPos getScreenOpeningData(ServerPlayer player) { return worldPosition; }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new ThermoelectricGeneratorMenu(id, worldPosition, this, syncData());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", Math.toIntExact(energy.amount));
        if (fraction > 0) tag.putDouble("generation_fraction", fraction);
        tag.putDouble("melt", meltProgress);
        if (coldPos != null) tag.putLong("fabric_cold_source", coldPos.asLong());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.amount = Math.clamp(tag.getInt("energy"), 0, CAPACITY);
        double savedFraction = tag.getDouble("generation_fraction");
        fraction = savedFraction > 0 && savedFraction < 1 ? savedFraction : 0;
        double savedMelt = tag.getDouble("melt");
        meltProgress = savedMelt > 0 && savedMelt < MELT_THRESHOLD ? savedMelt : 0;
        coldPos = tag.contains("fabric_cold_source") ? BlockPos.of(tag.getLong("fabric_cold_source")) : null;
        scanned = false;
    }
}
