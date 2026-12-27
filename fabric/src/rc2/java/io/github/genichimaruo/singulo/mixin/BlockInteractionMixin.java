package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.cable.CoveredConduitBlock;
import io.github.genichimaruo.singulo.platform.ItemInteractions;
import io.github.genichimaruo.singulo.platform.MixedSlab;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
abstract class BlockInteractionMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;

    // Fabric's cancellable BEFORE hook has already run at playerWillDestroy.
    // Leave the cable in place and let vanilla apply survival tool wear exactly once.
    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean singulo$removeBlock(ServerLevel world, BlockPos pos, boolean moving, Operation<Boolean> original,
                                        @Share("trapped") LocalBooleanRef trapped,
                                        @Share("cover") LocalRef<BlockState> cover) {
        BlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof CoveredConduitBlock && ConduitCover.keepConduit(state, world, pos, player)) {
            cover.set(state);
            return false;
        }
        if (state.getBlock() instanceof BlackHoleChargeBlock charge) {
            trapped.set(!charge.disarmForHarvest(world, pos, player));
        }
        return original.call(world, pos, moving);
    }

    // RC2 checks the inlay's tool requirement after mineBlock, including when the
    // last use broke the tool. A tool callback may also have replaced the conduit.
    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void singulo$finishCover(BlockPos pos, CallbackInfoReturnable<Boolean> cir,
                                     @Share("cover") LocalRef<BlockState> cover) {
        BlockState state = cover.get();
        if (state != null && cir.getReturnValueZ() && level.getBlockState(pos) == state
                && ConduitCover.breakCover(state, level, pos, player)) {
            level.sendBlockUpdated(pos, state, level.getBlockState(pos), Block.UPDATE_ALL);
        }
    }

    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;hasCorrectToolForDrops(Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean singulo$harvest(ServerPlayer miner, BlockState state, Operation<Boolean> original, BlockPos pos,
                                     @Share("trapped") LocalBooleanRef trapped) {
        if (trapped.get()) return false;
        return state.getBlock() instanceof MixedSlab slab ? slab.canHarvestBlock(state, level, pos, miner)
                : original.call(miner, state);
    }

    // Fabric fires UseBlockCallback at HEAD. Only run actions after it has allowed the click.
    @Inject(method = "useItemOn", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/phys/BlockHitResult;getBlockPos()Lnet/minecraft/core/BlockPos;"),
            cancellable = true)
    private void singulo$useAfterProtection(ServerPlayer user, Level world, ItemStack stack, InteractionHand hand,
                                             BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        var result = ItemInteractions.beforeBlock(user, hand, hit);
        if (result != InteractionResult.PASS) cir.setReturnValue(result);
    }

    @ModifyExpressionValue(method = "useItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isSecondaryUseActive()Z"))
    private boolean singulo$cameraPermit(boolean vanilla, ServerPlayer user, Level world, ItemStack stack,
                                          InteractionHand hand, BlockHitResult hit) {
        return ItemInteractions.secondaryUse(vanilla, user, hit);
    }
}
