package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.client.BlackHoleAmbience;
import io.github.genichimaruo.singulo.client.PanelSoundOcclusion;
import java.util.Map;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
public abstract class SoundproofPanelMixin {
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;
    @Unique private final PanelSoundOcclusion singulo$panels = new PanelSoundOcclusion();

    /** 再生開始と音量更新の両方で、距離減衰の範囲を決めたあとの最終音量にだけ掛ける。 */
    @ModifyExpressionValue(method = {"play", "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
    private float singulo$applyPanels(float volume, SoundInstance sound) {
        return singulo$panels.apply(BlackHoleAmbience.applyGain(sound, volume), sound);
    }

    // 26.1.2 ticks world sounds here; paused ticks take the separate music-only path.
    @Inject(method = "tickInGameSound", at = @At("TAIL"))
    private void singulo$refreshPanels(CallbackInfo ci) {
        singulo$panels.tick(instanceToChannel);
    }

    @Inject(method = "stopAll", at = @At("HEAD"))
    private void singulo$clearPanels(CallbackInfo ci) {
        singulo$panels.clear();
    }
}
