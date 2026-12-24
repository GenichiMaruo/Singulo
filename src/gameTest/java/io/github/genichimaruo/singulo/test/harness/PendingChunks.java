package io.github.genichimaruo.singulo.test.harness;

import java.util.Comparator;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.event.EventHooks;

/** チャンクの読み込み待ちと読み取り範囲の変更を再現する。 */
public final class PendingChunks {
    private PendingChunks() {}

    /** 専用バッチで同一 tick の間だけ対象のチャンクを読み取り範囲から外し、終了時に必ず戻す。 */
    public static void outside(GameTestHelper h, BlockPos target, Runnable whileOutside) {
        var level = h.getLevel();
        var source = level.getChunkSource();
        var key = ChunkPos.asLong(target);
        var holder = source.chunkMap.getVisibleChunkIfPresent(key);
        int before = holder.getTicketLevel(), outside = ChunkLevel.byStatus(FullChunkStatus.FULL) + 1;
        try {
            holder.setTicketLevel(outside);
            EventHooks.fireChunkTicketLevelUpdated(level, key, before, outside, holder);
            h.assertFalse(level.isLoaded(target), "対象を読み取り範囲から外せない");
            whileOutside.run();
        } finally {
            holder.setTicketLevel(before);
            EventHooks.fireChunkTicketLevelUpdated(level, key, outside, before, holder);
        }
    }

    /** 東隣が読み込まれていないチャンクの端。地上の空間で衝突範囲だけを調べ、ブロックは置かない。 */
    public static BlockPos loadedEdge(GameTestHelper h, int offset) {
        var far = h.absolutePos(new BlockPos(3, 4, 3)).offset(offset, 12, 58_000);
        var pos = new BlockPos((far.getX() & ~15) + 15, far.getY(), (far.getZ() & ~15) + 8);
        h.getLevel().getChunkAt(pos);
        h.assertFalse(h.getLevel().isLoaded(pos.east()), "判定前から隣も読み込まれている");
        return pos;
    }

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
