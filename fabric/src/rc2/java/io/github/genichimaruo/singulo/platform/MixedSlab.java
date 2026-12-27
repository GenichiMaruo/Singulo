package io.github.genichimaruo.singulo.platform;

import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.cable.CoveredConduitBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Resolve dynamic block properties at their vanilla call sites, while the world position is available. */
public interface MixedSlab {
    SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity);
    float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion);
    boolean canHarvestBlock(BlockState state, BlockGetter level, BlockPos pos, Player player);

    default boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return true;
    }

    static SoundType sound(BlockState state, LevelReader level, BlockPos pos, Entity entity) {
        if (state.getBlock() instanceof MixedSlab slab) return slab.getSoundType(state, level, pos, entity);
        if (state.getBlock() instanceof CoveredConduitBlock) {
            var inlay = ConduitCover.materialAt(state, level, pos);
            if (inlay != null) return inlay.getSoundType();
        }
        return state.getSoundType();
    }

    static boolean destroyable(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        if (state.getBlock() instanceof MixedSlab slab) return slab.canEntityDestroy(state, level, pos, entity);
        return !(state.getBlock() instanceof CoveredConduitBlock)
                || ConduitCover.canEntityDestroy(state, level, pos, entity, true);
    }
}
