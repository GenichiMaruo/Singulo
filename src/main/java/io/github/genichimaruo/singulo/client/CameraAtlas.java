package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** 撮影した面を表示先のテクスチャへ直接投影する。中間画像とCPUへの読み戻しは不要。 */
final class CameraAtlas implements AutoCloseable {
    private static ShaderInstance shader;
    private final int framebuffer = GlStateManager.glGenFramebuffers();
    private int width, height;

    static void registerShaders(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("camera_atlas"),
                    DefaultVertexFormat.POSITION_TEX), s -> shader = s);
        } catch (IOException ex) {
            Singulo.LOGGER.warn("Using CPU camera projection", ex);
        }
    }

    static boolean available() {
        return shader != null && !GravitationalLensing.shaderPackInUse();
    }

    /** 同じ解像度のカメラで描画先を共有し、撮影中だけ映像テクスチャを接続する。 */
    boolean begin(DynamicTexture output) {
        width = output.getPixels().getWidth();
        height = output.getPixels().getHeight();
        attach(output.getId());
        if (GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            detach();
            return false;
        }
        return true;
    }

    private void attach(int texture) {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, texture, 0);
    }

    void project(RenderTarget source, @Nullable CameraProjection map) {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        RenderSystem.viewport(0, 0, width, height);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.disableScissor();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.setShaderTexture(0, source.getColorTextureId());
        RenderSystem.setShader(() -> shader);
        // 0 = 上下半球、1 = 制御盤の正距円筒図、2 = 監視モニター
        shader.safeGetUniform("Projection").set(map == null ? 2 : map.preview ? 1 : 0);
        if (map != null) {
            shader.safeGetUniform("Local").set(new Matrix4f().rotation(map.inverse));
            shader.safeGetUniform("Radius").set((float) ArtificialSkyTexture.RADIUS);
        }
        var b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1, -1, 0).uv(0, 0).endVertex();
        b.vertex(1, -1, 0).uv(1, 0).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).endVertex();
        b.vertex(-1, 1, 0).uv(0, 1).endVertex();
        BufferUploader.drawWithShader(b.end());
    }

    void detach() {
        attach(0);
    }

    @Override
    public void close() {
        GlStateManager._glDeleteFramebuffers(framebuffer);
    }
}
