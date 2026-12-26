package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.raid.RaidBreach;
import io.github.genichimaruo.singulo.raid.RaidLog;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/**
 * 誘引ビーコンの防衛記録（0.26.0）: 波・方角・撃破・電力を数え、保存し、防衛戦ごとに分け、上限を守る。
 * 防衛戦をするテストは、守りの設備が近くのビーコンを探す（範囲が広い）ので、ほかの防衛戦と組を分ける。
 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RaidLogGameTests {
    private static final String EMPTY = "empty";
    private static final String BATCH = "raid_log";
    private static final BlockPos BEACON = new BlockPos(3, 1, 3);

    private RaidLogGameTests() {}

    private static LureBeaconBlockEntity beacon(GameTestHelper h) {
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 7; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        h.setBlock(BEACON, SinguloBlocks.LURE_BEACON.get());
        return (LureBeaconBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, BEACON);
    }

    private static RuinAndroid raider(GameTestHelper h, LureBeaconBlockEntity be, double x, double z) {
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = h.absoluteVec(new Vec3(x, 1, z));
        a.snapTo(at.x, at.y, at.z, 0, 0);
        a.setNoAi(true);
        h.getLevel().addFreshEntity(a);
        be.adoptForTest(h.getLevel(), a);
        return a;
    }

    /**
     * ビーコンを叩いた方角（到達）、壊したブロックの方角（突破）、倒した側（プレイヤー・護衛）を今の波に数える。
     * 撤収すると直近の防衛戦に入り、保存して読み直しても同じ。次の防衛戦は波と撃破を新しく数え、最高到達波と履歴は残す。
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void raidLogRecordsDirectionsKillsAndRuns(GameTestHelper h) {
        LureBeaconBlockEntity be = beacon(h);
        var level = h.getLevel();
        var reg = level.registryAccess();
        RaidLog log = be.raidLog();
        h.assertTrue(log.runs == 0 && !log.running, "起動前に記録がある");
        RuinAndroid north = raider(h, be, 3.5, 0.5);               // ビーコンの北で叩く
        h.assertTrue(log.running && log.runs == 1 && log.waves.size() == 1 && log.bestWave == 1, "防衛戦の始まりと1波目を数えない");
        be.strike(level, north);
        BlockPos glass = new BlockPos(6, 1, 3);                    // 東の壁を破る
        h.setBlock(glass, Blocks.GLASS);
        RaidBreach.breakAndCarry(level, north, be, h.absolutePos(glass));
        RaidLog.Wave w = log.waves.get(0);
        h.assertTrue(w.reaches[0] == 1 && w.breaches[2] == 1, "方角が違う: reach N=" + w.reaches[0] + " breach E=" + w.breaches[2]);
        h.assertTrue(log.hottestSector() == 0 || log.hottestSector() == 2, "多い方角が出ない");

        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        north.hurt(level.damageSources().playerAttack(player), 10_000);
        RuinAndroid west = raider(h, be, 0.5, 3.5);
        RuinAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        guard.snapTo(h.absoluteVec(new Vec3(1.5, 1, 1.5)));
        guard.setNoAi(true);
        guard.makeGuard(player.getUUID(), h.absolutePos(new BlockPos(1, 1, 1)), RuinAndroid.MODE_GUARD, 30);
        level.addFreshEntity(guard);
        west.hurt(level.damageSources().mobAttack(guard), 10_000);
        h.assertTrue(log.killers.size() == 2, "倒した側が2つにならない: " + log.killers.size());
        h.assertTrue(log.killers.stream().anyMatch(k -> k.kind == RaidLog.K_PLAYER && k.kills == 1)
                && log.killers.stream().anyMatch(k -> k.kind == RaidLog.K_GUARD && k.kills == 1), "プレイヤーと護衛の撃破を分けて数えない");

        be.finish(level, true);
        h.assertTrue(!log.running && log.history.size() == 1, "撤収しても直近の防衛戦に入らない");
        RaidLog.Run run = log.history.get(0);
        h.assertTrue(run.end() == RaidLog.END_RETREAT && run.kills() == 2 && run.wave() == 1 && run.stage() == be.stage(),
                "直近の防衛戦のまとめが違う: " + run);
        // 防衛戦の外では数えない
        RaidLog.Wave last = log.waves.get(0);
        be.noteSpend(level.getGameTime(), 500);
        h.assertTrue(last.peakFe == 0, "防衛戦の外で電力を数えた");

        // 保存して、別のビーコンへ読み直す
        CompoundTag tag = be.saveWithoutMetadata(reg);
        BlockPos copyPos = new BlockPos(0, 1, 6);
        h.setBlock(copyPos, SinguloBlocks.LURE_BEACON.get());
        var copy = (LureBeaconBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, copyPos);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(copy, tag, reg);
        RaidLog c = copy.raidLog();
        h.assertTrue(c.runs == 1 && c.bestWave == 1 && c.history.size() == 1 && c.history.get(0).equals(run)
                && c.waves.size() == 1 && c.waves.get(0).reaches[0] == 1 && c.killers.size() == 2
                && c.killers.stream().anyMatch(k -> k.kind == RaidLog.K_PLAYER && k.name.getString().equals(player.getName().getString())),
                "保存して読み直すと記録が変わる");

        // 次の防衛戦: 波と撃破は新しく、最高到達波と履歴は残る
        be.start(level, 2);
        h.assertTrue(log.running && log.runs == 2 && log.waves.isEmpty() && log.killers.isEmpty() && log.bestWave == 1
                && log.history.size() == 1, "次の防衛戦で記録が分かれない");
        be.finish(level, false);
        h.assertTrue(log.history.size() == 2 && log.history.get(1).end() == RaidLog.END_LOST, "負けた防衛戦の終わり方が違う");
        h.succeed();
    }

    /** 守りの設備が撃って倒した敵はその設備の撃破に数え、設備が1秒に使った電力の最大を波に残す。 */
    @GameTest(template = EMPTY, batch = BATCH + "_device", timeoutTicks = 200)
    public static void raidLogCreditsTurretKillsAndPeakPower(GameTestHelper h) {
        LureBeaconBlockEntity be = beacon(h);
        var level = h.getLevel();
        RuinAndroid a = raider(h, be, 0.5, 0.5);
        a.setHealth(1);
        BlockPos turretPos = new BlockPos(1, 1, 3);
        h.setBlock(turretPos, SinguloBlocks.BEAM_TURRET.get());
        var turret = (DefenseDeviceBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, turretPos);
        turret.energy().setEnergy(turret.energy().getMaxEnergyStored());
        TestScope.of(h).defer(() -> turret.energy().setEnergy(0));
        RaidLog log = be.raidLog();
        h.succeedWhen(() -> {
            h.assertTrue(!a.isAlive(), "砲台が敵を倒さない");
            h.assertTrue(log.killers.size() == 1 && log.killers.get(0).kind == RaidLog.K_DEVICE
                    && log.killers.get(0).key.equals(Long.toString(h.absolutePos(turretPos).asLong())), "砲台の撃破に数えない");
            h.assertTrue(log.waves.get(0).peakFe >= DefenseDeviceBlockEntity.TURRET_FE, "砲台の電力を数えない: " + log.waves.get(0).peakFe);
            h.assertTrue(DefenseDeviceBlockEntity.lastHitBy(a, level.getGameTime() + 1_000) == null, "古い命中まで設備の撃破に数える");
            be.finish(level, true);
        });
    }

    @GameTest(template = EMPTY, batch = BATCH + "_hit")
    public static void raidLogKeepsTheFiringDeviceIfTheBlockChanges(GameTestHelper h) {
        var beacon = beacon(h);
        var level = h.getLevel();
        var target = raider(h, beacon, 0.5, 0.5);
        var pos = new BlockPos(1, 1, 3);
        var block = SinguloBlocks.BEAM_TURRET.get();
        h.setBlock(pos, block);
        var turret = (DefenseDeviceBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos);
        turret.energy().setEnergy(turret.energy().getMaxEnergyStored());
        h.succeedWhen(() -> {
            if (target.isAlive()) {
                h.assertTrue(DefenseDeviceBlockEntity.lastHitBy(target, level.getGameTime()) != null, "砲台の命中を待つ");
                h.setBlock(pos, Blocks.GLASS);
                target.hurt(level.damageSources().genericKill(), 10_000);
            }
            var log = beacon.raidLog();
            h.assertTrue(!target.isAlive() && h.getBlockState(pos).is(Blocks.GLASS) && log.killers.size() == 1
                    && log.killers.getFirst().name.getString().startsWith(block.getName().getString() + " ("),
                    "砲台を置き換えたガラスに撃破を記録した");
            beacon.finish(level, true);
        });
    }

    /** 記録そのもの: 防衛戦の外は数えない、1秒ごとに足す、上限（波・倒した側・履歴）を守る、壊れた保存を正す、方角。 */
    @GameTest(template = EMPTY)
    public static void raidLogBoundsAndSanitizes(GameTestHelper h) {
        var reg = h.getLevel().registryAccess();
        BlockPos b = BlockPos.ZERO;
        RaidLog log = new RaidLog();
        log.breach(b, new Vec3(0.5, 0, -5));
        log.kill(RaidLog.K_PLAYER, "x", Component.literal("x"));
        log.spend(0, 100);
        log.endRun(3, RaidLog.END_LOST);
        h.assertTrue(log.waves.isEmpty() && log.killers.isEmpty() && log.history.isEmpty() && log.runs == 0, "防衛戦の外で数えた");

        log.beginRun(3, true);
        log.beginWave(1);
        log.spend(40, 100);
        log.spend(41, 150);                                        // 同じ1秒: 足す
        log.spend(60, 120);                                        // 次の1秒: 数え直す
        h.assertTrue(log.waves.get(0).peakFe == 250, "1秒ごとの電力の最大が違う: " + log.waves.get(0).peakFe);
        for (int i = 2; i <= RaidLog.WAVES + 5; i++) log.beginWave(i);
        h.assertTrue(log.waves.size() == RaidLog.WAVES && log.waves.get(0).wave == 6 && log.bestWave == RaidLog.WAVES + 5
                && log.bestStage == 3, "波の上限・最高到達波が違う");
        log.kill(RaidLog.K_DEVICE, "busy", Component.literal("busy"));
        log.kill(RaidLog.K_DEVICE, "busy", Component.literal("busy"));
        for (int i = 0; i < RaidLog.KILLERS + 4; i++) log.kill(RaidLog.K_GUARD, "g" + i, Component.literal("g" + i));
        h.assertTrue(log.killers.size() == RaidLog.KILLERS && log.killers.stream().anyMatch(k -> k.key.equals("busy") && k.kills == 2),
                "倒した側の上限が違う・多く倒した側を外した");
        RaidLog resumed = new RaidLog();
        resumed.load(log.save(reg), reg);
        resumed.endRun(45, RaidLog.END_RETREAT);
        var summary = resumed.history.getFirst();
        h.assertTrue(summary.peakFe() == 250 && summary.kills() == RaidLog.KILLERS + 6,
                "Run totals lost after detail eviction and reload: " + summary);
        log.endRun(45, RaidLog.END_RETREAT);
        for (int i = 0; i < RaidLog.RUNS + 3; i++) {
            log.beginRun(2, false);
            log.endRun(i, RaidLog.END_LOST);
        }
        h.assertTrue(log.history.size() == RaidLog.RUNS && log.history.get(RaidLog.RUNS - 1).wave() == RaidLog.RUNS + 2, "履歴の上限が違う");

        // 方角: 北（-Z）から時計回り
        h.assertTrue(RaidLog.sector(b, new Vec3(0.5, 0, -9)) == 0 && RaidLog.sector(b, new Vec3(9, 0, -8)) == 1
                && RaidLog.sector(b, new Vec3(9, 0, 0.5)) == 2 && RaidLog.sector(b, new Vec3(0.5, 0, 9)) == 4
                && RaidLog.sector(b, new Vec3(-9, 0, 0.5)) == 6 && RaidLog.sector(b, new Vec3(-8, 0, -9)) == 7
                && RaidLog.sector(b, new Vec3(0.5, 5, 0.5)) == 0, "方角の割り当てが違う");

        // 壊れた保存: 負の数、長すぎる並び、読めない名前、短い配列
        CompoundTag bad = new CompoundTag();
        bad.putInt("best_wave", -5);
        bad.putInt("runs", -1);
        ListTag waves = new ListTag();
        for (int i = 0; i < RaidLog.WAVES + 10; i++) {
            CompoundTag wt = new CompoundTag();
            wt.putInt("wave", i);
            wt.putLong("peak", -10);
            wt.putIntArray("breaches", new int[]{-3, 2});
            waves.add(wt);
        }
        bad.put("waves", waves);
        ListTag killers = new ListTag();
        CompoundTag kt = new CompoundTag();
        kt.putString("name", "{not json");
        kt.putInt("kills", -4);
        killers.add(kt);
        bad.put("killers", killers);
        RaidLog loaded = new RaidLog();
        loaded.load(bad, reg);
        h.assertTrue(loaded.bestWave == 0 && loaded.runs == 0 && loaded.waves.size() == RaidLog.WAVES
                && loaded.waves.get(0).peakFe == 0 && loaded.waves.get(0).breaches[0] == 0 && loaded.waves.get(0).breaches[1] == 2
                && loaded.killers.size() == 1 && loaded.killers.get(0).kills == 0, "壊れた保存を正さない");
        h.succeed();
    }
}
