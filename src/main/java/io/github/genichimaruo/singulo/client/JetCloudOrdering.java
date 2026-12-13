package io.github.genichimaruo.singulo.client;

/** Bridge to the vanilla cloud pass configured for the current frame. */
public interface JetCloudOrdering {
    void singulo$drawCloudsBeforeJet();

    static void beginCloudFrame() {
        GlowDepth.resetCloudDepth();
        WeaponTransparency.beginCloudFrame();
    }

    static void drawCloudPass(com.mojang.blaze3d.pipeline.RenderTarget target, Runnable draw) {
        GlowDepth.captureCloudDraw(target, () -> WeaponTransparency.aroundClouds(target, draw));
    }

    /** The main pass may consume the draw, otherwise the vanilla cloud pass still does. */
    final class DrawOnce implements Runnable {
        private Runnable draw;

        public DrawOnce(Runnable draw) {
            this.draw = draw;
        }

        @Override
        public void run() {
            Runnable pending = draw;
            draw = null;
            if (pending != null) pending.run();
        }
    }
}
