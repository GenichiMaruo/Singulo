package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 粒子加速器のコントローラ。リングの一辺8で標準速度、大きいほど比例して速い。
 * 衝突1回ごとに、一辺に比例した確率（一辺32で1/1000）で磁気単極子が生まれる。
 */
public class AcceleratorControllerBlockEntity extends MachineBlockEntity {
    static final int CHECK_INTERVAL = 20;
    static final double MONOPOLE_CHANCE_AT_MAX = 0.001;

    private int side;
    private final PortLinks ports = new PortLinks();
    private final List<BlockPos> collectors = new ArrayList<>();
    private long collectorsChecked = -1;
    /** 保存データから読み込んだ直後の最初の判定か（そのときは形成の演出を出さない。新しく置いたコントローラでは出す）。 */
    private boolean firstCheck;
    private long nextCheck;

    public AcceleratorControllerBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.ACCELERATOR_CONTROLLER.get(), pos, state);
    }

    void invalidateRing() {
        nextCheck = 0;
        collectorsChecked = -1;
    }

    @Override
    protected boolean canOperate(Level level) {
        if (level.getGameTime() >= nextCheck) {
            nextCheck = level.getGameTime() + CHECK_INTERVAL;
            Structures.Ring ring = Structures.inspectRing(level, worldPosition, true);
            findCollectors(level, ring);
            int newSide = ring == null ? 0 : ring.side();
            ports.update(level, worldPosition, ring == null ? List.of() : Structures.acceleratorPorts(level, worldPosition, ring.direction()));
            if (newSide != side) {
                if (level instanceof net.minecraft.server.level.ServerLevel server) {
                    FormationEffect.onChange(server, worldPosition, side > 0, newSide > 0, firstCheck, 33, 0, 0);
                }
                side = newSide;
                markDirty();
            }
            firstCheck = false;
        }
        return side > 0;
    }

    @Override
    public void load(net.minecraft.nbt.CompoundTag tag) {
        super.load(tag);
        firstCheck = true;
        invalidateRing();
    }

    @Override
    public int structureSize() {
        return side;
    }

    @Override
    public void onChunkUnloaded() {
        ports.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        ports.onRemoved(level);
        super.setRemoved();
    }

    @Override
    protected double speedMultiplier() {
        return side / (double) Structures.RING_MIN_SIDE;
    }

    @Override
    protected void onCrafted(Level level, MachineRecipe recipe) {
        double chance = MONOPOLE_CHANCE_AT_MAX * side / Structures.RING_MAX_SIDE;
        if (level.random.nextDouble() < chance) {
            insertOutput(new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("magnetic_monopole"))), false);
        }
        // 同じ tick の連続加工では外周の再走査を省き、満杯かどうかは毎回判定する。
        if (collectorsChecked != level.getGameTime()) {
            var ring = Structures.inspectRing(level, worldPosition, false);
            if (ring == null || ring.side() != side) {
                // チャンク境界等で輪を再確認できない間は、古い寸法で漏出判定をしない。
                invalidateRing();
                return;
            }
            findCollectors(level, ring);
        }
        for (var pos : collectors) {
            if (LoadedChunks.blockEntity(level, pos) instanceof StrangeMatterCollectorBlockEntity collector && collector.collect()) return;
        }
        // 満杯でも封じ込めは有効。回収機がないときだけ従来の漏出判定を行う。
        if (collectors.isEmpty()) maybeLeakStrangelet(level);
    }

    private void findCollectors(Level level, @Nullable Structures.Ring ring) {
        collectors.clear();
        collectorsChecked = level.getGameTime();
        if (ring == null) return;
        Structures.forEachOuter(ring.bounds(), pos -> {
            var state = LoadedChunks.state(level, pos);
            if (state != null && state.is(SinguloBlocks.STRANGE_MATTER_COLLECTOR.get())
                    && level.getBlockEntity(pos) instanceof StrangeMatterCollectorBlockEntity collector) {
                collector.linked(ring.side());
                collectors.add(pos);
            }
        });
    }

    /** 大きなリング（一辺 STRANGELET_MIN_SIDE 以上）を回していて、封じ込め磁場の電力（蓄電）が2割を切っていると、まれにストレンジレットが漏れる。 */
    static final int STRANGELET_MIN_SIDE = 24;
    static final double STRANGELET_CHANCE = 1.0 / 400;

    private void maybeLeakStrangelet(Level level) {
        if (side < STRANGELET_MIN_SIDE || !io.github.genichimaruo.singulo.hazard.StrangeletBlockEntity.enabled()
                || energy().getEnergyStored() >= energy().getMaxEnergyStored() / 5 || level.random.nextDouble() >= STRANGELET_CHANCE) {
            return;
        }
        for (int i = 0; i < 16; i++) {
            net.minecraft.core.BlockPos p = worldPosition.offset(level.random.nextInt(9) - 4, level.random.nextInt(3), level.random.nextInt(9) - 4);
            var state = LoadedChunks.state(level, p);
            if (state != null && state.isAir()) {
                level.setBlock(p, io.github.genichimaruo.singulo.registry.SinguloBlocks.STRANGELET.get().defaultBlockState(), 3);
                io.github.genichimaruo.singulo.registry.SinguloTriggers.milestoneNear(level, p, 32, "strangelet");
                return;
            }
        }
    }

    /** 走る光の輪は、コントローラから最大の一辺の先まで届く。 */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(Structures.RING_MAX_SIDE + 1, 1, Structures.RING_MAX_SIDE + 1);
    }
}
