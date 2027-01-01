package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.camera.CameraPermitGrant;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerChunkSender.class)
abstract class ChunkSendMixin {
    @Inject(method = "sendChunk", at = @At("TAIL"))
    private static void singulo$chunkSent(ServerGamePacketListenerImpl connection, ServerLevel level, LevelChunk chunk,
                                          CallbackInfo ci) {
        CameraPermitGrant.sent(connection.player, chunk);
    }
}
