package io.github.genichimaruo.singulo.energy;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumMap;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;

/** 送電元1か所につき最大6面。蓄電量や受入可否は毎回、口の交換は NeoForge の無効化通知で取り直す。 */
public final class AdjacentEnergy {
    private final EnumMap<Direction, BlockCapabilityCache<EnergyHandler, Direction>> faces = new EnumMap<>(Direction.class);
    private BlockPos origin;

    @Nullable
    public EnergyHandler get(Level level, BlockPos pos, Direction direction) {
        if (!(level instanceof ServerLevel server)) return null;
        if (!pos.equals(origin)) {
            faces.clear();
            origin = pos.immutable();
        }
        var cache = faces.get(direction);
        if (cache == null || cache.level() != server) {
            cache = BlockCapabilityCache.create(Capabilities.Energy.BLOCK, server,
                    origin.relative(direction), direction.getOpposite());
            faces.put(direction, cache);
        }
        return LoadedChunks.at(level, cache.pos()) ? cache.getCapability() : null;
    }
}
