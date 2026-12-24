package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** 倒れた作業者と遺構の個体の通知。離れた指令台や印刷台を読み込まず、その台が戻るまで保存する。 */
@EventBusSubscriber(modid = Singulo.MODID)
public final class PendingAndroidLosses extends SavedData {
    private static final String KEY = "singulo_pending_android_losses";
    private static final Factory<PendingAndroidLosses> FACTORY = new Factory<>(PendingAndroidLosses::new, PendingAndroidLosses::load, null);
    private final Long2ObjectOpenHashMap<Set<Notice>> waiting = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet check = new LongOpenHashSet();

    /** 注文番号は1から。0は遺構の印刷台にだけ届ける。 */
    record Notice(BlockPos pos, UUID worker, int order, @Nullable UUID identity, boolean killed) {
        void deliver(LevelChunk chunk) {
            var target = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
            if (target == null || target.isRemoved()) return;
            if (order == 0) {
                if (target instanceof AndroidFabricatorBlockEntity fabricator) fabricator.forget(worker, killed);
            } else if (target instanceof WorkConsoleBlockEntity console) {
                var job = console.order(order);
                if (job == null || job.escrowRequest != null) return;
                // 新しい作業は再印刷後の担当者も認める。台の識別子がない旧記録では担当者本人に限る。
                if (identity != null ? identity.equals(console.escrowConsoleIdentity()) : job.workers.contains(worker)) {
                    console.cancel(order, null);
                }
            }
        }
    }

    static void worker(ServerLevel level, BlockPos pos, UUID worker, int order, @Nullable UUID identity) {
        if (order > 0) send(level, new Notice(pos.immutable(), worker, order, identity, false));
    }

    static void fabricator(ServerLevel level, BlockPos pos, UUID worker, boolean killed) {
        send(level, new Notice(pos.immutable(), worker, 0, null, killed));
    }

    private static void send(ServerLevel level, Notice notice) {
        if (!level.isInWorldBounds(notice.pos)) return;
        var chunk = LoadedChunks.get(level, notice.pos);
        if (chunk != null) notice.deliver(chunk);
        else level.getDataStorage().computeIfAbsent(FACTORY, KEY).keep(notice);
    }

    void keep(Notice notice) {
        long key = ChunkPos.asLong(notice.pos);
        if (waiting.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(notice)) setDirty();
        check.add(key);
    }

    /** 読み込み通知の時点ではまだブロックを読めない。次のtickに確かめるチャンクだけを記録する。 */
    @SubscribeEvent
    public static void loaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var data = level.getDataStorage().get(FACTORY, KEY);
        if (data != null) data.wake(event.getChunk().getPos().toLong());
    }

    void wake(long key) {
        if (waiting.containsKey(key)) check.add(key);
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var data = level.getDataStorage().get(FACTORY, KEY);
        if (data != null) data.deliverReady(level);
    }

    void deliverReady(ServerLevel level) {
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
            for (var notice : notices) notice.deliver(chunk);
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var notices : waiting.values()) {
            for (var notice : notices) {
                var entry = new CompoundTag();
                entry.putLong("pos", notice.pos.asLong());
                entry.putUUID("worker", notice.worker);
                entry.putInt("order", notice.order);
                if (notice.identity != null) entry.putUUID("identity", notice.identity);
                entry.putBoolean("killed", notice.killed);
                list.add(entry);
            }
        }
        tag.put("pending", list);
        return tag;
    }

    static PendingAndroidLosses load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new PendingAndroidLosses();
        for (Tag raw : tag.getList("pending", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            if (!entry.hasUUID("worker") || !entry.contains("pos", Tag.TAG_LONG)
                    || !entry.contains("order", Tag.TAG_INT) || entry.getInt("order") < 0
                    || entry.contains("identity") && !entry.hasUUID("identity")) continue;
            data.keep(new Notice(BlockPos.of(entry.getLong("pos")), entry.getUUID("worker"), entry.getInt("order"),
                    entry.hasUUID("identity") ? entry.getUUID("identity") : null, entry.getBoolean("killed")));
        }
        data.setDirty(false);
        return data;
    }
}
