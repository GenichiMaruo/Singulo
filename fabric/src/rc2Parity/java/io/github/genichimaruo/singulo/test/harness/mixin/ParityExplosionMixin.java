package io.github.genichimaruo.singulo.test.harness.mixin;

import io.github.genichimaruo.singulo.platform.event.GameEvents;
import io.github.genichimaruo.singulo.test.harness.ParityBootstrap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameEvents.class)
abstract class ParityExplosionMixin {
    @Inject(method = "filterExplosion", at = @At("RETURN"))
    private static void singulo$filter(Level world, List<BlockPos> blocks, List<Entity> entities, CallbackInfo ci) {
        for (var hook : ParityBootstrap.EXPLOSION) hook.accept(world, blocks);
    }
}
