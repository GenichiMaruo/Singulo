package io.github.genichimaruo.singulo.client;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** The read and draw targets need not be the same during another renderer's pass. */
final class FramebufferBindings implements AutoCloseable {
    private final int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
    private final int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
    private final int[] viewport = new int[4];

    FramebufferBindings() {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
    }

    @Override
    public void close() {
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
    }
}
