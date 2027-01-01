package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.camera.MonitorCaptureSession.Capture;
import io.github.genichimaruo.singulo.fabric.client.CameraTransportClient;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Disposable one-tile consumer. No knowledge of scene markers in the scheduling path. */
public final class ContinuousMonitorTrial {
    private static final long PERIOD = 125_000_000L;
    private static final int REST = 8;
    private boolean watching = true, visible;
    private long next, started;
    private DynamicTexture allocation;
    private int textureId, releases;
    private boolean invalidatedOnRelease;
    private int attempts, uploads, draws, lastDrawn, green, red, frozen, frozenDraws;
    private Capture last, stale;
    private Direction mount, staleMount;

    void visit(boolean inView) {
        visible = watching && inView;
    }

    boolean visible() { return visible; }

    Capture request(BlockPos monitor) {
        if (!visible) return null;
        // Consume only this render pass's demand, including during a metadata gap.
        visible = false;
        long now = System.nanoTime();
        if (next != 0 && now - next < 0) {
            CameraTransportClient.refreshMonitor();
            return null;
        }
        var request = CameraTransportClient.pollCapture(monitor);
        if (request == null) return null;
        started = now;
        attempts++;
        return request;
    }

    void finish() {
        long end = System.nanoTime();
        next = Math.max(started + PERIOD, end + REST * (end - started));
    }

    static boolean valid(Capture request, Direction face) {
        return CameraTransportClient.canDisplay(request) && request.camera().facing() == face;
    }

    void uploaded(Capture request, Direction face, DynamicTexture texture) {
        if (allocation == null) {
            invalidatedOnRelease = false;
            allocation = texture;
            textureId = texture.getId();
        }
        check(allocation == texture && textureId == texture.getId(), "Monitor texture was replaced");
        last = request;
        mount = face;
        uploads++;
    }

    void drawn(boolean original, boolean updated) {
        check(watching && valid(last, mount), "Stale image reached the monitor");
        draws++;
        if (lastDrawn == uploads) return;
        lastDrawn = uploads;
        if (original) green++;
        if (updated) red++;
    }

    int uploadCount() { return uploads; }
    int displayedUpload() { return lastDrawn == uploads && valid(last, mount) ? uploads : -1; }

    public boolean sampled(boolean updated) { return (updated ? red : green) >= 3; }

    public void idle() {
        check(last != null && sampled(false) && sampled(true), "Missing successive rendered updates");
        watching = false;
        frozen = attempts;
        frozenDraws = draws;
        stale = last;
        staleMount = mount;
    }

    public void resume() {
        check(attempts == frozen && draws == frozenDraws && !valid(stale, staleMount),
                "Idle consumer kept capturing, drawing or retaining expired pixels");
        watching = true;
        red = 0;
    }

    public boolean ready() {
        return red >= 2 && lastDrawn == uploads && valid(last, mount);
    }

    public void remember() {
        stale = last;
        staleMount = mount;
        red = 0;
    }

    public void rotated() {
        check(stale.camera().facing() != staleMount && !valid(stale, staleMount),
                "Previous orientation remained displayable");
    }

    // The render callbacks survive a logout. Never keep a Capture (and its Level) after reset.
    void detach() {
        invalidatedOnRelease = last != null && stale != null
                && !valid(stale, staleMount) && !valid(last, mount);
        last = stale = null;
        mount = staleMount = null;
        allocation = null;
        textureId = 0;
        green = red = 0;
        visible = false;
        watching = true;
        releases++;
    }

    boolean detached() { return allocation == null && last == null && stale == null; }

    public void revoked() {
        check(invalidatedOnRelease && detached(), "Closed session retained a frame");
    }

    public void reopened() {
        check(releases == 1 && allocation != null && ready(), "Same-position reopen reused a closed feed");
    }

    public void closedAgain() {
        check(releases == 2 && detached(), "Reopened feed was not released exactly once");
    }

    public String summary() {
        return "attempts=" + attempts + " uploads=" + uploads + " distinctLastDraw=" + lastDrawn
                + " draws=" + draws + " releases=" + releases;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
