package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.cable.ConduitChunkBoundary;
import net.minecraft.server.level.ChunkHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** hasChunk sees the new ticket immediately. Fabric's later updateFutures event can
 * arrive after a transfer in the same tick has already reused a cached path. */
@Mixin(ChunkHolder.class)
abstract class ChunkTicketMixin {
    @Inject(method = "setTicketLevel", at = @At("HEAD"))
    private void singulo$ticketChanged(int next, CallbackInfo ci) {
        ConduitChunkBoundary.ticketChanged((ChunkHolder) (Object) this, next);
    }
}
