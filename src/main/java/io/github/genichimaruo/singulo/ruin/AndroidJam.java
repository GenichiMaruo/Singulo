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

    /** source が止めたアンドロイドを、box の中で動かす（ボスを倒した・戻ったとき）。 */
    public static void release(ServerLevel level, UUID source, AABB box) {
        for (RuinAndroid a : level.getEntitiesOfClass(RuinAndroid.class, box, a -> source.equals(a.jammedBy()))) {
            a.unjam();
        }
    }
}
