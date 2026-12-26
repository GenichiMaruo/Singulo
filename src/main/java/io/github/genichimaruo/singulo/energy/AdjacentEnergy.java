package io.github.genichimaruo.singulo.energy;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** 送電元1か所につき最大6面。蓄電量や受入可否は毎回、口の交換は NeoForge の無効化通知で取り直す。 */
public final class AdjacentEnergy {
    private final EnumMap<Direction, BlockCapabilityCache<IEnergyStorage, Direction>> faces = new EnumMap<>(Direction.class);
    private BlockPos origin;

    @Nullable
    private BlockCapabilityCache<IEnergyStorage, Direction> face(Level level, BlockPos pos, Direction direction) {
        if (!(level instanceof ServerLevel server)) return null;
        if (!pos.equals(origin)) {
            faces.clear();
            origin = pos.immutable();
        }
        var cache = faces.get(direction);
        if (cache == null || cache.level() != server) {
            cache = BlockCapabilityCache.create(Capabilities.EnergyStorage.BLOCK, server,
                    origin.relative(direction), direction.getOpposite());
            faces.put(direction, cache);
        }
        return cache;
    }

    @Nullable
    public IEnergyStorage get(Level level, BlockPos pos, Direction direction) {
        var source = receiver(level, pos, direction);
        return source == null ? null : source.storage();
    }

    @Nullable
    public Receiver receiver(Level level, BlockPos pos, Direction direction) {
        var cache = face(level, pos, direction);
        var block = cache == null ? null : LoadedChunks.target(level, cache.pos());
        if (block == null) return null;
        var energy = cache.getCapability();
        // NeoForge は照会の戻り際にキャッシュを有効にする。照会中の交換通知だけでは古い窓口が残る。
        if (!block.connected()) {
            faces.remove(direction, cache);
            return null;
        }
        return energy == null ? null : new Receiver(block, energy);
    }

    /** 1回の送電の間だけ、取得時の機械と窓口を一緒に保持する。 */
    public record Receiver(LoadedChunks.Target block, IEnergyStorage storage) {
        @Nullable
        public static Receiver at(@Nullable LoadedChunks.Target block, Direction from) {
            if (block == null) return null;
            var energy = block.capability(Capabilities.EnergyStorage.BLOCK, from);
            return energy == null ? null : new Receiver(block, energy);
        }

        public boolean connected() {
            return block.connected();
        }

        public boolean canReceive() {
            return connected() && storage.canReceive() && connected();
        }
    }
}
