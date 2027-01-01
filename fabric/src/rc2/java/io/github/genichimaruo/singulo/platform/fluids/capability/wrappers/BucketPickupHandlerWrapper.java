package io.github.genichimaruo.singulo.platform.fluids.capability.wrappers;

import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.platform.fluids.FluidType;
import io.github.genichimaruo.singulo.platform.fluids.capability.templates.EmptyFluidHandler;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Reserve a complete world source on first extraction. Simulating never changes the world. */
public final class BucketPickupHandlerWrapper extends EmptyFluidHandler {
    private static final Map<ServerLevel, Set<BlockPos>> RESERVED = new WeakHashMap<>();
    private final Player player;
    private final BucketPickup pickup;
    private final ServerLevel level;
    private final BlockPos pos;

    public BucketPickupHandlerWrapper(Player player, BucketPickup pickup, ServerLevel level, BlockPos pos) {
        this.player = player;
        this.pickup = pickup;
        this.level = level;
        this.pos = pos.immutable();
    }

    @Override public int getTankCapacity(int tank) { return tank == 0 ? FluidType.BUCKET_VOLUME : 0; }

    private FluidStack contents(BlockState state) {
        if (state == null || state.getBlock() != pickup || !state.getFluidState().isSource()
                || RESERVED.getOrDefault(level, Set.of()).contains(pos)) return FluidStack.EMPTY;
        var fluid = state.getFluidState().getType();
        if (fluid.getBucket() == Items.AIR) return FluidStack.EMPTY;
        if (pickup instanceof SimpleWaterloggedBlock && state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            var dry = state.setValue(BlockStateProperties.WATERLOGGED, false);
            if (!dry.getFluidState().isEmpty() || !dry.canSurvive(level, pos)) return FluidStack.EMPTY;
        } else if (!(pickup instanceof LiquidBlock) && TransferScope.active()) {
            // Arbitrary modded pickups may return an item or decline. Only run them synchronously.
            return FluidStack.EMPTY;
        }
        return new FluidStack(fluid, FluidType.BUCKET_VOLUME);
    }

    @Override public FluidStack getFluidInTank(int tank) {
        return tank == 0 ? contents(LoadedChunks.state(level, pos)) : FluidStack.EMPTY;
    }

    @Override public FluidStack drain(FluidStack requested, FluidAction action) {
        return FluidStack.isSameFluidSameComponents(getFluidInTank(0), requested)
                ? drain(requested.getAmount(), action) : FluidStack.EMPTY;
    }

    @Override public FluidStack drain(int amount, FluidAction action) {
        if (amount < FluidType.BUCKET_VOLUME) return FluidStack.EMPTY;
        var state = LoadedChunks.state(level, pos);
        var fluid = contents(state);
        if (fluid.isEmpty() || action.simulate()) return fluid;
        if (!TransferScope.active()) {
            return pickup.pickupBlock(player, level, pos, state).isEmpty() ? FluidStack.EMPTY : fluid;
        }
        var reserved = RESERVED.computeIfAbsent(level, ignored -> new HashSet<>());
        if (!reserved.add(pos)) return FluidStack.EMPTY;
        TransferScope.rollback(() -> reserved.remove(pos));
        TransferScope.committed(() -> {
            try {
                // Neighbour updates can change a waterlogged block's other properties
                // between reservation and commit. Preserve them when removing the water.
                var current = LoadedChunks.state(level, pos);
                if (current != null && current.getBlock() == pickup && current.getFluidState().isSource()
                        && current.getFluidState().getType() == fluid.getFluid()) {
                    pickup.pickupBlock(player, level, pos, current);
                }
            } finally {
                reserved.remove(pos);
            }
        });
        return fluid;
    }
}
