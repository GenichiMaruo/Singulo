package io.github.genichimaruo.singulo.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ChunkTicketLevelUpdatedEvent;
import net.minecraftforge.event.TickEvent;

/** 未読込の設備に届ける記録。保存は次元ごと、再確認は読み込み要求のあるチャンクだけ。 */
public abstract class PendingChunkDeliveries<T extends PendingChunkDeliveries.Delivery> extends SavedData {
    public interface Delivery {
        BlockPos pos();
        void deliver(ServerLevel level, LevelChunk chunk);
        CompoundTag save();
    }

    /** 作り方と読み方の組。1.20.1 の保存領域は両方を毎回渡す。 */
    public record Factory<D extends PendingChunkDeliveries<?>>(Supplier<D> create, Function<CompoundTag, D> load) {
        public D get(ServerLevel level, String key) {
            return level.getDataStorage().computeIfAbsent(load, create, key);
        }

        @Nullable
        D find(ServerLevel level, String key) {
            return level.getDataStorage().get(load, key);
        }
    }

    private final Long2ObjectOpenHashMap<Set<T>> waiting = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet check = new LongOpenHashSet();

    public final void keep(T notice) {
        long key = ChunkPos.asLong(notice.pos());
        if (waiting.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(notice)) setDirty();
        check.add(key);
    }

    /** メモリに残ったチャンクは範囲に戻っても Load が発生しない。要求が届いたときに座標だけ控え、次の tick で調べる。 */
    protected static void register(String key, Factory<? extends PendingChunkDeliveries<?>> factory) {
        int full = ChunkLevel.byStatus(FullChunkStatus.FULL);
        MinecraftForge.EVENT_BUS.addListener((ChunkTicketLevelUpdatedEvent event) -> {
            if (event.getOldTicketLevel() <= full || event.getNewTicketLevel() > full) return;
            var data = factory.find(event.getLevel(), key);
            if (data != null && data.waiting.containsKey(event.getChunkPos())) data.check.add(event.getChunkPos());
        });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.LevelTickEvent event) -> {
            if (event.phase != TickEvent.Phase.START || !(event.level instanceof ServerLevel level)) return;
            var data = factory.find(level, key);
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
    public final CompoundTag save(CompoundTag tag) {
        var list = new ListTag();
        for (var notices : waiting.values()) {
            for (var notice : notices) list.add(notice.save());
        }
        tag.put("pending", list);
        return tag;
    }
}
