package io.github.genichimaruo.singulo.platform.client.event;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;

/** Keep world-space transforms separate from the model stack, as in LevelRenderer. */
public record RenderLevelStageEvent(Stage getStage, PoseStack getPoseStack, Matrix4f getModelViewMatrix,
        Matrix4f getProjectionMatrix, Camera getCamera, Frustum getFrustum, DeltaTracker getPartialTick) {
    public enum Stage {
        AFTER_SKY, AFTER_CUTOUT_BLOCKS, AFTER_ENTITIES, AFTER_BLOCK_ENTITIES,
        AFTER_TRANSLUCENT_BLOCKS, AFTER_PARTICLES, AFTER_WEATHER, AFTER_LEVEL
    }

    public static RenderLevelStageEvent from(WorldRenderContext context, Stage stage) {
        PoseStack matrices = context.matrixStack();
        return new RenderLevelStageEvent(stage, matrices == null ? new PoseStack() : matrices,
                context.positionMatrix(), context.projectionMatrix(), context.camera(),
                context.frustum(), context.tickCounter());
    }
}
