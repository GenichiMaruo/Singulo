package io.github.genichimaruo.singulo.mixin;

import com.google.common.collect.Iterables;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.genichimaruo.singulo.reactor.BombVisibility;
import java.util.function.Consumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Level を通さず LevelEntityGetter を直接使う攻撃も、相手の判定に渡す前に除外する。 */
@Mixin(LevelEntityGetterAdapter.class)
public abstract class BombVisibilityMixin {
    @ModifyVariable(method = "get(Lnet/minecraft/world/phys/AABB;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"), argsOnly = true)
    private Consumer<EntityAccess> singulo$area(Consumer<EntityAccess> consumer) {
        return entity -> {
            if (BombVisibility.visible(entity)) consumer.accept(entity);
        };
    }

    @ModifyVariable(method = {
            "get(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/util/AbortableIterationConsumer;)V",
            "get(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V"
    }, at = @At("HEAD"), argsOnly = true, require = 2)
    private <T extends EntityAccess, U extends T> EntityTypeTest<T, U> singulo$typed(EntityTypeTest<T, U> test) {
        return BombVisibility.filter(test);
    }

    @ModifyReturnValue(method = {"get(I)Lnet/minecraft/world/level/entity/EntityAccess;",
            "get(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;"}, at = @At("RETURN"), require = 2)
    private EntityAccess singulo$lookup(EntityAccess result) {
        return BombVisibility.isBomb(result) && !BombVisibility.allowLookup(true) ? null : result;
    }

    @ModifyReturnValue(method = "getAll", at = @At("RETURN"))
    private Iterable<EntityAccess> singulo$all(Iterable<EntityAccess> entities) {
        return BombVisibility.allowLookup(true) ? entities : Iterables.filter(entities, entity -> !BombVisibility.isBomb(entity));
    }
}
