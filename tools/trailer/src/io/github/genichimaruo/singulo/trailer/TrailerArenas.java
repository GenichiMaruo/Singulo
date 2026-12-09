package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.ruin.GuardianCoreBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinBoss;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * ボス部屋を一瞬ずつ見せる場面（ボスは映さない）。遺構の型紙（番人の封印核の入った今の型紙）を平らにした所に置き、
 * 封印核のある部屋を、入口から入ったときの目の高さで見る（重力の淀みの部屋は、浮いたブロックの下から見上げる）。番人と、バニラの生き物は毎 tick 片づける
 * （撮影は観戦モードなので、封印核は目覚めない）。研究所（android_lab）は型紙でなく部品を組んで建つので入れない。
 */
final class TrailerArenas {
    private TrailerArenas() { }

    /** 型紙（ruins/ の下の名前）を置き、その中の番人の封印核の部屋を撮る場面。 */
    static Function<TrailerStage, Shot> of(String template) {
        return of(template, false);
    }

    /**
     * 入口から入る場面。型紙の座標（x, z）で、通路の中の始まり（sx, sz）から部屋の中（ex, ez）まで目の高さで歩き、
     * 封印核の方をほぼ水平に見る。入口の位置は型紙の床の図から読んだもの（docs/trailer/README.md）。
     */
    static Function<TrailerStage, Shot> entering(String template, double sx, double sz, double ex, double ez) {
        return s -> {
            Placed placed = place(s, template);
            double y = placed.core.getY() + 1 + TrailerBase.EYE;            // 封印核は床と同じ高さ（上に立つ）
            Vec3 start = Vec3.atLowerCornerOf(placed.origin).add(sx, 0, sz).with(net.minecraft.core.Direction.Axis.Y, y);
            Vec3 end = Vec3.atLowerCornerOf(placed.origin).add(ex, 0, ez).with(net.minecraft.core.Direction.Axis.Y, y);
            Vec3 look = Vec3.atBottomCenterOf(placed.core).add(0, 1.8, 0);
            Singulo.LOGGER.info("Trailer arena {}: entering from {} toward core {}", template, start, placed.core);
            CameraPath path = CameraPath.builder()
                    .at(0, start, look)
                    .at(4, end, look)
                    .build();
            ServerLevel level = s.level;
            BlockPos core = placed.core;
            return new Shot(path, tick -> clearBoss(level, core), Shot.NOTHING);
        };
    }

    private record Placed(BlockPos origin, BlockPos core) { }

    private static Placed place(TrailerStage s, String template) {
        var found = s.level.getStructureManager().get(Singulo.id("ruins/" + template));
        if (found.isEmpty()) {
            throw new IllegalStateException("遺構の型紙がない: " + template);
        }
        Vec3i size = found.get().getSize();
        BlockPos origin = s.origin.offset(-size.getX() / 2, 0, -size.getZ() / 2);
        found.get().placeInWorld(s.level, origin, origin, new StructurePlaceSettings(), s.level.getRandom(), Block.UPDATE_CLIENTS);
        for (BlockPos p : BlockPos.betweenClosed(origin, origin.offset(size).offset(-1, -1, -1))) {
            if (s.level.getBlockEntity(p) instanceof GuardianCoreBlockEntity) {
                Singulo.LOGGER.info("Trailer arena {}: size {}, guardian core at {}", template, size, p);
                return new Placed(origin, p.immutable());
            }
        }
        throw new IllegalStateException("番人の封印核がない: " + template);
    }

    /** lookUp: 低い目線から見上げる（浮いたブロックで視界がふさがる部屋）。 */
    static Function<TrailerStage, Shot> of(String template, boolean lookUp) {
        return s -> {
            var found = s.level.getStructureManager().get(Singulo.id("ruins/" + template));
            if (found.isEmpty()) {
                throw new IllegalStateException("遺構の型紙がない: " + template);
            }
            Vec3i size = found.get().getSize();
            BlockPos origin = s.origin.offset(-size.getX() / 2, 0, -size.getZ() / 2);
            found.get().placeInWorld(s.level, origin, origin, new StructurePlaceSettings(), s.level.getRandom(), Block.UPDATE_CLIENTS);
            BlockPos core = null;
            for (BlockPos p : BlockPos.betweenClosed(origin, origin.offset(size).offset(-1, -1, -1))) {
                if (s.level.getBlockEntity(p) instanceof GuardianCoreBlockEntity) {
                    core = p.immutable();
                    break;
                }
            }
            if (core == null) {
                throw new IllegalStateException("番人の封印核がない: " + template);
            }
            Singulo.LOGGER.info("Trailer arena {}: size {}, guardian core at {}", template, size, core);
            return arena(s.level, core, lookUp);
        };
    }

