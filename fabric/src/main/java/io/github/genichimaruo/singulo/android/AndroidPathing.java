package io.github.genichimaruo.singulo.android;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Original entity-aware collision query, used by shore and water-surface searches. */
final class AndroidPathing {
    private AndroidPathing() { }

    static boolean blocks(BlockGetter level, BlockPos pos, Entity mob) {
        return !level.getBlockState(pos).getCollisionShape(level, pos, CollisionContext.of(mob)).isEmpty();
    }
}
