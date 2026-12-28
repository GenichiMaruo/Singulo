package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.EntityBatches;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LevelRenderer.class)
abstract class EntityBatchMixin {
    /** 差し込めないとき（ほかの MOD が書き換えたとき）は、エンティティの描画をまとめないだけで、見た目は変わらない。 */
    @ModifyVariable(method = "renderEntity", at = @At("HEAD"), argsOnly = true, require = 0)
    private MultiBufferSource singulo$batchEntity(MultiBufferSource buffers, Entity entity) {
        return EntityBatches.beforeEntity(entity, buffers);
    }
}
