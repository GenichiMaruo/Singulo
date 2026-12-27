package io.github.genichimaruo.singulo.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 透ける地形（ガラス・水）を、画面のどこで、どの奥行きまで重ね終えたか。まだ掛けていないレンズの範囲では、そのレンズより奥の物だけを
 * 重ねる（手前の物まで重ねると、そのレンズが一緒に歪めてしまう）。画面をレンズの範囲の縁で区画に分け、区画ごとに重ね終えた奥行きを
 * 覚えるので、同じ物を2度重ねず、もう重ねた区画は描き直さない。
 */
final class LensTerrainCells {
    /** レンズの描く範囲（UV）と、中心の深度バッファの値。 */
    record Lens(float minX, float minY, float maxX, float maxY, float depth) {
        private float area() {
            return (maxX - minX) * (maxY - minY);
        }

        private boolean covers(float x0, float y0, float x1, float y1) {
            return minX <= x0 && maxX >= x1 && minY <= y0 && maxY >= y1;
        }

        private boolean touches(float x0, float y0, float x1, float y1) {
            return minX < x1 && maxX > x0 && minY < y1 && maxY > y0;
        }
    }

    /** 画面の範囲（UV）と、そこで重ねる地形の深度バッファの値（near 以上 far 未満）。 */
    record Cell(float minX, float minY, float maxX, float maxY, float near, float far) {}

    /** まだ何も重ねていない（深度バッファの値はいつも 1 以下）。 */
    static final float NONE = 2;
    static final List<Cell> EVERYTHING = List.of(new Cell(0, 0, 1, 1, 0, NONE));
    /** 区画はレンズの数の2乗で増えるので、画面で大きいものからこの数だけで分ける。残りの小さなレンズの範囲では、手前の物を先に重ねない。 */
    static final int MAX_LENSES = 24;

    private final float[] xs, ys;
    private final float[] resolved;

    /** lenses はこのフレームに掛けるレンズすべて。 */
    LensTerrainCells(List<Lens> lenses) {
        List<Lens> split = lenses;
        if (lenses.size() > MAX_LENSES) {
            split = lenses.stream().sorted(Comparator.comparingDouble(l -> -l.area())).limit(MAX_LENSES).toList();
        }
        xs = edges(split, true);
        ys = edges(split, false);
        resolved = new float[(xs.length - 1) * (ys.length - 1)];
        Arrays.fill(resolved, NONE);
    }

    /** 奥行き outside より奥の物を重ねる区画。まだ掛けていないレンズ pending の範囲では、そのうちいちばん奥のレンズより奥の物だけ。 */
    List<Cell> behind(float outside, List<Lens> pending) {
        return advance((x0, y0, x1, y1) -> {
            float near = outside;
            for (Lens lens : pending) if (lens.touches(x0, y0, x1, y1)) near = Math.max(near, lens.depth);
            return near;
        });
    }

    /** これから掛けるレンズ（画面で重ならないもの）の範囲で、それぞれのレンズより奥の物を重ねる区画。 */
    List<Cell> behindEach(List<Lens> lenses) {
        return advance((x0, y0, x1, y1) -> {
            for (Lens lens : lenses) if (lens.covers(x0, y0, x1, y1)) return lens.depth;
            return NONE;
        });
    }

    /** 残りをすべて重ねる区画。もう何も残っていない区画も含めて、画面全体を覆う。 */
    List<Cell> rest() {
        return advance((x0, y0, x1, y1) -> 0, true);
    }

    private interface Limit {
        float at(float x0, float y0, float x1, float y1);
    }

    private List<Cell> advance(Limit limit) {
        return advance(limit, false);
    }

    private List<Cell> advance(Limit limit, boolean everywhere) {
        List<Cell> cells = new ArrayList<>();
        int columns = xs.length - 1;
        for (int row = 0; row + 1 < ys.length; row++) {
            float y0 = ys[row], y1 = ys[row + 1];
            Cell open = null;
            for (int column = 0; column < columns; column++) {
                int at = row * columns + column;
                float near = limit.at(xs[column], y0, xs[column + 1], y1), far = resolved[at];
                if (near >= far && !everywhere) {
                    if (open != null) cells.add(open);
                    open = null;
                    continue;
                }
                resolved[at] = near;
                if (open != null && open.near == near && open.far == far) {
                    open = new Cell(open.minX, y0, xs[column + 1], y1, near, far);
                } else {
                    if (open != null) cells.add(open);
                    open = new Cell(xs[column], y0, xs[column + 1], y1, near, far);
                }
            }
            if (open != null) cells.add(open);
        }
        return cells;
    }

    /** 画面の端とレンズの範囲の縁を、重なりなく小さい順に。 */
    private static float[] edges(List<Lens> lenses, boolean horizontal) {
        float[] edges = new float[lenses.size() * 2 + 2];
        int n = 0;
        edges[n++] = 0;
        edges[n++] = 1;
        for (Lens lens : lenses) {
            edges[n++] = clamp(horizontal ? lens.minX : lens.minY);
            edges[n++] = clamp(horizontal ? lens.maxX : lens.maxY);
        }
        Arrays.sort(edges);
        int unique = 1;
        for (int i = 1; i < n; i++) if (edges[i] != edges[unique - 1]) edges[unique++] = edges[i];
        return Arrays.copyOf(edges, unique);
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
