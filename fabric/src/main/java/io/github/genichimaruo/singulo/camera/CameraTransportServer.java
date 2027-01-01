package io.github.genichimaruo.singulo.camera;

import static io.github.genichimaruo.singulo.camera.CameraTransportWire.*;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Server-thread session ownership, independent of packet transmission for in-world tests. */
final class CameraTransportServer {
    private static final int MIN_OPEN_TICKS = 20;
    private static final int MIN_APPLY_TICKS = 5;
    private static final long NEVER = Long.MIN_VALUE;

    private record Editor(long token, CameraBlockEntity device) {}
    private record Control(long token, CameraControlSession session) {}
    private record View(long token, BlockPos position, CameraViewSession session) {}

    private static final class State {
        private Editor editor;
        private Control control;
        private final LinkedHashMap<Long, View> views = new LinkedHashMap<>();
        private long controlOpened = NEVER, viewOpened = NEVER, lastApply = NEVER;
    }

    private final Map<ServerPlayer, State> players = new IdentityHashMap<>();
    private long nextToken = 1;

    AccessOpen openAccess(ServerPlayer actor, CameraBlockEntity device) {
        if (device == null || !device.canEditAccess(actor)) return null;
        var state = players.computeIfAbsent(actor, ignored -> new State());
        state.editor = new Editor(nextToken++, device);
        return new AccessOpen(state.editor.token(), device.getBlockPos());
    }

    boolean access(ServerPlayer actor, AccessRequest request) {
        var state = players.get(actor);
        var editor = state == null ? null : state.editor;
        if (editor == null || request.token() != editor.token()) return false;
        state.editor = null;
        return request.edit() == null || editor.device().applyAccess(actor, request.edit());
    }

    ControlReply openControl(ServerPlayer actor, CameraControllerBlockEntity device) {
        long now = now(actor);
        var state = players.get(actor);
        if (state != null && throttled(now, state.controlOpened, MIN_OPEN_TICKS)) return null;
        var control = CameraControlSession.open(actor, device);
        if (control == null) return null;
        var snapshot = control.query(actor);
        if (snapshot == null) return null;
        if (state == null) state = players.computeIfAbsent(actor, ignored -> new State());
        if (state.control != null) state.control.session.close(actor);
        long token = nextToken++;
        state.control = new Control(token, control);
        state.controlOpened = now;
        state.lastApply = NEVER;
        return new ControlReply(token, ControlStatus.OPEN, device.getBlockPos(), snapshot);
    }

    ViewReply openView(ServerPlayer actor, CameraMonitorBlockEntity device) {
        return openView(actor, device, ignored -> {});
    }

    ViewReply openView(ServerPlayer actor, CameraMonitorBlockEntity device, Consumer<ViewReply> retired) {
        if (device == null || !device.usableBy(actor)) return null;
        long now = now(actor);
        var state = players.computeIfAbsent(actor, ignored -> new State());
        if (throttled(now, state.viewOpened, MIN_OPEN_TICKS)) return null;
        state.viewOpened = now; // Bound nearby link checks even while no source is available.
        var view = CameraViewSession.open(actor, device);
        if (view == null) return null;
        var pos = device.getBlockPos();
        var replace = state.views.values().stream().filter(v -> v.position.equals(pos)).findFirst().orElse(null);
        if (replace == null && state.views.size() >= MonitorSubscriptions.LIMIT) replace = state.views.firstEntry().getValue();
        if (replace != null) {
            state.views.remove(replace.token);
            replace.session.close(actor);
            retired.accept(viewClosed(replace.token));
        }
        long token = nextToken++;
        state.views.put(token, new View(token, pos, view));
        return new ViewReply(token, ViewStatus.OPEN, device.getBlockPos(), null);
    }

    ControlReply control(ServerPlayer actor, ControlRequest request) {
        var state = players.get(actor);
        var active = state == null ? null : state.control;
        if (active == null || active.token != request.token()) return null;
        var session = active.session;
        long token = active.token;
        if (request.action() == ControlAction.CLOSE || !session.active(actor)) {
            state.control = null;
            session.close(actor);
            return controlStatus(token, ControlStatus.CLOSED);
        }
        if (request.action() == ControlAction.QUERY) {
            var snapshot = session.query(actor);
            return snapshot == null ? null : new ControlReply(token, ControlStatus.SNAPSHOT, null, snapshot);
        }
        long now = now(actor);
        if (throttled(now, state.lastApply, MIN_APPLY_TICKS)) return null;
        state.lastApply = now;
        var selected = request.selection();
        boolean applied = selected == null
                ? session.apply(actor, null, 0, 0, 0, 0)
                : session.apply(actor, selected.source(), selected.yaw(), selected.pitch(), selected.roll(), selected.quality());
        if (applied) state.control = null;
        return controlStatus(token, applied ? ControlStatus.APPLIED : ControlStatus.REJECTED);
    }

    ViewReply view(ServerPlayer actor, ViewRequest request) {
        var state = players.get(actor);
        var active = state == null ? null : state.views.get(request.token());
        if (active == null) return null;
        if (request.action() == ViewAction.CLOSE) active.session.close(actor);
        var frame = active.session.refresh(actor);
        if (active.session.closed()) {
            state.views.remove(active.token);
            return viewClosed(active.token);
        }
        return frame == null ? null : new ViewReply(active.token, ViewStatus.FRAME, null, frame);
    }

    void disconnect(ServerPlayer actor) {
        var state = players.remove(actor);
        if (state == null) return;
        if (state.control != null) state.control.session.close(actor);
        state.views.values().forEach(view -> view.session.close(actor));
    }

    void tick(MinecraftServer server, BiConsumer<ServerPlayer, CustomPacketPayload> delivery) {
        var iterator = players.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var actor = entry.getKey();
            if (actor.serverLevel().getServer() != server) continue;
            var state = entry.getValue();
            var control = state.control;
            if (control != null && !control.session.active(actor)) {
                state.control = null;
                delivery.accept(actor, controlStatus(control.token, ControlStatus.CLOSED));
            }
            var views = state.views.values().iterator();
            while (views.hasNext()) {
                var view = views.next();
                if (!view.session.active(actor)) {
                    views.remove();
                    delivery.accept(actor, viewClosed(view.token));
                }
            }
            long now = now(actor);
            if (state.editor != null && !state.editor.device().canEditAccess(actor)) state.editor = null;
            if (state.editor == null && state.control == null && state.views.isEmpty()
                    && !throttled(now, state.controlOpened, MIN_OPEN_TICKS)
                    && !throttled(now, state.viewOpened, MIN_OPEN_TICKS)) iterator.remove();
        }
    }

    void stop(MinecraftServer server) {
        // Stopping one world does not disturb a separate server's open sessions.
        players.keySet().stream().filter(actor -> actor.serverLevel().getServer() == server).toList()
                .forEach(this::disconnect);
    }

    private static long now(ServerPlayer actor) { return actor.serverLevel().getGameTime(); }
    private static boolean throttled(long now, long last, int minimum) {
        return last != NEVER && now >= last && now - last < minimum;
    }
    private static ControlReply controlStatus(long token, ControlStatus status) {
        return new ControlReply(token, status, null, null);
    }
    private static ViewReply viewClosed(long token) { return new ViewReply(token, ViewStatus.CLOSED, null, null); }
}
