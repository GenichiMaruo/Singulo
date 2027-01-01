package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.gravity.GravityEffects;
import io.github.genichimaruo.singulo.nature.Fulgurite;
import io.github.genichimaruo.singulo.platform.entity.LeviathanParts;
import io.github.genichimaruo.singulo.platform.event.GameEvents;
import io.github.genichimaruo.singulo.platform.event.MobGriefing;
import io.github.genichimaruo.singulo.reactor.ChargeBlast;
import io.github.genichimaruo.singulo.wormhole.WormholeTransit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
abstract class ServerLevelEventsMixin {
    @Inject(method = "addEntity", at = @At("HEAD"), cancellable = true)
    private void singulo$entityJoining(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity.isRemoved()) return;
        var level = (ServerLevel) (Object) this;
        if (ChargeBlast.cancelSpawn(level, entity)) cir.setReturnValue(false);
        else if (entity instanceof LightningBolt) Fulgurite.strike(level, entity.blockPosition());
    }

    @WrapOperation(method = "tickNonPassenger", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;tick()V"))
    private void singulo$transitProjectile(Entity entity, Operation<Void> tick) {
        if (entity instanceof Projectile shot && WormholeTransit.onEntityTick(shot)) return;
        MobGriefing.tick(entity, tick);
        if (entity instanceof LivingEntity living) GravityEffects.onEntityTick(living);
    }

    @WrapOperation(method = "tickPassenger", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;rideTick()V"))
    private void singulo$shieldPassenger(Entity entity, Operation<Void> tick) {
        MobGriefing.tick(entity, tick);
    }

    @Inject(method = "explode", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Explosion;interactsWithBlocks()Z"), cancellable = true)
    private void singulo$skipExplosionPacket(CallbackInfoReturnable<Explosion> cir, @Local Explosion explosion) {
        if (GameEvents.cancelExplosion((ServerLevel) (Object) this, explosion)) cir.setReturnValue(explosion);
    }

    @Inject(method = "getEntityOrPart", at = @At("RETURN"), cancellable = true)
    private void singulo$findSegment(int id, CallbackInfoReturnable<Entity> cir) {
        if (cir.getReturnValue() == null) cir.setReturnValue(LeviathanParts.find((ServerLevel) (Object) this, id));
    }
}
