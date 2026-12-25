package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.world.PendingChunkDeliveries;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** 倒れた作業者と遺構の個体の通知。離れた設備を読み込まず、その設備が戻るまで保存する。 */
public final class PendingAndroidLosses extends PendingChunkDeliveries<PendingAndroidLosses.Notice> {
    private static final String KEY = "singulo_pending_android_losses";
    static final net.minecraft.world.level.saveddata.SavedDataType<PendingAndroidLosses> TYPE =
            io.github.genichimaruo.singulo.compat.LegacySavedDataTypes.create(KEY, PendingAndroidLosses::new, PendingAndroidLosses::load, PendingAndroidLosses::save);

    public static void register() {
        register(TYPE);
    }

    /** 注文番号は1から。0は遺構の印刷台か警備機ドックに届け、出撃記録のUUIDと照合する。 */
    record Notice(BlockPos pos, UUID worker, int order, @Nullable UUID identity, boolean killed) implements Delivery {
        @Override
        public CompoundTag save(HolderLookup.Provider registries) {
            var entry = new CompoundTag();
            entry.putLong("pos", pos.asLong());
            entry.store("worker", net.minecraft.core.UUIDUtil.CODEC, worker);
            entry.putInt("order", order);
            if (identity != null) entry.store("identity", net.minecraft.core.UUIDUtil.CODEC, identity);
            entry.putBoolean("killed", killed);
            return entry;
        }

        @Override
        public void deliver(ServerLevel level, LevelChunk chunk) {
            var target = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
            if (target == null || target.isRemoved()) return;
            if (order == 0) {
                if (target instanceof AndroidFabricatorBlockEntity fabricator) fabricator.forget(worker, killed);
                else if (target instanceof GuardDockBlockEntity dock) dock.forget(worker, killed);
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

    public static void facility(ServerLevel level, BlockPos pos, UUID worker, boolean killed) {
        send(level, new Notice(pos.immutable(), worker, 0, null, killed));
    }

    private static void send(ServerLevel level, Notice notice) {
        if (!level.isInWorldBounds(notice.pos)) return;
        var chunk = LoadedChunks.get(level, notice.pos);
        if (chunk != null) notice.deliver(level, chunk);
        else level.getDataStorage().computeIfAbsent(TYPE).keep(notice);
    }

    static PendingAndroidLosses load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new PendingAndroidLosses();
        for (Tag raw : tag.getListOrEmpty("pending")) {
            var entry = (CompoundTag) raw;
            if (!entry.read("worker", net.minecraft.core.UUIDUtil.CODEC).isPresent() || !entry.contains("pos")
                    || !entry.contains("order") || entry.getIntOr("order", 0) < 0
                    || entry.contains("identity") && !entry.read("identity", net.minecraft.core.UUIDUtil.CODEC).isPresent()) continue;
            data.keep(new Notice(BlockPos.of(entry.getLongOr("pos", 0L)), entry.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), entry.getIntOr("order", 0),
                    entry.read("identity", net.minecraft.core.UUIDUtil.CODEC).orElse(null), entry.getBooleanOr("killed", false)));
        }
        data.setDirty(false);
        return data;
    }
}
