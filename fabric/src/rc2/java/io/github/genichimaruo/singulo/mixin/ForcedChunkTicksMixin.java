package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.platform.common.world.chunk.TicketController;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerChunkCache.class)
abstract class ForcedChunkTicksMixin implements TicketController.TickingChunks {
    // Rebuilt from validated owner tickets on world load. Removing one owner must
    // preserve an overlapping anchor or open pit in the same dimension.
    @Unique private final Long2IntOpenHashMap singulo$tickingChunks = new Long2IntOpenHashMap();

    @Override
    public void singulo$updateTickingChunk(long pos, boolean add) {
        if (add) singulo$tickingChunks.addTo(pos, 1);
        else if (singulo$tickingChunks.get(pos) > 1) singulo$tickingChunks.addTo(pos, -1);
        else singulo$tickingChunks.remove(pos);
    }

    @Override
    public boolean singulo$hasTickingChunks() {
        return !singulo$tickingChunks.isEmpty();
    }

    // NeoForge's ticking tickets bypass both halves of the player-proximity gate.
    // Leave the subsequent vanilla spawn rules and shouldTickBlocksAt check intact.
    @ModifyExpressionValue(method = "tickChunks", require = 2, expect = 2, at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isNaturalSpawningAllowed(Lnet/minecraft/world/level/ChunkPos;)Z"),
            @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkMap;anyPlayerCloseEnoughForSpawning(Lnet/minecraft/world/level/ChunkPos;)Z")
    })
    private boolean singulo$allowForcedTick(boolean vanilla, @Local ChunkPos pos) {
        return vanilla || !singulo$tickingChunks.isEmpty() && singulo$tickingChunks.containsKey(pos.toLong());
    }
}
