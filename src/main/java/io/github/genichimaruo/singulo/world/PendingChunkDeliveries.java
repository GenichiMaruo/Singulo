package io.github.genichimaruo.singulo.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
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
        long key = ChunkPos.asLong(notice.pos());
        if (waiting.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(notice)) setDirty();
        check.add(key);
    }

    /** 読み込みイベントではブロックの準備がまだ終わっていないため、座標だけ控える。 */
    protected static void register(String key, Factory<? extends PendingChunkDeliveries<?>> factory) {
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load event) -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            PendingChunkDeliveries<?> data = level.getDataStorage().get(factory, key);
            if (data == null || data.waiting.isEmpty()) return;
            long at = event.getChunk().getPos().toLong();
            if (data.waiting.containsKey(at)) data.check.add(at);
        });
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Pre event) -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            var data = level.getDataStorage().get(factory, key);
            if (data != null) data.deliverReady(level);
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

    @Override
    public final CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var notices : waiting.values()) {
            for (var notice : notices) list.add(notice.save(registries));
        }
        tag.put("pending", list);
        return tag;
    }
}
