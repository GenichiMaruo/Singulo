package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.fabric.MixedPanelSlab;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Match the original mixed slab's source-height resistance without changing other blocks. */
@Mixin(ExplosionDamageCalculator.class)
abstract class MixedPanelSlabExplosionMixin {
    @Inject(method = "getBlockExplosionResistance", at = @At("HEAD"), cancellable = true)
    private void singulo$mixedPanelResistance(Explosion explosion, BlockGetter level, BlockPos pos, BlockState state,
                                              FluidState fluid, CallbackInfoReturnable<Optional<Float>> cir) {
        if (!(state.getBlock() instanceof MixedPanelSlab)) return;
        var exposed = MixedPanelSlab.half(state, explosion.center().y >= pos.getY() + 0.5);
        cir.setReturnValue(Optional.of(Math.max(exposed.getBlock().getExplosionResistance(), fluid.getExplosionResistance())));
    }
}
