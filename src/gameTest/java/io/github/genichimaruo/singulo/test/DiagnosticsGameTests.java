package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.monitor.FactoryMonitor;
import io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 工場モニターの記録と異常の信号（0.26.0）: 眠っているモニター・輪の記録・信号とコンパレーター・保存・
 * まとめの送り方。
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
        FactoryMonitorBlockEntity be = h.getBlockEntity(at);
        h.runAtTickTime(10, () -> {
            h.assertTrue(!be.active() && be.history().isEmpty() && be.signal() == 0, "眠っているモニターが記録した");
            be.activate();
        });
        h.succeedWhen(() -> h.assertTrue(be.active() && !be.history().isEmpty(), "使ったモニターが記録しない"));
    }

    /** 輪の記録は72回まで（古いものから捨てる）。困りごとの数がコンパレーターに、困りごとがあれば15の信号が隣のランプへ。保存しても残る。 */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void monitorKeepsRingAndSignalsProblems(GameTestHelper h) {
        BlockPos at = new BlockPos(2, 1, 2);
        h.setBlock(at, SinguloBlocks.DESK_MONITOR.get());
        BlockPos lamp = at.east();
        h.setBlock(lamp, Blocks.REDSTONE_LAMP);
        FactoryMonitorBlockEntity be = h.getBlockEntity(at);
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
        h.assertTrue(level.getBlockState(abs).getAnalogOutputSignal(level, abs) == 6, "コンパレーターの強さが違う");
        h.assertTrue(level.getSignal(abs, Direction.WEST) == 15, "隣へ信号が届かない");
        be.record(snapshot(abs, 10, 50, 50, 100, 20, 0));
        h.assertTrue(be.signal() == 15 && !be.history().getLast().shortage(), "15より多い困りごとか、蓄電の多い電力不足が違う");
        var tag = be.saveWithoutMetadata(level.registryAccess());
        var fresh = new FactoryMonitorBlockEntity(abs, level.getBlockState(abs));
        fresh.loadWithComponents(tag, level.registryAccess());
        h.assertTrue(fresh.active() && fresh.signal() == 15 && fresh.history().equals(be.history()), "保存で記録か信号が変わった");
        var dormant = new FactoryMonitorBlockEntity(abs, level.getBlockState(abs));
        dormant.loadWithComponents(new FactoryMonitorBlockEntity(abs, level.getBlockState(abs)).saveWithoutMetadata(level.registryAccess()),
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
}
