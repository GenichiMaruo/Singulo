package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.platform.client.model.BlockVertex;
import io.github.genichimaruo.singulo.platform.client.model.ItemViews;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import io.github.genichimaruo.singulo.client.StaffTipTracker;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
abstract class StaffTipMixin {
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
    private BakedModel singulo$view(BakedModel model, @Local(argsOnly = true) ItemStack stack,
                                    @Local(argsOnly = true) ItemDisplayContext display) {
        return ItemViews.select(model, stack, display);
    }

    @ModifyArg(method = "renderQuadList", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/vertex/VertexConsumer;putBulkData(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;FFFFII)V"),
            index = 6)
    private int singulo$itemEmission(int light, @Local BakedQuad quad) {
        return BlockVertex.emissive(quad) ? LightTexture.FULL_BRIGHT : light;
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V", ordinal = 0))
    private void singulo$tip(ItemStack stack, ItemDisplayContext display, boolean leftHanded, PoseStack pose,
                              MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo ci) {
        StaffTipTracker.transformed(stack, display, pose);
    }
}
