package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.sky.RayleighSky;
import io.github.genichimaruo.singulo.sky.ArtificialSkyBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class RayleighWeatherMixin {
    @Inject(method = "isRainingAt", at = @At("HEAD"), cancellable = true)
    private void singulo$clearSky(BlockPos pos, CallbackInfoReturnable<Boolean> ci) {
        if (ArtificialSkyBlocks.hasIsolatedSkyPanels() && RayleighSky.sunlit((Level) (Object) this, pos)) ci.setReturnValue(false);
    }
}
