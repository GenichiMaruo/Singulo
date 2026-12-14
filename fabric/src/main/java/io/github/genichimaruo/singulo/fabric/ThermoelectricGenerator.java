package io.github.genichimaruo.singulo.fabric;

import java.util.Locale;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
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

final class ThermoelectricGenerator extends BlockEntity {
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
        for (Direction face : Direction.values()) {
            if (energy.amount <= 0) return;
            BlockPos neighbor = pos.relative(face);
            if (!level.isLoaded(neighbor)) continue;
            var target = EnergyStorage.SIDED.find(level, neighbor, face.getOpposite());
            if (target == null || target == energy || !target.supportsInsertion()) continue;
            try (Transaction transaction = Transaction.openOuter()) {
                long accepted = target.insert(Math.min(energy.amount, PUSH_PER_FACE), transaction);
                if (accepted > 0 && energy.extract(accepted, transaction) == accepted) transaction.commit();
            }
        }
    }

    Component status() {
        var power = Component.literal(String.format(Locale.ROOT, "%.1f FE/t · %d/%d FE", rate, energy.amount, energy.capacity));
        if (hot <= 0 || coldPos == null) {
            return Component.translatable("gui.singulo.thermo.none").append(" · ").append(power);
        }
        return Component.translatable("gui.singulo.thermo.hot", hot).append(" · ")
                .append(Component.translatable("gui.singulo.thermo.cold", cold)).append(" · ").append(power);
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
