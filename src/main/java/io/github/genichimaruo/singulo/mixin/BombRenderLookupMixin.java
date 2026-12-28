package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.reactor.BombVisibility;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.LevelEntityGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 描画用の列挙は、いつも爆弾を見せてよい。差し込めなければ {@link BombVisibility} が呼び出し元を調べて、同じ答えを出す。 */
@Mixin(ClientLevel.class)
abstract class BombRenderLookupMixin {
    @WrapOperation(method = "entitiesForRendering", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/entity/LevelEntityGetter;getAll()Ljava/lang/Iterable;"), require = 0)
    private Iterable<EntityAccess> singulo$rendering(LevelEntityGetter<EntityAccess> entities, Operation<Iterable<EntityAccess>> original) {
        BombVisibility.rendering(true);
        try {
            return original.call(entities);
        } finally {
            BombVisibility.rendering(false);
        }
    }
}
