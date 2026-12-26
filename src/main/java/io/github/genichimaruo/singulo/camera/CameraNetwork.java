package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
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

    public static int limit() {
        return ServerConfig.SPEC.isLoaded() ? ServerConfig.MAX_CAMERA_RANGE.get() : 128;
    }

    public static int effectiveRange(CameraBlockEntity camera) {
        return Math.min(limit(), camera.range());
    }

    public static boolean inRange(Level level, BlockPos receiver, CameraBlockEntity camera) {
        if (camera == null || camera.getLevel() != level || camera.isRemoved() || !LoadedChunks.at(level, receiver)
                || LoadedChunks.blockEntity(level, camera.getBlockPos()) != camera) return false;
        int range = effectiveRange(camera);
        if (receiver.distSqr(camera.getBlockPos()) <= range * range) return true;
        return routes(level, receiver).reaches(camera);
    }

    /** 無線・有線の重複は1台にまとめる。呼び出し側で種類と権限を絞る。 */
    public static List<CameraBlockEntity> discover(Level level, BlockPos receiver) {
        if (!LoadedChunks.at(level, receiver)) return List.of();
        Routes routes = routes(level, receiver);
        Set<CameraBlockEntity> candidates = new HashSet<>();
        var chunks = routes.stations.size() == 1 ? null : new LongOpenHashSet();
        int limit = limit();
        for (BlockPos from : routes.stations) {
            for (int cx = (from.getX() - limit) >> 4; cx <= (from.getX() + limit) >> 4; cx++) {
                for (int cz = (from.getZ() - limit) >> 4; cz <= (from.getZ() + limit) >> 4; cz++) {
                    if (chunks != null && !chunks.add(ChunkPos.pack(cx, cz))) continue;
                    var chunk = LoadedChunks.get(level, cx, cz);
                    if (chunk == null) continue;
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        if (be instanceof CameraBlockEntity camera && !camera.isRemoved() && routes.reaches(camera)) {
                            candidates.add(camera);
                        }
                    }
                }
            }
        }
        for (BlockPos pos : routes.wired) {
            if (LoadedChunks.blockEntity(level, pos) instanceof CameraBlockEntity camera && !camera.isRemoved()) {
                candidates.add(camera);
            }
        }
        List<CameraBlockEntity> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingDouble((CameraBlockEntity camera) -> receiver.distSqr(camera.getBlockPos()))
                .thenComparing(CameraBlockEntity::getBlockPos));
        return sorted;
    }

    // 連結画面・分割表示の毎フレームの判定で同じ探索を繰り返さない。位置だけを保持し、機器や権限はキャッシュしない。
    private static final Map<Level, Map<BlockPos, Routes>> CLIENT_ROUTES = new WeakHashMap<>();

    static void changed(Level level) {
        if (level != null && level.isClientSide()) CLIENT_ROUTES.remove(level);
    }

    private static Routes routes(Level level, BlockPos origin) {
        // サーバーの設定変更時は毎回実際の配線と読み込み状態を確認する。
        if (!level.isClientSide()) return new Routes(level, origin);
        var table = CLIENT_ROUTES.computeIfAbsent(level, ignored -> new HashMap<>());
        Routes known = table.get(origin);
        if (known != null && known.deadline > level.getGameTime() && known.limit == limit()) return known;
        if (table.size() >= 128) table.clear();
        Routes fresh = new Routes(level, origin);
        table.put(origin.immutable(), fresh);
        return fresh;
    }

    private static final class Routes {
        final int limit = limit();
        final long deadline;
        final List<BlockPos> stations = new ArrayList<>();
        final Set<BlockPos> wired = new HashSet<>();

        Routes(Level level, BlockPos receiver) {
            deadline = level.getGameTime() + 4;
            var cables = new LongOpenHashSet(4);
            var visited = new LongOpenHashSet(4);
            Long2ObjectOpenHashMap<List<BlockPos>> repeaters = null;
            var queue = new LongArrayFIFOQueue(4);
            stations.add(receiver.immutable());
            visited.add(receiver.asLong());
            int index = 0;
            // 各段をまとめてたどる。同じ中継器へ複数の経路があるときは最少の段数を採用する。
            for (int hop = 0; hop <= MAX_HOPS && index < stations.size(); hop++) {
                // 中継器があるときだけ、2段目以降の探索で位置を共有する。クライアントの経路には残さない。
                if (hop == 1 && stations.size() <= MAX_REPEATERS) {
                    int span = 1 + 2 * REPEATER_RANGE / 16; // 半径の両側と中心を含むチャンク数
                    repeaters = new Long2ObjectOpenHashMap<>(span * span);
                }
                int end = stations.size();
                while (index < end) {
                    BlockPos pos = stations.get(index++);
                    if (VideoCableBlock.terminal(level.getBlockState(pos))) {
                        wired(level, pos, cables, visited, queue, hop);
                    }
                    if (hop < MAX_HOPS && stations.size() <= MAX_REPEATERS) wireless(level, pos, visited, repeaters);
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

        private static List<BlockPos> repeatersIn(Level level, int cx, int cz) {
            var chunk = LoadedChunks.get(level, cx, cz);
            if (chunk == null || chunk.getBlockEntities().isEmpty()) return List.of();
            List<BlockPos> positions = null;
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                if (be instanceof CameraRepeaterBlockEntity && !be.isRemoved()) {
                    if (positions == null) positions = new ArrayList<>();
                    positions.add(be.getBlockPos());
                }
            }
            return positions == null ? List.of() : positions;
        }

        private void wireless(Level level, BlockPos pos, LongOpenHashSet visited,
                              @Nullable Long2ObjectOpenHashMap<List<BlockPos>> repeaters) {
            int r = Math.min(limit, REPEATER_RANGE);
            for (int cx = (pos.getX() - r) >> 4; cx <= (pos.getX() + r) >> 4; cx++) {
                for (int cz = (pos.getZ() - r) >> 4; cz <= (pos.getZ() + r) >> 4; cz++) {
                    long key = ChunkPos.pack(cx, cz);
                    List<BlockPos> candidates = repeaters == null ? null : repeaters.get(key);
                    if (candidates == null) {
                        candidates = repeatersIn(level, cx, cz);
                        if (repeaters != null) repeaters.put(key, candidates);
                    }
                    for (int i = 0; i < candidates.size(); i++) {
                        BlockPos station = candidates.get(i);
                        if (pos.distSqr(station) <= r * r && visited.add(station.asLong())) {
                            stations.add(station);
                            if (stations.size() > MAX_REPEATERS) return;
                        }
                    }
                }
            }
        }

        private void wired(Level level, BlockPos port, LongOpenHashSet cables, LongOpenHashSet visited,
                           LongArrayFIFOQueue queue, int hop) {
            var from = new BlockPos.MutableBlockPos();
            var next = new BlockPos.MutableBlockPos();
            queue.enqueue(port.asLong());
            while (!queue.isEmpty()) {
                from.set(queue.dequeueLong());
                for (Direction side : SIDES) {
                    next.setWithOffset(from, side);
                    long key = next.asLong();
                    if (cables.contains(key)) continue;
                    var chunk = LoadedChunks.get(level, next);
                    if (chunk == null) continue;
                    var block = chunk.getBlockState(next).getBlock();
                    if (block instanceof VideoCableBlock) {
                        if (cables.size() < MAX_CABLES && cables.add(key)) queue.enqueue(key);
                    } else if (!from.equals(port)) {
                        // 端子どうしの隣接だけでは有線にならない。中継器以外の端子は終点。
                        if (block instanceof CameraBlock) wired.add(next.immutable());
                        if (block instanceof CameraRepeaterBlock && hop < MAX_HOPS && stations.size() <= MAX_REPEATERS
                                && visited.add(key)) stations.add(next.immutable());
                    }
                }
            }
        }
    }
}
