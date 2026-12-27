package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.genichimaruo.singulo.platform.client.model.BlockVertex;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.FaceBakery;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Consume the marker from models.py and place full-bright light in each baked vertex. */
@Mixin(FaceBakery.class)
abstract class EmissiveFaceMixin {
    @ModifyReturnValue(method = "bakeQuad", at = @At("RETURN"))
    private BakedQuad singulo$emission(BakedQuad quad) {
        if (quad.getTintIndex() != -0x53474C) return quad;
        var vertices = quad.getVertices();
        for (int i = BlockVertex.UV2; i < vertices.length; i += BlockVertex.STRIDE) {
            vertices[i] = LightTexture.FULL_BRIGHT;
        }
        return new BakedQuad(vertices, -1, quad.getDirection(), quad.getSprite(), quad.isShade());
    }
}
