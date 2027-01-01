package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.genichimaruo.singulo.client.RayleighLighting;
import net.fabricmc.fabric.impl.client.indigo.Indigo;
import net.fabricmc.fabric.impl.client.indigo.renderer.aocalc.AoCalculator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Indigo averages four 8-bit natural sky values. RayleighSmoothLightMixin adds the panel light per face afterward. */
@Mixin(value = AoCalculator.class, remap = false)
abstract class IndigoSkyLightMixin {
    @ModifyReturnValue(method = "getLightmapCoordinates", at = @At("RETURN"))
    private static int singulo$naturalSky(int packed, BlockAndTintGetter view, BlockState state, BlockPos pos) {
        // By default Indigo reads the combined SKY channel directly. In legacy mode
        // it goes through LevelRenderer, where the two contributions are already split.
        if ((packed & 0x00F00000) != 0 && Indigo.FIX_EMISSIVE_LIGHTING) {
            packed = RayleighLighting.pack(view, pos, packed);
        }
        return packed & ~RayleighLighting.NOON;
    }
}
