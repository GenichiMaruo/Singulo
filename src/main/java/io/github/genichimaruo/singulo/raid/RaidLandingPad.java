package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 高い所にある誘引ビーコンへ攻めるための降下足場（1.0.0-rc2）。地上がビーコンより {@link RaidBridgeGoal#MAX_RAMP} ブロックを超えて低い方向では、
 * 壊せる区画の外に、ビーコンと同じ高さのホログラムの床を出す。部隊はそこへ降り、架橋係が橋を架けて攻める。
 * 足場の数の上限（{@link LureBeaconBlockEntity#HOLOGRAM_LIMIT}）を使い切らないよう、場所は {@link #SECTORS} 方向に決めて使い回す。
 */
public final class RaidLandingPad {
    private RaidLandingPad() {}

    /** 床の半径（7×7）と、必ず使えなければならない中央の半径。 */
    static final int RADIUS = 3, CORE = 1;
    static final int SECTORS = 6;
    /** 壊せる区画の縁から床の中心まで。ふさがっていれば STEP ずつ遠くを、合わせて TRIES か所まで調べる。 */
    static final int OUTSIDE = 6, STEP = RADIUS * 2 + 1, TRIES = 4;

    /** pos の真下（ビーコンと同じ高さの床）に降下足場か橋があるか。運び手が降ろす所を選ぶのに使う。 */
    public static boolean under(Level level, BlockPos beacon, Vec3 pos) {
        if (pos.y < beacon.getY() - 1) return false;
        var floor = LoadedChunks.state(level, new BlockPos(Mth.floor(pos.x), beacon.getY() - 1, Mth.floor(pos.z)));
        return floor != null && floor.is(SinguloBlocks.RAID_HOLOGRAM.get());
    }

    /**
     * 方向 dir（度）に降下足場を出し、降り立つ高さの中心を返す。前の波の足場があれば使い回す。出せる所がなければ null。
     * 設置の通知で防衛戦が終わることがあるので、呼び出し側は防衛戦が続いているか確かめ直す。
     */
    @Nullable
    static BlockPos project(ServerLevel level, LureBeaconBlockEntity beacon, float dir) {
        BlockPos home = beacon.getBlockPos();
        float angle = Math.round(dir * SECTORS / 360F) * (360F / SECTORS) * Mth.DEG_TO_RAD;
        var shields = ShieldTowerBlockEntity.covering(level, Vec3.atCenterOf(home), 4);
        long raid = beacon.session();
        int tries = 0;
        for (int dist = beacon.zoneRadius() + OUTSIDE; dist <= LureBeaconBlockEntity.DROP_MAX && tries < TRIES; dist += STEP) {
            BlockPos center = BlockPos.containing(home.getX() + 0.5 - Mth.sin(angle) * dist, home.getY(), home.getZ() + 0.5 + Mth.cos(angle) * dist);
            // 指揮官はシールドの外から塔の電力を吸う。足場をシールドの中には出さない
            double clear = ShieldTowerBlockEntity.radius() + LureBeaconBlockEntity.SHIELD_EDGE_DROP + RADIUS;
            boolean covered = false;
            for (var shield : shields) covered |= shield.domeCenter().distanceToSqr(Vec3.atCenterOf(center)) < clear * clear;
            if (covered) continue;
            tries++;
            if (!level.isPositionEntityTicking(center) || !clearCore(level, center)) continue;
            BooleanSupplier current = () -> beacon.active() && beacon.session() == raid;
            boolean fresh = false, complete = true;
            for (int ring = 0; ring <= RADIUS && complete; ring++) {
                for (BlockPos p : BlockPos.betweenClosed(center.offset(-ring, -1, -ring), center.offset(ring, -1, ring))) {
                    if (Math.max(Math.abs(p.getX() - center.getX()), Math.abs(p.getZ() - center.getZ())) != ring) continue;
                    if (beacon.projectScaffold(level, p.immutable(), current)) fresh = true;
                    if (!current.getAsBoolean()) return null;
                    if (ring <= CORE && !floor(level, p)) {
                        complete = false;              // 土地保護や数の上限: 別の場所を試す
                        break;
                    }
                }
            }
            if (!complete) continue;
            if (fresh) {
                level.playSound(null, center, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 4.0F, 1.5F);
            }
            return center;
        }
        return null;
    }

    /** 足場の中の、降りる場所（縁の1ブロックは避ける）。 */
    static Vec3 spot(ServerLevel level, BlockPos center) {
        int r = RADIUS - 1;
        for (int i = 0; i < 8; i++) {
            BlockPos p = center.offset(level.getRandom().nextInt(r * 2 + 1) - r, 0, level.getRandom().nextInt(r * 2 + 1) - r);
            if (floor(level, p.below()) && headroom(level, p)) return Vec3.atBottomCenterOf(p);
        }
        return Vec3.atBottomCenterOf(center);
    }

    /** 予告の間に壊された床を、着地の直前に1マスだけ出し直す。 */
    static void mend(ServerLevel level, LureBeaconBlockEntity beacon, Vec3 at) {
        BlockPos p = BlockPos.containing(at).below();
        long raid = beacon.session();
        if (!floor(level, p)) beacon.projectScaffold(level, p, () -> beacon.active() && beacon.session() == raid);
    }

    private static boolean clearCore(ServerLevel level, BlockPos center) {
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-CORE, 0, -CORE), center.offset(CORE, 0, CORE))) {
            var below = LoadedChunks.state(level, p.below());
            if (below == null || !below.isAir() && !floor(level, p.below()) || !headroom(level, p)) return false;
        }
        return true;
    }

    private static boolean floor(ServerLevel level, BlockPos p) {
        var state = LoadedChunks.state(level, p);
        return state != null && (state.is(SinguloBlocks.RAID_HOLOGRAM.get()) || state.isFaceSturdy(level, p, Direction.UP));
    }

    /** p に立てるか（高さの上限より上は空いているとみなす）。 */
    private static boolean headroom(ServerLevel level, BlockPos p) {
        for (int up = 0; up < 3; up++) {
            BlockPos q = p.above(up);
            if (q.getY() >= level.getMaxY() + 1) break;
            var state = LoadedChunks.state(level, q);
            if (state == null || !state.getCollisionShape(level, q).isEmpty() || !state.getFluidState().isEmpty()) return false;
        }
        return true;
    }
}
