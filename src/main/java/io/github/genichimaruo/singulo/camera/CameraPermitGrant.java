package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 名簿そのものは配信しない。チャンク到着後と名簿変更時に登録者本人へだけ通知する。 */
@EventBusSubscriber(modid = Singulo.MODID)
public record CameraPermitGrant(BlockPos pos, long revision) implements CustomPacketPayload {
    public static final Type<CameraPermitGrant> TYPE = new Type<>(Singulo.id("camera_permit"));
    public static final StreamCodec<ByteBuf, CameraPermitGrant> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, CameraPermitGrant::pos,
            ByteBufCodecs.VAR_LONG, CameraPermitGrant::revision, CameraPermitGrant::new);

    @Override public Type<CameraPermitGrant> type() { return TYPE; }

    @SubscribeEvent
    static void sent(ChunkWatchEvent.Sent event) {
        for (var be : event.getChunk().getBlockEntities().values()) {
            if (be instanceof CameraSettingsBlockEntity device) send(device, event.getPlayer());
        }
    }

    static void changed(ServerLevel level, CameraSettingsBlockEntity device) {
        if (device.members().isEmpty()) return;
        for (var player : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(device.getBlockPos().getX() >> 4, device.getBlockPos().getZ() >> 4), false)) {
            send(device, player);
        }
    }

    private static void send(CameraSettingsBlockEntity device, ServerPlayer player) {
        if (device.members().contains(player.getUUID())) {
            PacketDistributor.sendToPlayer(player, new CameraPermitGrant(device.getBlockPos(), device.revision()));
        }
    }

    public static void handle(CameraPermitGrant payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var level = context.player().level();
            if (level.isClientSide() && LoadedChunks.blockEntity(level, payload.pos) instanceof CameraSettingsBlockEntity device) {
                device.grant(payload.revision);
            }
        });
    }
}
