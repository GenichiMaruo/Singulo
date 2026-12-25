package io.github.genichimaruo.singulo.test;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.multiblock.AcceleratorPartBlock;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.lang.management.ManagementFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AcceleratorScanGameTests {
    private static final int LAST = Structures.RING_MAX_SIDE - 1;
    private static final BlockPos CORNER = new BlockPos(3, 2, 3);

    /** 角の磁石4本を含めてちょうど最低本数となる最大リング。 */
    private static void build(GameTestHelper h) {
        for (int x = 0; x <= LAST; x++) {
            for (int z = 0; z <= LAST; z++) {
                boolean onX = x == 0 || x == LAST;
                boolean onZ = z == 0 || z == LAST;
                if (!onX && !onZ) continue;
                boolean magnet = onX && onZ || z == 0 && x > 0 && x <= LAST - 4;
                h.setBlock(CORNER.offset(x, 0, z), magnet ? SinguloBlocks.FOCUSING_MAGNET.get() : SinguloBlocks.ACCELERATOR_TUBE.get());
            }
        }
    }

    @GameTest(setupTicks = 20, template = "accelerator", batch = "accelerator_scan")
    public static void fullAcceleratorNoticesLastMagnetAndOversize(GameTestHelper h) {
        build(h);
        var level = h.getLevel();
        var start = h.absolutePos(CORNER);
        var controller = start.east(3).north();
        h.assertTrue(Structures.findRing(level, controller) == LAST + 1, "上限ちょうどの輪を認識しない");
        AcceleratorPartBlock.refresh(level, start);
        if (Boolean.getBoolean("singulo.testBenchmarks")) {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            for (int round = -3; round < 5; round++) {
                long before = threads.getCurrentThreadAllocatedBytes();
                long time = System.nanoTime();
                for (int i = 0; i < 256; i++) {
                    AcceleratorPartBlock.refresh(level, start);
                    if (Structures.findRing(level, controller) != LAST + 1) h.fail("計測中に輪が外れた");
                }
                long nanos = System.nanoTime() - time;
                long bytes = threads.getCurrentThreadAllocatedBytes() - before;
                if (round >= 0) LogUtils.getLogger().info("SINGULO_BENCH accelerator 32 refresh + find x 256, {} us, {} bytes",
                        nanos / 1000, bytes);
            }
        }
        h.setBlock(CORNER.east(2), SinguloBlocks.ACCELERATOR_TUBE.get());
        h.assertTrue(Structures.findRing(level, controller) == 0, "磁石が1本欠けても稼働する");
        h.setBlock(CORNER.east(2), SinguloBlocks.FOCUSING_MAGNET.get());
        h.setBlock(CORNER.south(3).east(), SinguloBlocks.ACCELERATOR_TUBE.get());
        AcceleratorPartBlock.refresh(level, start);
        h.assertTrue(Structures.findRing(level, controller) == 0 && !formed(h), "上限を1本越えた輪が成立した");
        h.setBlock(CORNER.south(3).east(), Blocks.AIR);
        AcceleratorPartBlock.refresh(level, start);
        h.assertTrue(Structures.findRing(level, controller) == LAST + 1 && formed(h), "同tickの補修を認識しない");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "accelerator", batch = "accelerator_track_update")
    public static void trackCorrectionDoesNotScheduleAnotherRingScan(GameTestHelper h) {
        build(h);
        h.runAtTickTime(4, () -> {
            var level = h.getLevel();
            var corner = h.absolutePos(CORNER);
            var neighbor = corner.east();
            var magnet = level.getBlockState(neighbor).getBlock();
            var ticks = level.getBlockTicks();
            h.assertTrue(formed(h) && !ticks.hasScheduledTick(neighbor, magnet), "輪が設置後に安定しない");
            // 軌道の表示だけを修正する。設置時の隣接通知は既に終わっている。
            int flags = net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE;
            level.setBlock(corner, level.getBlockState(corner).setValue(AcceleratorPartBlock.SEGMENT,
                    AcceleratorPartBlock.Segment.NONE), flags);
            AcceleratorPartBlock.refresh(level, corner);
            h.assertTrue(formed(h) && !ticks.hasScheduledTick(neighbor, magnet), "軌道の修正で隣の再走査を予約した");
            level.setBlock(corner.east(5), Blocks.AIR.defaultBlockState(), flags);
            AcceleratorPartBlock.refresh(level, corner);
            h.assertFalse(formed(h) || ticks.hasScheduledTick(neighbor, magnet), "切断済みの輪を再走査する");
            h.succeed();
        });
    }

    private static boolean formed(GameTestHelper h) {
        return h.getBlockState(CORNER).getValue(AcceleratorPartBlock.SEGMENT) == AcceleratorPartBlock.Segment.NORTH_WEST;
    }

    @GameTest(setupTicks = 20, template = "accelerator", batch = "accelerator_scheduled")
    public static void scheduledRingRepairsAfterSimultaneousChanges(GameTestHelper h) {
        build(h);
        h.runAtTickTime(4, () -> {
            h.assertTrue(formed(h), "一括設置した最大の輪がつながらない");
            h.setBlock(CORNER.east(3), Blocks.AIR);
            h.setBlock(CORNER.south(LAST).east(11), Blocks.AIR);
        });
        h.runAtTickTime(8, () -> {
            h.assertTrue(!formed(h) && h.getBlockState(CORNER.east(LAST)).getValue(AcceleratorPartBlock.SEGMENT)
                    == AcceleratorPartBlock.Segment.NONE, "分かれた片方に軌道が残った");
            h.setBlock(CORNER.east(3), SinguloBlocks.FOCUSING_MAGNET.get());
            h.setBlock(CORNER.south(LAST).east(11), SinguloBlocks.ACCELERATOR_TUBE.get());
        });
        h.runAtTickTime(12, () -> {
            h.assertTrue(formed(h), "同時補修後に輪がつながらない");
            h.succeed();
        });
    }
}
