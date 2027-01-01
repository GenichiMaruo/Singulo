package io.github.genichimaruo.singulo.test.harness.mixin;

import io.github.genichimaruo.singulo.test.harness.ParityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Inject test faults before an entity joins, while neighbors react, or during a sound broadcast. */
@Mixin(ServerLevel.class)
abstract class ParityServerLevelMixin {
    @Inject(method = "addEntity", at = @At("HEAD"), cancellable = true)
    private void singulo$testSpawn(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!ParityEvents.spawn((ServerLevel) (Object) this, entity)) cir.setReturnValue(false);
    }

    @Inject(method = "blockUpdated", at = @At("HEAD"))
    private void singulo$testNeighbor(BlockPos pos, Block block, CallbackInfo ci) {
        ParityEvents.neighbor((ServerLevel) (Object) this, pos);
    }

    @Inject(method = "playSeededSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
            at = @At("HEAD"))
    private void singulo$testSound(Player player, double x, double y, double z, Holder<SoundEvent> sound,
                                    SoundSource source, float volume, float pitch, long seed, CallbackInfo ci) {
        ParityEvents.sound((ServerLevel) (Object) this, x, y, z, sound, volume);
    }
}
