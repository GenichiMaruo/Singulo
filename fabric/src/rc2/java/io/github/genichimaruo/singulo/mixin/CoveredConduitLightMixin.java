package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.cable.CoveredConduitBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the vanilla section-enabled check after looking up cover emission. */
@Mixin(BlockLightEngine.class)
public abstract class CoveredConduitLightMixin {
    @ModifyExpressionValue(method = "getEmission", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getLightEmission()I"))
    private int singulo$coverEmission(int original, long pos, BlockState state) {
        return state.getBlock() instanceof CoveredConduitBlock && ConduitCover.inlaid(state)
                ? ConduitCover.emittedLight(this, pos) : original;
    }
}
