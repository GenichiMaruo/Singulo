package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * 防衛戦の部隊の動き（0.25.0）: 相手がいなければ誘引ビーコンへ向かい、届いたら叩く。
 * 相手（プレイヤー・護衛）が見つかれば型ごとの戦い方が先に動く（優先度が上）。
 */
public class RaidAssaultGoal extends Goal {
    /** ビーコンを叩ける距離（ビーコンの中心から、水平）。 */
    public static final double REACH = 2.4;
    /** 叩く間隔（tick）。 */
    static final int STRIKE_INTERVAL = 20;

    private final RuinAndroid android;
    private int strikeCooldown;

    public RaidAssaultGoal(RuinAndroid android) {
        this.android = android;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return android.raider() && !android.isGuard() && android.active() && android.getTarget() == null
                && android.level() instanceof ServerLevel level && beacon(level) != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        android.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (!(android.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = beacon(level);
        if (pos == null) {
            return;
        }
        Vec3 center = Vec3.atCenterOf(pos);
        android.getLookControl().setLookAt(center.x, center.y, center.z);
        boolean near = near(android, pos);
        if (strikeCooldown > 0) {
            strikeCooldown--;
        }
        if (near) {
            android.getNavigation().stop();
            if (strikeCooldown <= 0 && level.getBlockEntity(pos) instanceof LureBeaconBlockEntity beacon) {
                strikeCooldown = STRIKE_INTERVAL;
                android.swing(InteractionHand.MAIN_HAND);
                beacon.strike(level, android);
            }
            return;
        }
        if (android.raidTactic(RaidWaves.ROLE_TUNNELER) && RaidBreachGoal.tunnelRange(android, pos)) {
            BlockPos step = RaidBreachGoal.tunnelStep(android, pos);
            if (LoadedChunks.at(level, step) && !RaidBreach.obstructs(level, step, android)
                    && !RaidBreach.obstructs(level, step.above(), android)
                    && RaidBreach.obstructs(level, step.below(), android)) {
                android.getNavigation().stop();
                android.getMoveControl().setWantedPosition(step.getX()+0.5, step.getY(), step.getZ()+0.5, 1);
                return;
            }
        }
        if ((android.tickCount + android.getId()) % 10 == 0) {
            android.getNavigation().moveTo(center.x, pos.getY(), center.z, 1.0);
        }
    }

    /** ビーコンを叩ける所にいるか（水平に {@link #REACH} ブロック以内で、高さもほぼ同じ）。 */
    public static boolean near(net.minecraft.world.entity.Entity e, BlockPos beacon) {
        Vec3 center = Vec3.atCenterOf(beacon);
        double dx = center.x - e.getX(), dz = center.z - e.getZ();
        return dx * dx + dz * dz < REACH * REACH && Math.abs(center.y - e.getY() - 0.5) < 2.5;
    }

    /** 向かうビーコン（同じ次元で、読み込まれていれば）。 */
    private BlockPos beacon(ServerLevel level) {
        GlobalPos at = android.raidBeacon();
        if (at == null || !at.dimension().equals(level.dimension()) || !LoadedChunks.at(level, at.pos())) {
            return null;
        }
        return at.pos();
    }
}
