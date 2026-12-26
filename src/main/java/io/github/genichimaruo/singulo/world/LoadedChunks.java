package io.github.genichimaruo.singulo.world;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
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

    /** 能力を問い合わせる前の相手。同じ座標に置き直した機械には古い窓口で送らない。 */
    public record Target(Level level, BlockPos pos, BlockState state, @Nullable BlockEntity entity) {
        public boolean connected() {
            if (entity == null) return LoadedChunks.state(level, pos) == state;
            return !entity.isRemoved() && LoadedChunks.at(level, pos);
        }

        @Nullable
        public <T> T capability(net.minecraftforge.common.capabilities.Capability<T> type, Direction side) {
            // 連携先が照会中に外れた場合、取り外し前の窓口を呼び出し元に渡さない。
            var result = io.github.genichimaruo.singulo.compat.Capabilities.get(level, type, pos, state, entity, side);
            return result != null && connected() ? result : null;
        }
    }

    @Nullable
    public static Target target(Level level, BlockPos pos) {
        var chunk = get(level, pos);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        var entity = state.hasBlockEntity() ? chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE) : null;
        return new Target(level, pos.immutable(), state, entity);
    }

    /** 読み取り済みの状態を渡し、能力の検索から同期読み込みに戻らないようにする。 */
    @Nullable
    public static <T> T capability(Level level, BlockPos pos, net.minecraftforge.common.capabilities.Capability<T> type, Direction side) {
        var target = target(level, pos);
        return target == null ? null : target.capability(type, side);
    }

    /** 中心から各軸に radius 以内を数える。対象がないセクションは中を調べない。 */
    public static int count(Level level, BlockPos center, int radius, Block block, int limit) {
        int minX = center.getX() - radius, maxX = center.getX() + radius;
        int minZ = center.getZ() - radius, maxZ = center.getZ() + radius;
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - radius);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + radius);
        if (limit <= 0 || minY > maxY) return 0;
        int n = 0;
        java.util.function.Predicate<BlockState> match = state -> state.is(block);
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                var chunk = get(level, cx, cz);
                if (chunk == null) continue;
                int x = cx << 4, z = cz << 4;
                for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
                    int y = sy << 4;
                    var section = chunk.getSection(level.getSectionIndex(y));
                    if (!section.maybeHas(match)) continue;
                    for (BlockPos p : BlockPos.betweenClosed(Math.max(minX, x), Math.max(minY, y), Math.max(minZ, z),
                            Math.min(maxX, x + 15), Math.min(maxY, y + 15), Math.min(maxZ, z + 15))) {
                        if (section.getBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15).is(block) && ++n == limit) return n;
                    }
                }
            }
        }
        return n;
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
