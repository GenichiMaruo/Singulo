package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.block.GlassJoin;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * アンドロイド用のガラスの塀（0.24.0）。階段（{@link AndroidGlassStairs}）と同じく、透過ガラスはアンドロイドだけが通れ、
 * ほかには塀の形でぶつかる（遮断ガラスなら逆）。元のガラスや同じガラスの塀との境目は描かない（{@link GlassJoin}）。
 * 0.25.0: 縦に重ねた同じ塀との境目も描かない（{@link #seamless}）。
 */
public class AndroidGlassWall extends GlassJoin.Wall implements AndroidGlassShape {
    public AndroidGlassWall(Supplier<Block> base, Properties properties) {
        super(base, properties);
    }

    /** 0.25.0: 縦に重ねた同じ塀とは、ブロックと同じくつながって1枚に見せる（境目の縁と面を描かない。client/GlassWallModel）。 */
    @Override
    public boolean seamless() {
        return true;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return blocks(context) ? super.getCollisionShape(state, level, pos, context) : Shapes.empty();
    }

    /** 道探し: 通れる側には空いた所。ぶつかる側は、ふつうの塀と同じ。 */
    @Nullable
    @Override
    public BlockPathTypes getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return blocks(mob) ? super.getBlockPathType(state, level, pos, mob) : BlockPathTypes.OPEN;
    }
}
