package io.github.genichimaruo.singulo.android;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Original entity-aware collision query, used by shore and water-surface searches. */
final class AndroidPathing {
    private AndroidPathing() { }

    static class Ground extends GroundPathNavigation {
        private BlockPos peerCell;

        Ground(Mob mob, Level level) {
            super(mob, level);
        }

        boolean avoidsPeer(int x, int y, int z) {
            return peerCell != null && peerCell.getX() == x && peerCell.getZ() == z
                    && y >= peerCell.getY() && y < peerCell.getY() + 2;
        }

        void yieldTo(RuinAndroid peer) {
            if (isDone() || level.getGameTime() - timeLastRecompute <= 20) return;
            BlockPos occupied = peer.blockPosition();
            for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 2); i++) {
                if (!path.getNodePos(i).equals(occupied)) continue;
                Path original = path;
                peerCell = occupied;
                try {
                    // 同じ目的地・到達距離・速度で、相手の立つマスだけを迂回する。
                    recomputePath();
                } finally {
                    peerCell = null;
                }
                if (path == null || !path.canReach()) path = original;
                return;
            }
        }
    }

    static boolean blocks(BlockGetter level, BlockPos pos, Entity mob) {
        return !level.getBlockState(pos).getCollisionShape(level, pos, CollisionContext.of(mob)).isEmpty();
    }
}
