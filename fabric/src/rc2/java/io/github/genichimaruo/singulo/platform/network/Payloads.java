package io.github.genichimaruo.singulo.platform.network;

import io.github.genichimaruo.singulo.platform.network.handling.IPayloadContext;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Register codecs on both sides. Never link a client networking class on a dedicated server. */
public final class Payloads {
    private static final List<ClientHandler<?>> RECEIVERS = new ArrayList<>();

    private record ClientHandler<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
            BiConsumer<T, IPayloadContext> handler) {}

    // Keep the synthetic client lambda in a client-only class too. The JVM verifies
    // its LocalPlayer descriptor as soon as its enclosing class is loaded.
    @Environment(EnvType.CLIENT)
    private static final class ClientBindings {
        private static <T extends CustomPacketPayload> void install(ClientHandler<T> receiver) {
            ClientPlayNetworking.registerGlobalReceiver(receiver.type,
                    (packet, context) -> receiver.handler.accept(packet, context::player));
        }
    }

    public <T extends CustomPacketPayload> void playToServer(CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, BiConsumer<T, IPayloadContext> handler) {
        PayloadTypeRegistry.playC2S().register(type, codec);
        ServerPlayNetworking.registerGlobalReceiver(type,
                (packet, context) -> handler.accept(packet, context::player));
    }

    public <T extends CustomPacketPayload> void playToClient(CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, BiConsumer<T, IPayloadContext> handler) {
        PayloadTypeRegistry.playS2C().register(type, codec);
        RECEIVERS.add(new ClientHandler<>(type, handler));
    }

    @Environment(EnvType.CLIENT)
    public static void registerClient() {
        RECEIVERS.forEach(ClientBindings::install);
    }
}
