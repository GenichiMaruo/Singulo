package io.github.genichimaruo.singulo.platform.fluids;

import java.util.function.Supplier;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

/**
 * Tank-only fluids have no block or bucket. Their two registry entries form a real
 * source/flowing pair so Fabric can normalize either ID to the same FluidVariant.
 */
public abstract class ContainedFluid extends FlowingFluid {
    private final FluidType type;
    private final Supplier<? extends Fluid> counterpart;

    private ContainedFluid(FluidType type, Supplier<? extends Fluid> counterpart) {
        this.type = type;
        this.counterpart = counterpart;
        FluidVariantAttributes.register(this, type);
    }

    public FluidType type() { return type; }
    @Override public Fluid getSource() { return this instanceof Source ? this : counterpart.get(); }
    @Override public Fluid getFlowing() { return this instanceof Flowing ? this : counterpart.get(); }
    @Override public Item getBucket() { return Items.AIR; }
    @Override public boolean isSame(Fluid other) { return other instanceof ContainedFluid f && type == f.type; }
    @Override protected boolean canConvertToSource(Level level) { return false; }
    @Override protected int getSlopeFindDistance(LevelReader level) { return 4; }
    @Override protected int getDropOff(LevelReader level) { return 1; }
    @Override public int getTickDelay(LevelReader level) { return 5; }
    @Override protected float getExplosionResistance() { return 1; }
    @Override protected BlockState createLegacyBlock(FluidState state) { return Blocks.AIR.defaultBlockState(); }

    @Override protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, Fluid fluid, Direction direction) {
        return direction == Direction.DOWN && !isSame(fluid);
    }

    @Override protected void beforeDestroyingBlock(LevelAccessor level, BlockPos pos, BlockState state) {
        Block.dropResources(state, level, pos, state.hasBlockEntity() ? level.getBlockEntity(pos) : null);
    }

    public static final class Source extends ContainedFluid {
        public Source(FluidType type, Supplier<? extends Fluid> flowing) { super(type, flowing); }
        @Override public boolean isSource(FluidState state) { return true; }
        @Override public int getAmount(FluidState state) { return 8; }
    }

    public static final class Flowing extends ContainedFluid {
        public Flowing(FluidType type, Supplier<? extends Fluid> source) {
            super(type, source);
            registerDefaultState(getStateDefinition().any().setValue(LEVEL, 7));
        }

        @Override protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
            super.createFluidStateDefinition(builder);
            builder.add(LEVEL);
        }

        @Override public boolean isSource(FluidState state) { return false; }
        @Override public int getAmount(FluidState state) { return state.getValue(LEVEL); }
    }
}
