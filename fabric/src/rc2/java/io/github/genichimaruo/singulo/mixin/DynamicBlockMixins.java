package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.cable.CoveredConduitBlock;
import io.github.genichimaruo.singulo.platform.MixedSlab;
import io.github.genichimaruo.singulo.platform.event.GameEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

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

    private static final String SOUND_TYPE =
            "Lnet/minecraft/world/level/block/state/BlockState;getSoundType()Lnet/minecraft/world/level/block/SoundType;";

    @Mixin({Entity.class, AbstractHorse.class})
    static abstract class Steps {
        // The horse's optional second lookup is always the snow above, never the block below.
        @ModifyReceiver(method = "playStepSound", at = @At(value = "INVOKE", target = SOUND_TYPE, ordinal = 0))
        private BlockState singulo$stepSound(BlockState state, @Local(argsOnly = true) BlockPos pos) {
            var entity = (Entity) (Object) this;
            return MixedSlab.soundState(state, entity.level(), pos, entity);
        }
    }

    @Mixin(Player.class)
    static abstract class PlayerSteps {
        @ModifyArg(method = "playStepSound", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/world/entity/player/Player;playMuffledStepSound(Lnet/minecraft/world/level/block/state/BlockState;)V"),
                index = 0)
        private BlockState singulo$underwater(BlockState state, @Local(argsOnly = true) BlockPos pos) {
            var player = (Player) (Object) this;
            return MixedSlab.soundState(state, player.level(), pos, player);
        }

        @ModifyArgs(method = "playStepSound", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/world/entity/player/Player;playCombinationStepSounds(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V"))
        private void singulo$combined(Args states, @Local(argsOnly = true) BlockPos lower,
                                      @Local(ordinal = 1) BlockPos upper) {
            var player = (Player) (Object) this;
            states.set(0, MixedSlab.soundState(states.get(0), player.level(), upper, player));
            states.set(1, MixedSlab.soundState(states.get(1), player.level(), lower, player));
        }
    }

    @Mixin(LivingEntity.class)
    static abstract class Fall {
        @ModifyReceiver(method = "playBlockFallSound", at = @At(value = "INVOKE", target = SOUND_TYPE))
        private BlockState singulo$landing(BlockState state) {
            if (!(state.getBlock() instanceof MixedSlab || state.getBlock() instanceof CoveredConduitBlock)) return state;
            var entity = (LivingEntity) (Object) this;
            var pos = BlockPos.containing(entity.getX(), entity.getY() - 0.2F, entity.getZ());
            return MixedSlab.soundState(state, entity.level(), pos, entity);
        }
    }

    @Mixin(Sniffer.class)
    static abstract class Dig {
        @ModifyReceiver(method = "emitDiggingParticles", at = @At(value = "INVOKE", target = SOUND_TYPE))
        private BlockState singulo$digging(BlockState state, @Local BlockPos head) {
            var sniffer = (Sniffer) (Object) this;
            return MixedSlab.soundState(state, sniffer.level(), head.below(), sniffer);
        }
    }
}
