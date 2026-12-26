package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.world.PendingChunkDeliveries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/** 制動器は一度下ろすと戻せない。範囲外の回廊には、読み込まれたときに同じ区画の停止を届ける。 */
public final class PendingBrakeStops extends PendingChunkDeliveries<PendingBrakeStops.Stop> {
    private static final String KEY = "singulo_pending_brake_stops";
    private static final net.minecraft.world.level.saveddata.SavedDataType<PendingBrakeStops> TYPE =
            io.github.genichimaruo.singulo.compat.LegacySavedDataTypes.create(KEY, PendingBrakeStops::new, PendingBrakeStops::load, PendingBrakeStops::save);

    public static void register() {
        register(TYPE);
    }

    record Stop(ChunkPos chunkPos, BlockPos brake, int segment) implements Delivery {
        @Override
        public BlockPos pos() {
            return chunkPos.getBlockAt(0, brake.getY(), 0);
        }

        @Override
        public void deliver(ServerLevel level, LevelChunk chunk) {
            DragBrakeBlock.stopInChunk(level, chunk, brake, segment);
        }

        @Override
        public CompoundTag save(HolderLookup.Provider registries) {
            var tag = new CompoundTag();
            tag.putLong("chunk", chunkPos.pack());
            tag.putLong("brake", brake.asLong());
            tag.putInt("segment", segment);
            return tag;
        }
    }

    static void defer(ServerLevel level, int x, int z, BlockPos brake, int segment) {
        level.getDataStorage().computeIfAbsent(TYPE).keep(new Stop(new ChunkPos(x, z), brake.immutable(), segment));
    }

    static PendingBrakeStops load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new PendingBrakeStops();
        for (var raw : tag.getListOrEmpty("pending")) {
            if (!(raw instanceof CompoundTag entry) || !(entry.get("chunk") instanceof LongTag key)
                    || !(entry.get("brake") instanceof LongTag pos) || !(entry.get("segment") instanceof IntTag section)) continue;
            var chunk = ChunkPos.unpack(key.value());
            var brake = BlockPos.of(pos.value());
            int segment = section.value();
            if (!DragBrakeBlock.SEGMENT.getPossibleValues().contains(segment)) continue;
            int reach = DragBrakeBlock.REACH;
            if (chunk.x() < ((brake.getX() - reach) >> 4) || chunk.x() > ((brake.getX() + reach) >> 4)
                    || chunk.z() < ((brake.getZ() - reach) >> 4) || chunk.z() > ((brake.getZ() + reach) >> 4)) continue;
            data.keep(new Stop(chunk, brake, segment));
        }
        data.setDirty(false);
        return data;
    }
}
