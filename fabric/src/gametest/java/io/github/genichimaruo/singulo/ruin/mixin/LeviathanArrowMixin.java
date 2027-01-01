package io.github.genichimaruo.singulo.ruin.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.ruin.LeviathanSegment;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Isolated server only. Leave vanilla block clipping, hit radius and nearest-hit selection intact. */
@Mixin(ProjectileUtil.class)
abstract class LeviathanArrowMixin {
    @ModifyExpressionValue(method = "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;"
            + "Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;"
            + "Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntities("
                    + "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private static List<Entity> singulo$leviathanTargets(List<Entity> targets, Level level, Entity projectile,
                                                         Vec3 start, Vec3 end, AABB area, Predicate<Entity> accepts) {
        if (projectile instanceof Arrow arrow && level instanceof ServerLevel server) {
            LeviathanSegment.addArrowTargets(targets, server, arrow, area, accepts);
        }
        return targets;
    }
}
