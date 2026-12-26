package io.github.genichimaruo.singulo.camera;

import static io.github.genichimaruo.singulo.camera.CameraTransportWire.*;
import static io.github.genichimaruo.singulo.camera.CameraViewSession.MAX_IDLE_TICKS;
import static io.github.genichimaruo.singulo.camera.CameraViewSession.MIN_REFRESH_TICKS;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Client-thread scheduling for one server-opened directional monitor. Uses common level
 * types so GameTests can exercise the same state transitions without loading a renderer.
 */
public final class MonitorCaptureSession {
    private static final int FRAME_TICKS = 2 * MIN_REFRESH_TICKS;

    /** A local capture request, never a network payload. Recheck isCurrent before displaying it. */
    public record Capture(BlockPos monitor, CameraBlockEntity camera, int yaw, int pitch) {}

    private CameraMonitorBlockEntity display;
    private long token, clientTick, lastReply, lastRefresh, lastDemand, lastCapture;
    private CameraViewSession.Frame metadata;
    // The server session is bound to one source instance. A replacement needs a fresh OPEN.
    private CameraBlockEntity boundCamera;
    private Capture latest, issued;
    private boolean pending;

    /** Advance once per client world tick. Server time corrections and render passes do not age a view. */
    public void tick() {
        if (display != null) clientTick++;
    }

    public void receive(Level level, ViewReply reply) {
        if (reply.status() == ViewStatus.OPEN) {
            clear();
            if (level == null || !level.isLoaded(reply.monitor())
                    || !(level.getBlockEntity(reply.monitor()) instanceof CameraMonitorBlockEntity monitor)
                    || monitor.isRemoved()) return;
            display = monitor;
            token = reply.token();
            lastReply = lastRefresh = lastDemand = lastCapture = clientTick;
            return;
        }
        if (!active(level) || reply.token() != token) return;
        if (reply.status() == ViewStatus.CLOSED) {
            clear();
            return;
        }
        // A valid FRAME refreshes the monitor even if its source cannot be captured locally.
        var frame = reply.frame();
        lastReply = clientTick;
        metadata = frame;
        if (!level.isLoaded(frame.source())
                || !(level.getBlockEntity(frame.source()) instanceof CameraBlockEntity camera)
                || !(camera.getBlockState().getBlock() instanceof CameraBlock) || camera.isRemoved() || camera.panoramic()
                || (boundCamera != null && boundCamera != camera)) {
            discardCapture();
            return;
        }
        boundCamera = camera;
        latest = new Capture(display.getBlockPos(), camera, frame.yaw(), frame.pitch());
        // Equal pose renewals need not blank a texture while its replacement is pending.
        if (!latest.equals(issued)) issued = null;
        pending = true; // Coalesce replies while the client is too busy to capture.
    }

    /** Open primes the first refreshes. Stop automatic requests when neither the renderer nor a caller asks for updates. */
    public ViewRequest refresh(Level level, boolean requested) {
        if (!active(level)) return null;
        if (requested) lastDemand = clientTick;
        if (clientTick - lastDemand > FRAME_TICKS || clientTick - lastRefresh < MIN_REFRESH_TICKS) return null;
        lastRefresh = clientTick;
        return new ViewRequest(token, ViewAction.REFRESH);
    }

    public Capture poll(Level level, BlockPos monitor) {
        if (!active(level) || !display.getBlockPos().equals(monitor)) return null;
        lastDemand = clientTick;
        if (!pending || clientTick - lastCapture < MIN_REFRESH_TICKS) return null;
        pending = false;
        lastCapture = clientTick;
        issued = latest;
        return issued;
    }

    boolean matches(Level level, Capture capture) {
        return capture != null && active(level) && latest != null && latest.camera() == capture.camera()
                && latest.yaw() == capture.yaw() && latest.pitch() == capture.pitch();
    }

    void demand() { lastDemand = clientTick; }

    void retireIssued() { issued = null; }

    public boolean isCurrent(Level level, Capture capture) {
        return capture != null && active(level) && issued == capture && latest == capture && !pending;
    }

    /** Only for previously captured pixels. Never authorizes a new capture. */
    public boolean canDisplay(Level level, Capture capture) {
        return capture != null && active(level) && issued == capture;
    }

    public BlockPos position(Level level) {
        return active(level) ? display.getBlockPos() : null;
    }

    public CameraViewSession.Frame metadata(Level level) {
        return active(level) ? metadata : null;
    }

    public ViewRequest close(Level level) {
        if (!active(level)) return null;
        var close = new ViewRequest(token, ViewAction.CLOSE);
        clear();
        return close;
    }

    public void clear() {
        display = null;
        token = 0;
        boundCamera = null;
        metadata = null;
        discardCapture();
    }

    private void discardCapture() {
        latest = issued = null;
        pending = false;
    }

    private boolean active(Level level) {
        if (display == null) return false;
        if (level == null || !loaded(level, display) || clientTick - lastReply >= MAX_IDLE_TICKS) {
            clear();
            return false;
        }
        if (clientTick - lastReply >= FRAME_TICKS) metadata = null;
        if (latest != null && (metadata == null || !loaded(level, latest.camera()))) discardCapture();
        return true;
    }

    private static boolean loaded(Level level, BlockEntity entity) {
        return entity.getLevel() == level && !entity.isRemoved() && level.isLoaded(entity.getBlockPos())
                && level.getBlockEntity(entity.getBlockPos()) == entity;
    }
}
