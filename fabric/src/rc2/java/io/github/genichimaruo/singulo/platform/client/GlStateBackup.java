package io.github.genichimaruo.singulo.platform.client;

import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

/**
 * Snapshot the state changed by Singulo's offscreen passes. Restore using Minecraft's setters
 * so the render thread's state cache agrees with the driver after nested draws.
 */
public final class GlStateBackup {
    private boolean blend, cull, depth, depthWrite, offset, scissor;
    private boolean red, green, blue, alpha;
    private int depthFunc, srcRgb, dstRgb, srcAlpha, dstAlpha, rgbEquation, alphaEquation, stencilMask;
    private float factor, units;

    public void capture() {
        blend = GL11.glIsEnabled(GL11.GL_BLEND);
        cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        offset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        stencilMask = GL11.glGetInteger(GL11.GL_STENCIL_WRITEMASK);
        srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        rgbEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        alphaEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        factor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        units = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        try (var stack = MemoryStack.stackPush()) {
            var mask = stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            red = mask.get(0) != 0;
            green = mask.get(1) != 0;
            blue = mask.get(2) != 0;
            alpha = mask.get(3) != 0;
        }
    }

    public void restore() {
        if (blend) GlStateManager._enableBlend(); else GlStateManager._disableBlend();
        if (cull) GlStateManager._enableCull(); else GlStateManager._disableCull();
        if (depth) GlStateManager._enableDepthTest(); else GlStateManager._disableDepthTest();
        if (offset) GlStateManager._enablePolygonOffset(); else GlStateManager._disablePolygonOffset();
        if (scissor) GlStateManager._enableScissorTest(); else GlStateManager._disableScissorTest();
        GlStateManager._blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        GL20.glBlendEquationSeparate(rgbEquation, alphaEquation);
        GlStateManager._colorMask(red, green, blue, alpha);
        GlStateManager._depthFunc(depthFunc);
        GlStateManager._depthMask(depthWrite);
        GlStateManager._stencilMask(stencilMask);
        GlStateManager._polygonOffset(factor, units);
    }
}
