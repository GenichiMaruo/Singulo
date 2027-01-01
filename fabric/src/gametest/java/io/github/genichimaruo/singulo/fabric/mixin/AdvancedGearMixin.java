package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.android.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(targets = "io.github.genichimaruo.singulo.android.AdvancedAndroid", remap = false)
abstract class AdvancedGearMixin {
    // AdvancedAndroid has already applied its built-in multiplier to the unmodified base.
    @Inject(method = "maxCharge", at = @At("RETURN"), cancellable = true)
    private void singulo$advancedCapacity(CallbackInfoReturnable<Integer> info) {
        info.setReturnValue(AndroidGear.capacity((RuinAndroid)(Object)this, info.getReturnValue(), true));
    }
}
