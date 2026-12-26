package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/** Return ticket only. Never restores permission to mine or infers departure from a charge request. */
final class MiningReturn {
    private boolean away;
    private BlockPos pit;
    private String dimension;
    private int waited;
    private double nearest;

    void depart(ServerLevel level, BlockPos station) {
        away = true;
        pit = station.immutable();
        dimension = level.dimension().location().toString();
        restartWatch();
    }

    void departForWork() {
        away = true;
        pit = null;
        restartWatch();
    }

    boolean rescueWorker(ServerLevel level, RuinAndroid unit, BlockPos console) {
        if (!away || pit != null || level != unit.level() || !level.isLoaded(console)
                || !console.equals(NbtUtils.readBlockPos(unit.work.assignment(), "work_console").orElse(null))
                || (!unit.onGround() && !unit.isInWater())) return false;
        for (var at : new BlockPos[]{console, unit.home()}) {
            if (at == null || !level.isLoaded(at) || (!at.equals(console) && !unit.validChargeDock(level, at))) continue;
            var path = unit.getNavigation().createPath(at, 2);
            if (path != null && path.canReach()) return false;
        }
        if (!bring(level, unit, console)) return false;
        arrive();
        return true;
    }

    private void restartWatch() {
        waited = 0;
        nearest = Double.MAX_VALUE;
    }

    void arrive() {
        away = false;
        pit = null;
        restartWatch();
    }

    void save(CompoundTag tag) {
        if (!away) return;
        tag.putBoolean("mining_return", true);
        if (pit != null) {
            tag.put("fabric_return_pit", NbtUtils.writeBlockPos(pit));
            tag.putString("fabric_return_dimension", dimension);
        }
    }

    void load(CompoundTag tag) {
        away = tag.getBoolean("mining_return");
        pit = NbtUtils.readBlockPos(tag, "fabric_return_pit").orElse(null);
        dimension = tag.getString("fabric_return_dimension");
        restartWatch();
    }

    boolean due(RuinAndroid unit) {
        return away && (unit.tickCount + unit.getId()) % 20 == 0;
    }

    void tick(ServerLevel level, RuinAndroid unit) {
        BlockPos home = unit.home();
        if (home != null && !unit.validChargeDock(level, home)) home = null;
        BlockPos target = home;
        if (pit != null) {
            if (!level.dimension().location().toString().equals(dimension) || !level.isLoaded(pit)) return;
            var gate = level.getBlockEntity(pit) instanceof OpenPitStationBlockEntity site
                    ? site.returnGate(unit) : null;
            if (gate != null && unit.getY() < gate.getY() - 1.5) {
                if (!level.isLoaded(gate)) return;
                target = gate;
            } else {
                pit = null;
                restartWatch();
            }
        }
        if (target == null) {
            if (unit.home() == null) away = false;
            return;
        }
        double distance = unit.position().distanceTo(Vec3.atBottomCenterOf(target));
        if (distance < 2 && target.equals(home)) {
            away = false;
            return;
        }
        if (distance < nearest - 4) {
            nearest = distance;
            waited = 0;
            return;
        }
        waited += 20;
        if (waited < 300 || (!unit.onGround() && !unit.isInWater())) return;
        waited = 0;
        if (home != null) {
            var path = unit.getNavigation().createPath(home, 2);
            if (path != null && path.canReach()) {
                away = false;
                return;
            }
        }
        if (!target.equals(home)) {
            var path = unit.getNavigation().createPath(target, 0);
            if (path != null && path.canReach()) {
                unit.getNavigation().moveTo(path, .75);
                return;
            }
        }
        if (bring(level, unit, target)) {
            away = !target.equals(home) && home != null;
            pit = null;
            restartWatch();
        }
    }

    private static boolean bring(ServerLevel level, RuinAndroid unit, BlockPos at) {
        var spots = new ArrayList<BlockPos>();
        for (var p : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 2, 2))) spots.add(p.immutable());
        spots.sort(Comparator.comparingInt(p -> Math.abs(p.getX() - at.getX()) + Math.abs(p.getZ() - at.getZ())
                + 3 * Math.abs(p.getY() - at.getY())));
        for (var p : spots) {
            if (!level.isLoaded(p) || !level.getFluidState(p).isEmpty()) continue;
            var feet = Vec3.atBottomCenterOf(p);
            if (!unit.safeFollowLanding(feet)) continue;
            unit.getNavigation().stop();
            unit.setDeltaMovement(Vec3.ZERO);
            unit.resetFallDistance();
            unit.teleportTo(feet.x, feet.y, feet.z);
            unit.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, .7F, .9F);
            return true;
        }
        return false;
    }
}
