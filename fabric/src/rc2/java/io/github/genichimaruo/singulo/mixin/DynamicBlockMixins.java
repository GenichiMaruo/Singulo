package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.cable.CoveredConduitBlock;
import io.github.genichimaruo.singulo.platform.MixedSlab;
import io.github.genichimaruo.singulo.platform.event.GameEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

final class DynamicBlockMixins {
    @Mixin(ExplosionDamageCalculator.class)
    static abstract class Blast {
        @ModifyExpressionValue(method = "getBlockExplosionResistance", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/world/level/block/Block;getExplosionResistance()F"))
        private float singulo$blastResistance(float base, Explosion explosion, BlockGetter level, BlockPos pos, BlockState state) {
            if (state.getBlock() instanceof MixedSlab slab) return slab.getExplosionResistance(state, level, pos, explosion);
            return state.getBlock() instanceof CoveredConduitBlock
                    ? ConduitCover.explosionResistance(state, level, pos, explosion, base) : base;
        }
    }

    @Mixin(WitherBoss.class)
    static abstract class Wither {
        @ModifyExpressionValue(method = "customServerAiStep", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/world/entity/boss/wither/WitherBoss;canDestroy(Lnet/minecraft/world/level/block/state/BlockState;)Z"))
        private boolean singulo$breakBlock(boolean vanilla, @Local BlockState state, @Local BlockPos pos) {
            var entity = (WitherBoss) (Object) this;
            return vanilla && !GameEvents.protectedStructure(state) && MixedSlab.destroyable(state, entity.level(), pos, entity);
        }
    }

    @Mixin(WitherSkull.class)
    static abstract class Skull {
        @ModifyExpressionValue(method = "getBlockExplosionResistance", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/world/entity/boss/wither/WitherBoss;canDestroy(Lnet/minecraft/world/level/block/state/BlockState;)Z"))
        private boolean singulo$lowerResistance(boolean vanilla, Explosion explosion, BlockGetter level, BlockPos pos, BlockState state) {
            return vanilla && !GameEvents.protectedStructure(state)
                    && MixedSlab.destroyable(state, level, pos, (WitherSkull) (Object) this);
        }
    }

    @Mixin(Entity.class)
    static abstract class Steps {
        @ModifyExpressionValue(method = "playStepSound", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/world/level/block/state/BlockState;getSoundType()Lnet/minecraft/world/level/block/SoundType;"))
        private SoundType singulo$stepSound(SoundType vanilla, BlockPos pos, BlockState state) {
            if (!(state.getBlock() instanceof MixedSlab || state.getBlock() instanceof CoveredConduitBlock)) return vanilla;
            var entity = (Entity) (Object) this;
            return MixedSlab.sound(state, entity.level(), pos, entity);
        }
    }
}
