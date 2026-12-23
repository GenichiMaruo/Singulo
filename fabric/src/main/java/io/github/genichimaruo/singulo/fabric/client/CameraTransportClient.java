package io.github.genichimaruo.singulo.fabric.client;

import static io.github.genichimaruo.singulo.camera.CameraTransportWire.*;

import io.github.genichimaruo.singulo.camera.CameraControlSession;
import io.github.genichimaruo.singulo.camera.CameraViewSession;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

/** Client metadata adapter for a future stock screen/renderer. Never captures or sends frames. */
public final class CameraTransportClient {
    public record Controller(BlockPos position, CameraControlSession.Snapshot snapshot, boolean rejected) {}
    public record Monitor(BlockPos position, CameraViewSession.Frame liveMetadata) {}

    private static ClientLevel world;
    private static long controlToken, viewToken, lastSnapshot, lastFrame;
    private static Controller controller;
    private static Monitor monitor;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ControlReply.TYPE, (reply, context) -> {
            if (!inWorld(context.client())) return;
            if (reply.status() == ControlStatus.OPEN) {
                controlToken = reply.token();
                lastSnapshot = world.getGameTime();
                controller = new Controller(reply.device(), reply.snapshot(), false);
                if (!reply.snapshot().panoramic()) {
                    context.client().setScreen(new io.github.genichimaruo.singulo.client.CameraControlScreen(
                            reply.token(), reply.device(), net.minecraft.network.chat.Component.translatable("block.singulo.camera_controller")));
                }
            } else if (controlToken == reply.token() && controller != null) {
                switch (reply.status()) {
                    case SNAPSHOT -> {
                        lastSnapshot = world.getGameTime();
                        controller = new Controller(controller.position(), reply.snapshot(), false);
                    }
                    case REJECTED -> controller = new Controller(controller.position(), null, true);
                    case CLOSED, APPLIED -> clearControl();
                    default -> { }
                }
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(ViewReply.TYPE, (reply, context) -> {
            if (!inWorld(context.client())) return;
            if (reply.status() == ViewStatus.OPEN) {
                viewToken = reply.token();
                monitor = new Monitor(reply.monitor(), null);
            } else if (viewToken == reply.token() && monitor != null) {
                if (reply.status() == ViewStatus.FRAME) {
                    lastFrame = world.getGameTime();
                    monitor = new Monitor(monitor.position(), reply.frame());
                } else if (reply.status() == ViewStatus.CLOSED) {
                    clearView();
                }
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            clearControl();
            clearView();
            world = null;
        });
    }

    public static Controller controller() {
        if (!inWorld(Minecraft.getInstance()) || controller == null) return null;
        long age = world.getGameTime() - lastSnapshot;
        return age < 0 || age >= CameraControlSession.MIN_QUERY_TICKS * 2L
                ? new Controller(controller.position(), null, controller.rejected()) : controller;
    }

    public static Monitor monitor() {
        if (!inWorld(Minecraft.getInstance()) || monitor == null) return null;
        long age = world.getGameTime() - lastFrame;
        return age < 0 || age >= CameraViewSession.MIN_REFRESH_TICKS * 2L
                ? new Monitor(monitor.position(), null) : monitor;
    }

    public static boolean query() { return control(ControlAction.QUERY, null); }

    public static boolean apply(CameraControlSession.Selection selection) {
        return control(ControlAction.APPLY, selection);
    }

    public static boolean activeController(long token) { return controller() != null && controlToken == token; }

    public static void closeController(long token) {
        if (!activeController(token)) return;
        control(ControlAction.CLOSE, null);
        clearControl();
    }

    public static boolean refreshMonitor() { return view(ViewAction.REFRESH); }

    public static void closeMonitor() {
        view(ViewAction.CLOSE);
        clearView();
    }

    private static boolean control(ControlAction action, CameraControlSession.Selection selection) {
        if (controller() == null || !ClientPlayNetworking.canSend(ControlRequest.TYPE)) return false;
        ClientPlayNetworking.send(new ControlRequest(controlToken, action, selection));
        return true;
    }

    private static boolean view(ViewAction action) {
        if (monitor() == null || !ClientPlayNetworking.canSend(ViewRequest.TYPE)) return false;
        ClientPlayNetworking.send(new ViewRequest(viewToken, action));
        return true;
    }

    private static boolean inWorld(Minecraft client) {
        if (world != client.level) {
            clearControl();
            clearView();
            world = client.level;
        }
        return world != null;
    }

    private static void clearControl() { controller = null; controlToken = 0; lastSnapshot = 0; }
    private static void clearView() { monitor = null; viewToken = 0; lastFrame = 0; }

    private CameraTransportClient() {}
}
