package io.github.genichimaruo.singulo.camera;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 受信側から読み込み済みの経路だけをたどる。ここで判断するのは到達性のみ。
 * 有線でも中継でも元の撮影機が接続先となり、閲覧・操作の権限は両端で確認する。
 */
public final class CameraNetwork {
    public static final int MAX_HOPS = 4;
    public static final int MAX_CABLES = 2048;
    private static final int MAX_REPEATERS = 64;
    private static final int REPEATER_RANGE = 64;
    private static final Direction[] SIDES = Direction.values();

    private CameraNetwork() {}

    private static final int LIMIT = 128;

    public static int limit() { return LIMIT; }

    /** These are trusted-server operations, not packet endpoints. */
    public static boolean canView(ServerPlayer viewer, CameraBlockEntity receiver, CameraBlockEntity source) {
        return viewer != null && receiver != null && source != null && receiver.canView(viewer) && source.canView(viewer)
                && inRange(viewer.serverLevel(), receiver.getBlockPos(), source);
    }

    public static boolean canOperate(ServerPlayer viewer, CameraBlockEntity receiver, CameraBlockEntity source) {
        return canView(viewer, receiver, source) && receiver.canOperate(viewer) && source.canOperate(viewer);
    }

    public static List<CameraBlockEntity> discoverFor(ServerPlayer viewer, CameraBlockEntity receiver) {
        if (viewer == null || receiver == null || !receiver.canView(viewer)) return List.of();
        return discover(viewer.serverLevel(), receiver.getBlockPos()).stream()
                .filter(camera -> camera != receiver && camera.canView(viewer)).toList();
    }

    public static boolean terminal(BlockState state) {
        return state.getBlock() instanceof WiredVideoTerminal;
    }

    private static boolean current(ServerLevel level, CameraBlockEntity camera) {
        return camera != null && camera.getBlockState().getBlock() instanceof CameraBlock && camera.getLevel() == level && !camera.isRemoved()
                && level.isLoaded(camera.getBlockPos()) && level.getBlockEntity(camera.getBlockPos()) == camera;
    }

    static boolean inRange(ServerLevel level, BlockPos receiver, CameraBlockEntity camera) {
        if (!level.isLoaded(receiver) || !current(level, camera)) return false;
        int range = Math.min(LIMIT, camera.range());
        if (receiver.distSqr(camera.getBlockPos()) <= range * range) return true;
        return new Routes(level, receiver).reaches(camera);
    }

    /** 無線・有線の重複は1台にまとめる。呼び出し側で種類と権限を絞る。 */
    private static List<CameraBlockEntity> discover(ServerLevel level, BlockPos receiver) {
        if (!level.isLoaded(receiver)) return List.of();
        Routes routes = new Routes(level, receiver);
        Set<CameraBlockEntity> candidates = new HashSet<>();
        Set<Long> chunks = new HashSet<>();
        int limit = LIMIT;
        for (BlockPos from : routes.stations) {
            for (int cx = (from.getX() - limit) >> 4; cx <= (from.getX() + limit) >> 4; cx++) {
                for (int cz = (from.getZ() - limit) >> 4; cz <= (from.getZ() + limit) >> 4; cz++) {
                    if (!chunks.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz))) continue;
                    var chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        if (be instanceof CameraBlockEntity camera && current(level, camera) && routes.reaches(camera)) {
                            candidates.add(camera);
                        }
                    }
                }
            }
        }
        for (BlockPos pos : routes.wired) {
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof CameraBlockEntity camera && current(level, camera)) {
                candidates.add(camera);
            }
        }
        List<CameraBlockEntity> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingDouble((CameraBlockEntity camera) -> receiver.distSqr(camera.getBlockPos()))
                .thenComparing(CameraBlockEntity::getBlockPos));
        return sorted;
    }

    private static final class Routes {
        final int limit = LIMIT;
        final List<BlockPos> stations = new ArrayList<>();
        final Set<BlockPos> wired = new HashSet<>();

        Routes(ServerLevel level, BlockPos receiver) {
            Set<BlockPos> cables = new HashSet<>();
            Set<BlockPos> visited = new HashSet<>();
            stations.add(receiver.immutable());
            visited.add(receiver.immutable());
            int index = 0;
            // 各段をまとめてたどる。同じ中継器へ複数の経路があるときは最少の段数を採用する。
            for (int hop = 0; hop <= MAX_HOPS && index < stations.size(); hop++) {
                int end = stations.size();
                while (index < end) {
                    BlockPos pos = stations.get(index++);
                    if (terminal(level.getBlockState(pos))) {
                        wired(level, pos, cables, visited, hop);
                    }
                    if (hop < MAX_HOPS && stations.size() <= MAX_REPEATERS) wireless(level, pos, visited);
                }
            }
        }

        boolean reaches(CameraBlockEntity camera) {
            BlockPos pos = camera.getBlockPos();
            if (wired.contains(pos)) return true;
            int range = Math.min(limit, camera.range());
            for (BlockPos station : stations) {
                if (pos.distSqr(station) <= range * range) return true;
            }
            return false;
        }

        private void wireless(ServerLevel level, BlockPos pos, Set<BlockPos> visited) {
            int r = Math.min(limit, REPEATER_RANGE);
            for (int cx = (pos.getX() - r) >> 4; cx <= (pos.getX() + r) >> 4; cx++) {
                for (int cz = (pos.getZ() - r) >> 4; cz <= (pos.getZ() + r) >> 4; cz++) {
                    var chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        if (be instanceof CameraRepeaterBlockEntity && !be.isRemoved()
                                && level.isLoaded(be.getBlockPos()) && level.getBlockEntity(be.getBlockPos()) == be
                                && pos.distSqr(be.getBlockPos()) <= r * r && visited.add(be.getBlockPos())) {
                            stations.add(be.getBlockPos());
                            if (stations.size() > MAX_REPEATERS) return;
                        }
                    }
                }
            }
        }

        private void wired(ServerLevel level, BlockPos port, Set<BlockPos> cables, Set<BlockPos> visited, int hop) {
            var queue = new ArrayDeque<BlockPos>();
            queue.add(port);
            while (!queue.isEmpty()) {
                BlockPos from = queue.removeFirst();
                for (Direction side : SIDES) {
                    BlockPos next = from.relative(side);
                    if (!level.isLoaded(next)) continue;
                    var block = level.getBlockState(next).getBlock();
                    if (block instanceof VideoCableBlock) {
                        if (cables.size() < MAX_CABLES && cables.add(next)) queue.addLast(next);
                    } else if (!from.equals(port)) {
                        // 端子どうしの隣接だけでは有線にならない。中継器以外の端子は終点。
                        if (block instanceof CameraBlock) wired.add(next);
                        if (block instanceof CameraRepeaterBlock && hop < MAX_HOPS && stations.size() <= MAX_REPEATERS
                                && level.getBlockEntity(next) instanceof CameraRepeaterBlockEntity repeater
                                && !repeater.isRemoved() && visited.add(next)) stations.add(next);
                    }
                }
            }
        }
    }
}
