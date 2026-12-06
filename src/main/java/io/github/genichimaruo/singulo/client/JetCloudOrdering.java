package io.github.genichimaruo.singulo.client;

/** Bridge to the vanilla cloud pass configured for the current frame. */
public interface JetCloudOrdering {
    void singulo$drawCloudsBeforeJet();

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
