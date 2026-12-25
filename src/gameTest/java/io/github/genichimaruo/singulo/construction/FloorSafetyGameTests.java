package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class FloorSafetyGameTests {
    @GameTest(setupTicks = 20, template = "empty")
    public static void projectedFloorWaitsForReadableHeadroom(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 106_000, p -> {
            double y = ConstructionPlan.surface(level, p, Blocks.STONE.defaultBlockState());
            h.assertTrue(Double.isNaN(y) && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "仮の足場の頭上を調べようとして生成中のチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void unknownCeilingCannotPermitLongReach(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 108_000, p -> {
            h.assertTrue(!ConstructionPlan.lowCeiling(level, p)
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "天井を確認できないのに軒下扱いにしたかチャンクを読み込んだ");
        });
        h.succeed();
    }
}
