package io.github.genichimaruo.singulo.astro;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class DishBoundaryGameTests {
    @GameTest(template = "empty")
    public static void dishSkipsUnreadyCores(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 184_000, p -> {
            h.assertFalse(ObservatoryBlockEntity.holds(level, p), "未読込のコアでアンテナを保持した");
            DishPartBlock.set(level, p, false);
            h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "コアの探索でチャンクを読み込んだ");
        });
        h.succeed();
    }
}
