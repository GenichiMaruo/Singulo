package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.platform.event.GameEvents;
import io.github.genichimaruo.singulo.ruin.LeviathanSegment;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
abstract class PlayerAttackMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void singulo$afterPlayerTick(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) GameEvents.afterPlayerTick(player);
    }

    // Only the second Entity local (vanilla's weapon target) is redirected, after hurt().
    // Damage still goes through the selected segment and its body/tail multiplier.
    @ModifyVariable(method = "attack", at = @At(value = "STORE", ordinal = 0), ordinal = 1)
    private Entity singulo$weaponTarget(Entity target) {
        return target instanceof LeviathanSegment segment ? segment.getParent() : target;
    }
}
