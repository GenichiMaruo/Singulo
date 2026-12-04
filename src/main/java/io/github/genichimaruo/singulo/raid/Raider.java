package io.github.genichimaruo.singulo.raid;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/**
 * 防衛戦の部隊の個体（0.25.0）。遺構のアンドロイド（{@link io.github.genichimaruo.singulo.android.RuinAndroid}）と
 * 警備ドローン（{@link io.github.genichimaruo.singulo.ruin.SecurityDrone}）が持つ。ビーコンはこの形で部隊を扱う。
 */
public interface Raider {
    /** 降りてきた誘引ビーコン（部隊でなければ null）。 */
    @Nullable
    GlobalPos raidBeacon();

    /** どの防衛戦の個体か。 */
    long raidSession();

    /** 与えるダメージの倍率。 */
    float raidAttack();

    /** 指揮官か。 */
    default boolean raidCommander() {
        return false;
    }

    /** 破砕型か。 */
    default boolean raidBreaker() {
        return false;
    }

    /** 架橋係か（足場のない所にホログラムの足場を置く）。 */
    default boolean raidBuilder() {
        return false;
    }

    /** 受け持つ目標へ進展があった。 */
    void noteRaidProgress();

    /** 壊して持ち去った物（倒すと取り返せる。変えてよい一覧）。 */
    List<ItemStack> raidLoot();

    /** この個体そのもの。 */
    Mob raidSelf();

    default boolean raider() {
        return raidBeacon() != null;
    }
}
