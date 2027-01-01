package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.android.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value = FieldMenu.class, remap = false)
abstract class GearMenuMixin implements AndroidGear.Binding {
    @Shadow @Final private RuinAndroid unit;
    @Override public RuinAndroid singulo$subject() { return unit; }

    @Inject(method = "onDeath", at = @At("RETURN"))
    private static void singulo$equipment(RuinAndroid unit, CallbackInfo info) {
        AndroidGear.release(unit);
    }
}
