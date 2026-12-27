package io.github.genichimaruo.singulo.platform.client.model;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;

/** Integer offsets into a 1.21.1 baked block vertex. */
public final class BlockVertex {
    public static final int STRIDE = DefaultVertexFormat.BLOCK.getVertexSize() / Integer.BYTES;
    public static final int POSITION = 0, COLOR = 3, UV0 = 4, UV2 = 6, NORMAL = 7;

    private BlockVertex() {}

    public static boolean emissive(BakedQuad quad) {
        return quad.getVertices()[UV2] == LightTexture.FULL_BRIGHT
                && quad.getSprite().contents().name().getNamespace().equals(Singulo.MODID);
    }
}
