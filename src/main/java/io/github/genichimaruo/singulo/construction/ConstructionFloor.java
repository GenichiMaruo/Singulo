package io.github.genichimaruo.singulo.construction;

import java.util.Arrays;
import java.util.BitSet;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;

/**
 * 施工中の1機が、今の段で昇降口へ戻れる範囲を調べる。設計図か段が変わったら作り直す。
 * 四隣を毎回座標に変換して集合へ入れる代わりに、外周を含む床の通し番号を使う。
 */
public final class ConstructionFloor {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private final int x0, y, z0, width, depth;
    private final BlockPos[] cells;
    private final BlockPos[] queue;
    private final double[] heights;

    public ConstructionFloor(ConstructionPlan plan, int layer) {
        x0 = plan.low.getX();
        y = plan.low.getY() + layer;
        z0 = plan.low.getZ();
        width = plan.high.getX() - x0 + 1;
        depth = plan.high.getZ() - z0 + 1;
        cells = new BlockPos[width * depth];
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) cells[z * width + x] = new BlockPos(x0 + x, y, z0 + z);
        }
        queue = new BlockPos[cells.length + 1]; // 踊り場が床の外ならその1か所も起点になる。
        heights = new double[cells.length];
    }

    private int index(int x, int z) {
        int dx = x - x0, dz = z - z0;
        return dx >= 0 && dx < width && dz >= 0 && dz < depth ? dz * width + dx : -1;
    }

    private int index(BlockPos pos) {
        return pos.getY() == y ? index(pos.getX(), pos.getZ()) : -1;
    }

    /** 毎回の施工判断の先頭で呼ぶ。設置状況や他機の予約による通行不可（NaN）もその判断の中だけ覚える。 */
    public ToDoubleFunction<BlockPos> heights(ToDoubleFunction<BlockPos> read) {
        Arrays.fill(heights, Double.NEGATIVE_INFINITY);
        return pos -> {
            int i = index(pos);
            if (i < 0) return read.applyAsDouble(pos);
            if (heights[i] == Double.NEGATIVE_INFINITY) heights[i] = read.applyAsDouble(pos);
            return heights[i];
        };
    }

    /** 設置前と候補ごとの設置後を同時に比較できるよう、訪問済みの印だけは探索ごとに独立させる。 */
    public Predicate<BlockPos> connected(BlockPos landing, ToDoubleFunction<BlockPos> height, LivingEntity worker) {
        if (!Double.isFinite(height.applyAsDouble(landing))) return pos -> false;
        if (landing.getY() != y) return landing::equals;
        var open = new BitSet(cells.length);
        int start = index(landing);
        if (start >= 0) open.set(start);
        queue[0] = landing;
        int tail = 1;
        double step = worker.getStepHeight();
        double body = worker.getBbHeight();
        for (int head = 0; head < tail; head++) {
            BlockPos pos = queue[head];
            double here = height.applyAsDouble(pos);
            for (Direction side : SIDES) {
                int i = index(pos.getX() + side.getStepX(), pos.getZ() + side.getStepZ());
                if (i < 0 || open.get(i)) continue;
                BlockPos next = cells[i];
                double other = height.applyAsDouble(next);
                if (!Double.isFinite(other) || Math.abs(other - here) > step) continue;
                // 高い方に乗り移る瞬間は、低い方にも頭上の空間が要る。
                if (Math.max(here, other) + body > y + 2 && Math.min(here, other) <= y
                        && !worker.level().isEmptyBlock((here < other ? pos : next).above(2))) continue;
                open.set(i);
                queue[tail++] = next;
            }
        }
        return pos -> {
            int i = index(pos);
            return i < 0 ? landing.equals(pos) : open.get(i);
        };
    }
}
