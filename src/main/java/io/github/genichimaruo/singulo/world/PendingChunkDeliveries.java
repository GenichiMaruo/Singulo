package io.github.genichimaruo.singulo.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkTicketLevelUpdatedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** 未読込の設備に届ける記録。保存は次元ごと、再確認は読み込み要求のあるチャンクだけ。 */
public abstract class PendingChunkDeliveries<T extends PendingChunkDeliveries.Delivery> extends SavedData {
    public interface Delivery {
        BlockPos pos();
        void deliver(ServerLevel level, LevelChunk chunk);
        CompoundTag save(HolderLookup.Provider registries);
    }

    private final Long2ObjectOpenHashMap<Set<T>> waiting = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet check = new LongOpenHashSet();

    public final void keep(T notice) {
        long key = ChunkPos.pack(notice.pos());
        if (waiting.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(notice)) setDirty();
        check.add(key);
    }

    /** メモリに残ったチャンクは範囲に戻っても Load が発生しない。要求が届いたときに座標だけ控え、次の tick で調べる。 */
    protected static void register(SavedDataType<? extends PendingChunkDeliveries<?>> type) {
        int full = ChunkLevel.byStatus(FullChunkStatus.FULL);
        NeoForge.EVENT_BUS.addListener((ChunkTicketLevelUpdatedEvent event) -> {
            if (event.getOldTicketLevel() <= full || event.getNewTicketLevel() > full) return;
            var data = event.getLevel().getDataStorage().computeIfAbsent(type);
            if (data.waiting.containsKey(event.getChunkPos())) data.check.add(event.getChunkPos());
        });
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Pre event) -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            var data = level.getDataStorage().computeIfAbsent(type);
            data.deliverReady(level);
        });
    }

    public final void deliverReady(ServerLevel level) {
        if (check.isEmpty()) return;
        long[] keys = check.toLongArray();
        check.clear();
        for (long key : keys) {
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            var chunk = LoadedChunks.get(level, x, z);
            if (chunk == null) {
                // 要求がなくなったら、次の読み込み通知が来るまで探さない。
                if (level.getChunkSource().hasChunk(x, z)) check.add(key);
                continue;
            }
            var notices = waiting.remove(key);
            if (notices == null) continue;
            setDirty();
            for (var notice : notices) notice.deliver(level, chunk);
        }
    }

    public final CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var notices : waiting.values()) {
            for (var notice : notices) list.add(notice.save(registries));
        }
        tag.put("pending", list);
        return tag;
    }
}
