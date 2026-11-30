package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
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
    private AndroidJam() {}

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
     * 携帯ジャマー: center から radius の中の遺構のアンドロイド（護衛ではないもの）と警備ドローンを ticks のあいだ止める
     * （{@link RuinAndroid#jamFor}・{@link SecurityDrone#jamFor}）。ボスには効かない。止めた数を返す。
     */
    public static int jamFor(ServerLevel level, net.minecraft.world.phys.Vec3 center, double radius, int ticks) {
        AABB box = new AABB(center, center).inflate(radius);
        double r2 = radius * radius;
        int n = 0;
        for (RuinAndroid a : level.getEntitiesOfClass(RuinAndroid.class, box,
                a -> a.isAlive() && !a.isGuard() && a.distanceToSqr(center) <= r2)) {
            a.jamFor(ticks);
            n++;
        }
        for (SecurityDrone d : level.getEntitiesOfClass(SecurityDrone.class, box, d -> d.isAlive() && d.distanceToSqr(center) <= r2)) {
            d.jamFor(ticks);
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
