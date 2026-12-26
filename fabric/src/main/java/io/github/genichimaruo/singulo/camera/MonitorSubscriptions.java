package io.github.genichimaruo.singulo.camera;

import static io.github.genichimaruo.singulo.camera.CameraTransportWire.*;

import io.github.genichimaruo.singulo.camera.MonitorCaptureSession.Capture;
import java.util.LinkedHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Client-side tokens remain independent even when two visible screens use one directional capture. */
public final class MonitorSubscriptions {
    static final int LIMIT = 2;
    private final LinkedHashMap<Long, MonitorCaptureSession> views = new LinkedHashMap<>();
    private Capture shared;
    private int cooldown;

    public void tick() {
        views.values().forEach(MonitorCaptureSession::tick);
        if (cooldown > 0 && --cooldown == 0) shared = null;
    }

    public void clear() {
        views.values().forEach(MonitorCaptureSession::clear);
        views.clear();
        shared = null;
        cooldown = 0;
    }

    private void prune(Level level) {
        views.values().removeIf(view -> view.position(level) == null);
        if (shared != null && !canDisplay(level, shared)) shared = null;
    }

    public void receive(Level level, ViewReply reply) {
        prune(level);
        if (reply.status() == ViewStatus.OPEN) {
            views.values().removeIf(view -> reply.monitor().equals(view.position(level)));
            if (views.size() >= LIMIT) views.pollFirstEntry().getValue().clear();
            views.put(reply.token(), new MonitorCaptureSession());
        }
        var view = views.get(reply.token());
        if (view != null) view.receive(level, reply);
        prune(level);
    }

    private MonitorCaptureSession current(Level level) {
        prune(level);
        return views.isEmpty() ? null : views.lastEntry().getValue();
    }

    public BlockPos position(Level level) {
        var view = current(level);
        return view == null ? null : view.position(level);
    }

    public CameraViewSession.Frame metadata(Level level) {
        var view = current(level);
        return view == null ? null : view.metadata(level);
    }

    public void refreshAll(Level level, Consumer<ViewRequest> send) {
        prune(level);
        for (var view : views.values()) {
            var request = view.refresh(level, false);
            if (request != null) send.accept(request);
        }
    }

    public ViewRequest refresh(Level level) {
        var view = current(level);
        return view == null ? null : view.refresh(level, true);
    }

    public ViewRequest close(Level level) {
        var view = current(level);
        if (view == null) return null;
        var request = view.close(level);
        prune(level);
        return request;
    }

    public Capture poll(Level level, BlockPos monitor) {
        prune(level);
        for (var view : views.values()) {
            if (!monitor.equals(view.position(level))) continue;
            // Keep the other monitor's pending reply available for immediate takeover.
            if (shared != null && view.matches(level, shared)) {
                view.demand();
                return null;
            }
            var request = view.poll(level, monitor);
            if (request != null) {
                // A new owner supersedes even an in-flight capture for this same feed.
                for (var peer : views.values()) {
                    if (peer != view && peer.matches(level, request)) peer.retireIssued();
                }
                shared = request;
                cooldown = CameraViewSession.MIN_REFRESH_TICKS;
            }
            return request;
        }
        return null;
    }

    public boolean isCurrent(Level level, Capture capture) {
        return views.values().stream().anyMatch(view -> view.isCurrent(level, capture));
    }

    public boolean canDisplay(Level level, Capture capture) {
        return views.values().stream().anyMatch(view -> view.canDisplay(level, capture));
    }

    /** Both the origin's issued capture and the destination's independent metadata must still be live. */
    public boolean canDisplayOn(Level level, BlockPos monitor, Capture capture) {
        return canDisplay(level, capture) && views.values().stream()
                .anyMatch(view -> monitor.equals(view.position(level)) && view.matches(level, capture));
    }
}
