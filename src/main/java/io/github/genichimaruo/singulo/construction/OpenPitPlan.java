package io.github.genichimaruo.singulo.construction;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

/**
 * 露天採掘場の形。地表から4段ずつ（ベンチ）掘り下げ、ベンチごとに外周を内側へ寄せる。
 * 最大で80×80マスを岩盤まで掘るので、対象ブロックの一覧は持たず、段と区画から座標を求める。
 */
public final class OpenPitPlan {
    public static final int BENCH = 4, TILE = 5;
    /** 地表より上で撤去する高さ。丘や木はここまで。 */
    public static final int RISE = 32;
    public static final int MIN_SIDE = 8, SIDE_LIMIT = 80, MAX_STEP = 2, MIN_DEPTH = 1;
    /** 壁を寄せても、この幅より狭い底は掘らない。 */
    static final int MIN_FLOOR = 3;

    /** 画面で決める形。左右は正面から見て右がプラス。 */
    public record Settings(int width, int length, int depth, int step, int offset) {
        static final Settings DEFAULT = new Settings(16, 16, 16, 1, 0);

        Settings clamp(int maxSide, int maxDepth) {
            int side = Math.max(MIN_SIDE, maxSide);
            int w = io.github.genichimaruo.singulo.compat.Legacy.clamp(width, MIN_SIDE, side), l = io.github.genichimaruo.singulo.compat.Legacy.clamp(length, MIN_SIDE, side);
            return new Settings(w, l, io.github.genichimaruo.singulo.compat.Legacy.clamp(depth, MIN_DEPTH, Math.max(MIN_DEPTH, maxDepth)), io.github.genichimaruo.singulo.compat.Legacy.clamp(step, 0, MAX_STEP),
                    io.github.genichimaruo.singulo.compat.Legacy.clamp(offset, w / 2 - w + 1, w / 2));
        }
    }

    public record Area(int x0, int z0, int x1, int z1) {
        public int width() { return x1 - x0 + 1; }
        public int length() { return z1 - z0 + 1; }
        public int cells() { return width() * length(); }
        Area inflate(int by) { return new Area(x0 - by, z0 - by, x1 + by, z1 + by); }
        public boolean contains(int x, int z) { return x >= x0 && x <= x1 && z >= z0 && z <= z1; }
    }

    public final BlockPos station;
    /** ステーションと採掘場の間の1マス。アンドロイドはここから飛び立ち、ここへ戻る。 */
    public final BlockPos gate;
    public final Settings settings;
    public final Direction back;
    public final Area rim;
    /** 地表の高さ（ステーションの足元のブロック）。 */
    public final int datum;
    public final int bottom;
    private LongSet chunks;

    public OpenPitPlan(BlockPos station, Direction back, Settings settings, int minBuildHeight) {
        this.station = station.immutable();
        this.back = back;
        this.settings = settings;
        gate = this.station.relative(back);
        datum = station.getY() - 1;
        // いちばん下の1段は残す。抜くと、アンドロイドや持ち主が奈落へ落ちる。
        bottom = Math.max(minBuildHeight + 1, datum - settings.depth + 1);
        var right = back.getClockWise();
        int first = settings.offset - settings.width / 2;
        var a = this.station.relative(back, 2).relative(right, first);
        var b = this.station.relative(back, 1 + settings.length).relative(right, first + settings.width - 1);
        rim = new Area(Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ()));
    }

    /** 地表のすぐ下を 0 とするベンチの番号。丘がある所は負になる。 */
    public int firstLift(int top) {
        return Math.min(0, Math.floorDiv(datum - top, BENCH));
    }

    public int lastLift() {
        int last = Math.max(0, Math.floorDiv(datum - bottom, BENCH));
        if (settings.step > 0) {
            last = Math.min(last, (Math.min(settings.width, settings.length) - MIN_FLOOR) / (2 * settings.step));
        }
        return last;
    }

    /** 高さ y を掘るベンチ。 */
    public int liftAt(int y) { return Math.floorDiv(datum - y, BENCH); }

    public int high(int lift) { return datum - BENCH * lift; }
    public int low(int lift) { return lift < 0 ? high(lift) - BENCH + 1 : Math.max(bottom, high(lift) - BENCH + 1); }

    /** 実際に掘り終わる深さ（地表からの段数）。壁を寄せると、設定した深さより先に底が閉じることがある。 */
    public int reachedDepth() { return Math.max(0, datum - low(lastLift()) + 1); }

    public Area area(int lift) {
        return rim.inflate(-Math.max(0, lift) * settings.step);
    }

    /** 採掘場のブロックに、地表より上の上限から順に付けた番号。掘らない場所なら -1。 */
    int index(BlockPos pos) {
        int row = datum + RISE - pos.getY();
        if (row < 0 || pos.getY() < bottom || !rim.contains(pos.getX(), pos.getZ())) return -1;
        return row * rim.cells() + (pos.getZ() - rim.z0) * rim.width() + pos.getX() - rim.x0;
    }

    /** ベンチの範囲の真上（真下）にいるか。 */
    public boolean covers(int lift, int x, int z) {
        return area(lift).contains(x, z);
    }

    /** lift 以降に残る体積。進み具合の分母だけに使い、空洞や水は区別しない。 */
    public long volumeFrom(int lift) {
        long total = 0;
        for (int i = lift, last = lastLift(); i <= last; i++) total += (long) area(i).cells() * Math.max(0, high(i) - low(i) + 1);
        return total;
    }

    public int tiles(int lift) {
        var area = area(lift);
        return io.github.genichimaruo.singulo.compat.Legacy.ceilDivPositiveInt(area.width(), TILE) * io.github.genichimaruo.singulo.compat.Legacy.ceilDivPositiveInt(area.length(), TILE);
    }

    public Area tile(int lift, int index) {
        var area = area(lift);
        int columns = io.github.genichimaruo.singulo.compat.Legacy.ceilDivPositiveInt(area.width(), TILE);
        int x = area.x0 + index % columns * TILE, z = area.z0 + index / columns * TILE;
        return new Area(x, z, Math.min(x + TILE - 1, area.x1), Math.min(z + TILE - 1, area.z1));
    }

    /** (x, z) が入る区画。ベンチの外なら -1。 */
    public int tileAt(int lift, int x, int z) {
        var area = area(lift);
        return area.contains(x, z) ? (x - area.x0) / TILE + (z - area.z0) / TILE * columns(lift) : -1;
    }

    /** 区画の1行の数。 */
    public int columns(int lift) {
        return io.github.genichimaruo.singulo.compat.Legacy.ceilDivPositiveInt(area(lift).width(), TILE);
    }

    /** 作業中に読み込んでおくチャンク。採掘場と外周1マスに、アンドロイドが出入りするステーションの周りを加える。 */
    public LongSet chunks() {
        if (chunks != null) return chunks;
        var result = new LongLinkedOpenHashSet();
        var ring = rim.inflate(1);
        for (int x = ring.x0 >> 4; x <= ring.x1 >> 4; x++) {
            for (int z = ring.z0 >> 4; z <= ring.z1 >> 4; z++) result.add(ChunkPos.asLong(x, z));
        }
        var home = new ChunkPos(station);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) result.add(ChunkPos.asLong(home.x + x, home.z + z));
        return chunks = LongSets.unmodifiable(result);
    }

    public AABB bounds() {
        return new AABB(rim.x0, bottom, rim.z0, rim.x1 + 1, datum + 2, rim.z1 + 1);
    }
}
