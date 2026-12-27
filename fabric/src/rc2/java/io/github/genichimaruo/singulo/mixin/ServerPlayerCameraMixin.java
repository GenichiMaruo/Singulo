package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.ruin.LeviathanSegment;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerCameraMixin {
    // A segment has no tracking entry. Spectating it must send the parent ID to the client.
    @ModifyVariable(method = "setCamera", at = @At("HEAD"), argsOnly = true)
    private Entity singulo$spectateLeviathan(Entity target) {
        return target instanceof LeviathanSegment segment ? segment.getParent() : target;
    }
}
