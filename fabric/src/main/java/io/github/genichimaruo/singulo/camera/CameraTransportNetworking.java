package io.github.genichimaruo.singulo.camera;

import static io.github.genichimaruo.singulo.camera.CameraTransportWire.*;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Real Fabric packet plumbing. An existing server-side block interaction must open a session;
 * there is deliberately no client packet to resolve arbitrary controller/monitor coordinates.
 */
public final class CameraTransportNetworking {
    private static final CameraTransportServer SESSIONS = new CameraTransportServer();

    public static void register() {
        PayloadTypeRegistry.playS2C().register(AccessOpen.TYPE, AccessOpen.CODEC);
        PayloadTypeRegistry.playC2S().register(AccessRequest.TYPE, AccessRequest.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(AccessRequest.TYPE, (packet, context) -> {
            var actor = context.player();
            boolean accepted = SESSIONS.access(actor, packet);
            if (packet.edit() != null) actor.displayClientMessage(accepted
                    ? Component.translatable("gui.singulo.camera.saved", 1)
                    : Component.translatable("gui.singulo.camera.rejected"), true);
        });
        PayloadTypeRegistry.playC2S().register(ControlRequest.TYPE, ControlRequest.CODEC);
        PayloadTypeRegistry.playC2S().register(ViewRequest.TYPE, ViewRequest.CODEC);
        PayloadTypeRegistry.playS2C().register(ControlReply.TYPE, ControlReply.CODEC);
        PayloadTypeRegistry.playS2C().register(ViewReply.TYPE, ViewReply.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ControlRequest.TYPE,
                (packet, context) -> send(context.player(), SESSIONS.control(context.player(), packet)));
        ServerPlayNetworking.registerGlobalReceiver(ViewRequest.TYPE,
                (packet, context) -> send(context.player(), SESSIONS.view(context.player(), packet)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SESSIONS.disconnect(handler.player));
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> SESSIONS.disconnect(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((before, after, alive) -> SESSIONS.disconnect(before));
        ServerLifecycleEvents.SERVER_STOPPED.register(SESSIONS::stop);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 5 == 0) SESSIONS.tick(server, CameraTransportNetworking::send);
        });
    }

    static void openAccess(ServerPlayer actor, CameraBlockEntity device) {
        if (!ServerPlayNetworking.canSend(actor, AccessOpen.TYPE)) return;
        var open = SESSIONS.openAccess(actor, device);
        if (open == null) actor.displayClientMessage(Component.translatable("gui.singulo.camera.owner_only"), true);
        else send(actor, open);
    }

    public static boolean openControl(ServerPlayer actor, CameraControllerBlockEntity controller) {
        return ServerPlayNetworking.canSend(actor, ControlReply.TYPE) && send(actor, SESSIONS.openControl(actor, controller));
    }

    public static boolean openMonitor(ServerPlayer actor, CameraMonitorBlockEntity monitor) {
        return ServerPlayNetworking.canSend(actor, ViewReply.TYPE) && send(actor, SESSIONS.openView(actor, monitor, closed -> send(actor, closed)));
    }

    private static boolean send(ServerPlayer actor, CustomPacketPayload reply) {
        if (reply == null || !ServerPlayNetworking.canSend(actor, reply.type())) return false;
        ServerPlayNetworking.send(actor, reply);
        return true;
    }

    private CameraTransportNetworking() {}
}
