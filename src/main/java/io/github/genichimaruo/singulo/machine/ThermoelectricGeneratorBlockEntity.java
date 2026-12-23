package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.data.ThermalData;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 熱電発電機（ゼーベック効果）。隣の最も熱いブロックと最も冷たいブロックの温度差 ΔT から
 * P = thermoelectricCoefficient × ΔT FE/t を出す。
 * 焚き火と水源の組み合わせは、超高温のディメンションを除き、水を維持できる温度差まで出力を絞る。
 * ΔT が低温源の「維持できる温度差」を超えると、超えた分に比例した速さで低温源が溶けて劣化する。
 */
public class ThermoelectricGeneratorBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements MenuProvider, AbstractMachineBlock.MenuOpener,
        GeneratorInfo, MachineReport.Source {
    /** 維持できる温度差を 1 K 超えたまま、低温源が1段階劣化するまでの tick 数。100 K 超過なら約1分。 */
    static final double MELT_THRESHOLD = 120_000;
    static final int SCAN_INTERVAL = 10;
    static final int PUSH_PER_TICK = 2_000;

    public static final int D_HOT = 0, D_COLD = 1, D_RATE_X100 = 2, D_ENERGY = 3, D_CAPACITY = 4, D_TOLERANCE = 5,
            D_MELTING = 6, D_FLUID = 7, D_RATE_WHOLE = 8, D_RATE = 9, D_REGULATED = 11, D_MELT_SECONDS = 12,
            D_KILN_RISK = 13, COUNT = 14;

    private final SinguloEnergyStorage energy = new SinguloEnergyStorage(20_000, 0, PUSH_PER_TICK, this::setChanged);
    private int hot;
    private int cold;
    private int tolerance;
    @Nullable
    private BlockPos coldPos;
    private double rate;
    private boolean regulated;
    private boolean kilnRisk;
    private double meltPerTick;
    private double meltProgress;

    public ThermoelectricGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.THERMOELECTRIC_GENERATOR.get(), pos, state);
    }

    public SinguloEnergyStorage energy() {
        return energy;
    }

    /** 装置の様子の報告（0.21.0。画面のヘッダーと同じ）。 */
    @Override
    public MachineReport report() {
        boolean noSource = hot <= 0 || cold <= 0;
        boolean melting = meltPerTick > 0;
        MachineReport.State state = noSource || melting || kilnRisk ? MachineReport.State.WARN
                : rate > 0 ? MachineReport.State.RUN : MachineReport.State.IDLE;
        var label = kilnRisk ? Component.translatable("gui.singulo.thermo.kiln_risk")
                : noSource ? Component.translatable("gui.singulo.thermo.none")
                : melting ? Component.translatable("gui.singulo.thermo.melting", tolerance)
                : Component.translatable(rate > 0 ? "gui.singulo.status.running" : "gui.singulo.status.idle");
        return new MachineReport(state, label, coldDetails(regulated, tolerance, meltSeconds(), kilnRisk), 0, 0,
                energy.getEnergyStored(), energy.getMaxEnergyStored(), 0,
                (int) Math.round(rate), net.minecraft.world.item.ItemStack.EMPTY, 0, java.util.List.of(), 0);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ThermoelectricGeneratorBlockEntity be) {
        be.tick(level, pos, state);
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        // 走査の合間に熱源が外れた場合は、低温源を変化させる前に判定し直す。
        if (level.getGameTime() % SCAN_INTERVAL == 0 || meltProgress + meltPerTick >= MELT_THRESHOLD) {
            scan(level, pos);
        }
        boolean active = rate > 0;
        if (active) {
            energy.generateRate(rate);
            melt(level);
        }
        energy.pushToNeighbors(level, pos, energy.exportLimit());
        if (state.getValue(AbstractMachineBlock.LIT) != active) {
            level.setBlock(pos, state.setValue(AbstractMachineBlock.LIT, active), Block.UPDATE_ALL);
        }
    }

    private void scan(Level level, BlockPos pos) {
        int bestHot = 0;
        int bestCold = Integer.MAX_VALUE;
        int bestTolerance = 0;
        boolean campfire = false;
        boolean water = false;
        int kilnHeat = 0;
        BlockPos bestColdPos = null;
        for (Direction dir : Direction.values()) {
            BlockPos p = pos.relative(dir);
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            // 稼働前にも危険を知らせる。仮の温度は発電・蒸発の計算に使わない。
            if (s.is(SinguloBlocks.MACHINES.get(MachineType.KILN).get())) {
                ThermalData.Hot lit = ThermalData.INSTANCE.hot(s.setValue(AbstractMachineBlock.LIT, true));
                if (lit != null) kilnHeat = lit.temperature();
            }
            ThermalData.Hot h = ThermalData.INSTANCE.hot(s);
            if (h != null && h.temperature() > bestHot) {
                bestHot = h.temperature();
                campfire = (s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)) && s.getValue(BlockStateProperties.LIT);
            }
            ThermalData.Cold c = ThermalData.INSTANCE.cold(s);
            if (c != null && c.temperature() < bestCold) {
                bestCold = c.temperature();
                bestTolerance = c.tolerance();
                bestColdPos = p;
                water = s.is(Blocks.WATER);
            }
        }
        if (bestColdPos == null || !bestColdPos.equals(coldPos)) {
            meltProgress = 0;
        }
        hot = bestHot;
        cold = bestColdPos == null ? 0 : bestCold;
        tolerance = bestTolerance;
        coldPos = bestColdPos;
        // 採用された組み合わせだけを制御する。溶岩などに焚き火を添えても水の消耗は防げない。
        boolean ultraWarm = level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, pos);
        int delta = hot > 0 && coldPos != null ? Math.max(0, hot - cold) : 0;
        kilnRisk = water && kilnHeat >= hot && kilnHeat - cold > tolerance;
        regulated = campfire && water && !ultraWarm && tolerance > 0 && delta > tolerance;
        if (regulated) {
            delta = tolerance;
        }
        rate = energy.prepareGeneration(delta * ServerConfig.THERMOELECTRIC_COEFFICIENT.get() * ServerConfig.GENERATOR_OUTPUT_MULTIPLIER.get());
        meltPerTick = rate > 0 ? Math.max(0.0, (double) delta - tolerance) * (ultraWarm ? 2.0 : 1.0) : 0;
    }

    private int meltSeconds() {
        return meltPerTick > 0 ? (int) Math.ceil((MELT_THRESHOLD - meltProgress) / (20 * meltPerTick)) : 0;
    }

    /** 低温側ツールチップと工場モニターで同じ説明を使う。 */
    public static List<Component> coldDetails(boolean regulated, int tolerance, int seconds, boolean kilnRisk) {
        List<Component> details = new ArrayList<>();
        if (kilnRisk) details.add(Component.translatable("gui.singulo.thermo.kiln_tip"));
        if (regulated) details.add(Component.translatable("gui.singulo.thermo.regulated", tolerance));
        if (seconds > 0) details.add(Component.translatable("gui.singulo.thermo.remaining", seconds));
        return details;
    }

    private void melt(Level level) {
        if (coldPos == null || meltPerTick <= 0 || !level.isLoaded(coldPos)) {
            return;
        }
        meltProgress += meltPerTick;
        if (energy.getEnergyStored() >= energy.getMaxEnergyStored()) {
            setChanged(); // 満充電で発電量が増えなくても低温源は消耗する。
        }
        if (meltProgress < MELT_THRESHOLD) {
            return;
        }
        meltProgress = 0;
        ThermalData.Cold c = ThermalData.INSTANCE.cold(level.getBlockState(coldPos));
        if (c != null) {
            Block next = c.becomes();
            if (next == Blocks.WATER && level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, worldPosition)) {
                next = Blocks.AIR;
            }
            level.setBlock(coldPos, next.defaultBlockState(), Block.UPDATE_ALL);
        }
        scan(level, worldPosition);
    }

    // ------------------------------------------------------------------ GUI・保存

    @Override
    public SyncedInts syncData() {
        return SyncedInts.server(COUNT, i -> switch (i) {
            case D_HOT -> hot;
            case D_COLD -> cold;
            case D_RATE_X100 -> Math.clamp(Math.round(rate * 100), 0, Integer.MAX_VALUE);
            case D_RATE_WHOLE -> (int) rate;
            case D_RATE, D_RATE + 1 -> SyncedInts.doubleWord(rate, i - D_RATE);
            case D_ENERGY -> energy.getEnergyStored();
            case D_CAPACITY -> energy.getMaxEnergyStored();
            case D_TOLERANCE -> tolerance;
            case D_MELTING -> meltPerTick > 0 ? 1 : 0;
            case D_REGULATED -> regulated ? 1 : 0;
            case D_MELT_SECONDS -> meltSeconds();
            case D_KILN_RISK -> kilnRisk ? 1 : 0;
            case D_FLUID -> -1;
            default -> 0;
        });
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new ThermoelectricGeneratorMenu(containerId, worldPosition, syncData());
    }

    @Override
    public void openMenu(ServerPlayer player) {
        player.openMenu(this, worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        energy.saveGeneration(tag);
        tag.putDouble("melt", meltProgress);
        if (meltProgress > 0 && coldPos != null) {
            tag.putLong("meltSource", coldPos.asLong());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.loadGeneration(tag);
        meltProgress = tag.getDoubleOr("melt", 0.0D);
        // 初回走査で同じ低温源の残り時間をリセットしない。
        BlockPos source = tag.contains("meltSource") ? BlockPos.of(tag.getLongOr("meltSource", 0L)) : null;
        coldPos = source != null && worldPosition.distManhattan(source) == 1 ? source : null;
    }
}