    /**
     * 封印核のある部屋を、入口から入ったときの目で見る。入口は、体の高さ（0.5〜1.8）では部屋の外まで歩いて行けるのに、
     * 高い所（3.5）では部屋の壁で止まる向き（＝戸口）。戸口から目の高さで部屋へ数歩入りながら、核の方をほぼ水平に見る。
     * lookUp なら（浮いたブロックの多い部屋）、低い目線から上を見上げる。
     */
    static Shot arena(ServerLevel level, BlockPos core, boolean lookUp) {
        Vec3 base = Vec3.atBottomCenterOf(core);
        int ceiling = 3;
        while (ceiling < 40 && level.getBlockState(core.above(ceiling)).isAir()) {
            ceiling++;
        }
        int n = 32, door = -1;
        double[] low = new double[n], high = new double[n];
        for (int k = 0; k < n; k++) {
            Vec3 dir = dir(k, n);
            for (double d = 1.5; d < 48; d += 0.5) {
                Vec3 p = base.add(dir.scale(d));
                if (!clear(level, p.add(0, 0.5, 0)) || !clear(level, p.add(0, 1.8, 0))) {
                    break;
                }
                low[k] = d;
            }
            for (double d = 1.5; d < 48; d += 0.5) {
                Vec3 p = base.add(dir.scale(d)).add(0, 3.5, 0);
                if (!clear(level, p) || !roofed(level, p)) {
                    break;
                }
                high[k] = d;
            }
            if (low[k] > high[k] + 3 && high[k] >= 4 && (door < 0 || low[k] - high[k] > low[door] - high[door])) {
                door = k;
            }
        }
        Vec3 dir;
        double wall;
        if (door >= 0) {
            dir = dir(door, n);
            wall = high[door];
        } else {
            // 戸口が見つからなければ、いちばん広い向きの壁ぎわから
            int best = 0;
            for (int k = 1; k < n; k++) {
                if (high[k] > high[best]) {
                    best = k;
                }
            }
            dir = dir(best, n);
            wall = Math.max(3, high[best]);
        }
        double eye = lookUp ? 1.2 : TrailerBase.EYE;
        Vec3 side = Vec3.ZERO;
        if (!lookUp) {
            // 戸口を探し直す: 核から外へ歩いて、空いた幅が通路の幅（6 以下）に狭まる所が部屋の縁。その先も通路が続く向き
            double bestEdge = -1, bestWalk = 0;
            for (int k = 0; k < n; k++) {
                Vec3 dk = dir(k, n), pk = new Vec3(-dk.z, 0, dk.x);
                for (double d = 4; d < low[k] - 2; d += 0.5) {
                    Vec3 p = base.add(dk.scale(d));
                    double l = lateral(level, p, pk.scale(-1)), r = lateral(level, p, pk);
                    if (l + r <= 6) {
                        if (low[k] > bestWalk) {
                            bestWalk = low[k];
                            bestEdge = d;
                            dir = dk;
                            side = pk.scale((r - l) / 2);       // 戸口の真ん中へ寄せる
                        }
                        break;
                    }
                }
            }
            if (bestEdge > 0) {
                wall = bestEdge;
                door = 1;
            }
        }
        Vec3 start = base.add(dir.scale(wall + 0.5)).add(side).add(0, eye, 0);
        Vec3 end = base.add(dir.scale(Math.max(2.5, wall - 3))).add(side).add(0, eye, 0);
        Vec3 look = lookUp ? base.add(dir.scale(-2)).add(0, ceiling * 0.85, 0) : base.add(dir.scale(-3)).add(0, Math.min(3.0, ceiling * 0.3), 0);
        Singulo.LOGGER.info("Trailer arena at {}: door {} at {}, ceiling {}, look up {}", core, door >= 0, wall, ceiling, lookUp);
        CameraPath path = CameraPath.builder()
                .at(0, start, look)
                .at(4, end, look)
                .build();
        return new Shot(path, tick -> clearBoss(level, core), Shot.NOTHING);
    }

    /** p から横（side の向き）へ、体の高さで空いている長さ（12 まで）。 */
    private static double lateral(ServerLevel level, Vec3 p, Vec3 side) {
        double run = 0;
        for (double d = 0.5; d <= 12; d += 0.5) {
            Vec3 q = p.add(side.scale(d));
            if (!clear(level, q.add(0, 1.0, 0)) || !clear(level, q.add(0, 1.8, 0))) {
                break;
            }
            run = d;
        }
        return run;
    }

    private static Vec3 dir(int k, int n) {
        double ang = Math.PI * 2 * k / n;
        return new Vec3(Math.cos(ang), 0, Math.sin(ang));
    }




    /** 真上 40 ブロックのうちに天井がある（部屋の中）。壁の穴から外へ出た所は数えない。 */
    private static boolean roofed(ServerLevel level, Vec3 p) {
        BlockPos b = BlockPos.containing(p);
        for (int dy = 1; dy <= 40; dy++) {
            if (!level.getBlockState(b.above(dy)).isAir()) {
                return true;
            }
        }
        return false;
    }

    private static boolean clear(ServerLevel level, Vec3 p) {
        BlockPos b = BlockPos.containing(p);
        return level.getBlockState(b).getCollisionShape(level, b).isEmpty();
    }

    private static void clearBoss(ServerLevel level, BlockPos core) {
        AABB box = new AABB(core).inflate(48);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box, m -> m instanceof RuinBoss
                || "minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getNamespace()))) {
            mob.discard();
        }
    }
}
