package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.AndroidBatches;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class AndroidBatchMixin {
    /** 差し込めないとき（ほかの MOD が書き換えたとき）は、アンドロイドの描画をまとめないだけで、見た目は変わらない。 */
    @Inject(method = "renderEntity", at = @At("HEAD"), require = 0)
    private void singulo$beforeEntity(Entity entity, double x, double y, double z, float partialTick,
                                      com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers,
                                      CallbackInfo info) {
        AndroidBatches.beforeEntity(entity);
    }
}
