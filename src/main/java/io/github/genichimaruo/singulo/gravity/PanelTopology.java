package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.Singulo;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Wake receivers whose last panel search reached an edited or newly available chunk. */
@EventBusSubscriber(modid = Singulo.MODID)
public final class PanelTopology {
    private static final Map<Level, Long2ObjectOpenHashMap<Set<GravityReceiverBlockEntity>>> WATCHERS = new WeakHashMap<>();

    private PanelTopology() {}

    static void watch(Level level, GravityReceiverBlockEntity receiver, LongSet before, LongSet after) {
        if (before.equals(after)) return;
        var chunks = WATCHERS.computeIfAbsent(level, key -> new Long2ObjectOpenHashMap<>());
        for (var it = before.iterator(); it.hasNext();) {
            long chunk = it.nextLong();
            if (after.contains(chunk)) continue;
            var receivers = chunks.get(chunk);
            if (receivers != null && receivers.remove(receiver) && receivers.isEmpty()) chunks.remove(chunk);
        }
        for (var it = after.iterator(); it.hasNext();) {
            long chunk = it.nextLong();
            if (!before.contains(chunk)) chunks.computeIfAbsent(chunk, key -> new HashSet<>()).add(receiver);
        }
        if (chunks.isEmpty()) WATCHERS.remove(level);
    }

    public static void changed(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel)) return;
        var chunks = WATCHERS.get(level);
        if (chunks == null) return;
        int x = pos.getX(), z = pos.getZ();
        wake(chunks, x >> 4, z >> 4);
        if ((x & 15) == 0) wake(chunks, (x >> 4) - 1, z >> 4);
        if ((x & 15) == 15) wake(chunks, (x >> 4) + 1, z >> 4);
        if ((z & 15) == 0) wake(chunks, x >> 4, (z >> 4) - 1);
        if ((z & 15) == 15) wake(chunks, x >> 4, (z >> 4) + 1);
    }

    private static void wake(Long2ObjectOpenHashMap<Set<GravityReceiverBlockEntity>> chunks, int x, int z) {
        var receivers = chunks.get(ChunkPos.pack(x, z));
        if (receivers != null) receivers.forEach(GravityReceiverBlockEntity::requestScan);
    }

    private static void chunkChanged(ChunkEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var chunks = WATCHERS.get(level);
        if (chunks == null) return;
        ChunkPos pos = event.getChunk().getPos();
        wake(chunks, pos.x(), pos.z());
        wake(chunks, pos.x() - 1, pos.z());
        wake(chunks, pos.x() + 1, pos.z());
        wake(chunks, pos.x(), pos.z() - 1);
        wake(chunks, pos.x(), pos.z() + 1);
    }

    @SubscribeEvent public static void loaded(ChunkEvent.Load event) { chunkChanged(event); }
    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event) { chunkChanged(event); }
    @SubscribeEvent public static void closed(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) WATCHERS.remove(level);
    }
}
