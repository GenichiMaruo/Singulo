package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.item.ExplorerCompassItem;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * 妨害: ボスが、持ち込まれた護衛のアンドロイドを止める（九尾の機体格納庫）。
 * 止めたアンドロイドは止めたボスの UUID を覚え（保存する）、ボスがいなくなったら（倒された・戻った・読み込み直して見つからない）自分で動き出す。
 * 止まっている間は傷つかず、ほかのモブから敵として狙われない（{@link RuinAndroid#jammed()}）。
 * <p>
 * 携帯ジャマーの妨害（{@link #jamFor}）は別で、遺構の敵を決まった時間だけ止める。こちらは止まっている間も傷つき、狙われる。
 */
public final class AndroidJam {
    private static final String ORIGIN_STAGE = "singulo_jammer_origin_stage";

    private AndroidJam() {}

    private static int stage(String ruin) {
        if (ExplorerCompassItem.BRANCH.equals(ruin)) ruin = "culture_facility";
        if (ExplorerCompassItem.HANGAR.equals(ruin)) ruin = "final_lab";
        for (int i = 0; i < ExplorerCompassItem.TARGETS.length; i++) {
            if (ExplorerCompassItem.TARGETS[i].equals(ruin)) return i + 1;
        }
        return 1;
    }

    /** Keep the facility's resistance even if the defender leaves its room or is reloaded. */
    public static int recordOrigin(ServerLevel level, Mob defender, BlockPos origin) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var manager = level.structureManager();
        int result = 1;
        for (var structure : manager.getAllStructuresAt(origin).keySet()) {
            var id = registry.getKey(structure);
            if (id == null || !Singulo.MODID.equals(id.getNamespace())) continue;
            int candidate = stage(id.getPath());
            if (candidate > result && manager.getStructureWithPieceAt(origin, structure).isValid()) {
                result = candidate;
            }
        }
        defender.getPersistentData().putInt(ORIGIN_STAGE, result);
        return result;
    }

    private static int duration(ServerLevel level, Mob defender, @Nullable BlockPos origin, int baseTicks) {
        int rank = defender.getPersistentData().getInt(ORIGIN_STAGE);
        if (rank == 0) {
            if (defender instanceof RuinAndroid a && a.factoryMade()) rank = stage(ExplorerCompassItem.BRANCH);
            else if (origin != null && LoadedChunks.at(level, origin)) rank = recordOrigin(level, defender, origin);
        }
        return Math.round(baseTicks * ((6 - Mth.clamp(rank, 1, 5)) / 5F));
    }

    /** box の中の護衛のアンドロイドを、すべて止める。止めた数を返す。 */
    public static int jamAll(ServerLevel level, Entity source, AABB box) {
        int n = 0;
        for (RuinAndroid a : level.getEntitiesOfClass(RuinAndroid.class, box, a -> a.isAlive() && a.isGuard() && !a.jammed())) {
            jam(level, a, source);
            n++;
        }
        return n;
    }

    /** 止める。このアンドロイドを狙っていたモブは、狙いを外す。 */
    public static void jam(ServerLevel level, RuinAndroid android, Entity source) {
        android.jam(source.getUUID());
        for (Mob m : level.getEntitiesOfClass(Mob.class, android.getBoundingBox().inflate(48), m -> m.getTarget() == android)) {
            m.setTarget(null);
        }
    }

    /**
     * 携帯ジャマー: center から radius の中の遺構のアンドロイド（護衛ではないもの）と警備ドローンを、出身遺構に応じて最大 ticks のあいだ止める
     * （{@link RuinAndroid#jamFor}・{@link SecurityDrone#jamFor}）。ボスには効かない。止めた数を返す。
     */
    public static int jamFor(ServerLevel level, net.minecraft.world.phys.Vec3 center, double radius, int ticks) {
        AABB box = new AABB(center, center).inflate(radius);
        double r2 = radius * radius;
        int n = 0;
        for (RuinAndroid a : level.getEntitiesOfClass(RuinAndroid.class, box,
                a -> a.isAlive() && !a.isGuard() && a.distanceToSqr(center) <= r2)) {
            a.jamFor(duration(level, a, a.home(), ticks));
            n++;
        }
        for (SecurityDrone d : level.getEntitiesOfClass(SecurityDrone.class, box, d -> d.isAlive() && d.distanceToSqr(center) <= r2)) {
            d.jamFor(duration(level, d, d.hasRestriction() ? d.getRestrictCenter() : null, ticks));
            n++;
        }
        return n;
    }

    /** source が止めたアンドロイドを、box の中で動かす（ボスを倒した・戻ったとき）。 */
    public static void release(ServerLevel level, UUID source, AABB box) {
        for (RuinAndroid a : level.getEntitiesOfClass(RuinAndroid.class, box, a -> source.equals(a.jammedBy()))) {
            a.unjam();
        }
    }
}
