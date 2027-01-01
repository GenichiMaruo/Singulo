package io.github.genichimaruo.singulo.fabric.client;

import static io.github.genichimaruo.singulo.camera.CameraTransportWire.*;

import io.github.genichimaruo.singulo.camera.CameraControlSession;
import io.github.genichimaruo.singulo.camera.CameraViewSession;
import io.github.genichimaruo.singulo.camera.MonitorCaptureSession;
import io.github.genichimaruo.singulo.camera.MonitorSubscriptions;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

/** Client metadata adapter and local capture scheduler. No rendering or image traffic. */
public final class CameraTransportClient {
    public record Controller(BlockPos position, CameraControlSession.Snapshot snapshot, boolean rejected) {}
    public record Monitor(BlockPos position, CameraViewSession.Frame liveMetadata) {}

    private static ClientLevel world;
    private static final MonitorSubscriptions VIEW = new MonitorSubscriptions();
    private static long controlToken, controlTick, lastSnapshot;
    private static Controller controller;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(AccessOpen.TYPE, (open, context) -> {
            if (!inWorld(context.client()) || !ClientPlayNetworking.canSend(AccessRequest.TYPE)) return;
            if (world.isLoaded(open.device()) && world.getBlockEntity(open.device())
                    instanceof io.github.genichimaruo.singulo.camera.CameraBlockEntity device) {
                context.client().setScreen(new io.github.genichimaruo.singulo.client.CameraAccessScreen(open.token(), device));
            } else ClientPlayNetworking.send(new AccessRequest(open.token(), null));
        });
        ClientPlayNetworking.registerGlobalReceiver(ControlReply.TYPE, (reply, context) -> {
            if (!inWorld(context.client())) return;
            if (reply.status() == ControlStatus.OPEN) {
                controlToken = reply.token();
                lastSnapshot = controlTick;
                controller = new Controller(reply.device(), reply.snapshot(), false);
                if (!reply.snapshot().panoramic()) {
                    context.client().setScreen(new io.github.genichimaruo.singulo.client.CameraControlScreen(
                            reply.token(), reply.device(), net.minecraft.network.chat.Component.translatable("block.singulo.camera_controller")));
                }
            } else if (controlToken == reply.token() && controller != null) {
                switch (reply.status()) {
                    case SNAPSHOT -> {
                        lastSnapshot = controlTick;
                        controller = new Controller(controller.position(), reply.snapshot(), false);
                    }
                    case REJECTED -> controller = new Controller(controller.position(), null, true);
                    case CLOSED, APPLIED -> clearControl();
                    default -> { }
                }
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(ViewReply.TYPE, (reply, context) -> {
            if (inWorld(context.client())) VIEW.receive(world, reply);
        });
        ClientTickEvents.END_WORLD_TICK.register(level -> {
            if (level != world) return;
            // Server time can step back between OPEN and the first screen tick.
            // Age snapshots once per client world tick, never on a read or render.
            if (controller != null) controlTick++;
            VIEW.tick();
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (inWorld(client)) VIEW.refreshAll(world, CameraTransportClient::sendView);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            clearControl();
            VIEW.clear();
            world = null;
        });
    }

    public static Controller controller() {
        if (!inWorld(Minecraft.getInstance()) || controller == null) return null;
        long age = controlTick - lastSnapshot;
        return age < 0 || age >= CameraControlSession.MIN_QUERY_TICKS * 2L
                ? new Controller(controller.position(), null, controller.rejected()) : controller;
    }

    public static Monitor monitor() {
        if (!inWorld(Minecraft.getInstance())) return null;
        var position = VIEW.position(world);
        return position == null ? null : new Monitor(position, VIEW.metadata(world));
    }

    /** Call for a visible monitor only. Multiple render passes cannot consume the same reply. */
    public static MonitorCaptureSession.Capture pollCapture(BlockPos monitor) {
        return inWorld(Minecraft.getInstance()) ? VIEW.poll(world, monitor) : null;
    }

    public static boolean isCurrent(MonitorCaptureSession.Capture capture) {
        return inWorld(Minecraft.getInstance()) && VIEW.isCurrent(world, capture);
    }

    public static boolean canDisplay(MonitorCaptureSession.Capture capture) {
        return inWorld(Minecraft.getInstance()) && VIEW.canDisplay(world, capture);
    }

    public static boolean canDisplayOn(BlockPos monitor, MonitorCaptureSession.Capture capture) {
        return inWorld(Minecraft.getInstance()) && VIEW.canDisplayOn(world, monitor, capture);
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

    public static boolean refreshMonitor() {
        return inWorld(Minecraft.getInstance()) && sendView(VIEW.refresh(world));
    }

    public static void closeMonitor() {
        if (inWorld(Minecraft.getInstance())) sendView(VIEW.close(world));
    }

    private static boolean control(ControlAction action, CameraControlSession.Selection selection) {
        if (controller() == null || !ClientPlayNetworking.canSend(ControlRequest.TYPE)) return false;
        ClientPlayNetworking.send(new ControlRequest(controlToken, action, selection));
        return true;
    }

    private static boolean sendView(ViewRequest request) {
        if (request == null || !ClientPlayNetworking.canSend(ViewRequest.TYPE)) return false;
        ClientPlayNetworking.send(request);
        return true;
    }

    private static boolean inWorld(Minecraft client) {
        if (world != client.level) {
            clearControl();
            VIEW.clear();
            world = client.level;
        }
        return world != null;
    }

    private static void clearControl() { controller = null; controlToken = 0; controlTick = lastSnapshot = 0; }

    private CameraTransportClient() {}
}
