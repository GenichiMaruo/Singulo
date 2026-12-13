package io.github.genichimaruo.singulo.construction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;

/** 平面の担当区画を、同じ位置から手の届く幅3・奥行き2のまとまりでたどる。 */
public record ConstructionStop(BlockPos stand, List<BlockPos> targets) {
    static List<ConstructionStop> sweep(ConstructionPlan plan, List<BlockPos> area) {
        if (area.isEmpty()) return List.of();
        var depth = area.stream().mapToInt(plan::depth).summaryStatistics();
        var width = area.stream().mapToInt(plan::column).summaryStatistics();
        // 離れた柱や外枠では、空白を横切るより現在地に近い部材から進める。
        int span = width.getMax() - width.getMin() + 1;
        if (area.size() * 2 < span * (depth.getMax() - depth.getMin() + 1)) return List.of();

        var stops = new ArrayList<ConstructionStop>();
        var ordered = new ArrayList<>(area);
        int far = depth.getMax();
        ordered.sort(Comparator.comparingInt((BlockPos p) -> (far - plan.depth(p)) / 2)
                .thenComparingInt(plan::column));
        int from = plan.column(plan.shaft);
        for (int start = 0; start < ordered.size();) {
            int band = (far - plan.depth(ordered.get(start))) / 2;
            int near = Math.max(depth.getMin(), far - 2 * band - 1);
            int end = start + 1;
            while (end < ordered.size() && plan.depth(ordered.get(end)) >= near) end++;
            // 前の帯を終えた側から折り返す。欠けた帯や横にずれた区画でも近い端から入る。
            var row = ordered.subList(start, end);
            int left = plan.column(row.get(0)), right = plan.column(io.github.genichimaruo.singulo.compat.Legacy.last(row));
            int sign = Math.abs(from - left) <= Math.abs(from - right) ? 1 : -1;
            if (sign < 0) Collections.reverse(row);
            for (int i = 0; i < row.size();) {
                var first = row.get(i);
                int x = plan.column(first);
                int remaining = sign > 0 ? right - x + 1 : x - left + 1;
                // 4列を3+1にすると端で余計に1歩必要。2+2にして両方とも内側に立つ。
                int take = remaining == 4 ? 2 : Math.min(3, remaining);
                int limit = i + 1;
                while (limit < row.size() && Math.abs(plan.column(row.get(limit)) - x) < take) limit++;
                int center = x + (take == 3 || remaining == 4 ? sign : 0);
                var stand = first.relative(plan.back, near - 1 - plan.depth(first))
                        .relative(plan.back.getClockWise(), center - x);
                var targets = row.subList(i, limit);
                // 奥の列を先に埋め、斜め方向への手の通り道になる正面の1個だけを最後に残す。
                targets.sort(Comparator.comparingInt((BlockPos p) -> {
                    if (plan.depth(p) != near) return 0;
                    int offset = (plan.column(p) - center) * sign;
                    return offset > 0 ? 1 : offset < 0 ? 2 : 3;
                }));
                stops.add(new ConstructionStop(stand, List.copyOf(targets)));
                from = center;
                i = limit;
            }
            start = end;
        }
        return List.copyOf(stops);
    }
}
