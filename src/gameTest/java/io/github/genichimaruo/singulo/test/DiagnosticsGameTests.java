package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.android.work.SurveyGlassesItem;
import io.github.genichimaruo.singulo.drone.CargoDrone;
import io.github.genichimaruo.singulo.drone.DroneKind;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.monitor.FactoryMonitor;
import io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity;
import io.github.genichimaruo.singulo.network.GlassesModePayload;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/**
 * 工場モニターの記録と異常の信号・測量メガネの診断の表示（0.26.0）: 眠っているモニター・輪の記録・信号とコンパレーター・保存・
 * まとめの送り方・表示の保存と確かめ・ドローンの行き先の同期。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class DiagnosticsGameTests {
    private DiagnosticsGameTests() {}

    private static FactoryMonitor.Snapshot snapshot(BlockPos at, long produce, long consume, long stored, long capacity, int stalled, int trouble) {
        List<FactoryMonitor.Stalled> list = new ArrayList<>();
        for (int i = 0; i < stalled; i++) {
            list.add(new FactoryMonitor.Stalled(ItemStack.EMPTY, at.offset(i, 0, 0), MachineReport.State.NO_POWER, Component.empty()));
        }
        return new FactoryMonitor.Snapshot(at, 16, 0, stalled, 0, produce, consume, stored, capacity, list,
                new FactoryMonitor.DroneTotals(trouble > 0 ? 1 : 0, 0, 0, trouble), List.of(), List.of());
    }

    /** 置いただけ（遺構の研究所のように、プレイヤーでない）のモニターは記録しない。使うと動き出し、すぐに1回記録する。 */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void monitorSleepsUntilActivated(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.DESK_MONITOR.get());
        FactoryMonitorBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        h.runAtTickTime(10, () -> {
            h.assertTrue(!be.active() && be.history().isEmpty() && be.signal() == 0, "眠っているモニターが記録した");
            be.activate();
        });
        h.succeedWhen(() -> h.assertTrue(be.active() && !be.history().isEmpty(), "使ったモニターが記録しない"));
    }

    /** 同じ tick に動き出したモニターも、置いた場所ごとにずれた tick で次を数える（たくさんのモニターの走査を1つの tick に集めない）。 */
    @GameTest(template = "empty", timeoutTicks = 260)
    public static void monitorsActivatedTogetherSampleOnDifferentTicks(GameTestHelper h) {
        int n = 7;
        List<FactoryMonitorBlockEntity> monitors = new ArrayList<>();
        for (int x = 0; x < n; x++) {
            BlockPos at = new BlockPos(x, 1, 2);
            h.setBlock(at, SinguloBlocks.DESK_MONITOR.get());
            monitors.add(io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at));
        }
        long[] second = new long[n];
        h.runAtTickTime(5, () -> monitors.forEach(FactoryMonitorBlockEntity::activate));
        h.onEachTick(() -> {
            for (int i = 0; i < n; i++) {
                if (second[i] == 0 && monitors.get(i).history().size() >= 2) second[i] = h.getLevel().getGameTime();
            }
        });
        h.succeedWhen(() -> {
            for (long t : second) h.assertTrue(t != 0, "2回目の記録がない");
            long distinct = java.util.Arrays.stream(second).distinct().count();
            h.assertTrue(distinct == n, "同じ tick に動き出したモニターが、同じ tick に記録した: " + java.util.Arrays.toString(second));
        });
    }

    /** 輪の記録は72回まで（古いものから捨てる）。困りごとの数がコンパレーターに、困りごとがあれば15の信号が隣のランプへ。保存しても残る。 */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void monitorKeepsRingAndSignalsProblems(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.DESK_MONITOR.get());
        BlockPos lamp = at.east();
        h.setBlock(lamp, Blocks.REDSTONE_LAMP);
        FactoryMonitorBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        BlockPos abs = h.absolutePos(at);
        be.activate();
        for (int i = 0; i < FactoryMonitorBlockEntity.HISTORY + 8; i++) be.record(snapshot(abs, i, 0, 0, 0, 0, 0));
        var history = be.history();
        h.assertTrue(history.size() == FactoryMonitorBlockEntity.HISTORY && history.getFirst().produce() == 8
                && history.getLast().produce() == FactoryMonitorBlockEntity.HISTORY + 7, "輪の記録の上限か順が違う");
        h.assertTrue(be.signal() == 0 && be.alarm() == 0, "困りごとがないのに信号が出た");
        be.record(snapshot(abs, 10, 50, 5, 100, 3, 2));
        var level = h.getLevel();
        h.assertTrue(be.signal() == 6 && be.alarm() == 15, "困りごとの数（止まった3・ドローン2・電力不足1）が違う: " + be.signal());
        h.assertTrue(level.getBlockState(abs).getAnalogOutputSignal(level, abs, Direction.WEST) == 6, "コンパレーターの強さが違う");
        h.assertTrue(level.getSignal(abs, Direction.WEST) == 15, "隣へ信号が届かない");
        be.record(snapshot(abs, 10, 50, 50, 100, 20, 0));
        h.assertTrue(be.signal() == 15 && !be.history().getLast().shortage(), "15より多い困りごとか、蓄電の多い電力不足が違う");
        var tag = be.saveWithoutMetadata(level.registryAccess());
        var fresh = new FactoryMonitorBlockEntity(abs, level.getBlockState(abs));
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(fresh, tag, level.registryAccess());
        h.assertTrue(fresh.active() && fresh.signal() == 15 && fresh.history().equals(be.history()), "保存で記録か信号が変わった");
        var dormant = new FactoryMonitorBlockEntity(abs, level.getBlockState(abs));
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(dormant, new FactoryMonitorBlockEntity(abs, level.getBlockState(abs)).saveWithoutMetadata(level.registryAccess()),
                level.registryAccess());
        h.assertTrue(!dormant.active() && dormant.history().isEmpty(), "眠っているモニターの保存が変わった");
        h.succeedWhen(() -> h.assertBlockProperty(lamp, RedstoneLampBlock.LIT, true));
    }

    /** まとめは記録ごと送れる（送っても変わらない）。記録は72回まで。 */
    @GameTest(template = "empty")
    public static void monitorSnapshotCarriesHistory(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(1, 1, 1));
        List<FactoryMonitorBlockEntity.Sample> samples = new ArrayList<>();
        for (int i = 0; i < FactoryMonitorBlockEntity.HISTORY + 3; i++) samples.add(new FactoryMonitorBlockEntity.Sample(i, i * 2L, i * 3L, 1000, i % 3, 0));
        var sent = FactoryMonitor.scan(level, at).withHistory(samples);
        h.assertTrue(sent.history().size() == FactoryMonitorBlockEntity.HISTORY && sent.history().getLast().produce() == samples.getLast().produce(),
                "送る記録の数が違う");
        var buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
        try {
            FactoryMonitor.Snapshot.CODEC.encode(buf, sent);
            var got = FactoryMonitor.Snapshot.CODEC.decode(buf);
            h.assertTrue(got.history().equals(sent.history()) && got.range() == sent.range(), "送った記録が変わった");
        } finally {
            buf.release();
        }
        h.succeed();
    }

    /** 測量メガネの表示: 保存され、知らない値は標準。サーバーは、その欄にメガネがあり、観戦者でないときだけ変える。 */
    @GameTest(template = "empty")
    public static void glassesModeIsStoredAndChecked(GameTestHelper h) throws Exception {
        ItemStack glasses = new ItemStack(SinguloItems.SURVEY_GLASSES.get());
        h.assertTrue(SurveyGlassesItem.mode(glasses) == SurveyGlassesItem.MODE_STANDARD, "はじめが標準でない");
        SurveyGlassesItem.setMode(glasses, SurveyGlassesItem.MODE_SHIELD);
        h.assertTrue(SurveyGlassesItem.mode(glasses) == SurveyGlassesItem.MODE_SHIELD, "表示が残らない");
        SurveyGlassesItem.setMode(glasses, 99);
        h.assertTrue(SurveyGlassesItem.mode(glasses) == SurveyGlassesItem.MODE_STANDARD, "知らない表示が残った");
        var player = TestScope.loggedInPlayer(h, "glasses_mode");
        player.setItemSlot(EquipmentSlot.HEAD, glasses);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.STICK));
        h.assertTrue(SurveyGlassesItem.wornMode(player) == SurveyGlassesItem.MODE_STANDARD, "掛けた表示が読めない");
        var contextType = net.neoforged.neoforge.network.handling.IPayloadContext.class;
        Object context = java.lang.reflect.Proxy.newProxyInstance(contextType.getClassLoader(), new Class<?>[]{contextType}, (proxy, method, args) -> {
            if (method.getName().equals("player")) return player;
            if (method.getName().equals("enqueueWork")) {
                ((Runnable) args[0]).run();
                return java.util.concurrent.CompletableFuture.completedFuture(null);
            }
            throw new AssertionError("Unexpected context call " + method);
        });
        var handle = GlassesModePayload.class.getDeclaredMethod("handle", GlassesModePayload.class, contextType);
        handle.setAccessible(true);
        handle.invoke(null, new GlassesModePayload(GlassesModePayload.HEAD, SurveyGlassesItem.MODE_DEFENSE), context);
        h.assertTrue(SurveyGlassesItem.wornMode(player) == SurveyGlassesItem.MODE_DEFENSE, "頭のメガネの表示が変わらない");
        handle.invoke(null, new GlassesModePayload(GlassesModePayload.MAIN_HAND, SurveyGlassesItem.MODE_PIPES), context);
        handle.invoke(null, new GlassesModePayload(GlassesModePayload.HEAD, SurveyGlassesItem.MODES), context);
        handle.invoke(null, new GlassesModePayload(7, SurveyGlassesItem.MODE_PIPES), context);
        h.assertTrue(SurveyGlassesItem.wornMode(player) == SurveyGlassesItem.MODE_DEFENSE
                && !player.getMainHandItem().has(net.minecraft.core.component.DataComponents.CUSTOM_DATA), "メガネでない欄か、範囲の外の値が通った");
        player.setGameMode(GameType.SPECTATOR);
        handle.invoke(null, new GlassesModePayload(GlassesModePayload.HEAD, SurveyGlassesItem.MODE_DRONES), context);
        h.assertTrue(SurveyGlassesItem.wornMode(player) == SurveyGlassesItem.MODE_DEFENSE, "観戦者が表示を変えた");
        h.succeed();
    }

    /** ドローンの行き先・ステーション・道が見つからないことを、変わったときに送る（保存しない）。 */
    @GameTest(template = "empty")
    public static void droneSyncsDiagnosticGoal(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        BlockPos stationPos = new BlockPos(1, 1, 1);
        h.setBlock(stationPos, SinguloBlocks.DRONE_STATION.get());
        BlockPos station = h.absolutePos(stationPos);
        var d = CargoDrone.spawn(level, station, 0, DroneKind.ROTOR, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 3, 3))), false);
        try {
            d.tick();
            h.assertTrue(d.diagnosticStation().equals(java.util.Optional.of(station)), "ステーションが送られない: " + d.diagnosticStation());
            var fly = CargoDrone.class.getDeclaredMethod("flyTo", net.minecraft.server.level.ServerLevel.class, Vec3.class);
            fly.setAccessible(true);
            Vec3 open = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 3, 3)));
            fly.invoke(d, level, open);
            h.assertTrue(d.diagnosticGoal().equals(java.util.Optional.of(BlockPos.containing(open))) && !d.diagnosticStuck(),
                    "行き先が送られないか、道があるのに待っている");
            // 石で囲んだ中の行き先: 道が見つからない
            BlockPos sealed = new BlockPos(6, 3, 6);
            for (int x = 5; x <= 7; x++) for (int y = 2; y <= 4; y++) for (int z = 5; z <= 7; z++) {
                if (!(x == 6 && y == 3 && z == 6)) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
            }
            Vec3 shut = Vec3.atBottomCenterOf(h.absolutePos(sealed));
            fly.invoke(d, level, shut);
            h.assertTrue(d.diagnosticGoal().equals(java.util.Optional.of(BlockPos.containing(shut))) && d.diagnosticStuck(),
                    "道が見つからないのに待っていない");
            var tag = io.github.genichimaruo.singulo.test.harness.TestNbt.save(d);
            h.assertTrue(!tag.toString().contains("diagnostic"), "診断の値を保存した");
        } finally {
            d.discard();
        }
        h.succeed();
    }
}
