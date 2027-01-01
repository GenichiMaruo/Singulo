package io.github.genichimaruo.singulo.fabric;

import java.util.Collections;
import java.util.Iterator;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** An insertion port, not a tank. No inventory is lost if a pipe breaks or unloads. */
final class FluidPipe extends BlockEntity {
    @Nullable FluidPipeNetwork network;
    boolean inletNode;

    FluidPipe(BlockPos pos, BlockState state) {
        super(SinguloFabric.FLUID_PIPE_ENTITY, pos, state);
    }

    Storage<FluidVariant> inlet(@Nullable Direction side) { return inlet(side, null); }

    Storage<FluidVariant> inlet(@Nullable Direction side, @Nullable BlockPos exclude) {
        return new Storage<>() {
            @Override public long insert(FluidVariant resource, long max, TransactionContext tx) {
                if (!(level instanceof ServerLevel world) || isRemoved() || resource.isBlank() || max <= 0
                        || !world.isLoaded(worldPosition) || world.getBlockEntity(worldPosition) != FluidPipe.this) return 0;
                if (!inletNode) {
                    inletNode = true;
                    if (network != null && !network.hasNode(worldPosition)) invalidateNetwork();
                }
                if (network == null) FluidPipeNetwork.build(world, FluidPipe.this);
                return network == null ? 0 : network.insert(worldPosition, side, exclude, resource, max, tx);
            }

            @Override public Iterator<StorageView<FluidVariant>> iterator() { return Collections.emptyIterator(); }
            @Override public boolean supportsExtraction() { return false; }
            @Override public long extract(FluidVariant resource, long max, TransactionContext tx) { return 0; }
        };
    }

    void neighborChanged(BlockPos pos) {
        if (!(level instanceof ServerLevel world) || network == null || !world.isLoaded(pos)) return;
        if (world.getBlockEntity(pos) instanceof FluidPipe pipe) {
            if (pipe.network != network) invalidateNetwork();
        } else {
            Direction face = Direction.fromDelta(worldPosition.getX() - pos.getX(), worldPosition.getY() - pos.getY(),
                    worldPosition.getZ() - pos.getZ());
            if (face != null && network.hasEndpoint(pos, face) != FluidPipeNetwork.mayBeEndpoint(world, pos, face)) {
                invalidateNetwork();
            }
        }
    }

    void invalidateNetwork() {
        if (network != null) network.invalidate();
    }

    @Override public void setRemoved() {
        invalidateNetwork();
        super.setRemoved();
    }
}
