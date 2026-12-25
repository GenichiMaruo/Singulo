package io.github.genichimaruo.singulo.world;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.TestReports;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ChunkDrainGameTests {
    @GameTest(template = "empty", batch = "test_server_chunk_drain")
    public static void gameTestShutdownFinishesPendingChunkGeneration(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var source = level.getChunkSource();
        PendingChunks.check(h, 86_000, pos -> {
            var holder = source.chunkMap.getVisibleChunkIfPresent(net.minecraft.world.level.ChunkPos.pack(pos));
            h.assertTrue(holder != null && TestReports.generationRefCount(holder) > 0, "生成中のチャンクを作れない");
            // テスト終了時の解放処理に入る前に、サーバースレッドで未完了の生成を処理する。
            TestReports.finishGeneration(level);
            h.assertTrue(TestReports.generationRefCount(holder) == 0 && source.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null,
                    "生成が未完了のままワールドを閉じようとした");
        });
        h.succeed();
    }
}
