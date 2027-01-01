package io.github.genichimaruo.singulo.camera;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** A short-lived server subscription, returned only to its trusted server-side caller. */
public final class CameraViewSession {
    public static final int MAX_IDLE_TICKS = 60;
    public static final int MIN_REFRESH_TICKS = 5;
    private final ServerPlayer owner;
    private final CameraMonitorBlockEntity monitor;
    private final CameraControllerBlockEntity controller;
    private final CameraBlockEntity source;
    private long lastRefresh;
    private boolean closed;

    private CameraViewSession(ServerPlayer owner, CameraMonitorBlockEntity monitor,
                              CameraControllerBlockEntity controller, CameraBlockEntity source, long now) {
        this.owner = owner;
        this.monitor = monitor;
        this.controller = controller;
        this.source = source;
        lastRefresh = now;
    }

    public static CameraViewSession open(ServerPlayer viewer, CameraMonitorBlockEntity monitor) {
        if (monitor == null) return null;
        var control = monitor.controller(viewer);
        var camera = control == null ? null : control.visibleSource(viewer);
        return camera == null ? null : new CameraViewSession(viewer, monitor, control, camera, viewer.level().getGameTime());
    }

    /** Frame metadata, never a video stream; null means no new metadata or revoked access. */
    public record Frame(BlockPos source, int yaw, int pitch) { }

    public Frame refresh(ServerPlayer viewer) {
        if (!active(viewer)) return null;
        long elapsed = viewer.level().getGameTime() - lastRefresh;
        // Never return cached frame data when rate limited.
        if (elapsed < MIN_REFRESH_TICKS) return null;
        if (monitor.controller(viewer) != controller || controller.visibleSource(viewer) != source) {
            closed = true;
            return null;
        }
        lastRefresh = viewer.level().getGameTime();
        return new Frame(source.getBlockPos(), source.yaw(), source.pitch());
    }

    /** Cheap liveness check for ticking; loaded route is checked on each individual frame. */
    boolean active(ServerPlayer viewer) {
        if (closed || viewer != owner) return false;
        long elapsed = viewer.level().getGameTime() - lastRefresh;
        if (elapsed < 0 || elapsed >= MAX_IDLE_TICKS
                || !monitor.usableBy(viewer) || !controller.canView(viewer) || !source.canView(viewer)) {
            closed = true;
            return false;
        }
        return true;
    }

    public boolean closed() { return closed; }

    public void close(ServerPlayer viewer) {
        if (viewer == owner) closed = true;
    }
}
