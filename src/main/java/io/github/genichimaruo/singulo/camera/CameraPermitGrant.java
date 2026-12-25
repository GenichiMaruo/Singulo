package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.network.SinguloNetwork;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.level.ChunkWatchEvent;

/** Only the registered viewer is notified, after the loader queues the chunk. */
public record CameraPermitGrant(ResourceLocation dimension, BlockPos pos, long revision) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(dimension);
        buf.writeBlockPos(pos);
        buf.writeVarLong(revision);
    }

    public static CameraPermitGrant decode(FriendlyByteBuf buf) {
        return new CameraPermitGrant(buf.readResourceLocation(), buf.readBlockPos(), buf.readVarLong());
    }

    public static void sent(ChunkWatchEvent.Watch event) {
        for (var be : event.getChunk().getBlockEntities().values()) {
            if (be instanceof CameraSettingsBlockEntity device) send(device, event.getPlayer());
        }
    }

    static void changed(ServerLevel level, CameraSettingsBlockEntity device) {
        if (device.members().isEmpty()) return;
        for (var player : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(device.getBlockPos()), false)) {
            send(device, player);
        }
    }

    private static void send(CameraSettingsBlockEntity device, ServerPlayer player) {
        if (device.members().contains(player.getUUID())) {
            SinguloNetwork.sendToPlayer(player, new CameraPermitGrant(device.getLevel().dimension().location(), device.getBlockPos(), device.revision()));
        }
    }

    public static void handle(CameraPermitGrant packet) {
        Client.apply(packet);
    }

    private static final class Client {
        static void apply(CameraPermitGrant packet) {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            if (level != null && level.dimension().location().equals(packet.dimension)
                    && LoadedChunks.blockEntity(level, packet.pos) instanceof CameraSettingsBlockEntity device) {
                device.grant(packet.revision);
            }
        }
    }
}
