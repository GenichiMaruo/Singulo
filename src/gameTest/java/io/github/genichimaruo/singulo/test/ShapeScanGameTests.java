package io.github.genichimaruo.singulo.test;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.forge.JetForgeLayout;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.ShapeSpec;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ShapeScanGameTests {
    @GameTest(setupTicks = 20, template = "empty")
    public static void multiblockWaitsForReadableChunks(GameTestHelper h) throws ReflectiveOperationException {
        var spec = new ShapeSpec(3, 2, 3, 1, 1, 1, (x, y, z) -> ShapeSpec.Slot.AIR);
        PendingChunks.check(h, 82_000, p -> h.assertFalse(spec.chunksLoaded(h.getLevel(), p, Direction.NORTH),
                "準備中のマルチブロックを検査できると判定した"));
        h.succeed();
    }

    /** 四方向で、同じ外装板を使う部品・空気・無視する位置とポートの順序を確かめる。 */
    @GameTest(setupTicks = 20, template = "empty")
    public static void shapeSweepRotatesOffsetsAndPreservesPorts(GameTestHelper h) {
        ShapeSpec spec = new ShapeSpec(3, 2, 3, 1, 1, 1, (x, y, z) -> {
            if (y == 1 && x == 1 && z == 1) return ShapeSpec.Slot.CONTROLLER;
            if (y == 1 && x == 2 && z == 1) return ShapeSpec.Slot.AIR;
            if (y == 0 && x == 0 && z == 0) return ShapeSpec.Slot.panel(() -> Blocks.STONE);
            if (y == 0 && x == 1 && z == 2) return ShapeSpec.Slot.part(() -> Blocks.STONE);
            return ShapeSpec.Slot.IGNORE;
        });
        var level = h.getLevel();
        var center = h.absolutePos(new BlockPos(3, 2, 3));
        level.setBlockAndUpdate(center, Blocks.IRON_BLOCK.defaultBlockState());
        for (Direction back : Direction.Plane.HORIZONTAL) {
            var a = center.below().relative(back.getCounterClockWise()).relative(back.getOpposite());
            var b = center.below().relative(back);
            var air = center.relative(back.getClockWise());
            level.setBlockAndUpdate(a, SinguloBlocks.MULTIBLOCK_PORT.get().defaultBlockState());
            level.setBlockAndUpdate(b, SinguloBlocks.MULTIBLOCK_PORT.get().defaultBlockState());
            var found = new ArrayList<BlockPos>();
            h.assertTrue(spec.cellCount() == 4 && spec.matchesCells(level, center, back, Blocks.IRON_BLOCK, -1, 1, found) == Boolean.TRUE
                    && found.equals(List.of(a)), "最初の位置が違う " + back);
            h.assertTrue(spec.matchesCells(level, center, back, Blocks.IRON_BLOCK, 1, 99, found) == Boolean.TRUE
                    && found.equals(List.of(a, b)), "分割判定の途中でポートが移動・重複した " + back);
            level.setBlockAndUpdate(air, Blocks.STONE.defaultBlockState());
            h.assertFalse(spec.matches(level, center, back, Blocks.IRON_BLOCK, found), "空気の位置を塞いでも形成した " + back);
            h.assertTrue(found.isEmpty(), "失敗した判定のポートが残った");
            level.setBlockAndUpdate(air, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(a, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
        }
        h.succeed();
    }

    /** 実際のジェットフォージを256か所ずつ確認する。-PtestBenchmarks=true のときだけ繰り返し計測。 */
    @GameTest(setupTicks = 20, template = "forge")
    public static void forgeSweepFindsTwoDifferentPorts(GameTestHelper h) {
        var kind = Blueprints.Kind.JET_FORGE;
        var pos = new BlockPos(15, 1, 16);
        var back = Direction.NORTH;
        int size = JetForgeLayout.H;
        TestBuild.build(h, kind, pos, back, size);
        BlockPos a = TestBuild.port(h, kind, pos, back, size, 30, 0, 8);
        BlockPos b = TestBuild.port(h, kind, pos, back, size, 31, 0, 8);
        BlockPos controller = h.absolutePos(pos);
        var level = h.getLevel();
        var block = level.getBlockState(controller).getBlock();
        List<BlockPos> found = new ArrayList<>();
        h.assertTrue(sweep(level, controller, block, found) && found.equals(List.of(a, b)), "ポートの場所か順序が違う");
        if (Boolean.getBoolean("singulo.testBenchmarks")) {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            for (int round = -3; round < 5; round++) {
                long before = threads.getCurrentThreadAllocatedBytes();
                long start = System.nanoTime();
                for (int i = 0; i < 256; i++) {
                    if (!sweep(level, controller, block, found) || found.size() != 2) h.fail("計測中に形の判定が変化した");
                }
                long nanos = System.nanoTime() - start;
                long bytes = threads.getCurrentThreadAllocatedBytes() - before;
                if (round >= 0) LogUtils.getLogger().info("SINGULO_BENCH shape_scan {} cells x 256, {} us, {} bytes",
                        JetForgeLayout.SPEC.cellCount(), nanos / 1000, bytes);
            }
        }
        h.succeed();
    }

    private static boolean sweep(ServerLevel level, BlockPos controller, Block block, List<BlockPos> found) {
        var shape = JetForgeLayout.SPEC;
        found.clear();
        for (int i = 0; i < shape.cellCount(); i += 256) {
            if (shape.matchesCells(level, controller, Direction.NORTH, block, i, i + 256, found) != Boolean.TRUE) return false;
        }
        return true;
    }
}
