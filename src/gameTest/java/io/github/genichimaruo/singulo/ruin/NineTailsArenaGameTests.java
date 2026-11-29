package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 九尾の力場（円筒）と妨害（0.24.0）。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class NineTailsArenaGameTests {
    private static final String EMPTY = "empty";

    private NineTailsArenaGameTests() {}

    /** 円筒の力場: 壁を越える移動（横・上下）だけを止め、床と壁のブロックを守る。下ろせば守らない。 */
    @GameTest(template = EMPTY)
    public static void cylinderFieldBlocksCrossingAndGuardsWalls(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        Vec3 base = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 4)));
        try {
            ArenaShield.raiseCylinder(owner, h.getLevel(), base, 3, 4);
            Vec3 mid = base.add(0, 1, 0);
            h.assertTrue(ArenaShield.crosses(h.getLevel(), mid, mid.add(4, 0, 0)), "中から横へ出る移動を止めない");
            h.assertTrue(ArenaShield.crosses(h.getLevel(), mid.add(0, 0, -5), mid), "外から入る移動を止めない");
            h.assertTrue(ArenaShield.crosses(h.getLevel(), mid, mid.add(0, 6, 0)), "天井の上へ抜ける移動を止めない");
            h.assertFalse(ArenaShield.crosses(h.getLevel(), mid, mid.add(1.5, 0, 1)), "中での移動まで止める");
            BlockPos floor = BlockPos.containing(base).below();
            BlockPos wall = BlockPos.containing(base.add(3, 2, 0));
            BlockPos room = BlockPos.containing(base.add(1, 1, 0));
            BlockPos far = BlockPos.containing(base.add(7, 1, 0));
            h.assertTrue(ArenaShield.protectedFloor(h.getLevel(), floor), "床が守られていない");
            h.assertTrue(ArenaShield.protectedFloor(h.getLevel(), wall), "壁が守られていない");
            h.assertFalse(ArenaShield.protectedFloor(h.getLevel(), room), "部屋の中のブロックまで守っている");
            h.assertFalse(ArenaShield.protectedFloor(h.getLevel(), far), "壁の外の遠くまで守っている");
            ArenaShield.lower(owner);
            h.assertFalse(ArenaShield.protectedFloor(h.getLevel(), wall), "下ろしても壁が守られたまま");
        } finally {
            ArenaShield.lower(owner);
        }
        h.succeed();
    }

    /**
     * 妨害: 止まった護衛は動かず、傷つかず、ほかのモブの敵にならない（狙っていたモブは狙いを外す）。
     * 止めたボスがいなくなると、自分で動き出す。
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void jammedGuardIsFrozenSafeAndResumesWithoutTheBoss(GameTestHelper h) {
        NineTails boss = SinguloEntities.NINE_TAILS.get().create(h.getLevel());
        boss.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 1, 1))), 0, 0);
        h.getLevel().addFreshEntity(boss);
        boss.skipEmerging();
        boss.setNoAi(true);
        RuinAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel());
        guard.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 5))), 0, 0);
        h.getLevel().addFreshEntity(guard);
        guard.makeGuard(UUID.randomUUID(), h.absolutePos(new BlockPos(7, 1, 7)), RuinAndroid.MODE_FOLLOW, 0);
        guard.skipPrinting(RuinAndroid.PRINT_TICKS);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 6));
        h.runAfterDelay(5, () -> {
            zombie.setTarget(guard);
            AndroidJam.jam(h.getLevel(), guard, boss);
            h.assertTrue(guard.jammed(), "止まらない");
            h.assertTrue(zombie.getTarget() == null, "止めたアンドロイドを狙ったまま");
            h.assertFalse(TargetingConditions.forCombat().test(zombie, guard), "止まったアンドロイドが敵として狙える");
            float before = guard.getHealth();
            guard.hurt(h.getLevel().damageSources().mobAttack(zombie), 6);
            h.assertTrue(guard.getHealth() == before, "止まっている間に傷ついた");
        });
        Vec3[] at = new Vec3[1];
        h.runAfterDelay(10, () -> at[0] = guard.position());
        h.runAfterDelay(40, () -> {
            h.assertTrue(guard.jammed() && guard.position().distanceTo(at[0]) < 0.05, "止まっている間に動いた");
            h.assertTrue(guard.getTarget() == null, "止まっている間に狙いを付けた");
            boss.discard();                                // ボスがいなくなった（戻った・倒された）
        });
        h.runAfterDelay(140, () -> {
            h.assertFalse(guard.jammed(), "ボスがいなくなっても止まったまま");
            h.assertTrue(TargetingConditions.forCombat().test(zombie, guard), "動き出しても敵として狙えない");
            guard.discard();
            zombie.discard();
            h.succeed();
        });
    }

    /** 止めたまま保存しても、読み込み直したときに止めたボスの UUID ごと戻る。 */
    @GameTest(template = EMPTY)
    public static void jammedGuardSavesItsJammer(GameTestHelper h) {
        RuinAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel());
        guard.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 3))), 0, 0);
        UUID source = UUID.randomUUID();
        guard.jam(source);
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        guard.saveWithoutId(tag);
        RuinAndroid copy = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel());
        copy.load(tag);
        h.assertTrue(copy.jammed() && source.equals(copy.jammedBy()), "読み込み直すと妨害が外れた");
        h.succeed();
    }
}
