package io.github.genichimaruo.singulo.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Opaque white/black layered panel slabs. The original Collapsar material is not registered yet. */
public final class MixedPanelSlab extends Block {
    enum Panel implements StringRepresentable {
        WHITE("white"), BLACK("black");

        private final String id;
        private PairSlab slab;

        Panel(String id) { this.id = id; }
        @Override public String getSerializedName() { return id; }

        BlockState half(boolean top) {
            return slab.defaultBlockState().setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM);
        }
    }

    static final EnumProperty<Panel> LOWER = EnumProperty.create("lower", Panel.class);
    static final EnumProperty<Panel> UPPER = EnumProperty.create("upper", Panel.class);
    static MixedPanelSlab BLOCK;

    MixedPanelSlab(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LOWER, Panel.WHITE).setValue(UPPER, Panel.BLACK));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LOWER, UPPER);
    }

    static BlockState of(Panel lower, Panel upper) {
        return BLOCK.defaultBlockState().setValue(LOWER, lower).setValue(UPPER, upper);
    }

    public static BlockState half(BlockState mixed, boolean upper) {
        return mixed.getValue(upper ? UPPER : LOWER).half(upper);
    }

    private static BlockState target(BlockState mixed, BlockPos pos, HitResult hit) {
        boolean upper = !(hit instanceof BlockHitResult blockHit) || blockHit.getType() != HitResult.Type.BLOCK
                || !blockHit.getBlockPos().equals(pos) || hit.getLocation().y >= pos.getY() + 0.5;
        return half(mixed, upper);
    }

    public static ItemStack pick(BlockState mixed, BlockHitResult hit) {
        return new ItemStack(target(mixed, hit.getBlockPos(), hit).getBlock());
    }

    @Override protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return target(state, pos, player.pick(player.blockInteractionRange(), 1, false)).getDestroyProgress(player, level, pos);
    }

    @Override protected SoundType getSoundType(BlockState state) {
        // Vanilla's sound lookup has no hit result: use the top material for footsteps and generic effects.
        return half(state, true).getSoundType();
    }

    static final class PairSlab extends SlabBlock {
        private final Panel panel;

        PairSlab(Panel panel, Properties properties) {
            super(properties);
            this.panel = panel;
            panel.slab = this;
        }

        private boolean fits(BlockState existing, BlockPlaceContext context) {
            return super.canBeReplaced(existing, context);
        }

        @Override protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
            // SlabBlock checks the held item against 'this'; ask the held slab
            // to check the existing layer and click geometry instead.
            return Block.byItem(context.getItemInHand().getItem()) instanceof PairSlab held && held.fits(state, context);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            var existing = context.getLevel().getBlockState(context.getClickedPos());
            if (existing.getBlock() instanceof PairSlab other && other != this && fits(existing, context)) {
                return existing.getValue(TYPE) == SlabType.TOP ? of(panel, other.panel) : of(other.panel, panel);
            }
            return super.getStateForPlacement(context);
        }
    }
}
