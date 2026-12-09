package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import io.github.genichimaruo.singulo.ruin.lab.RayleighSky;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.RestrictSunGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(RestrictSunGoal.class)
public abstract class RayleighSunGoalMixin {
    @Shadow @Final private PathfinderMob mob;
    @WrapOperation(method = "canUse", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isDay()Z"))
    private boolean singulo$localDay(Level level, Operation<Boolean> original) {
        return original.call(level) || RayleighSky.sunlit(level, mob.blockPosition());
    }
}
