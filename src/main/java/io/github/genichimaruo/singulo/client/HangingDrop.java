package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 重力懸垂タンクにぶら下がる液体。形の決まった格子を一度だけ GPU へ送り、半径・波・ふらつきはシェーダー（{@code hanging_drop.vsh}）が計算する。
 * 表の面だけを描くので、面どうしは並べ替えず、段の順（上から・下から）をカメラの高さで選ぶ。
 */
final class HangingDrop {
    @Nullable
    private static ShaderInstance shader;
    /** 粗さ（近い・遠い）× 段の順（上から・下から）。 */
    private static final VertexBuffer[] MESHES = new VertexBuffer[4];

    /** このフレームに描く液体。 */
    private static final List<Drop> DROPS = new ArrayList<>();

    /** 液体1つ。pose は視点座標へ、middle は真ん中の位置、light は明るさ、above はカメラが真ん中より上にあるか。 */
    private record Drop(Matrix4f pose, Vector3f middle, TextureAtlasSprite sprite, float length, float radius, float time, int tint, int alpha,
                        int light, float wobble, float swayX, float swayZ, float top, float axisZ, boolean near, boolean above) {}

    private HangingDrop() {}

    static void registerShaders(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("hanging_drop"), DefaultVertexFormat.POSITION_TEX),
                    s -> shader = s);
        } catch (IOException e) {
            // 読めなければ、頂点を CPU で作る描き方で続ける
            Singulo.LOGGER.error("懸垂タンクの液体のシェーダーを読めなかった", e);
        }
    }

    /** ワールドの中の、ふつうの入れ物へ描くときだけ使う（ほかの入れ物は、描く時機や描き方を差し替えていることがある）。 */
    static boolean available(MultiBufferSource buffers) {
        return shader != null && FxBatch.available() && GlowDepth.inWorld()
                && buffers == Minecraft.getInstance().renderBuffers().bufferSource();
    }

    /** ワールドを出るとき。 */
    static void clear() {
        DROPS.clear();
        for (int i = 0; i < MESHES.length; i++) {
            if (MESHES[i] != null) MESHES[i].close();
            MESHES[i] = null;
        }
    }

    /** 描く液体に加える（{@link GlowDepth} が、固体のあと・光の前に {@link #drawAll} を呼ぶ）。 */
    static void add(PoseStack.Pose pose, TextureAtlasSprite sprite, float top, float axisZ, float length, float radius, float time,
                    int tint, int alpha, int light, float wobble, float swayX, float swayZ, boolean near) {
        var m = new Matrix4f(pose.pose());
        // 姿勢はカメラの向きまで含むので、上下はタンクの座標に戻したカメラの位置で見る
        boolean above = new Matrix4f(m).invertAffine().transformPosition(new Vector3f()).y > top - length / 2;
        DROPS.add(new Drop(m, m.transformPosition(0, top - length / 2, axisZ, new Vector3f()), sprite, length, radius, time, tint, alpha,
                light, wobble, swayX, swayZ, top, axisZ, near, above));
        GlowDepth.needGlowPass();
    }

    /** たまっている液体を、遠い順に描く（タンクが並んでいるとき、奥の液体が手前の液体越しに見えるように）。 */
    static void drawAll() {
        if (DROPS.isEmpty()) return;
        // 最後に引かれた描き方（奥の固体かもしれない）を先に描き切る
        Minecraft.getInstance().renderBuffers().bufferSource().endLastBatch();
        DROPS.sort(Comparator.comparingDouble(d -> -d.middle.lengthSquared()));
        RenderType type = RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
        type.setupRenderState();
        try {
            if (shader != null) DROPS.forEach(drop -> draw(shader, drop));
            VertexBuffer.unbind();
        } finally {
            type.clearRenderState();
            DROPS.clear();
        }
    }

    private static void draw(ShaderInstance program, Drop d) {
        var sprite = d.sprite;
        program.safeGetUniform("Pose").set(d.pose);
        program.safeGetUniform("Shape").set(d.length, d.radius, d.wobble, d.top);
        program.safeGetUniform("Sway").set(d.swayX, d.swayZ, Mth.positiveModulo(d.time * 1.7F, Mth.TWO_PI),
                Mth.positiveModulo(d.time * 0.8F, Mth.TWO_PI));
        program.safeGetUniform("AxisZ").set(d.axisZ);
        program.safeGetUniform("Tint").set((d.tint >> 16 & 255) / 255F, (d.tint >> 8 & 255) / 255F, (d.tint & 255) / 255F, d.alpha / 255F);
        program.safeGetUniform("Sprite").set(sprite.getU0(), sprite.getV0(), sprite.getU1() - sprite.getU0(), sprite.getV1() - sprite.getV0());
        program.safeGetUniform("Light").set((float) (d.light & 0xFFFF), (float) (d.light >> 16 & 0xFFFF));
        // カメラが滴の真ん中より上なら、奥になる下の段から
        VertexBuffer mesh = mesh(d.near, d.above);
        mesh.bind();
        FxBatch.apply(program, FxBatch.Look.LIT);
        mesh.draw();
        program.clear();
    }

    private static VertexBuffer mesh(boolean near, boolean upward) {
        int slot = (near ? 0 : 2) + (upward ? 1 : 0);
        if (MESHES[slot] == null) {
            int segments = near ? 24 : 12, rings = near ? 18 : 8;
            var out = Tesselator.getInstance().getBuilder();
            out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int k = 0; k < rings; k++) {
                int j = upward ? rings - 1 - k : k;
                float s0 = j / (float) rings, s1 = (j + 1) / (float) rings;
                float v0 = (j % 4) / 4F, v1 = v0 + 0.25F;           // 流体の絵を4マスごとに繰り返す
                for (int i = 0; i < segments; i++) {
                    float a0 = i / (float) segments, a1 = (i + 1) / (float) segments;
                    float u0 = (i % 4) / 4F, u1 = u0 + 0.25F;
                    out.vertex(a0, s0, 0).uv(u0, v0).endVertex();
                    out.vertex(a1, s0, 0).uv(u1, v0).endVertex();
                    out.vertex(a1, s1, 0).uv(u1, v1).endVertex();
                    out.vertex(a0, s1, 0).uv(u0, v1).endVertex();
                }
            }
            MESHES[slot] = new VertexBuffer(VertexBuffer.Usage.STATIC);
            MESHES[slot].bind();
            MESHES[slot].upload(out.end());
            VertexBuffer.unbind();
        }
        return MESHES[slot];
    }
}
