package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.world.MotionChecks;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 輸送ドローンの通り道。壁や天井を抜けずに飛ぶ。
 * <ul>
 *   <li>近い（{@value #NEAR} ブロック以内）なら、出発点から目的地まで、空いているマスをたどる道を探す（同じ建物の中どうしでも届く）。</li>
 *   <li>遠ければ、出発点から空の見える所（上に何もない列）まで出る道、目的地から空の見える所まで出る道を探し、その間は
 *       地形に沿って、地面から CLEARANCE ブロック上（木の上は葉から LEAF_GAP ブロック上）を巡航する（高い所の手前から上がり始める）。</li>
 * </ul>
 * 道を探すときは、下に {@value #FLOOR_GAP} マスの空きがあるマスを好む（地面すれすれを飛ぶのは、戸口など、そこしか道がないときだけ）。
 * 道はマスの中心を結び、見通しのきく所は飛ばしてなめらかにする。探すのは読み込まれている所だけで、手間に上限がある
 * （見つからなければ null。ドローンは止まって待ち、しばらくして探し直す）。
 * <p>
 * 位相透過アップグレードのドローンは壁を抜けて飛べるので、{@link #straight} で目的地の上へまっすぐ近道する。
 */
final class DroneRoute {
    /** 近い行き先として、出発点から目的地まで直接道を探す距離（水平）。 */
    static final int NEAR = 32;
    /** 道を探す範囲（出発点からの各方向のマス数）と、調べるマスの上限。 */
    static final int SEARCH_RADIUS = 40, MAX_NODES = 16_000;
    /** 巡航の高さ（地面から）と、高い所の手前で上がり始める距離（ブロック）。 */
    static final int CLEARANCE = 3, RISE_AHEAD = 3;
    /** Sample at most this much open-air travel before planning the next leg. */
    static final int CRUISE_LEG = 512;
    /** 木の上を巡航するときの、葉からの高さ（葉の上まで CLEARANCE を足すと、森の上で高く飛びすぎる）。 */
    static final int LEAF_GAP = 1;
    /** 道を探すとき、下にこれだけ空きのあるマスを好む（少ないほど1歩ごとに FLOOR_COST ずつ遠回りに数える）。 */
    static final int FLOOR_GAP = 3;
    static final double FLOOR_COST = 0.35;
    private static final double CRUISE_BRAKING_FACTOR = 0.15;
    /** 道の見通しを調べる箱（ドローンより少しだけ細く低い。1マスの穴を通れるように）。 */
    private static final double HALF_WIDTH = 0.34, HEIGHT = 0.94;

    /** 通る点（最後が区間の終点）と、その点までがせまい所の道か（ゆっくり正確に飛ぶ）。 */
    final List<Vec3> points;
    final List<Boolean> tight;
    final boolean partial;
    private int next;

    DroneRoute(List<Vec3> points, List<Boolean> tight) {
        this(points, tight, false);
    }

    private DroneRoute(List<Vec3> points, List<Boolean> tight, boolean partial) {
        this.points = points;
        this.tight = tight;
        this.partial = partial;
    }

    Vec3 current() {
        return points.get(next);
    }

    boolean currentTight() {
        return tight.get(next);
    }

    boolean last() {
        return next == points.size() - 1;
    }

    /**
     * 巡航区間の残りの道のりに合わせた速さ。最高速で飛べるだけの距離があれば、それ以降の点は調べなくてよい。
     */
    double cruiseSpeed(double distanceToNext, double maxSpeed) {
        double distance = distanceToNext;
        for (int i = next + 1; distance * CRUISE_BRAKING_FACTOR < maxSpeed && i < points.size() && !tight.get(i); i++) {
            distance += points.get(i - 1).distanceTo(points.get(i));
        }
        return Math.min(maxSpeed, Math.max(0.05, distance * CRUISE_BRAKING_FACTOR));
    }

    void advance() {
        if (next < points.size() - 1) {
            next++;
        }
    }

    // ------------------------------------------------------------------ 道を決める

    /** from から goal までの、壁を抜けない道（見つからなければ null）。 */
    @Nullable
    static DroneRoute plan(ServerLevel level, Vec3 from, Vec3 goal) {
        BlockPos start = startCell(level, from);
        if (start == null) return null;
        BlockPos end = BlockPos.containing(goal.x, goal.y + 0.05, goal.z);
        double hx = goal.x - from.x, hz = goal.z - from.z;
        boolean partial = hx * hx + hz * hz > (double) CRUISE_LEG * CRUISE_LEG;
        boolean endLoaded = LoadedChunks.at(level, end);
        if (endLoaded && !free(level, end)) return null;
        if (partial || !endLoaded) {
            if (partial && endLoaded && !sky(level, end) && search(level, end, null) == null) return null;
            List<BlockPos> exit = sky(level, start) ? List.of(start) : search(level, start, null);
            if (exit == null) return null;
            List<Vec3> points = new ArrayList<>();
            List<Boolean> tight = new ArrayList<>();
            addSmoothed(level, from, exit, points, tight, true);
            Vec3 top = Vec3.atBottomCenterOf(exit.get(exit.size() - 1));
            Vec3 cruiseEnd = new Vec3(goal.x, Math.max(top.y, goal.y), goal.z);
            if (partial) {
                double remaining = Math.hypot(goal.x - top.x, goal.z - top.z);
                double fraction = Math.min(1, CRUISE_LEG / remaining);
                cruiseEnd = new Vec3(Mth.lerp(fraction, top.x, goal.x), top.y, Mth.lerp(fraction, top.z, goal.z));
            }
            for (Vec3 p : terrain(level, top, cruiseEnd)) {
                points.add(p); tight.add(false);
            }
            return new DroneRoute(points, tight, partial);
        }
        List<Vec3> points = new ArrayList<>();
        List<Boolean> tight = new ArrayList<>();
        // A nearby clear docking approach needs no grid detour toward the floor.
        if (from.distanceToSqr(goal) <= (double) NEAR * NEAR && clearLine(level, from, goal)) {
            return new DroneRoute(List.of(goal), List.of(true));
        }
        if (hx * hx + hz * hz <= (double) NEAR * NEAR) {
            List<BlockPos> direct = search(level, start, end);
            if (direct != null) {
                addSmoothed(level, from, direct, points, tight, true);
                points.add(goal);
                tight.add(true);
                return new DroneRoute(points, tight);
            }
        }
        List<BlockPos> exit = sky(level, start) ? List.of(start) : search(level, start, null);
        List<BlockPos> entry = sky(level, end) ? List.of(end) : search(level, end, null);
        if (exit == null || entry == null) {
            return null;
        }
        entry = new ArrayList<>(entry);
        Collections.reverse(entry);                       // 空の見える所から目的地へ
        BlockPos out = exit.get(exit.size() - 1), in = entry.get(0);
        addSmoothed(level, from, exit, points, tight, true);
        Vec3 top = Vec3.atBottomCenterOf(out), down = Vec3.atBottomCenterOf(in);
        for (Vec3 p : terrain(level, top, down)) {
            points.add(p);
            tight.add(false);
        }
        addSmoothed(level, points.get(points.size() - 1), entry, points, tight, true);
        points.add(goal);
        tight.add(true);
        return new DroneRoute(points, tight);
    }

    /** 壁を抜けて飛べるドローンの道: 目的地の少し上へまっすぐ近道し（途中の壁や地面は抜ける）、そこから降りる。 */
    static DroneRoute straight(ServerLevel level, Vec3 from, Vec3 goal) {
        List<Vec3> points = new ArrayList<>();
        List<Boolean> tight = new ArrayList<>();
        Vec3 above = goal.add(0, 1.5, 0);
        if (from.distanceToSqr(above) > 4) {
            points.add(above);
            tight.add(false);
        }
        points.add(goal);
        tight.add(true);
        return new DroneRoute(points, tight);
    }

    /**
     * 地形に沿った巡航の点（from と to はどちらも空の見える所）。1ブロックごとに地面（葉を除く）の高さ＋CLEARANCE と、葉の上＋LEAF_GAP の高いほうを調べ、
     * 前後 RISE_AHEAD ブロックのいちばん高い所に合わせて（高い所の手前から上がり、過ぎてから下がる）、4ブロックごとに点を置く。
     * 点の間は、両端のどちらの高さも、その間の地形より上になる。
     */
    static List<Vec3> terrain(ServerLevel level, Vec3 from, Vec3 to) {
        double len = Math.sqrt((to.x - from.x) * (to.x - from.x) + (to.z - from.z) * (to.z - from.z));
        int n = Math.max(1, (int) Math.ceil(len));
        double[] want = new double[n + 1];
        double known = Math.max(from.y, to.y);
        int previousX = Integer.MIN_VALUE, previousZ = Integer.MIN_VALUE;
        LevelChunk chunk = null;
        for (int i = 0; i <= n; i++) {
            double k = i / (double) n;
            int x = Mth.floor(Mth.lerp(k, from.x, to.x));
            int z = Mth.floor(Mth.lerp(k, from.z, to.z));
            // 読み込まれていない所は、わかっている高さで（実体はそこへ入ると見えない飛行になる）
            int cx = x >> 4, cz = z >> 4;
            if (cx != previousX || cz != previousZ) {
                chunk = LoadedChunks.get(level, cx, cz);
                previousX = cx;
                previousZ = cz;
            }
            // LevelChunk が返すのは地表の高さ。Level.getHeight と同じく1つ上を起点にする。
            want[i] = chunk == null ? known : Math.max(
                    chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1 + CLEARANCE,
                    chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1 + LEAF_GAP);
        }
        double ceiling = level.getMaxBuildHeight() - 2;
        List<Vec3> out = new ArrayList<>();
        for (int i = 0; i <= n; i = i == n ? n + 1 : Math.min(n, i + 4)) {
            double y = level.getMinBuildHeight();
            for (int j = Math.max(0, i - RISE_AHEAD); j <= Math.min(n, i + RISE_AHEAD); j++) {
                y = Math.max(y, want[j]);
            }
            if (i == 0) {
                y = Math.max(y, from.y);
            }
            if (i == n) {
                y = Math.max(y, to.y);
            }
            double k = i / (double) n;
            out.add(new Vec3(Mth.lerp(k, from.x, to.x), Math.min(ceiling, y), Mth.lerp(k, from.z, to.z)));
        }
        return out;
    }

    // ------------------------------------------------------------------ マス

    /** ドローンがいられるマスか（読み込まれていて、ぶつかる形がなく、溶岩でない）。 */
    static boolean free(ServerLevel level, BlockPos p) {
        if (p.getY() < level.getMinBuildHeight() || p.getY() >= level.getMaxBuildHeight() - 1) return false;
        var chunk = LoadedChunks.get(level, p.getX() >> 4, p.getZ() >> 4);
        if (chunk == null) return false;
        BlockState s = chunk.getBlockState(p);
        return s.getCollisionShape(level, p).isEmpty() && !s.getFluidState().is(FluidTags.LAVA);
    }

    /** 空の見える所か（その列でいちばん高い、動きをさえぎるブロックより上）。 */
    static boolean sky(ServerLevel level, BlockPos p) {
        var chunk = LoadedChunks.get(level, p.getX() >> 4, p.getZ() >> 4);
        return chunk != null && p.getY() > chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX() & 15, p.getZ() & 15);
    }

    /** 出発のマス（ドローンの足もと。少しめり込んでいれば、すぐ上の空いたマス）。 */
    @Nullable
    private static BlockPos startCell(ServerLevel level, Vec3 from) {
        BlockPos p = BlockPos.containing(from.x, from.y + 0.05, from.z);
        for (int i = 0; i < 3; i++, p = p.above()) {
            if (free(level, p)) {
                return p;
            }
        }
        return null;
    }

    /** ドローンが pos（足もと）にいて、ぶつからないか。 */
    static boolean clearAt(ServerLevel level, Vec3 pos) {
        return MotionChecks.clear(level, null, body(pos));
    }

    private static AABB body(Vec3 pos) {
        return new AABB(pos.x - HALF_WIDTH, pos.y + 0.03, pos.z - HALF_WIDTH, pos.x + HALF_WIDTH, pos.y + HEIGHT, pos.z + HALF_WIDTH);
    }

    /** a から b へまっすぐ飛んで、ぶつからないか。 */
    static boolean clearLine(ServerLevel level, Vec3 a, Vec3 b) {
        double len = a.distanceTo(b);
        int steps = Math.max(1, (int) Math.ceil(len / 0.2));
        // 始点とその直後が塞がっていれば、先の区間は調べない。
        boolean probe = steps >= 4;
        if (probe && (!clearAt(level, a) || !clearAt(level, a.lerp(b, 1.0 / steps)))) return false;
        return MotionChecks.clearPath(level, null, probe ? 2 : 0, steps, i -> body(a.lerp(b, i / (double) steps)));
    }

    /** マスの並びを、見通しのきく所を飛ばした点の並びにして足す（from は今いる所）。 */
    private static void addSmoothed(ServerLevel level, Vec3 from, List<BlockPos> cells, List<Vec3> points, List<Boolean> tight, boolean isTight) {
        Vec3 anchor = from;
        int i = 0;
        while (i < cells.size()) {
            int j = i;
            while (j + 1 < cells.size() && clearLine(level, anchor, Vec3.atBottomCenterOf(cells.get(j + 1)))) {
                j++;
            }
            Vec3 p = Vec3.atBottomCenterOf(cells.get(j));
            points.add(p);
            tight.add(isTight);
            anchor = p;
            i = j + 1;
        }
    }

    // ------------------------------------------------------------------ 探す

    /** Face steps first: {@link #sealedOff} reads only the first six. {@link DroneGridSearch} uses the same order. */
    static final int[][] STEPS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0},
            {1, 0, 1}, {1, 0, -1}, {-1, 0, 1}, {-1, 0, -1},
    };

    /**
     * start から、target（null なら空の見える所のどれか）までのマスの並び（start を含む。見つからなければ null）。
     * A*（target がないときは上へ向かうほど良いとする）。斜めは、両わきのマスも空いているときだけ。
     */
    @Nullable
    static List<BlockPos> search(ServerLevel level, BlockPos start, @Nullable BlockPos target) {
        if (target != null && (outsideRadius(start, target, SEARCH_RADIUS) || sealedOff(level, start, target))) {
            return null;
        }
        return new DroneGridSearch(level, start, target, SEARCH_RADIUS, MAX_NODES, FLOOR_GAP, FLOOR_COST).find();
    }

    private static boolean outsideRadius(BlockPos a, BlockPos b, int radius) {
        return Math.abs(a.getX() - b.getX()) > radius || Math.abs(a.getY() - b.getY()) > radius
                || Math.abs(a.getZ() - b.getZ()) > radius;
    }

    /** Prove that a small enclosed goal component excludes the source. Every legal diagonal also
     * has an open orthogonal side, so the six face neighbors suffice to test connectivity. */
    private static boolean sealedOff(ServerLevel level, BlockPos start, BlockPos target) {
        if (start.equals(target) || sky(level, target)) return false;
        var pending = new LongArrayList();
        var tested = new LongOpenHashSet();
        pending.add(target.asLong());
        tested.add(target.asLong());
        var neighbor = new BlockPos.MutableBlockPos();
        while (!pending.isEmpty()) {
            BlockPos p = BlockPos.of(pending.removeLong(pending.size() - 1));
            for (int i = 0; i < 6; i++) {
                int[] d = STEPS[i];
                neighbor.set(p.getX() + d[0], p.getY() + d[1], p.getZ() + d[2]);
                if (neighbor.equals(start)) return false;
                long key = neighbor.asLong();
                if (!tested.add(key) || !free(level, neighbor)) continue;
                // Once outside this small box the result is unknown. Run the normal A*.
                if (outsideRadius(neighbor, target, 2)) return false;
                pending.add(key);
            }
        }
        return true;
    }
}
