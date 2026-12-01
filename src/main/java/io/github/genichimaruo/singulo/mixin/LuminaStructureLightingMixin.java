package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.genichimaruo.singulo.client.PreviewLighting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Lumina Multiblock's JEI preview draws its mesh independently of GuideME. */
@Pseudo
@Mixin(targets = "com.lumina.lmb.client.StructureMesh", remap = false)
public abstract class LuminaStructureLightingMixin {
    @WrapMethod(method = "drawView", remap = false, require = 0)
    private void singulo$preview(GuiGraphicsExtractor graphics, int x, int y, float zoom, float yaw,
                                 float pitch, int highlight, Operation<Void> original) {
        PreviewLighting.render(() -> original.call(graphics, x, y, zoom, yaw, pitch, highlight));
    }
}
