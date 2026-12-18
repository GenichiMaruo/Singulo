package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;

/** Per-face scratch target and color atlas for the camera's independent render passes. */
final class CameraCaptureTargets implements AutoCloseable {
    private final TextureTarget face;
    private final TextureTarget packed;
    private final int width;
    private final int height;
    private boolean closed;
    private int copied;
    private static final int COMPLETE = 0b11111;

    CameraCaptureTargets(int width, int height, boolean panoramic) {
        this.width = width;
        this.height = height;
        face = new TextureTarget("Singulo camera face", width, height, true, false);
        try {
            packed = panoramic ? new TextureTarget("Singulo camera panorama", width * 3, height * 2, false, false) : null;
        } catch (RuntimeException e) {
            face.destroyBuffers();
            throw e;
        }
    }

    void begin() {
        requireLive();
        copied = 0;
    }

    RenderTarget clearFace(int argb) {
        requireLive();
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                face.getColorTexture(), argb, face.getDepthTexture(), 1.0);
        return face;
    }

    void copyFace(int index) {
        requireLive();
        if (packed == null || index < 0 || index >= CameraProjection.FACES.length) {
            throw new IllegalArgumentException("Invalid panorama face " + index);
        }
        // A separate target keeps each face's projection and depth independent.
        // The projection shader expects front/right/left on the first row, up/down on the second.
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                face.getColorTexture(), packed.getColorTexture(), 0,
                index % 3 * width, index / 3 * height, 0, 0, width, height);
        copied |= 1 << index;
    }

    RenderTarget projectionSource() {
        requireLive();
        if (packed == null) return face;
        if (copied != COMPLETE) throw new IllegalStateException("Panorama is incomplete");
        return packed;
    }

    boolean hasPanorama() { return !closed && packed != null && copied == COMPLETE; }

    private void requireLive() {
        if (closed) throw new IllegalStateException("Camera render targets are closed");
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        try {
            if (packed != null) packed.destroyBuffers();
        } finally {
            face.destroyBuffers();
        }
    }
}
