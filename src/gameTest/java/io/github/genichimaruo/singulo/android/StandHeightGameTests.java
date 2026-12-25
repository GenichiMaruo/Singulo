package io.github.genichimaruo.singulo.android;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.construction.ConstructionPlan;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.lang.management.ManagementFactory;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.shapes.CollisionContext;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class StandHeightGameTests {
    /** 作業者の衝突条件を独立に調べていたときの結果を基準にする。 */
    private static double reference(Level level, BlockPos cell, RuinAndroid worker) {
        if (!level.isLoaded(cell)) return Double.NaN;
        var support = level.isEmptyBlock(cell) ? cell.below() : cell;
        double y = referenceSurface(level, support, level.getBlockState(support));
        if (worker == null || !Double.isFinite(y)) return y;
        return AndroidPathing.blocks(level, level.isEmptyBlock(cell) ? cell.below() : cell, worker) ? y : Double.NaN;
    }

    private static double referenceSurface(Level level, BlockPos support, BlockState state) {
        if (state.isAir() || state.is(Blocks.MAGMA_BLOCK) || !state.getFluidState().isEmpty()
                || !level.isInWorldBounds(support.above(2)) || !level.isEmptyBlock(support.above())
                || !level.isEmptyBlock(support.above(2))) return Double.NaN;
        if (!(state.getBlock() instanceof SlabBlock || state.getBlock() instanceof StairBlock)
                && !state.isFaceSturdy(level, support, Direction.UP)) return Double.NaN;
        var shape = state.getCollisionShape(level, support);
        if (shape.isEmpty()) return Double.NaN;
        double height = shape.max(Direction.Axis.Y);
        return height >= 0.5 && height <= 1 ? support.getY() + height : Double.NaN;
    }

    @GameTest(template = "empty")
    public static void projectedAndExistingFloorHeightsMatchAtEveryStep(GameTestHelper h) {
        var level = h.getLevel();
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var read = ConstructionPlan.standHeights(level, CollisionContext.of(worker));
        var cell = new BlockPos(3, 3, 3);
        var pos = h.absolutePos(cell);
        var slab = Blocks.STONE_SLAB.defaultBlockState();
        var floor = List.of(Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                slab, slab.setValue(SlabBlock.TYPE, SlabType.TOP), slab.setValue(SlabBlock.WATERLOGGED, true),
                Blocks.STONE_STAIRS.defaultBlockState(), Blocks.OAK_FENCE.defaultBlockState(), Blocks.MAGMA_BLOCK.defaultBlockState(),
                SinguloBlocks.ANDROID_GATE_GLASS.get().defaultBlockState(), SinguloBlocks.ANDROID_BARRIER_GLASS.get().defaultBlockState());
        int passable = 0;
        for (var lower : floor) {
            for (var placed : floor) {
                h.setBlock(cell.below(), lower);
                h.setBlock(cell, placed);
                for (int roof = 0; roof <= 2; roof++) {
                    h.setBlock(cell.above(), roof == 1 ? Blocks.STONE : Blocks.AIR);
                    h.setBlock(cell.above(2), roof == 2 ? Blocks.STONE : Blocks.AIR);
                    double actual = read.applyAsDouble(pos);
                    if (Double.isFinite(actual)) passable++;
                    if (Double.compare(actual, reference(level, pos, worker)) != 0
                            || Double.compare(ConstructionPlan.standHeight(level, pos), reference(level, pos, null)) != 0
                            || Double.compare(ConstructionPlan.surface(level, pos, lower), referenceSurface(level, pos, lower)) != 0
                            || ConstructionPlan.lowCeiling(level, pos) != (roof != 0)) {
                        h.fail("足場判定が変化 " + lower + "/" + placed + "/" + roof);
                    }
                }
            }
        }
        h.assertTrue(passable > 0 && passable < 300, "通れる足場と通れない足場を比較できない");
        if (Boolean.getBoolean("singulo.testBenchmarks")) measure(h, worker, cell);
        h.succeed();
    }

    private static void measure(GameTestHelper h, RuinAndroid worker, BlockPos center) {
        var level = h.getLevel();
        var cells = new BlockPos[36];
        for (int i = 0; i < cells.length; i++) {
            var pos = new BlockPos(1 + i % 6, center.getY(), 1 + i / 6);
            cells[i] = h.absolutePos(pos);
            h.setBlock(pos, Blocks.AIR);
            h.setBlock(pos.below(), Blocks.STONE);
            h.setBlock(pos.above(), Blocks.AIR);
        }
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int round = -5; round < 9; round++) {
            for (int side = 0; side < 2; side++) {
                boolean old = ((round + side) & 1) == 0;
                long before = threads.getCurrentThreadAllocatedBytes(), cpu = threads.getCurrentThreadCpuTime();
                for (int repeat = 0; repeat < 128; repeat++) {
                    var read = old ? null : ConstructionPlan.standHeights(level, CollisionContext.of(worker));
                    for (var spot : cells) {
                        double height = old ? reference(level, spot, worker) : read.applyAsDouble(spot);
                        if (height != spot.getY()) h.fail("計測中に足場が変わった");
                    }
                }
                long time = threads.getCurrentThreadCpuTime() - cpu;
                long bytes = threads.getCurrentThreadAllocatedBytes() - before;
                if (round >= 0) LogUtils.getLogger().info("SINGULO_BENCH footing {} x 4608, {} cpu_us, {} bytes",
                        old ? "before" : "after", time / 1000, bytes);
            }
        }
    }
}
