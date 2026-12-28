package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.platform.MixedSlab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the mining player for hit sounds. Level event 2001 has no actor. */
final class ClientBlockSoundMixins {
    private static final String SOUND_TYPE =
            "Lnet/minecraft/world/level/block/state/BlockState;getSoundType()Lnet/minecraft/world/level/block/SoundType;";

    @Mixin(MultiPlayerGameMode.class)
    static abstract class Hit {
        @ModifyReceiver(method = "continueDestroyBlock", at = @At(value = "INVOKE", target = SOUND_TYPE))
        private BlockState singulo$mining(BlockState state, @Local(argsOnly = true) BlockPos pos) {
            var client = Minecraft.getInstance();
            return MixedSlab.soundState(state, client.level, pos, client.player);
        }
    }

    @Mixin(LevelRenderer.class)
    static abstract class Break {
        @ModifyReceiver(method = "levelEvent", at = @At(value = "INVOKE", target = SOUND_TYPE))
        private BlockState singulo$breaking(BlockState state, @Local(argsOnly = true) BlockPos pos) {
            return MixedSlab.soundState(state, Minecraft.getInstance().level, pos, null);
        }
    }
}
