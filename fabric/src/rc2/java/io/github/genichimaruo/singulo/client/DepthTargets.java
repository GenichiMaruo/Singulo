package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** OpenGL depth blits need matching internal formats, including a renderer's packed stencil. */
final class DepthTargets {
    private record Depth(int texture, int width, int height, int format) {}
    private static final Map<RenderTarget, Depth> cache = new WeakHashMap<>();

    private DepthTargets() {}

    static void invalidate() {
        cache.clear();
    }

    private static boolean stencil(int format) {
        return format == GL30.GL_DEPTH24_STENCIL8 || format == GL30.GL_DEPTH32F_STENCIL8
                || format == GL30.GL_DEPTH_STENCIL;
    }

    private static int format(RenderTarget source) {
        int id = source.getDepthTextureId();
        if (id <= 0) return GL11.GL_DEPTH_COMPONENT;
        var known = cache.get(source);
        if (known != null && known.texture == id && known.width == source.width && known.height == source.height) {
            return known.format;
        }
        int last = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._bindTexture(id);
            int format = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
            if (format == 0) return GL11.GL_DEPTH_COMPONENT;
            cache.put(source, new Depth(id, source.width, source.height, format));
            return format;
        } finally {
            GlStateManager._bindTexture(last);
        }
    }

    static int blitMask(RenderTarget from, RenderTarget to) {
        return stencil(format(from)) && stencil(format(to))
                ? GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_STENCIL_BUFFER_BIT : GL11.GL_DEPTH_BUFFER_BIT;
    }

    static TextureTarget sized(@Nullable TextureTarget old, RenderTarget source) {
        return sized(old, source.width, source.height, source);
    }

    static TextureTarget sized(@Nullable TextureTarget old, int width, int height, RenderTarget source) {
        int desired = format(source);
        if (old != null && old.width == width && old.height == height && format(old) == desired) return old;
        if (old != null) old.destroyBuffers();
        int last = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try (var bindings = new FramebufferBindings()) {
            var target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
            if (format(target) == desired) return target;
            int id = target.getDepthTextureId();
            boolean packed = stencil(desired);
            int type = desired == GL30.GL_DEPTH32F_STENCIL8 ? GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV
                    : packed ? GL30.GL_UNSIGNED_INT_24_8 : GL11.GL_FLOAT;
            GlStateManager._bindTexture(id);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, desired, width, height, 0,
                    packed ? GL30.GL_DEPTH_STENCIL : GL11.GL_DEPTH_COMPONENT, type, null);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, target.frameBufferId);
            if (packed) {
                GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_STENCIL_ATTACHMENT,
                        GL11.GL_TEXTURE_2D, id, 0);
            }
            target.checkStatus();
            cache.put(target, new Depth(id, width, height, desired));
            return target;
        } finally {
            GlStateManager._bindTexture(last);
        }
    }
}
