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
    @Nullable private BlockPos target;
    private int pathDelay;

    AndroidConstructionGoal(RuinAndroid android) {
        this.android = android;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Nullable BlockPos station() { return station; }

    void bind(BlockPos pos) {
        station = pos.immutable();
        target = null;
        pathDelay = 0;
    }

    void release() {
        if (station == null) return;
        station = null;
        stop();
    }

    void save(CompoundTag tag) {
        if (station == null) return;
        tag.put("construction_station", NbtUtils.writeBlockPos(station));
        tag.putString("construction_dimension", android.level().dimension().location().toString());
        tag.putInt("construction_floor", station.getY());
    }

    void load(CompoundTag tag) {
        release();
        if (android.level().dimension().location().toString().equals(tag.getString("construction_dimension")))
            NbtUtils.readBlockPos(tag, "construction_station").ifPresent(this::bind);
    }

    void reconcile(ServerLevel level) {
        if (station != null && level.isLoaded(station)
                && (!(level.getBlockEntity(station) instanceof ConstructionStationBlockEntity active)
                    || !active.hasAuthorizedWorker(android))) android.clearConstructionBinding();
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
        var center = net.minecraft.world.phys.Vec3.atBottomCenterOf(next);
        if (android.distanceToSqr(center) <= 1.0) { android.getNavigation().stop(); return; }
        android.getLookControl().setLookAt(center.x, center.y + 1, center.z);
        if (pathDelay-- <= 0) {
            android.getNavigation().moveTo(center.x, center.y, center.z, 1.0);
            pathDelay = 20; // Bound retries; do not force-load chunks or teleport failed paths.
        }
    }

    @Override public void stop() {
        target = null;
        pathDelay = 0;
        android.getNavigation().stop();
    }
}
