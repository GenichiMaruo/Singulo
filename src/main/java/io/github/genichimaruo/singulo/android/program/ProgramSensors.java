package io.github.genichimaruo.singulo.android.program;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;

/** 制御ターミナルとアンドロイドの読み取りは、今すぐ参照できる範囲だけを調べる。 */
public final class ProgramSensors {
    private ProgramSensors() {}

    @Nullable
    public static String block(ServerLevel level, BlockPos pos) {
        var chunk = LoadedChunks.get(level, pos);
        return chunk == null ? null : BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(pos).getBlock()).toString();
    }

    public static long redstone(ServerLevel level, BlockPos pos) {
        // 導体を経由した強い信号は、隣のブロックのさらに隣を調べる。
        return !level.isOutsideBuildHeight(pos) && LoadedChunks.around(level, pos, 2) ? level.getBestNeighborSignal(pos) : 0;
    }
}
