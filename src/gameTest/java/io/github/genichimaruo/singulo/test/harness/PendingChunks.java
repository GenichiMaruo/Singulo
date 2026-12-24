package io.github.genichimaruo.singulo.test.harness;

import java.util.Comparator;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** ブロックは置かず、サーバーのチャンク要求と読み込み完了の間で検証する。 */
public final class PendingChunks {
    private PendingChunks() {}

    public static void check(GameTestHelper h, int offset, Consumer<BlockPos> check)
            throws ReflectiveOperationException {
        var level = h.getLevel();
        var source = level.getChunkSource();
        var far = h.absolutePos(new BlockPos(3, 5, 3)).offset(offset, 0, 58_000);
        var chunk = new ChunkPos(far);
        var pos = chunk.getBlockAt(8, far.getY(), 8);
        var ticket = TicketType.create("singulo_pending_chunk", Comparator.comparingLong(ChunkPos::toLong));
        var update = ServerChunkCache.class.getDeclaredMethod("runDistanceManagerUpdates");
        update.setAccessible(true);
        try {
            // 周りの3×3にFULLの要求を伝える。チャンクの準備完了は待たず、サーバースレッドを進めない。
            source.addRegionTicket(ticket, chunk, 1, chunk);
            update.invoke(source);
            h.assertTrue(level.hasChunksAt(pos.offset(-16, 0, -16), pos.offset(16, 0, 16))
                    && source.getChunkNow(chunk.x, chunk.z) == null && source.getChunkNow(chunk.x + 1, chunk.z) == null, "要求済み・準備中のチャンクを作れない");
            check.accept(pos);
        } finally {
            source.removeRegionTicket(ticket, chunk, 1, chunk);
            update.invoke(source);
        }
    }
}
