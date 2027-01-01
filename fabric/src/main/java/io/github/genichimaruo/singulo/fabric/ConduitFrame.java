package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Original frame and collision semantics. Solid/glass inlays are a separate renderer slice. */
final class ConduitFrame {
    enum State implements StringRepresentable {
        NONE("none"), FRAME("frame");

        private final String name;
        State(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }
    }

    static final EnumProperty<State> PROPERTY = EnumProperty.create("cover", State.class);
    static final VoxelShape HOLLOW = Shapes.join(Shapes.block(), Block.box(1,1,1,15,15,15), BooleanOp.ONLY_FIRST);

    private ConduitFrame() {}

    static boolean isConduit(Block block) { return block instanceof CableBlock || block instanceof FluidPipeBlock || block instanceof SignalCableBlock; }
    static State of(BlockState state) { return state.hasProperty(PROPERTY) ? state.getValue(PROPERTY) : State.NONE; }
    static VoxelShape shape(BlockState state, VoxelShape bare) { return of(state) == State.FRAME ? Shapes.block() : bare; }

    static ItemInteractionResult attach(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player) {
        if (of(state) != State.NONE || !stack.is(SinguloFabric.COVER_FRAME.asItem())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            if (!level.setBlock(pos, state.setValue(PROPERTY, State.FRAME), Block.UPDATE_ALL)) {
                return ItemInteractionResult.FAIL;
            }
            stack.consume(1, player);
            level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1, 1.1f);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    static boolean detach(Level level, BlockPos pos, BlockState state, Player player) {
        if (!isConduit(state.getBlock()) || of(state) != State.FRAME) return false;
        if (!level.isClientSide && level.setBlock(pos, state.setValue(PROPERTY, State.NONE), Block.UPDATE_ALL)
                && !player.getAbilities().instabuild) {
            Block.popResource(level, pos, new ItemStack(SinguloFabric.COVER_FRAME));
        }
        return true;
    }

    static void register() {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> !detach(level,pos,state,player));
    }

    static void dropOnRemove(BlockState oldState, Level level, BlockPos pos, BlockState newState) {
        if (!level.isClientSide && !oldState.is(newState.getBlock()) && of(oldState) == State.FRAME) {
            Block.popResource(level, pos, new ItemStack(SinguloFabric.COVER_FRAME));
        }
    }
}
