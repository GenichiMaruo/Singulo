package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.genichimaruo.singulo.client.PreviewLighting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** AE2 draws these recipe widgets through a terrain render type, but the geometry is a GUI preview. */
@Pseudo
@Mixin(targets = "appeng.integration.modules.jeirei.FluidBlockRendering", remap = false)
public abstract class Ae2FluidPreviewLightingMixin {
    @WrapMethod(method = "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/level/material/Fluid;IIII)V",
            remap = false, require = 0)
    private static void singulo$previewFluid(GuiGraphics graphics, Fluid fluid, int x, int y, int width, int height,
            Operation<Void> original) {
        PreviewLighting.render(() -> original.call(graphics, fluid, x, y, width, height));
    }
}
