package io.github.genichimaruo.singulo.cable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Minecraft block hooks shared by cables and fluid pipes that can carry a conduit cover. */
public abstract class CoveredConduitBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
    protected CoveredConduitBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, InteractionHand hand,
            BlockHitResult hit) {
        return ConduitCover.use(stack, state, level, pos, player, hand, hit);
    }

    /** はめ込みの次の tick に、ブロック入りの状態にする（{@link ConduitCover#settle}）。 */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        ConduitCover.settle(state, level, pos);
    }

    /** ブロック入りのカバーは、はめ込んだブロックと同じ爆発への強さ（{@link ConduitCover#explosionResistance}）。 */
    @Override
    public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion) {
        return ConduitCover.explosionResistance(state, level, pos, explosion, super.getExplosionResistance(state, level, pos, explosion));
    }

    /** カバーがあれば、壊してもケーブルは残し、カバーを1つずつ外す（{@link ConduitCover#breakCover}）。 */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        return !ConduitCover.breakCover(state, level, pos, player) && super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return ConduitCover.destroyProgress(state, player, level, pos, super.getDestroyProgress(state, player, level, pos));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ConduitCover.collision(state, super.getCollisionShape(state, level, pos, context));
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return ConduitCover.occlusion(state);
    }

    /** ブロック・ガラス入りのカバーは、はめ込んだブロックと同じに、ウィザーやエンダードラゴンに壊されない（コラプサー強化ブロックなど）。 */
    @Override
    public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return ConduitCover.canEntityDestroy(state, level, pos, entity, super.canEntityDestroy(state, level, pos, entity));
    }

    /** 光るブロックをはめ込んだカバーは、そのブロックと同じに光る（明るさは場所ごとに違うので、状態だけでは決まらない）。 */
    @Override
    public boolean hasDynamicLightEmission(BlockState state) {
        return ConduitCover.inlaid(state);
    }

    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        return ConduitCover.inlaid(state) ? ConduitCover.lightEmission(state, level, pos) : super.getLightEmission(state, level, pos);
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos,
            @Nullable Entity entity) {
        if (ConduitCover.inlaid(state) && level.getBlockEntity(pos) instanceof ConduitCover.Holder holder
                && holder.coverState() != null) {
            return holder.coverState().getSoundType(level, pos, entity);
        }
        return super.getSoundType(state, level, pos, entity);
    }

    /** 枠だけ・カバーなしは光を通し、隣に陰を落とさない（ガラスのように）。ブロック入りはふつうのブロックと同じ。 */
    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.getValue(WATERLOGGED) && (ConduitCover.passesLight(state) || super.propagatesSkylightDown(state, level, pos));
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return ConduitCover.passesLight(state) && !state.getValue(WATERLOGGED) ? 0 : super.getLightBlock(state, level, pos);
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return ConduitCover.passesLight(state) ? 1.0F : super.getShadeBrightness(state, level, pos);
    }
}
