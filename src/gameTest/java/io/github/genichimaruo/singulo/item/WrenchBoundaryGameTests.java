package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class WrenchBoundaryGameTests {
    @GameTest(template = "empty")
    public static void cableRemovalSkipsUnreadableRuns(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var cable = SinguloBlocks.VIDEO_CABLE.get();
        PendingChunks.check(h, 204_000, p -> h.assertTrue(RelocationWrenchItem.connectedRun(level, p, cable).isEmpty()
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "一括撤去で準備中のケーブルを探した"));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cableRemovalRequiresMatchingStartAndKeepsBreadthFirstOrder(GameTestHelper h) {
        var level = h.getLevel();
        var cable = SinguloBlocks.VIDEO_CABLE.get();
        var start = new BlockPos(3, 2, 3);
        var at = h.absolutePos(start);
        h.setBlock(start, Blocks.STONE);
        h.setBlock(start.north(), cable);
        h.setBlock(start.east(), cable);
        h.setBlock(start.east().north(), cable);
        h.assertTrue(RelocationWrenchItem.connectedRun(level, at, cable).isEmpty(), "別のブロックから一括撤去を開始した");
        h.setBlock(start, cable);
        h.assertTrue(RelocationWrenchItem.connectedRun(level, at, cable).equals(java.util.List.of(at, at.north(), at.east(), at.east().north())),
                "配線の輪で順序が変わったか、同じケーブルを複数回数えた");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void cableRemovalStopsAtTheNearestSixtyFour(GameTestHelper h) {
        var cable = SinguloBlocks.VIDEO_CABLE.get();
        var center = new BlockPos(6, 2, 6);
        for (var pos : BlockPos.betweenClosed(center.offset(-4, 0, -4), center.offset(4, 0, 4))) h.setBlock(pos.immutable(), cable);
        var origin = h.absolutePos(center);
        var cursor = origin.mutable();
        var run = RelocationWrenchItem.connectedRun(h.getLevel(), cursor, cable);
        cursor.move(1, 0, 0);
        h.assertTrue(run.size() == 64 && new java.util.HashSet<>(run).size() == 64 && run.getFirst().equals(origin), "撤去数または始点が不正");
        int previous = 0;
        for (var pos : run) {
            int distance = origin.distManhattan(pos);
            h.assertTrue(distance >= previous && distance <= 6, "近くのケーブルより遠方を優先した");
            previous = distance;
        }
        h.succeed();
    }
}
