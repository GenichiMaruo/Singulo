package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.android.program.Values;
import io.github.genichimaruo.singulo.control.FactoryControllerBlockEntity;
import io.github.genichimaruo.singulo.drone.DroneStationBlockEntity;
import io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.monitor.FactoryMonitor;
import io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity;
import io.github.genichimaruo.singulo.monitor.FactoryPower;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/**
 * 工場モニター（0.21.0）: そばのサーバーラックで範囲が広がり、止まっている装置とドローンの困りごとを数え、まとめは送っても変わらない。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class FactoryMonitorGameTests {
    private static final BlockPos MONITOR = new BlockPos(1, 1, 1);

    @GameTest(template = "empty")
    public static void monitorSendsNearestStationsAndCountsAllTheirEnergy(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos monitor = new BlockPos(0, 1, 0);
        h.setBlock(monitor, SinguloBlocks.DESK_MONITOR.get());
        BlockPos at = h.absolutePos(monitor);
        var before = FactoryMonitor.scan(level, at);
        var sites = new java.util.ArrayList<BlockPos>();
        for (int i = 0; i < 256; i++) {
            sites.add(new BlockPos(1 + i % 7, 1 + i / 49, i / 7 % 7));
        }
        BlockPos farthest = new BlockPos(7, 7, 7);
        sites.add(farthest);
        try {
            for (BlockPos pos : sites) {
                h.setBlock(pos, SinguloBlocks.DRONE_STATION.get());
                DroneStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos);
                station.energy().setEnergy(100_000);
            }
            var snapshot = FactoryMonitor.scan(level, at);
            var buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
            try {
                FactoryMonitor.Snapshot.CODEC.encode(buf, snapshot);
                var received = FactoryMonitor.Snapshot.CODEC.decode(buf);
                h.assertTrue(received.stored() - before.stored() == 100_000L * sites.size()
                                && received.capacity() - before.capacity() == (long) DroneStationBlockEntity.CAPACITY * sites.size(),
                        "Station energy or capacity missing from the totals");
                h.assertTrue(received.droneTotals().stations() - before.droneTotals().stations() == sites.size()
                                && received.droneTotals().trouble() - before.droneTotals().trouble() == sites.size(),
                        "Station or trouble totals were truncated");
                h.assertTrue(received.drones().size() == FactoryMonitor.MAX_DRONE_DETAILS
                                && received.drones().stream().noneMatch(d -> d.pos().equals(h.absolutePos(farthest)))
                                && received.drones().stream().anyMatch(d -> d.pos().equals(h.absolutePos(sites.getFirst()))),
                        "Monitor did not keep the nearest stations");
            } finally {
                buf.release();
            }
        } finally {
            for (BlockPos pos : sites) h.setBlock(pos, Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = "large", timeoutTicks = 160)
    public static void monitorTracksBrokenAndRepairedGenesisEngine(GameTestHelper h) {
        BlockPos corePos = new BlockPos(4, 1, 4);
        TestBuild.build(h, Blueprints.Kind.GENESIS_ENGINE, corePos, Direction.NORTH, 7);
        h.setBlock(MONITOR, SinguloBlocks.DESK_MONITOR.get());
        GenesisCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, corePos);
        var player = TestScope.player(h);
        BlockPos pylon = corePos.offset(GenesisCoreBlockEntity.PYLONS[0]);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(core.formed(), "Genesis Engine has not formed"))
                .thenExecute(() -> {
                    h.assertTrue(core.useItem(player, new ItemStack(GenesisCoreBlockEntity.primordialSeed())), "Could not kindle engine");
                    h.setBlock(pylon, Blocks.AIR);
                })
                .thenWaitUntil(() -> h.assertFalse(core.formed(), "Engine still formed after removing a pylon"))
                .thenExecute(() -> {
                    var snapshot = FactoryMonitor.scan(h.getLevel(), h.absolutePos(MONITOR));
                    h.assertTrue(snapshot.stalled().stream().anyMatch(e -> e.pos().equals(core.getBlockPos())
                            && e.state() == MachineReport.State.BROKEN), "Interrupted engine missing from monitor");
                    h.setBlock(pylon, SinguloBlocks.SIMPLE.get("genesis_pylon").get());
                })
                .thenWaitUntil(() -> h.assertTrue(core.formed(), "Engine did not reform"))
                .thenExecute(() -> {
                    h.assertTrue(core.stage() == GenesisCoreBlockEntity.KINDLING && core.report().state() == MachineReport.State.RUN,
                            "Repair did not resume kindling");
                    var snapshot = FactoryMonitor.scan(h.getLevel(), h.absolutePos(MONITOR));
                    h.assertFalse(snapshot.stalled().stream().anyMatch(e -> e.pos().equals(core.getBlockPos())),
                            "Repaired engine still listed as stalled");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void monitorListsStalledMachinesAndDrones(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(MONITOR, SinguloBlocks.DESK_MONITOR.get());
        h.setBlock(MONITOR.east(), SinguloBlocks.SERVER_RACK.get());
        h.setBlock(MONITOR.east(2), SinguloBlocks.SERVER_RACK.get());
        BlockPos kilnAt = new BlockPos(5, 1, 5);
        h.setBlock(kilnAt, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        MachineBlockEntity kiln = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, kilnAt);
        kiln.items().setStackInSlot(MachineType.KILN.recipeSlot(0), new ItemStack(Items.DIRT));
        BlockPos stationAt = new BlockPos(5, 1, 1);
        h.setBlock(stationAt, SinguloBlocks.DRONE_STATION.get());
        // 専用の画面を持つ大型マルチブロック（ペンローズ炉・ジェット鍛造炉・創世炉）も数える。組みかけなら未形成
        BlockPos[] big = {new BlockPos(1, 1, 5), new BlockPos(3, 1, 5), new BlockPos(1, 1, 3)};
        h.setBlock(big[0], SinguloBlocks.CORE_CONTROLLER.get());
        h.setBlock(big[1], SinguloBlocks.JET_FORGE_CORE.get());
        h.setBlock(big[2], SinguloBlocks.GENESIS_CORE.get());
        h.succeedWhen(() -> {
            FactoryMonitor.Snapshot s = FactoryMonitor.scan(level, h.absolutePos(MONITOR));
            for (BlockPos b : big) {
                h.assertTrue(s.stalled().stream().anyMatch(e -> e.pos().equals(h.absolutePos(b)) && e.state() == MachineReport.State.BROKEN),
                        "An unformed " + h.getBlockState(b).getBlock() + " is not listed: " + s.stalled());
            }
            h.assertTrue(s.racks() == 2 && s.range() == FactoryMonitor.BASE_RANGE + 2 * FactoryMonitor.RACK_RANGE,
                    "Racks do not widen the range: " + s.racks() + " / " + s.range());
            h.assertTrue(s.machines() >= 1 && s.capacity() > 0, "The kiln is not counted");
            h.assertTrue(s.stalled().stream().anyMatch(e -> e.pos().equals(h.absolutePos(kilnAt)) && e.state() == MachineReport.State.WARN),
                    "The kiln with dirt is not listed as stalled: " + s.stalled());
            // 隣のテストの場所も範囲に入ることがあるので、自分のステーションを探す
            h.assertTrue(s.drones().stream().anyMatch(d -> d.pos().equals(h.absolutePos(stationAt)) && d.trouble() >= 1
                    && !d.problem().getString().isEmpty()), "A station without memory is not in trouble: " + s.drones());
            // 送っても同じ
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
            FactoryMonitor.Snapshot.CODEC.encode(buf, s);
            FactoryMonitor.Snapshot back = FactoryMonitor.Snapshot.CODEC.decode(buf);
            h.assertTrue(back.range() == s.range() && back.stalled().size() == s.stalled().size()
                    && back.stalled().get(0).reason().getString().equals(s.stalled().get(0).reason().getString())
                    && back.drones().size() == s.drones().size() && back.produce() == s.produce(), "The snapshot changes when sent");
        });
    }

    private static final class HugeBuffer extends net.minecraft.world.level.block.entity.ChestBlockEntity implements MachineReport.Source {
        HugeBuffer(BlockPos p) {
            super(p, Blocks.CHEST.defaultBlockState());
        }

        @Override
        public MachineReport report() {
            return MachineReport.simple(MachineReport.State.IDLE, net.minecraft.network.chat.Component.empty(),
                    Long.MAX_VALUE / 2 + 1, Long.MAX_VALUE);
        }
    }

    @GameTest(template = "empty")
    public static void largeBuffersKeepTheirChargeRatioAndNeverWrap(GameTestHelper h) {
        var at = new BlockPos(3, 2, 3);
        var level = h.getLevel();
        var center = h.absolutePos(at);
        var sites = List.of(at.west(), at.east());
        try {
            for (var p : sites) {
                h.setBlock(p, Blocks.CHEST);
                level.setBlockEntity(new HugeBuffer(h.absolutePos(p)));
            }
            var controller = new FactoryControllerBlockEntity(center,
                    SinguloBlocks.FACTORY_CONTROLLER.get().defaultBlockState());
            controller.setLevel(level);
            var power = ((Values.Info) controller.call("power", List.of())).fields();
            h.assertTrue(Long.valueOf(50).equals(power.get("percent")) && Long.valueOf(Long.MAX_VALUE).equals(power.get("capacity"))
                    && Long.valueOf(Long.MAX_VALUE).equals(power.get("stored")), "複数の大容量設備の充電率か合計が変わった " + power);
            var result = FactoryMonitor.scan(level, center);
            h.assertTrue(result.stored() == Long.MAX_VALUE && result.capacity() == Long.MAX_VALUE,
                    "大容量設備が複数あると蓄電量の合計が一周した " + result.stored() + "/" + result.capacity());
        } finally {
            for (var p : sites) h.setBlock(p, Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void largeChargeDoesNotTriggerASpuriousShortage(GameTestHelper h) {
        long capacity = Long.MAX_VALUE;
        for (long stored : new long[] {capacity / 10, capacity / 10 + 1, capacity / 2, capacity}) {
            var sample = new FactoryMonitorBlockEntity.Sample(1, 2, stored, capacity, 0, 0);
            h.assertTrue(sample.shortage() == (stored == capacity / 10), "1割を切ったかの判定が逆転した " + stored);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void capacityRoundingUsesWholeFeEvenAtTheLimit(GameTestHelper h) {
        for (long size : new long[] {1, 3, 50, 200, 999, 1_000_000_000L, Long.MAX_VALUE - 7, Long.MAX_VALUE}) {
            var exact = java.math.BigInteger.valueOf(size);
            for (int step = 1; step < 200; step += 2) {
                long threshold = exact.multiply(java.math.BigInteger.valueOf(step)).divide(java.math.BigInteger.valueOf(200)).longValue();
                for (long amount = threshold; amount <= Math.min(size, threshold + 1); amount++) {
                    var totals = new FactoryPower();
                    long percent = java.math.BigDecimal.valueOf(amount).movePointRight(2)
                            .divide(java.math.BigDecimal.valueOf(size), 0, java.math.RoundingMode.HALF_UP).longValueExact();
                    for (int count = 1; count <= 3; count++) {
                        totals.add(amount, size);
                        h.assertTrue(totals.percent() == percent, "充電率の丸めが違う " + count + "台 " + amount + "/" + size);
                    }
                }
            }
        }
        h.succeed();
    }
}
