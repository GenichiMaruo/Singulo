package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.platform.capabilities.Capabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A Fabric storage can reconfigure its faces without replacing a block or its block entity.
 * Invalidate cached lookups at the notifying position before adjacent machines act on the update.
 */
@Mixin(ServerLevel.class)
abstract class PortNeighborMixin {
    @Inject(method = "updateNeighborsAt", at = @At("HEAD"))
    private void singulo$refreshPorts(BlockPos pos, Block block, CallbackInfo ci) {
        Capabilities.invalidate((ServerLevel) (Object) this, pos);
    }

    @Inject(method = "updateNeighborsAtExceptFromFacing", at = @At("HEAD"))
    private void singulo$refreshPortsExceptFace(BlockPos pos, Block block, Direction skipped, CallbackInfo ci) {
        Capabilities.invalidate((ServerLevel) (Object) this, pos);
    }
}
