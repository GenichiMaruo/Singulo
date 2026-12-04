package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

/** 防衛戦（0.25.0）の部隊が与えるダメージ。段階と波の倍率を掛け、当たれば「進展あり」にする。 */
public final class RaidEvents {
    private RaidEvents() {}

    /** 部隊の攻撃に、段階と波の倍率を掛ける。 */
    public static void onIncoming(LivingHurtEvent event) {
        if (event.getSource().getEntity() instanceof Raider a && a.raider() && !(a instanceof RuinAndroid r && r.isGuard()) && a.raidAttack() != 1) {
            event.setAmount(event.getAmount() * a.raidAttack());
        }
    }

    /** 部隊の攻撃が当たった: 受け持つ目標へ進展があった。 */
    public static void onDamaged(LivingDamageEvent event) {
        if (event.getAmount() > 0 && event.getSource().getEntity() instanceof Raider a && a.raider() && !(a instanceof RuinAndroid r && r.isGuard())) {
            a.noteRaidProgress();
        }
    }
}
