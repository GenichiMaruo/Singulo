package io.github.genichimaruo.singulo.world;

import javax.annotation.Nullable;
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
}
