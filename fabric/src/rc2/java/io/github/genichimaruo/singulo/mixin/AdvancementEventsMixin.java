package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.recipe.SecretRecipes;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerAdvancements.class)
abstract class AdvancementEventsMixin {
    @Shadow private ServerPlayer player;

    @Inject(method = {"award", "revoke"}, at = @At("RETURN"))
    private void singulo$progress(AdvancementHolder advancement, String criterion, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) SecretRecipes.onAdvancement(player, advancement);
    }
}
