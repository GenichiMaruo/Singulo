package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A short, telegraphed run into the first wall on the line to the beacon. */
public final class RaidChargeGoal extends Goal {
    private final RuinAndroid android;
    private BlockPos wall;
    private BlockState original;
    private Vec3 direction;
    private int ticks;
    private long nextCharge;

    public RaidChargeGoal(RuinAndroid android) {
        this.android = android;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!android.raidTactic(RaidWaves.ROLE_CHARGER) || !android.raider() || android.isGuard()
                || !android.active() || !android.onGround() || android.getTarget() != null
                || !(android.level() instanceof ServerLevel level)
                || level.getGameTime() < nextCharge) return false;
        nextCharge = level.getGameTime() + 4;
        var beacon = LureBeaconBlockEntity.beaconOf(level, android, true);
        if (beacon == null) return false;
        Vec3 from = android.position().add(0, 0.75, 0);
        Vec3 offset = Vec3.atCenterOf(beacon.getBlockPos()).subtract(from).multiply(1, 0, 1);
        direction = offset.normalize();
        Vec3 end = from.add(direction.scale(Math.min(7, offset.length())));
        if (!RaidBreach.rayLoaded(level, from, end)) return false;
        var hit = level.clip(new ClipContext(from, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, android));
        if (hit.getType() != HitResult.Type.BLOCK || from.distanceToSqr(hit.getLocation()) < 2.25
                || !RaidBreach.mayBreak(level, android, beacon, hit.getBlockPos())) return false;
        wall = hit.getBlockPos();
        original = level.getBlockState(wall);
        return true;
    }

    @Override
    public void start() {
        ticks = 0;
        android.getNavigation().stop();
        android.playSound(SoundEvents.RAVAGER_ROAR, 0.65F, 1.5F);
    }

    @Override
    public boolean canContinueToUse() {
        return wall != null && android.active() && android.raider() && ticks < 32
                && LoadedChunks.state(android.level(), wall) == original;
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        // 壁を壊した（wall = null）あと、canContinueToUse が見直されるまでの間（2 tick に1回）にも tick は来る
        if (wall == null || original == null || !(android.level() instanceof ServerLevel level)) return;
        var beacon = LureBeaconBlockEntity.beaconOf(level, android, true);
        if (beacon == null || !LoadedChunks.at(level, wall)) { wall = null; return; }
        android.getLookControl().setLookAt(Vec3.atCenterOf(wall));
        if (++ticks <= 12) {
            if (ticks % 4 == 0) level.sendParticles(ParticleTypes.CRIT, android.getX(), android.getEyeY(),
                    android.getZ(), 5, 0.2, 0.2, 0.2, 0.03);
            return;
        }
        Vec3 advance = direction.scale(0.65);
        // Check this stride before vanilla step-up can carry the charger over a low wall.
        var shape = original.getCollisionShape(level, wall, net.minecraft.world.phys.shapes.CollisionContext.of(android));
        var stride = android.getBoundingBox().expandTowards(advance);
        if (!shape.isEmpty() && stride.intersects(shape.bounds().move(wall))) {
            if (level.getBlockState(wall) == original && RaidBreach.breakAndCarry(level, android, beacon, wall)) {
                android.playSound(SoundEvents.ANVIL_LAND, 0.8F, 0.85F);
            }
            wall = null;
            return;
        }
        android.setDeltaMovement(advance.x, android.getDeltaMovement().y, advance.z);
    }

    @Override
    public void stop() {
        wall = null;
        nextCharge = android.level().getGameTime() + 100;
        android.setDeltaMovement(0, android.getDeltaMovement().y, 0);
    }
}
