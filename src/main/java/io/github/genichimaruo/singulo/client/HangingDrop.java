package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.Singulo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;

/**
 * 重力懸垂タンクにぶら下がる液体。CPU は長さ・太さ・ふらつきなどの値だけを送り、格子と半径・波はシェーダー（{@code hanging_drop.vsh}）が
 * 頂点の番号から作る。表の面だけを描くので、面どうしは並べ替えず、段の順（上から・下から）をカメラの高さで選ぶ。
 * タンクが並んでいるときの前後は、入れ物の {@link FxBatch} が真ん中の位置で並べる。
 */
record HangingDrop(Matrix4f pose, TextureAtlasSprite sprite, float length, float radius, float time, int tint, int alpha, int light, float wobble,
                   float swayX, float swayZ, float top, float axisZ, boolean near) implements FxBatch.Body {
    /** entityTranslucentCull と同じ描き方（形だけをシェーダーで作る）。 */
    private static final RenderPipeline PIPELINE = FxBatch.pipeline("hanging_drop", "core/hanging_drop")
            .withVertexShader(Singulo.id("core/hanging_drop")).withSampler("Sampler0").withSampler("Sampler2")
            .withUniform("Drop", UniformType.UNIFORM_BUFFER).withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withDepthStencilState(DepthStencilState.DEFAULT).withCull(true).build();

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(PIPELINE);
    }

    /** batch（{@link GlowDepth#liquid}）に、描く液体を加える。 */
    static void add(FxBatch batch, PoseStack.Pose pose, TextureAtlasSprite sprite, float top, float axisZ, float length, float radius, float time,
                    int tint, int alpha, int light, float wobble, float swayX, float swayZ, boolean near) {
        var m = new Matrix4f(pose.pose());
        Vector3f middle = m.transformPosition(0, top - length / 2, axisZ, new Vector3f());
        batch.body(middle.x, middle.y, middle.z, new HangingDrop(m, sprite, length, radius, time, tint, alpha, light, wobble, swayX, swayZ, top, axisZ, near));
    }

    @Override
    public FxBatch.Body moved(Matrix4f transform) {
        return new HangingDrop(new Matrix4f(transform).mul(pose), sprite, length, radius, time, tint, alpha, light, wobble, swayX, swayZ, top, axisZ, near);
    }

    @Override
    public void draw(FxBatch.Look look) {
        int segments = near ? 24 : 12, rings = near ? 18 : 8;
        // カメラが滴の真ん中より上なら、奥になる下の段から
        boolean upward = pose.transformPosition(0, top - length / 2, axisZ, new Vector3f()).y < 0;
        var transform = FxBatch.transform(0);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var uniform = Std140Builder.onStack(stack, 160).putMat4f(pose)
                    .putVec4(length, radius, wobble, top)
                    .putVec4(swayX, swayZ, Mth.positiveModulo(time * 1.7F, Mth.TWO_PI), Mth.positiveModulo(time * 0.8F, Mth.TWO_PI))
                    .putVec4((tint >> 16 & 255) / 255F, (tint >> 8 & 255) / 255F, (tint & 255) / 255F, alpha / 255F)
                    .putVec4(sprite.getU0(), sprite.getV0(), sprite.getU1() - sprite.getU0(), sprite.getV1() - sprite.getV0())
                    .putVec4(light & 0xFFFF, light >> 16 & 0xFFFF, axisZ, 0)
                    .putVec4(segments, rings, upward ? 1 : 0, 0);
            var mc = Minecraft.getInstance();
            var atlas = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
            try (GpuBuffer data = RenderSystem.getDevice().createBuffer(() -> "Singulo hanging liquid", GpuBuffer.USAGE_UNIFORM, uniform.get());
                 var pass = FxBatch.pass("Singulo hanging liquid")) {
                pass.setPipeline(PIPELINE);
                pass.setUniform("DynamicTransforms", transform);
                pass.setUniform("Drop", data);
                pass.bindTexture("Sampler0", atlas.getTextureView(), atlas.getSampler());
                pass.bindTexture("Sampler2", mc.gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                FxBatch.quads(pass, segments * rings, 1);
            }
        }
    }
}
