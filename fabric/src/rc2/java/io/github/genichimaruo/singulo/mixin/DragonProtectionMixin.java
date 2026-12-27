package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.platform.MixedSlab;
import io.github.genichimaruo.singulo.platform.event.GameEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EnderDragon.class)
abstract class DragonProtectionMixin {
    @WrapOperation(method = "checkWalls", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean singulo$immune(BlockState state, TagKey<Block> tag, Operation<Boolean> test, @Local BlockPos pos) {
        var dragon = (EnderDragon) (Object) this;
        return test.call(state, tag) || tag == BlockTags.DRAGON_IMMUNE && (GameEvents.protectedStructure(state)
                || !MixedSlab.destroyable(state, dragon.level(), pos, dragon));
    }
}
