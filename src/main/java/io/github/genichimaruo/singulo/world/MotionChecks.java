package io.github.genichimaruo.singulo.world;

import java.util.function.IntFunction;
import org.jspecify.annotations.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** 移動・設置の候補を、周囲のチャンクの生成を待たずに調べる。 */
public final class MotionChecks {
    private MotionChecks() {}

    /** バニラの BlockCollisions は、箱から張り出す柵やピストンなどを拾うために隣のマスまで読む。 */
    public static boolean clear(Level level, @Nullable Entity entity, AABB box) {
        return LoadedChunks.area(level,
                Mth.floor(box.minX - 1.0E-7) - 1, Mth.floor(box.minZ - 1.0E-7) - 1,
                Mth.floor(box.maxX + 1.0E-7) + 1, Mth.floor(box.maxZ + 1.0E-7) + 1)
                && level.noCollision(entity, box);
    }

    /**
     * 直線上を順番に進む同じ大きさの箱。両端を包む箱が空ならその間の各歩も空。
     * 角にだけ障害物がある場合を区別するため、当たった区間だけを分け、最後は元の刻みで確かめる。
     */
    public static boolean clearPath(Level level, @Nullable Entity entity, int from, int to, IntFunction<AABB> at) {
        AABB start = at.apply(from);
        if (from == to) return clear(level, entity, start);
        return section(level, entity, from, to, at, start, at.apply(to));
    }

    private static boolean section(Level level, @Nullable Entity entity, int from, int to, IntFunction<AABB> at,
                                   AABB start, AABB end) {
        int span = to - from;
        // 長距離は分割し、斜め移動で各歩の合計よりずっと広い範囲を調べない。
        if (span < 256) {
            AABB swept = start.minmax(end);
            if (swept.getXsize() * swept.getYsize() * swept.getZsize() <= 4.0 * (span + 1)
                    && clear(level, entity, swept)) return true;
        }
        if (span >= 4) {
            int mid = from + span / 2;
            return section(level, entity, from, mid, at, start, at.apply(mid))
                    && section(level, entity, mid + 1, to, at, at.apply(mid + 1), end);
        }
        if (!clear(level, entity, start)) return false;
        for (int i = from + 1; i < to; i++) {
            if (!clear(level, entity, at.apply(i))) return false;
        }
        return clear(level, entity, end);
    }
}
