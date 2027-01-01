package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.machine.ShieldPermits;
import io.github.genichimaruo.singulo.platform.MixedSlab;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(BlockItem.class)
abstract class BlockItemEventsMixin {
    // Check the final placement context, including scaffolding redirects and both cells of
    // doors and beds. This happens before block callbacks or inventory consumption.
    @WrapOperation(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/BlockItem;placeBlock(Lnet/minecraft/world/item/context/BlockPlaceContext;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean singulo$permitPlacement(BlockItem item, BlockPlaceContext context, BlockState state,
                                             Operation<Boolean> place) {
        var actor = context.getPlayer();
        var level = context.getLevel();
        if (actor != null && !level.isClientSide) {
            var pos = context.getClickedPos();
            if (ShieldPermits.deny(level, pos, actor)) return false;
            if (item instanceof DoubleHighBlockItem && ShieldPermits.deny(level, pos.above(), actor)) return false;
            if (state.getBlock() instanceof BedBlock
                    && ShieldPermits.deny(level, pos.relative(state.getValue(BedBlock.FACING)), actor)) return false;
        }
        return place.call(item, context, state);
    }

    // The same surface supplies the volume/pitch and the actual sound, including
    // the second slab when placement merges two different half blocks.
    @ModifyReceiver(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getSoundType()Lnet/minecraft/world/level/block/SoundType;"))
    private BlockState singulo$placementVolume(BlockState state, @Local Level level, @Local BlockPos pos,
                                                 @Local Player player) {
        return MixedSlab.soundState(state, level, pos, player);
    }

    @ModifyArg(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/BlockItem;getPlaceSound(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/sounds/SoundEvent;"),
            index = 0)
    private BlockState singulo$placementSound(BlockState state, @Local Level level, @Local BlockPos pos,
                                               @Local Player player) {
        return MixedSlab.soundState(state, level, pos, player);
    }
}
