package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.raid.RaidWaves;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.ruin.SecurityDrone;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/**
 * 対空レーザー塔（0.26.0）: 空の敵だけを撃ち、遺構の警備ドローンを先に狙う。地上の敵は撃たない。
 * 防衛戦の過密は対空レーザー塔だけで数える。工場モニターに電力のようすを出す。
 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AntiAirTowerGameTests {
    private static final String EMPTY = "empty";
    /** 過密を数えるテストは防衛戦をする（ほかの防衛戦のテストと組を分ける）。 */
    private static final String BATCH = "anti_air";
    private static final BlockPos TOWER = new BlockPos(3, 1, 3);

    private AntiAirTowerGameTests() {}

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static DefenseDeviceBlockEntity tower(GameTestHelper h, BlockPos pos, boolean powered) {
        h.setBlock(pos, SinguloBlocks.ANTI_AIR_LASER_TOWER.get());
        var t = (DefenseDeviceBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos);
        if (powered) t.energy().setEnergy(t.energy().getMaxEnergyStored());
        TestScope.of(h).defer(() -> t.energy().setEnergy(0));
        return t;
    }

    private static <T extends Mob> T spawn(GameTestHelper h, EntityType<T> type, double x, double y, double z) {
        T m = type.create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = h.absoluteVec(new Vec3(x, y, z));
        m.snapTo(at.x, at.y, at.z, 0, 0);
        m.setNoAi(true);
        m.setPersistenceRequired();
        h.getLevel().addFreshEntity(m);
        TestScope.of(h).defer(m::discard);
        return m;
    }

    /** 守りの設備はどれも、隣のケーブルから電力を受け取れる（26.1.2 では砲台とジャマー塔の登録が抜けていた）。 */
    @GameTest(template = EMPTY, batch = BATCH + "_power")
    public static void defenseDevicesAcceptPowerFromOutside(GameTestHelper h) {
        for (var block : List.of(SinguloBlocks.BEAM_TURRET.get(), SinguloBlocks.JAMMER_TOWER.get(), SinguloBlocks.ANTI_AIR_LASER_TOWER.get())) {
            h.setBlock(TOWER, block);
            DefenseDeviceBlockEntity device = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, TOWER);
            var energy = h.getLevel().getCapability(Capabilities.Energy.BLOCK, h.absolutePos(TOWER), Direction.DOWN);
            h.assertTrue(energy != null, block + " に電力の窓口がない");
            try (var tx = Transaction.openRoot()) {
                int accepted = energy.insert(1_000, tx);
                tx.commit();
                h.assertTrue(accepted > 0 && device.energy().getEnergyStored() == accepted, block + " が電力を受け取らない");
            }
            device.energy().setEnergy(0);
            h.setBlock(TOWER, Blocks.AIR);
        }
        h.succeed();
    }

    /** ドローンを先に撃ち、ドローンがいなくなると飛ぶ敵（ブレイズ）を撃つ。地上のアンドロイドは撃たない（射程が広いので組を分ける）。 */
    @GameTest(template = EMPTY, batch = BATCH + "_fire", timeoutTicks = 200)
    public static void antiAirShootsDronesFirstAndIgnoresGround(GameTestHelper h) {
        floor(h);
        var t = tower(h, TOWER, true);
        RuinAndroid ground = spawn(h, SinguloEntities.BLADE_ANDROID.get(), 5.5, 1, 3.5);
        Blaze blaze = spawn(h, EntityType.BLAZE, 1.5, 1, 3.5);       // ブレイズは近い（距離だけなら先に狙われる）
        SecurityDrone drone = spawn(h, SinguloEntities.SECURITY_DRONE.get(), 3.5, 5, 6.5);
        float groundMax = ground.getHealth(), blazeMax = blaze.getHealth(), droneMax = drone.getHealth();
        h.assertTrue(t.kind() == DefenseDeviceBlockEntity.Kind.ANTI_AIR && !t.isJammer(), "対空レーザー塔の種類が違う");
        h.runAfterDelay(12, () -> {                                // 塔は砲をドローンへ回してから撃つ
            h.assertTrue(drone.getHealth() < droneMax || !drone.isAlive(), "ドローンを先に撃たない");
            h.assertTrue(blaze.getHealth() == blazeMax, "ドローンより先に近いブレイズを撃った");
            drone.discard();
        });
        h.runAfterDelay(40, () -> {
            h.assertTrue(blaze.getHealth() < blazeMax || !blaze.isAlive(), "ドローンのあと、飛ぶ敵を撃たない");
            h.assertTrue(ground.isAlive() && ground.getHealth() == groundMax, "地上の敵を撃った");
            h.assertTrue(t.energy().getEnergyStored() < t.energy().getMaxEnergyStored(), "撃っても電力が減らない");
            t.energy().setEnergy(0);                             // 後の組の過密の数に残らないよう
            h.succeed();
        });
    }

    /** 砲台（0.27.0）: 敵を見つけると狙う敵をクライアントへ知らせ、砲を回して向きが合ってから撃つ。敵が消えると狙いを外す。 */
    @GameTest(template = EMPTY, batch = BATCH + "_lock", timeoutTicks = 100)
    public static void turretTurnsBeforeFiring(GameTestHelper h) {
        floor(h);
        h.setBlock(TOWER, SinguloBlocks.BEAM_TURRET.get());     // 北を向く。敵は東（90 度回す）
        var t = h.getBlockEntity(TOWER, DefenseDeviceBlockEntity.class);
        t.energy().setEnergy(t.energy().getMaxEnergyStored());
        var husk = spawn(h, EntityType.HUSK, 6.5, 1, 3.5);            // 日に焼けない（焼けると、撃つ前の体力が減る）
        float max = husk.getHealth();
        boolean[] shot = new boolean[1];
        h.runAfterDelay(2, () -> {
            h.assertTrue(t.clientTarget() == husk.getId(), "狙う敵を覚えない");
            h.assertTrue(husk.getHealth() == max, "砲が向く前に撃った");
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(husk.getHealth() < max, "向きが合っても撃たない")).thenExecute(() -> {
            shot[0] = true;
            husk.discard();
        }).thenWaitUntil(() -> h.assertTrue(t.clientTarget() == -1, "敵がいなくなっても狙ったまま")).thenExecute(() -> {
            h.assertTrue(shot[0], "撃つ前に狙いを外した");
            t.energy().setEnergy(0);
        }).thenSucceed();
    }

    /** 空の敵の見分け: ドローン・ブレイズは空、床に立つアンドロイドは地上、足元が空いて落ちているアンドロイドは空。 */
    @GameTest(template = EMPTY, batch = BATCH + "_detect", timeoutTicks = 100)
    public static void antiAirRecognizesAirborneEnemies(GameTestHelper h) {
        floor(h);
        var level = h.getLevel();
        RuinAndroid standing = spawn(h, SinguloEntities.BLADE_ANDROID.get(), 1.5, 1, 1.5);
        Blaze blaze = spawn(h, EntityType.BLAZE, 6.5, 1, 6.5);
        SecurityDrone drone = spawn(h, SinguloEntities.SECURITY_DRONE.get(), 6.5, 5, 1.5);
        Mob phantom = spawn(h, EntityType.PHANTOM, 4.5, 1, 2.5);
        // A solid floor blocks the clearance fallback; this uses the entity's flight behavior.
        h.assertTrue(DefenseDeviceBlockEntity.airborne(level, phantom), "A low-flying phantom was classified as ground target");
        RuinAndroid falling = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 high = h.absoluteVec(new Vec3(1.5, 7, 6.5));
        falling.snapTo(high.x, high.y, high.z, 0, 0);
        falling.setOnGround(false);
        h.assertTrue(DefenseDeviceBlockEntity.airborne(level, falling), "足元が空いている敵を空とみなさない");
        h.succeedWhen(() -> {
            h.assertTrue(DefenseDeviceBlockEntity.airborne(level, drone) && DefenseDeviceBlockEntity.airborne(level, blaze),
                    "ドローン・ブレイズを空とみなさない");
            // AI のない個体は onGround を更新しないが、足元に床があるので地上とみなす
            h.assertTrue(!DefenseDeviceBlockEntity.airborne(level, standing), "床に立つ敵を空とみなした");
        });
    }

    /**
     * 過密: 対空レーザー塔の割増なしの数は段階2〜5で1・1・2・2。ほかの種類（砲台）は数えない。電力がなければ数えない。
     * 全部のテストを流すと、前の組の設備が電力の入ったまま近くに残ることがあるので、台数の差で確かめる（1台減ると1.2で割れる）。
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void antiAirCrowdingCountsOnlyTowers(GameTestHelper h) {
        floor(h);
        var level = h.getLevel();
        h.assertTrue(RaidWaves.antiAirAllowance(2) == 1 && RaidWaves.antiAirAllowance(3) == 1
                && RaidWaves.antiAirAllowance(4) == 2 && RaidWaves.antiAirAllowance(5) == 2, "割増なしの数が違う");
        h.setBlock(new BlockPos(0, 1, 0), SinguloBlocks.LURE_BEACON.get());
        var beacon = (LureBeaconBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, new BlockPos(0, 1, 0));
        RuinAndroid a = spawn(h, SinguloEntities.BLADE_ANDROID.get(), 7.5, 1, 7.5);
        beacon.adoptForTest(level, a);                               // 段階2の防衛戦
        List<DefenseDeviceBlockEntity> towers = new ArrayList<>();
        towers.add(tower(h, new BlockPos(2, 1, 6), true));
        towers.add(tower(h, new BlockPos(4, 1, 6), true));
        h.setBlock(new BlockPos(6, 1, 6), SinguloBlocks.BEAM_TURRET.get());
        var turret = (DefenseDeviceBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, new BlockPos(6, 1, 6));
        turret.energy().setEnergy(turret.energy().getMaxEnergyStored());
        TestScope.of(h).defer(() -> turret.energy().setEnergy(0));
        int base = DefenseDeviceBlockEntity.AA_FE;
        h.runAfterDelay(2, () -> {
            towers.forEach(t -> t.updateCrowding(level));
            turret.updateCrowding(level);
            int both = towers.get(0).cost(), turretCost = turret.cost();
            h.assertTrue(towers.get(1).cost() == both && both >= base * 6 / 5, "2台で1台を超えたのに割増にならない: " + both);
            h.assertTrue(towers.get(0).report().state() == MachineReport.State.WARN, "過密が工場モニターで注意にならない");
            // 電力のない対空塔は数えない
            towers.get(1).energy().setEnergy(0);
            towers.forEach(t -> t.updateCrowding(level));
            int one = towers.get(0).cost();
            h.assertTrue(Math.abs(one * 1.2 - both) <= 1.5, "電力のない対空塔まで数えている: " + one + " → " + both);
            h.assertTrue(towers.get(1).report().state() == MachineReport.State.NO_POWER, "電力のない対空塔が電力不足と出ない");
            // 砲台の電力を抜いても、対空塔の割増は変わらない（種類ごとに数える）。砲台も対空塔の数で変わらない
            turret.energy().setEnergy(0);
            towers.forEach(t -> t.updateCrowding(level));
            h.assertTrue(towers.get(0).cost() == one, "砲台を対空塔の数に入れている");
            turret.energy().setEnergy(turret.energy().getMaxEnergyStored());
            towers.get(1).energy().setEnergy(towers.get(1).energy().getMaxEnergyStored());
            turret.updateCrowding(level);
            h.assertTrue(turret.cost() == turretCost, "対空塔を砲台の数に入れている: " + turret.cost() + " / " + turretCost);
            beacon.finish(level, true);
            // 後の組の過密の数に残らないよう、電力を抜いておく
            towers.forEach(t -> t.energy().setEnergy(0));
            turret.energy().setEnergy(0);
            h.succeed();
        });
    }
}
