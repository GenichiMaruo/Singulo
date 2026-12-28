package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.platform.RecipeConditions;
import net.minecraft.tags.TagManager;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TagManager.class)
abstract class RecipeTagMixin {
    @Dynamic("TagManager.reload apply callback, before Fabric evaluates resource conditions")
    @Inject(method = "method_40098(Ljava/util/List;Ljava/lang/Void;)V", at = @At("RETURN"))
    private void singulo$collectItemTags(CallbackInfo ci) {
        RecipeConditions.loadingTags((TagManager) (Object) this);
    }
}
