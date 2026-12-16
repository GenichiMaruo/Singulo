package io.github.genichimaruo.singulo.ruin;

import java.util.Comparator;
import org.jspecify.annotations.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * ブラックホール爆弾が効かないボス。設置型の爆弾は、開く前に影響の届かない所までブラックホールを飛ばす。
 * 飛ばす先は {@link io.github.genichimaruo.singulo.reactor.ChargeBlackHole} が決める。
 */
public interface BombDeflector {
    /** 飛ばすときの身ぶりと音。 */
    void onFlingHole(ServerLevel level);

    /** center から range 以内にいる、いちばん近い生きているボス。 */
    @Nullable
    static LivingEntity nearest(ServerLevel level, Vec3 center, double range) {
        return level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(center, 2 * range, 2 * range, 2 * range),
                        e -> e instanceof BombDeflector && e.isAlive() && !e.isDeadOrDying()
                                && e.getBoundingBox().distanceToSqr(center) <= range * range)
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(center))).orElse(null);
    }
}
