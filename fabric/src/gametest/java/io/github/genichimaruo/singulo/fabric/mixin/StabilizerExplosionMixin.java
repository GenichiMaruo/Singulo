package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.fabric.CatalystDevice;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** GameTest only. The vanilla entity pass has already run. Only remove protected block positions. */
@Mixin(Explosion.class)
abstract class StabilizerExplosionMixin {
    @Shadow @Final private Level level;
    @Shadow public abstract List<BlockPos> getToBlow();

    @Inject(method = "finalizeExplosion", at = @At("HEAD"))
    private void singulo$keepStabilizedBlocks(boolean particles, CallbackInfo ci) {
        if (!level.isClientSide) CatalystDevice.filterDamage(level, getToBlow());
    }
}
