package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraOptics;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * Development-only directional terrain capture, based on the original CPU fallback.
 * The default path draws only terrain. The object fixture opts into a chest and pig pass.
 * Camera heads, recursive screens and atlas projection remain excluded.
 */
final class DirectionalTerrainCapture {
    static final int WIDTH = 320, HEIGHT = 180;

    static NativeImage capture(CameraBlockEntity camera, int yaw, int pitch, float partial) {
        return capture(camera, yaw, pitch, partial, null);
    }

    static NativeImage capture(CameraBlockEntity camera, int yaw, int pitch, float partial, CameraObjectTrial.Pass pass) {
        RenderSystem.assertOnRenderThread();
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || level.getBlockEntity(camera.getBlockPos()) != camera) {
            throw new IllegalArgumentException("Expected a camera in the loaded client world");
        }
        var mount = CameraOptics.mount(camera.facing());
        var look = new Quaternionf(mount).mul(CameraOptics.turn(yaw, pitch, 0));
        var lens = mount.transform(new Vector3f(0, 0, -1F / 16))
                .add(look.transform(new Vector3f(0, 0, -6F / 16)));
        var eye = camera.getBlockPos().getCenter().add(lens.x, lens.y, lens.z);
        var sky = level.getSkyColor(eye, partial);
        var projection = new Matrix4f().perspective(60 * Mth.DEG_TO_RAD, (float) WIDTH / HEIGHT,
                0.04F, CameraTerrain.RADIUS + 2);
        var view = new Matrix4f().rotation(new Quaternionf(look).conjugate());
        var terrainView = view.translate(-lens.x, -lens.y, -lens.z, new Matrix4f());
        NativeImage pixels = new NativeImage(WIDTH, HEIGHT, false);
        try (var state = new DrawState(); var terrain = new CameraTerrain()) {
            var target = new TextureTarget(WIDTH, HEIGHT, true, Minecraft.ON_OSX);
            try {
                terrain.update(level, camera.getBlockPos(), System.currentTimeMillis());
                RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
                RenderSystem.getModelViewStack().set(view);
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setShaderFogStart(CameraTerrain.RADIUS * 0.72F);
                RenderSystem.setShaderFogEnd(CameraTerrain.RADIUS - 1);
                RenderSystem.setShaderFogColor((float) sky.x, (float) sky.y, (float) sky.z);
                RenderSystem.disableScissor();
                RenderSystem.colorMask(true, true, true, true);
                RenderSystem.depthMask(true);
                target.setClearColor((float) sky.x, (float) sky.y, (float) sky.z, 1);
                target.clear(Minecraft.ON_OSX);
                target.bindWrite(true);
                RenderSystem.enableDepthTest();
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                terrain.draw(terrainView, projection, false);
                if (pass != null) {
                    pass.render(mc, terrain, eye, look, view, projection, partial);
                    target.bindWrite(true);
                }
                terrain.draw(terrainView, projection, true);
                target.bindRead();
                pixels.downloadTexture(0, true);
                target.unbindRead();
                pixels.flipY();
            } finally {
                target.destroyBuffers();
            }
        } catch (RuntimeException | Error ex) {
            pixels.close();
            throw ex;
        }
        return pixels;
    }

    private static final class DrawState implements AutoCloseable {
        private final int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        private final int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        private final int[] viewport = new int[4], scissor = new int[4];
        private final boolean scissorEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        private final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        private final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        private final boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        private final boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        private final boolean[] color = new boolean[4];
        private final float[] clear = new float[4];
        private final int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        private final int[] blendFactors = {
                GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
                GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA)
        };
        private final int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        private final int array = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        private final int element = GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING);
        private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        private final int active = GlStateManager._getActiveTexture();
        private final int[] textures = new int[12], shaderTextures = new int[12];
        private final net.minecraft.client.renderer.ShaderInstance shader = RenderSystem.getShader();
        private final Matrix4f projection = RenderSystem.getProjectionMatrix();
        private final VertexSorting sorting = RenderSystem.getVertexSorting();
        private final float[] fog = RenderSystem.getShaderFogColor().clone();
        private final float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        private final int packAlignment = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        private final double depthClear = GL11.glGetDouble(GL11.GL_DEPTH_CLEAR_VALUE);

        private DrawState() {
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissor);
            GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clear);
            java.nio.ByteBuffer mask = org.lwjgl.BufferUtils.createByteBuffer(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            for (int i = 0; i < color.length; i++) color[i] = mask.get(i) != 0;
            for (int i = 0; i < textures.length; i++) {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
                textures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                shaderTextures[i] = RenderSystem.getShaderTexture(i);
            }
            RenderSystem.activeTexture(active);
            RenderSystem.getModelViewStack().pushMatrix();
        }

        @Override
        public void close() {
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], fog[3]);
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            for (int i = 0; i < textures.length; i++) {
                RenderSystem.setShaderTexture(i, shaderTextures[i]);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
                RenderSystem.bindTexture(textures[i]);
            }
            RenderSystem.activeTexture(active);
            RenderSystem.setShader(() -> shader);
            GlStateManager._glUseProgram(program);
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, array);
            // A core-profile VAO 0 cannot have index-buffer state.
            if (vao != 0) GlStateManager._glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, element);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            RenderSystem.enableScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
            if (!scissorEnabled) RenderSystem.disableScissor();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.blendFuncSeparate(blendFactors[0], blendFactors[1], blendFactors[2], blendFactors[3]);
            RenderSystem.depthFunc(depthFunc);
            RenderSystem.depthMask(depthWrite);
            RenderSystem.colorMask(color[0], color[1], color[2], color[3]);
            RenderSystem.clearColor(clear[0], clear[1], clear[2], clear[3]);
            RenderSystem.clearDepth(depthClear);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, packAlignment);
        }
    }
}
