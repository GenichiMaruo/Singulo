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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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
    private long meltPerTick;

    ThermoelectricGenerator(BlockPos position, BlockState state) {
        super(SinguloFabric.GENERATOR_ENTITY, position, state);
    }

    EnergyStorage energy() { return energy; }

    static void tick(Level level, BlockPos pos, BlockState state, ThermoelectricGenerator generator) {
        // Recheck the winning sources before consuming a coolant, even between regular scans.
        if (!generator.scanned || level.getGameTime() % SCAN_INTERVAL == 0
                || generator.meltProgress + generator.meltPerTick >= MELT_THRESHOLD) {
            generator.scan(level, pos);
        }
        if (generator.rate > 0) {
            generator.generate();
            generator.melt(level);
        }
        EnergyTransfer.pushToNeighbors(level, pos, generator.energy, PUSH_PER_FACE);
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
        boolean campfire = false, water = false;
        for (Direction face : Direction.values()) {
            BlockPos relative = pos.relative(face);
            if (!level.isLoaded(relative)) continue;
            BlockState state = level.getBlockState(relative);
            var warmer = ThermalData.INSTANCE.hot(state);
            if (warmer != null && warmer.temperature() > bestHot) {
                bestHot = warmer.temperature();
                campfire = (state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE))
                        && state.getValue(BlockStateProperties.LIT);
            }
            var cooler = ThermalData.INSTANCE.cold(state);
            if (cooler != null && cooler.temperature() < bestCold) {
                bestCold = cooler.temperature();
                bestTolerance = cooler.tolerance();
                bestColdPos = relative;
                water = state.is(Blocks.WATER);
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
        boolean ultraWarm = level.dimensionType().ultraWarm();
        int delta = hot > 0 && coldPos != null ? Math.clamp((long) hot - cold, 0, Integer.MAX_VALUE) : 0;
        // RC1 limits the effective difference only for the selected lit campfire and water source.
        // Keep actual temperatures in the menu and any prior wear on the same cold block.
        if (campfire && water && !ultraWarm && tolerance > 0 && delta > tolerance) delta = tolerance;
        rate = delta * DEFAULT_COEFFICIENT;
        meltPerTick = rate > 0 ? Math.max(0L, (long) delta - tolerance) * (ultraWarm ? 2 : 1) : 0;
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
        if (coldPos == null || meltPerTick <= 0 || !level.isLoaded(coldPos)) return;
        meltProgress += meltPerTick;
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
            case D_MELTING -> meltPerTick > 0 ? 1 : 0;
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
