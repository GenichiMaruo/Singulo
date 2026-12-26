package io.github.genichimaruo.singulo.energy;

import io.github.genichimaruo.singulo.compat.Capabilities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;

/**
 * 送電元1か所の隣の口。1.20.1 にはブロックの交換まで知らせる窓口のキャッシュがなく、
 * 覚えた窓口は交換後も残り得るので、読み込み済みのチャンクから毎回引き直す。
 */
public final class AdjacentEnergy {
    @Nullable
    public IEnergyStorage get(Level level, BlockPos pos, Direction direction) {
        var source = receiver(level, pos, direction);
        return source == null ? null : source.storage();
    }

    @Nullable
    public Receiver receiver(Level level, BlockPos pos, Direction direction) {
        if (!(level instanceof ServerLevel)) return null;
        var receiver = Receiver.at(LoadedChunks.target(level, pos.relative(direction)), direction.getOpposite());
        return receiver != null && receiver.connected() ? receiver : null;
    }

    /** 撤去のほか、同じ機械の面だけが無効になった場合も送電を止める。リスナーは登録しない。 */
    public record Receiver(LoadedChunks.Target block, LazyOptional<IEnergyStorage> port, IEnergyStorage storage) {
        @Nullable
        public static Receiver at(@Nullable LoadedChunks.Target block, Direction from) {
            if (block == null || block.entity() == null || block.entity().isRemoved()) return null;
            var port = block.entity().getCapability(Capabilities.EnergyStorage.BLOCK, from);
            var energy = port.orElse(null);
            return energy == null ? null : new Receiver(block, port, energy);
        }

        public boolean connected() {
            return port.isPresent() && block.connected();
        }

        public boolean canReceive() {
            return connected() && storage.canReceive() && connected();
        }
    }
}
