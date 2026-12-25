package io.github.genichimaruo.singulo.wormhole;

import io.github.genichimaruo.singulo.pipe.PipeInputOnly;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import io.github.genichimaruo.singulo.compat.Capabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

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

    final Set<IEnergyStorage> energy = new LinkedHashSet<>();
    final Set<IItemHandler> items = new LinkedHashSet<>();
    final Set<IFluidHandler> fluids = new LinkedHashSet<>();
    final Set<IFluidHandler> pipeInputOnly = new HashSet<>();
    private final long builtAt = revision;
    private final java.util.List<Seen> seen = new java.util.ArrayList<>();
    private final java.util.List<net.minecraftforge.common.util.LazyOptional<?>> windows = new java.util.ArrayList<>();

    /** 覚えた接続先をもう一度使えるか。1.20.1 には隣の設置を知らせる窓口がないので、記録した面を見比べる。 */
    boolean valid() {
        if (this == EMPTY) return true;
        if (!intact()) return false;
        for (Seen face : seen) if (!face.same()) return false;
        return true;
    }

    /** 送っている途中の確認。増えた接続先は次の問い合わせで拾い、なくなった接続先だけをここで見つける。 */
    boolean intact() {
        if (this == EMPTY) return true;
        if (builtAt != revision) return false;
        for (Seen face : seen) if (face.entity != null && face.entity.isRemoved()) return false;
        for (var window : windows) if (!window.isPresent()) return false;
        return true;
    }

    /** 1面の、調べた時点の様子。チャンクがなければ state は null。 */
    private record Seen(ServerLevel level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity entity) {
        boolean same() {
            var chunk = LoadedChunks.get(level, pos);
            if (chunk == null) return state == null;
            return chunk.getBlockState(pos) == state && (entity == null || chunk.getBlockEntity(pos) == entity);
        }
    }

    /** 無効化は LazyOptional 自体に聞く。監視役を登録すると、毎 tick 増えて外せない。 */
    private <T> T find(ServerLevel level, net.minecraftforge.common.capabilities.Capability<T> cap, BlockPos at, BlockState state,
                       @Nullable BlockEntity be, Direction side) {
        if (be == null) return Capabilities.get(level, cap, at, state, null, side);
        var window = be.getCapability(cap, side);
        if (window.isPresent()) windows.add(window);
        return window.orElse(null);
    }

    void collect(ServerLevel level, BlockPos pos) {
        for (Direction face : FACES) {
            BlockPos at = pos.relative(face);
            var chunk = LoadedChunks.get(level, at);
            if (chunk == null) {
                seen.add(new Seen(level, at, null, null));
                continue;
            }
            BlockState state = chunk.getBlockState(at);
            BlockEntity be = state.hasBlockEntity() ? chunk.getBlockEntity(at) : null;
            seen.add(new Seen(level, at, state, be));
            if (be instanceof WormholePortBlockEntity || be instanceof WormholeMouthBlockEntity) continue;
            Direction side = face.getOpposite();
            var e = find(level, Capabilities.EnergyStorage.BLOCK, at, state, be, side);
            var i = find(level, Capabilities.ItemHandler.BLOCK, at, state, be, side);
            var f = find(level, Capabilities.FluidHandler.BLOCK, at, state, be, side);
            if (e != null) energy.add(e);
            if (i != null) items.add(i);
            if (f != null) {
                fluids.add(f);
                if (be instanceof PipeInputOnly) pipeInputOnly.add(f);
            }
        }
    }
}
