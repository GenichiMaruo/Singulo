package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Singulo の効果音を、sounds.json に書いた聞こえる距離まで送る（{@link SinguloSounds#range}）。 */
@Mixin(SoundEvent.class)
public abstract class SoundRangeMixin {
    @Shadow @Final private Identifier location;

    @ModifyReturnValue(method = "getRange", at = @At("RETURN"))
    private float singulo$range(float range) {
        return Singulo.MODID.equals(location.getNamespace()) ? SinguloSounds.range(location, range) : range;
    }
}
