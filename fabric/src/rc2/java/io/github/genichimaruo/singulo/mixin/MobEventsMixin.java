package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
abstract class MobEventsMixin {
    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void singulo$avoidGuard(LivingEntity target, CallbackInfo ci) {
        if (RuinAndroid.rejectsTarget((Mob) (Object) this, target)) ci.cancel();
    }
}
