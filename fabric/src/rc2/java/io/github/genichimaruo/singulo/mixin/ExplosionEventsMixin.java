package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.platform.event.GameEvents;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Explosion.class)
abstract class ExplosionEventsMixin {
    @Shadow @Final private Level level;
    @Unique private boolean singulo$shielded;

    @Inject(method = "explode", at = @At("HEAD"), cancellable = true)
    private void singulo$beforeExplosion(CallbackInfo ci) {
        singulo$shielded = GameEvents.cancelExplosion(level, (Explosion) (Object) this);
        if (singulo$shielded) ci.cancel();
    }

    @Inject(method = "finalizeExplosion", at = @At("HEAD"), cancellable = true)
    private void singulo$skipShieldedExplosion(boolean particles, CallbackInfo ci) {
        if (singulo$shielded) ci.cancel();
    }

    // At this point both candidate lists are ready but no entity has been damaged.
    @ModifyExpressionValue(method = "explode", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<Entity> singulo$filterDetonation(List<Entity> entities) {
        GameEvents.filterExplosion(level, ((Explosion) (Object) this).getToBlow(), entities);
        return entities;
    }
}
