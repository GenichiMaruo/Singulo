package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

/** Move ordinary Overworld clouds into the scene sampled by a Jet Forge lens, or behind late glow drawn together with any lens, or behind {@link GlowDepth#sky} glow. */
public final class JetCloudOrdering {
    private JetCloudOrdering() {}

    public static boolean prepare(LevelRenderer renderer, PoseStack pose, Matrix4f projection, Camera camera, float partialTick) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Level.OVERWORLD || mc.level.effects().getClass() != DimensionSpecialEffects.OverworldEffects.class
                || mc.options.getCloudsType() == CloudStatus.OFF || !GravitationalLensing.needsJetClouds()) {
            return false;
        }

        // Match the vanilla cloud draw's world/view matrices, shader, depth and render target.
        // Fabulous composites its cloud target over glow that left no depth, so these go into main; 1.20.1 binds that target
        // outside renderClouds, and vanilla still clears it this frame.
        // Clouds retain depth so closer clouds can still cover the jet; distant clouds are now lens input.
        var state = new LegacyGlState();
        var shader = RenderSystem.getShader();
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousActive = GlStateManager._getActiveTexture();
        int previousSampler = RenderSystem.getShaderTexture(0);
        float[] fogColor = RenderSystem.getShaderFogColor().clone();
        var modelView = RenderSystem.getModelViewStack();
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try (var bindings = new FramebufferBindings()) {
            mc.getMainRenderTarget().bindWrite(false);
            modelView.pushPose();
            try {
                modelView.mulPoseMatrix(pose.last().pose());
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setShader(GameRenderer::getPositionTexColorNormalShader);
                var at = camera.getPosition();
                renderer.renderClouds(pose, projection, partialTick, at.x, at.y, at.z);
            } finally {
                modelView.popPose();
                RenderSystem.applyModelViewMatrix();
            }
        } finally {
            RenderSystem.setShaderTexture(0, previousSampler);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.bindTexture(previousTexture);
            RenderSystem.activeTexture(previousActive);
            RenderSystem.setShader(() -> shader);
            GlStateManager._glUseProgram(program);
            RenderSystem.setShaderFogColor(fogColor[0], fogColor[1], fogColor[2], fogColor[3]);
            state.restore();
        }
        return true;
    }
}
