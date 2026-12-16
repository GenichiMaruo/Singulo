package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import org.jetbrains.annotations.Nullable;

/** Original movement-goal priority and station binding, limited to a real staging approach, never placing blocks. */
final class AndroidConstructionGoal extends Goal {
    private final RuinAndroid android;
    @Nullable private BlockPos station;
    @Nullable private java.util.UUID stationIdentity;
    @Nullable private BlockPos target;
    private int pathDelay;

    AndroidConstructionGoal(RuinAndroid android) {
        this.android = android;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Nullable BlockPos station() { return station; }

    @Nullable java.util.UUID stationIdentity() { return stationIdentity; }

    void bind(BlockPos pos, java.util.UUID identity) {
        stationIdentity = identity;
        station = pos.immutable();
        target = null;
        pathDelay = 0;
    }

    void release() {
        if (station == null) return;
        station = null;
        stationIdentity = null;
        stop();
    }

    void save(CompoundTag tag) {
        if (station == null) return;
        tag.put("construction_station", NbtUtils.writeBlockPos(station));
        tag.putString("construction_dimension", android.level().dimension().location().toString());
        tag.putInt("construction_floor", station.getY());
        if (stationIdentity != null) tag.putUUID("fabric_construction_station_id", stationIdentity);
    }

    void load(CompoundTag tag) {
        release();
        if (android.level().dimension().location().toString().equals(tag.getString("construction_dimension")))
            NbtUtils.readBlockPos(tag, "construction_station").ifPresent(pos -> bind(pos,
                    tag.hasUUID("fabric_construction_station_id") ? tag.getUUID("fabric_construction_station_id") : null));
    }

    void reconcile(ServerLevel level) {
        if (station == null) {
            if (android.hasConstructionCargo()) android.orphanConstructionCargo(level);
            return;
        }
        if (level.isLoaded(station)
                && (!(level.getBlockEntity(station) instanceof ConstructionStationBlockEntity active)
                    || !active.hasAuthorizedWorker(android))) {
            if (android.hasConstructionCargo()) android.orphanConstructionCargo(level);
            else android.clearConstructionBinding();
        }
    }

    @Nullable
    private BlockPos approach() {
        if (station == null || !(android.level() instanceof ServerLevel level) || !level.isLoaded(station)
                || !(level.getBlockEntity(station) instanceof ConstructionStationBlockEntity active)) return null;
        return active.workerApproach(android);
    }

    @Override public boolean canUse() {
        target = android.canContinueConstruction() ? approach() : null;
        return target != null;
    }

    @Override public boolean canContinueToUse() { return android.canContinueConstruction() && approach() != null; }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void tick() {
        BlockPos next = approach();
        if (next == null) { stop(); return; }
        if (!next.equals(target)) {
            target = next;
            pathDelay = 0;
        }
        var level = android.level();
        double surface = io.github.genichimaruo.singulo.construction.ConstructionPlan.standHeight(level, next);
        var center = new net.minecraft.world.phys.Vec3(next.getX() + 0.5, surface, next.getZ() + 0.5);
        if (!Double.isFinite(surface)) { stop(); return; }
        var delta = center.subtract(android.position());
        boolean sameHeight = Math.abs(delta.y) < 0.1;
        // Original Builder walk branch: vanilla navigation can terminate a block short of a precise stand.
        if (sameHeight && delta.horizontalDistanceSqr() <= 4 * 4 && clearWalk(delta)) {
            android.getNavigation().stop();
            boolean centered = delta.horizontalDistanceSqr() <= 0.02 * 0.02;
            double speed = Math.min(0.32, android.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) * 0.8);
            var move = centered ? net.minecraft.world.phys.Vec3.ZERO : delta.multiply(1, 0, 1);
            if (move.lengthSqr() > speed * speed) move = move.normalize().scale(speed);
            android.setDeltaMovement(move.x, android.getDeltaMovement().y, move.z);
            if (centered && android.onGround() && level instanceof ServerLevel server
                    && server.getBlockEntity(station) instanceof ConstructionStationBlockEntity active) active.workerArrived(android);
            return;
        }
        android.getLookControl().setLookAt(center.x, center.y + 1, center.z);
        if (pathDelay-- <= 0) {
            android.getNavigation().moveTo(center.x, Math.ceil(center.y), center.z, 0, 1.0);
            pathDelay = 20; // Bound retries; do not force-load chunks or teleport failed paths.
        }
    }

    private boolean clearWalk(net.minecraft.world.phys.Vec3 delta) {
        var level = android.level();
        int count = Math.max(1, net.minecraft.util.Mth.ceil(delta.length() * 3));
        for (int i = 1; i <= count; i++) {
            var step = delta.scale((double) i / count);
            var feet = BlockPos.containing(android.position().add(step).add(0, 0.01, 0));
            if (!level.isLoaded(feet) || !level.isInWorldBounds(feet) || !level.getWorldBorder().isWithinBounds(feet)
                    || !Double.isFinite(io.github.genichimaruo.singulo.construction.ConstructionPlan.standHeight(level, feet))
                    || !level.noCollision(android, android.getBoundingBox().move(step).deflate(0.001))) return false;
        }
        return true;
    }

    @Override public void stop() {
        target = null;
        pathDelay = 0;
        android.getNavigation().stop();
    }
}
