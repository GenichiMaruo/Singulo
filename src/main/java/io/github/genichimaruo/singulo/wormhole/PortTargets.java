package io.github.genichimaruo.singulo.wormhole;

import io.github.genichimaruo.singulo.pipe.PipeInputOnly;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;

/** 向こう側の口・番号ごとに、その tick だけ共有する接続先。順位順・面順を保って同じ入れ物をまとめる。 */
final class PortTargets {
    static final PortTargets EMPTY = new PortTargets();
    private static final Direction[] FACES = Direction.values();
    // 口の対は次元をまたぐ。サーバースレッドで接続が変わったときだけ世代を進め、ワールドへの参照は持たない。
    private static long revision;

    static long revision() {
        return revision;
    }

    static void routesChanged() {
        revision++;
    }

    final Set<EnergyHandler> energy = new LinkedHashSet<>();
    final Set<ResourceHandler<ItemResource>> items = new LinkedHashSet<>();
    final Set<ResourceHandler<FluidResource>> fluids = new LinkedHashSet<>();
    final Set<ResourceHandler<FluidResource>> pipeInputOnly = new HashSet<>();
    private final long builtAt = revision;
    private final Validity validity = new Validity();

    boolean valid() {
        return this == EMPTY || (builtAt == revision && validity.valid);
    }

    /** 監視側が接続先や別のワールドを保持しないよう、無効化の印だけを共有する。 */
    private static final class Validity {
        boolean valid = true;
    }

    /** 一つのポートで六面を一度だけ登録する。通知中はワールドに触れず、次の問い合わせで調べ直す。 */
    static final class Neighbors implements ICapabilityInvalidationListener {
        @Nullable
        private Validity watched;

        Neighbors(ServerLevel level, BlockPos pos) {
            for (Direction face : FACES) level.registerCapabilityListener(pos.relative(face), this);
        }

        void detach() {
            watched = null;
        }

        @Override
        public boolean onInvalidate() {
            if (watched == null) return false;
            watched.valid = false;
            return true;
        }
    }

    void collect(ServerLevel level, BlockPos pos, Neighbors neighbors) {
        neighbors.watched = validity;
        for (Direction face : FACES) {
            BlockPos at = pos.relative(face);
            var chunk = LoadedChunks.get(level, at);
            if (chunk == null) continue;
            BlockState state = chunk.getBlockState(at);
            BlockEntity be = state.hasBlockEntity() ? chunk.getBlockEntity(at) : null;
            if (be instanceof WormholePortBlockEntity || be instanceof WormholeMouthBlockEntity) continue;
            Direction side = face.getOpposite();
            var e = level.getCapability(Capabilities.Energy.BLOCK, at, state, be, side);
            var i = level.getCapability(Capabilities.Item.BLOCK, at, state, be, side);
            var f = level.getCapability(Capabilities.Fluid.BLOCK, at, state, be, side);
            if (e != null) energy.add(e);
            if (i != null) items.add(i);
            if (f != null) {
                fluids.add(f);
                if (be instanceof PipeInputOnly) pipeInputOnly.add(f);
            }
        }
    }
}
