package io.github.genichimaruo.singulo.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The upstream gases exist in tanks/pipes only, not as bucket items or level blocks. */
final class ContainedGas extends Fluid {
    ContainedGas() { registerDefaultState(getStateDefinition().any()); }
    @Override public Item getBucket() { return Items.AIR; }
    @Override protected boolean canBeReplacedWith(FluidState s, BlockGetter l, BlockPos p, Fluid f, Direction d) { return true; }
    @Override protected Vec3 getFlow(BlockGetter l, BlockPos p, FluidState s) { return Vec3.ZERO; }
    @Override public int getTickDelay(LevelReader l) { return 5; }
    @Override protected float getExplosionResistance() { return 0; }
    @Override public float getHeight(FluidState s, BlockGetter l, BlockPos p) { return 0; }
    @Override public float getOwnHeight(FluidState s) { return 0; }
    @Override protected BlockState createLegacyBlock(FluidState s) { return Blocks.AIR.defaultBlockState(); }
    @Override public boolean isSource(FluidState s) { return true; }
    @Override public int getAmount(FluidState s) { return 8; }
    @Override public VoxelShape getShape(FluidState s, BlockGetter l, BlockPos p) { return Shapes.empty(); }
}
