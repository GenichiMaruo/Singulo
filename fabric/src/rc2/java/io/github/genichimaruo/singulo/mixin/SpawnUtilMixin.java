package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import net.minecraft.util.SpawnUtil;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SpawnUtil.class)
abstract class SpawnUtilMixin {
    // SpawnUtil also checks positions for e.g. wardens summoned by a shrieker. Leave
    // BaseSpawner, commands and spawn eggs alone, as in the original position event.
    @WrapOperation(method = "trySpawnMob", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Mob;checkSpawnRules(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/world/entity/MobSpawnType;)Z"))
    private static boolean singulo$shield(Mob mob, LevelAccessor level, MobSpawnType reason, Operation<Boolean> check) {
        return !ShieldTowerBlockEntity.denyNaturalSpawn(mob) && check.call(mob, level, reason);
    }
}
