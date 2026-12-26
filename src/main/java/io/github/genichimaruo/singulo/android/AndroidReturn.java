package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * 採掘に出たアンドロイドの帰り道。段差から洞窟へ降りるなどして歩いて戻れなくなったら、作業場かステーションのそばへ転送する。
 * 歩いて帰れる間は何もしない。採掘に出ていない個体（閉じた部屋に置かれた護衛など）も動かさない。
 */
final class AndroidReturn {
    /** 帰れるかを確かめる間隔（tick）と、この間に近づいていれば歩いて帰っているとみなす距離。 */
    private static final int PATIENCE = 300;
    private static final double PROGRESS = 4;
    private static final int CHECK = 20;

    private final RuinAndroid android;
    /** 採掘に出てから、まだ帰り着いていない。保存する。 */
    private boolean away;
    private int waited;
    private double nearest = Double.MAX_VALUE;

    AndroidReturn(RuinAndroid android) {
        this.android = android;
    }

    boolean away() {
        return away;
    }

    /** 採掘に出た。 */
    void depart() {
        away = true;
        waited = 0;
        nearest = Double.MAX_VALUE;
    }

    /** 仕事場に着いた。 */
    void arrive() {
        away = false;
    }

    /** 仕事のない間の見張り。仕事中は、その仕事の側がたどり着けないと分かったときに {@link #rescue} を呼ぶ。 */
    void tick(ServerLevel level) {
        if (!away || (android.tickCount + android.getId()) % CHECK != 0) return;
        BlockPos home = android.home();
        if (home == null || !idle() || !LoadedChunks.at(level, home)) return;
        double distance = Math.sqrt(android.distanceToSqr(Vec3.atBottomCenterOf(home)));
        if (distance < nearest - PROGRESS) {
            nearest = distance;
            waited = 0;
        } else if ((waited += CHECK) >= PATIENCE) {
            waited = 0;
            rescue(home);
        }
    }

    private boolean idle() {
        return android.isGuard() && android.isAlive() && android.printed() && android.getTarget() == null && android.workJob == null
                && android.miningStation() == null && android.constructionStation() == null && !RuinAndroid.charging(android.state())
                && android.mode() != RuinAndroid.MODE_FOLLOW && android.mode() != RuinAndroid.MODE_PROGRAM
                && !android.dismantling() && !android.jammed() && !android.isPassenger() && !android.isNoAi();
    }

    /** 作業場かステーションまで歩いて帰れないなら、そのそばへ転送する。転送したら true。 */
    boolean rescue() {
        BlockPos to = android.workConsole() != null ? android.workConsole() : android.home();
        return to != null && rescue(to);
    }

    private boolean rescue(BlockPos to) {
        if (!away || !android.onGround() && !android.isInWater()) return false;
        if (reaches(android.workConsole()) || reaches(android.home())) {
            away = false;
            return false;
        }
        return bring(to);
    }

    private boolean reaches(@Nullable BlockPos to) {
        if (to == null || !LoadedChunks.at(android.level(), to)) return false;
        Path path = android.getNavigation().createPath(to, 2);
        return path != null && path.canReach();
    }

    /** at にいちばん近い、立てる所へ転送する。空きがなければ何もしない。 */
    boolean bring(BlockPos at) {
        if (!(android.level() instanceof ServerLevel level) || !LoadedChunks.at(level, at)) return false;
        List<BlockPos> spots = new ArrayList<>();
        for (var p : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 2, 2))) spots.add(p.immutable());
        // ステーションや作業台の上より、横を先に選ぶ。
        spots.sort(Comparator.comparingInt(p -> Math.abs(p.getX() - at.getX()) + Math.abs(p.getZ() - at.getZ()) + 3 * Math.abs(p.getY() - at.getY())));
        for (BlockPos p : spots) {
            var state = LoadedChunks.state(level, p);
            if (state == null || !state.getFluidState().isEmpty() || android.forbidden(p.getX(), p.getY(), p.getZ())) continue;
            Vec3 feet = Vec3.atBottomCenterOf(p);
            if (!android.safeFollowLanding(feet)) continue;
            android.getNavigation().stop();
            android.sparks(level, android.position().add(0, 0.9, 0), 16, 0.4);
            android.setDeltaMovement(Vec3.ZERO);
            android.resetFallDistance();
            android.teleportTo(feet.x, feet.y, feet.z);
            android.sparks(level, feet.add(0, 0.9, 0), 16, 0.4);
            android.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 0.9F);
            away = false;
            return true;
        }
        return false;
    }

    /**
     * 目的地へ届かない途中までの経路が、目的地の真下あたりの低い所で終わっているか。段差は降りられても登れないので、
     * この経路で洞窟へ降りると戻れなくなる。遠くて途中までしか探せていない経路（谷を渡るなど）は含まない。
     */
    static boolean leadsBelow(Vec3 from, Path path, Vec3 goal, double reach) {
        if (path.canReach() || path.getEndNode() == null) return false;
        Vec3 end = Vec3.atBottomCenterOf(path.getEndNode().asBlockPos());
        return end.y < Math.min(from.y, goal.y) - 3 && end.subtract(goal).horizontalDistanceSqr() < 12 * 12
                && end.add(0, 1.5, 0).distanceToSqr(goal) > reach * reach;
    }
}
