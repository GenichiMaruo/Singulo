package io.github.genichimaruo.singulo.world;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** チャンクを新たに要求せず、今すぐブロックを読める範囲か調べる。 */
public final class LoadedChunks {
    private LoadedChunks() {}

    @Nullable
    public static LevelChunk get(Level level, int chunkX, int chunkZ) {
        var source = level.getChunkSource();
        // hasChunk は読み込み要求が届いた時点で真になる。逆に getChunkNow だけでは手放した直後のキャッシュが残り得る。
        return source.hasChunk(chunkX, chunkZ) ? source.getChunkNow(chunkX, chunkZ) : null;
    }

    @Nullable
    public static LevelChunk get(Level level, BlockPos pos) {
        return level.isOutsideBuildHeight(pos) ? null : get(level, pos.getX() >> 4, pos.getZ() >> 4);
    }

    @Nullable
    public static BlockState state(Level level, BlockPos pos) {
        var chunk = get(level, pos);
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    @Nullable
    public static BlockEntity blockEntity(Level level, BlockPos pos) {
        var chunk = get(level, pos);
        return chunk == null ? null : chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
    }

    public static boolean ready(Level level, int chunkX, int chunkZ) {
        return get(level, chunkX, chunkZ) != null;
    }

    public static boolean at(Level level, BlockPos pos) {
        return get(level, pos) != null;
    }

    public static boolean around(Level level, BlockPos center, int radius) {
        int x = center.getX(), z = center.getZ();
        return area(level, x - radius, z - radius, x + radius, z + radius);
    }

    public static boolean between(Level level, BlockPos min, BlockPos max) {
        return max.getY() >= level.getMinBuildHeight() && min.getY() < level.getMaxBuildHeight()
                && area(level, min.getX(), min.getZ(), max.getX(), max.getZ());
    }

    /** 両端を含むブロック座標の範囲。 */
    public static boolean area(Level level, int minX, int minZ, int maxX, int maxZ) {
        for (int x = minX >> 4; x <= maxX >> 4; x++) {
            for (int z = minZ >> 4; z <= maxZ >> 4; z++) {
                if (!ready(level, x, z)) return false;
            }
        }
        return true;
    }
}
