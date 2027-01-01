package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.goal.Goal;

/** Grounded ore-only work. Original scaffold, lift and anti-gravity paths are not enabled. */
final class AndroidPitOreGoal extends Goal {
    private final RuinAndroid worker;
    OpenPitStationBlockEntity station;
    private long nextAttempt;
    private BlockPos ore;

    AndroidPitOreGoal(RuinAndroid worker) {
        this.worker = worker;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override public boolean canUse() {
        if (station != null && !worker.hasPitAssignment(station)) station = null;
        if (station == null || worker.level().getGameTime() < nextAttempt) return false;
        ore = station.oreTarget(worker);
        if (ore == null) retryAfter(20);
        return ore != null;
    }

    @Override public boolean canContinueToUse() {
        return ore != null && station != null && worker.hasPitAssignment(station);
    }

    private void retryAfter(int ticks) {
        ore = null;
        nextAttempt = worker.level().getGameTime() + ticks;
    }

    @Override public void stop() { worker.getNavigation().stop(); }

    @Override public void tick() {
        if (!canContinueToUse() || worker.level().getGameTime() < nextAttempt) return;
        nextAttempt = worker.level().getGameTime() + 20;
        if (!worker.level().isLoaded(ore)
                || !io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity.isWorkOre(worker.level().getBlockState(ore))) {
            retryAfter(20);
            return;
        }
        if (worker.distanceToSqr(ore.getCenter()) <= 6.25) {
            worker.getNavigation().stop();
            worker.getLookControl().setLookAt(ore.getX() + .5, ore.getY() + .5, ore.getZ() + .5);
            var hit = worker.level().clip(new net.minecraft.world.level.ClipContext(worker.getEyePosition(),
                    ore.getCenter(), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, worker));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getBlockPos().equals(ore)) {
                if (station.extractAssignedOre(worker, ore)) { worker.spend(3); retryAfter(20); }
                else retryAfter(40);
                return;
            }
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos stand = ore.relative(side);
            if (!worker.level().isLoaded(stand) || !worker.level().isLoaded(stand.below())
                    || !worker.level().getBlockState(stand).isAir()
                    || !worker.level().getBlockState(stand.below()).isFaceSturdy(worker.level(), stand.below(), Direction.UP)) continue;
            if (worker.blockPosition().equals(stand)) continue;
            var path = worker.getNavigation().createPath(stand, 0);
            if (path != null && path.canReach() && worker.getNavigation().moveTo(path, .75)) return;
        }
        retryAfter(40);
    }
}
