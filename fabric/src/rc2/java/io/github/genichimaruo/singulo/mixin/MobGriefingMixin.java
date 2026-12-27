package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.genichimaruo.singulo.platform.event.MobGriefing;
import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRules.class)
abstract class MobGriefingMixin {
    @ModifyReturnValue(method = "getBoolean", at = @At("RETURN"))
    private boolean singulo$shieldedMob(boolean allowed, GameRules.Key<GameRules.BooleanValue> key) {
        return allowed && (key != GameRules.RULE_MOBGRIEFING || !MobGriefing.denied((GameRules) (Object) this));
    }
}
