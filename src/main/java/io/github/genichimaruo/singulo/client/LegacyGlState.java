package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.system.MemoryStack;

/** Preserve GL state touched by private legacy framebuffer passes. */
final class LegacyGlState {
    private final boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
    private final boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
    private final int depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
    private final boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
    private final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
    private final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
    private final int stencil = GL11.glGetInteger(GL11.GL_STENCIL_WRITEMASK);
    private final int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
    private final int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
    private final int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
    private final int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
    private final int[] viewport = new int[4];
    private final boolean[] color = new boolean[4];

    LegacyGlState() {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        try (var memory = MemoryStack.stackPush()) {
            var mask = memory.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            for (int i = 0; i < color.length; i++) color[i] = mask.get(i) != 0;
        }
    }

    void restore() {
        RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        if (scissor) GlStateManager._enableScissorTest(); else RenderSystem.disableScissor();
        if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        RenderSystem.depthMask(depthWrite);
        RenderSystem.depthFunc(depthFunction);
        if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        GlStateManager._stencilMask(stencil);
        RenderSystem.colorMask(color[0], color[1], color[2], color[3]);
    }
}
