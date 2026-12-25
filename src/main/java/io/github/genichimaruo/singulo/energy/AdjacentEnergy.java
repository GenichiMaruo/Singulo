package io.github.genichimaruo.singulo.energy;

import io.github.genichimaruo.singulo.compat.Capabilities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.energy.IEnergyStorage;

/**
 * 送電元1か所の隣の口。1.20.1 にはブロックの交換まで知らせる窓口のキャッシュがなく、
 * 覚えた窓口は交換後も残り得るので、読み込み済みのチャンクから毎回引き直す。
 */
public final class AdjacentEnergy {
    @Nullable
    public IEnergyStorage get(Level level, BlockPos pos, Direction direction) {
        return level instanceof ServerLevel server
                ? LoadedChunks.capability(server, pos.relative(direction), Capabilities.EnergyStorage.BLOCK, direction.getOpposite()) : null;
    }
}
