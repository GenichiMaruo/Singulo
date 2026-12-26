package io.github.genichimaruo.singulo.cable;

import io.github.genichimaruo.singulo.pipe.FluidPipeBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.ChunkTicketLevelUpdatedEvent;
import net.minecraftforge.event.TickEvent;

/** チャンクをまたぐ接続は、隣接ブロックの更新がなくても変わる。 */
public final class ConduitChunkBoundary {
    private static final int FULL = ChunkLevel.byStatus(FullChunkStatus.FULL);
    private static final Map<ServerLevel, LongOpenHashSet> CHANGES = new WeakHashMap<>();

    private ConduitChunkBoundary() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener((ChunkEvent.Load event) -> changed(event));
        MinecraftForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> changed(event));
        MinecraftForge.EVENT_BUS.addListener(ConduitChunkBoundary::ticketChanged);
        MinecraftForge.EVENT_BUS.addListener((TickEvent.LevelTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) flush(event.level);
        });
    }

    private static void ticketChanged(ChunkTicketLevelUpdatedEvent event) {
        if ((event.getOldTicketLevel() <= FULL) == (event.getNewTicketLevel() <= FULL)) return;
        // 通常の読込・解放は ChunkEvent が処理する。すでにメモリにあるチャンクだけを予約する。
        var holder = event.getChunkHolder();
        if (holder == null || !(holder.getFutureIfPresentUnchecked(ChunkStatus.FULL)
                .getNow(ChunkHolder.UNLOADED_CHUNK).left().orElse(null) instanceof LevelChunk)) return;
        var pending = CHANGES.computeIfAbsent(event.getLevel(), ignored -> new LongOpenHashSet());
        // 31 → 46 → 32 のように読み取り範囲を一瞬外れて戻る場合は、転送前なら相殺する。
        long key = event.getChunkPos();
        if (!pending.add(key)) pending.remove(key);
    }

    /** チケットの更新中はワールドに触れず、次の転送または tick の終わりにまとめて調べる。 */
    public static void flush(Level level) {
        if (!(level instanceof ServerLevel server) || CHANGES.isEmpty()) return;
        var pending = CHANGES.remove(server);
        if (pending == null) return;
        for (var it = pending.iterator(); it.hasNext();) {
            long key = it.nextLong();
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            var center = LoadedChunks.get(level, x, z);
            if (center != null) {
                // 範囲外だった間に、隣のチャンクに新しい接続先ができていることもある。
                for (var be : center.getBlockEntities().values()) {
                    var pos = be.getBlockPos();
                    int dx = pos.getX() & 15, dz = pos.getZ() & 15;
                    if (dx == 0 || dx == 15 || dz == 0 || dz == 15) invalidate(be);
                }
            }
            neighbors(server, x, z);
        }
    }

    public static void changed(ChunkEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ChunkPos center = event.getChunk().getPos();
        var pending = CHANGES.get(level);
        if (pending != null) pending.remove(center.toLong());
        neighbors(level, center.x, center.z);
    }

    private static void neighbors(ServerLevel level, int x, int z) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var chunk = LoadedChunks.get(level, x + side.getStepX(), z + side.getStepZ());
            if (chunk == null) continue;
            for (var be : chunk.getBlockEntities().values()) {
                if (!(be instanceof CableBlockEntity || be instanceof FluidPipeBlockEntity)) continue;
                var pos = be.getBlockPos();
                if (((pos.getX() - side.getStepX()) >> 4) == x && ((pos.getZ() - side.getStepZ()) >> 4) == z) invalidate(be);
            }
        }
    }

    private static void invalidate(BlockEntity be) {
        if (be instanceof CableBlockEntity cable) cable.invalidateNetwork();
        else if (be instanceof FluidPipeBlockEntity pipe) pipe.invalidateNetwork();
    }
}
