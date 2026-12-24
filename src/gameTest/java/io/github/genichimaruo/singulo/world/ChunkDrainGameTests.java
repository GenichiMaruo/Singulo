package io.github.genichimaruo.singulo.world;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.TestReports;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ChunkDrainGameTests {
    @GameTest(template = "empty", batch = "test_server_chunk_drain")
    public static void gameTestShutdownFinishesPendingChunkGeneration(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var source = level.getChunkSource();
        PendingChunks.check(h, 86_000, pos -> {
            var holder = source.chunkMap.getVisibleChunkIfPresent(new net.minecraft.world.level.ChunkPos(pos).toLong());
            h.assertTrue(holder != null && holder.getGenerationRefCount() > 0, "生成中のチャンクを作れない");
            // テスト終了時の解放処理に入る前に、サーバースレッドで未完了の生成を処理する。
            TestReports.finishGeneration(level);
            h.assertTrue(holder.getGenerationRefCount() == 0 && source.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null,
                    "生成が未完了のままワールドを閉じようとした");
        });
        h.succeed();
    }
}
