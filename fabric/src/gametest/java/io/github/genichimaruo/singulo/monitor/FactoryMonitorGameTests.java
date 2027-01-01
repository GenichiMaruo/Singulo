package io.github.genichimaruo.singulo.monitor;

import io.github.genichimaruo.singulo.api.machine.MachineReports;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.machine.MachineReport.State;
import io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity.Sample;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import team.reborn.energy.api.EnergyStorage;

public final class FactoryMonitorGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize() {
        FactoryMonitorBlock.registerStorage();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sunkenDesksDecodeAsSleepingFactoryMonitors(GameTestHelper h) throws IOException {
        var level = h.getLevel();
        var expected = new HashSet<>(Set.of(new BlockPos(27, 10, 63), new BlockPos(29, 10, 63),
                new BlockPos(33, 10, 63), new BlockPos(35, 10, 63), new BlockPos(37, 10, 84)));
        // Only the five desk entries are placed. Do not load a partial structure as a template.
        try (var in = FactoryMonitorGameTests.class.getResourceAsStream("/fixtures/sunken_reactor_antechamber.nbt")) {
            if (in == null) throw new IOException("Missing original Sunken Reactor antechamber");
            var nbt = NbtIo.readCompressed(in, NbtAccounter.create(64L << 20));
            var palette = nbt.getList("palette", Tag.TAG_COMPOUND);
            var blocks = nbt.getList("blocks", Tag.TAG_COMPOUND);
            for (int i = 0; i < blocks.size(); i++) {
                var entry = blocks.getCompound(i);
                var raw = palette.getCompound(entry.getInt("state"));
                if (!"singulo:desk_monitor".equals(raw.getString("Name"))) continue;
                var xyz = entry.getList("pos", Tag.TAG_INT);
                var original = new BlockPos(xyz.getInt(0), xyz.getInt(1), xyz.getInt(2));
                h.assertTrue(expected.remove(original) && !entry.contains("nbt"), "Unexpected desk or payload at " + original);
                var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), raw);
                h.assertTrue(state.getBlock() instanceof FactoryMonitorBlock && state.getLightEmission() == 3
                        && state.getValue(HorizontalDirectionalBlock.FACING) == Direction.SOUTH
                        && NbtUtils.writeBlockState(state).equals(raw), "Lost authored desk state");
                var pos = h.absolutePos(new BlockPos(1 + expected.size() % 3, 2, 1 + expected.size() / 3));
                level.setBlockAndUpdate(pos, state);
                var desk = (FactoryMonitorBlockEntity) level.getBlockEntity(pos);
                var data = desk.saveWithFullMetadata(level.registryAccess());
                h.assertTrue("singulo:factory_monitor".equals(data.getString("id")) && !data.contains("active")
                        && !data.contains("signal") && !data.contains("produce") && !desk.active()
                        && desk.history().isEmpty() && desk.alarm() == 0, "Structure desk must be dormant");
            }
        }
        h.assertTrue(expected.isEmpty(), "Missing authored desk positions " + expected);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void factoryDeskKeepsHistoryAndSignalsAcrossRestart(GameTestHelper h) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var pos = phase.equals("standard") ? h.absolutePos(new BlockPos(2, 2, 2)) : new BlockPos(173, -57, 169);
        level.getChunkAt(pos);
        BlockState state = BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id("desk_monitor")).orElseThrow()
                .defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH);
        // The same inputs as v0.30.1 DiagnosticsGameTests. No factory scan is simulated.
        var problem = new Sample(10, 50, 5, 100, 3, 2);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, state);
            state.getBlock().setPlacedBy(level, pos, state, h.makeMockPlayer(GameType.SURVIVAL), new ItemStack(state.getBlock()));
            var desk = (FactoryMonitorBlockEntity) level.getBlockEntity(pos);
            h.assertTrue(desk.active() && desk.history().isEmpty(), "Placement did not activate an empty history");
            for (int i = 0; i < 80; i++) desk.record(new Sample(i, 0, 0, 0, 0, 0));
            h.assertTrue(desk.history().size() == 72 && desk.history().getFirst().produce() == 8, "History overflow");
            desk.record(problem);
        }
        var desk = (FactoryMonitorBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(level.getBlockState(pos).equals(state) && desk != null && desk.active()
                && desk.history().size() == 72 && desk.history().getFirst().produce() == 9
                && desk.history().getLast().equals(problem) && desk.signal() == 6
                && state.getAnalogOutputSignal(level, pos) == 6 && level.getSignal(pos, Direction.WEST) == 15,
                "Saved desk lost its facing, ring order, alarm or comparator strength");
        var data = desk.saveWithFullMetadata(level.registryAccess());
        for (String key : new String[]{"produce", "consume", "stored", "capacity"}) {
            h.assertTrue(data.getLongArray(key).length == 72, "Missing long history " + key);
        }
        for (String key : new String[]{"stalled", "trouble"}) {
            h.assertTrue(data.getIntArray(key).length == 72, "Missing int history " + key);
        }
        var loaded = BlockEntity.loadStatic(pos, state, data, level.registryAccess());
        h.assertTrue(loaded instanceof FactoryMonitorBlockEntity other && other.history().equals(desk.history())
                && other.signal() == 6, "Factory monitor ID or NBT failed to round-trip");
        h.succeed();
    }

    // Separate batch to avoid sampling neighboring machine tests.
    @GameTest(template = "singulo:huge", batch = "thermo_monitor", timeoutTicks = 380)
    public void deskSamplesLiveThermoelectricOutputAndKeepsHistoryOnLoss(GameTestHelper h) {
        var level = h.getLevel();
        var generator = h.absolutePos(new BlockPos(5, 3, 5));
        var pos = generator.south(3);
        level.setBlockAndUpdate(generator.west(), Blocks.MAGMA_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(generator.east(), Blocks.BLUE_ICE.defaultBlockState());
        Block thermoelectric = SinguloFabric.GENERATOR;
        level.setBlockAndUpdate(generator, thermoelectric.defaultBlockState());
        var machine = level.getBlockEntity(generator);
        var state = BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id("desk_monitor")).orElseThrow().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var desk = (FactoryMonitorBlockEntity) level.getBlockEntity(pos);
        var power = EnergyStorage.SIDED.find(level, generator, Direction.NORTH);
        h.assertTrue(power != null, "Missing generator energy port");
        long start = level.getGameTime();
        long[] due = { start + 20 };
        var readings = new ArrayList<Sample>();
        h.onEachTick(() -> {
            long now = level.getGameTime();
            if (now < due[0]) {
                h.assertTrue(desk.history().equals(readings), "Unexpected sample before original cadence");
                return;
            }
            if (!desk.active()) {
                h.assertTrue(desk.history().isEmpty(), "A dormant desk recorded data");
                state.getBlock().setPlacedBy(level, pos, state, h.makeMockPlayer(GameType.SURVIVAL), new ItemStack(state.getBlock()));
                h.assertTrue(desk.active(), "Player placement did not activate the monitor");
                due[0] = now + 1;
                return;
            }
            if (readings.size() == 3) {
                h.assertTrue(desk.history().equals(readings)
                        && desk.signal() == 1 && desk.alarm() == 15, "Missing generator overwrote the last reading");
                h.succeed();
                return;
            }
            h.assertTrue(desk.history().size() == readings.size() + 1, "Missing real sample at " + now + " due " + due[0]);
            var sample = desk.history().getLast();
            readings.add(sample);
            var report = MachineReports.read(level, generator).orElseThrow();
            h.assertTrue(sample.stored() == power.getAmount() && sample.stored() > 0 && sample.capacity() == 20_000
                    && sample.consume() == 0 && sample.trouble() == 0 && sample.produce() == report.produce(),
                    "Live FE or FE/t differs from generator: " + sample + " port " + power.getAmount());
            SinguloFabric.LOGGER.info("Factory desk tick {}: {} {}", now, report.state(), sample);
            due[0] = now + 100 - Math.floorMod(pos.hashCode() + now, 7);
            if (readings.size() == 1) {
                h.assertTrue(report.state() == State.RUN && sample.produce() == 76 && desk.signal() == 0,
                        "Safe 75.7 FE/t should round to 76");
                level.setBlockAndUpdate(generator.east(), Blocks.PACKED_ICE.defaultBlockState());
            } else if (readings.size() == 2) {
                h.assertTrue(report.state() == State.WARN && sample.produce() == 75 && sample.stalled() == 1
                        && report.label().equals(Component.translatable("gui.singulo.thermo.melting", 600))
                        && state.getAnalogOutputSignal(level, pos) == 1 && level.getSignal(pos, Direction.WEST) == 15,
                        "Melting must report a warning while still generating");
                level.setBlockAndUpdate(generator.east(), Blocks.AIR.defaultBlockState());
            } else {
                h.assertTrue(report.state() == State.WARN && sample.produce() == 0 && sample.stalled() == 1
                        && report.label().equals(Component.translatable("gui.singulo.thermo.none")),
                        "Loss of cold source must be a genuine zero-rate warning");
                level.setBlockAndUpdate(generator, Blocks.AIR.defaultBlockState());
                h.assertTrue(MachineReports.source(machine) == null && MachineReports.read(level, generator).isEmpty(),
                        "Removed generator still resolves");
                due[0] += 3;
            }
        });
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 2400)
    public void machineReportsNeverFetchUnloadedChunks(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2)).east(200_000);
        h.assertTrue(!level.isLoaded(pos) && MachineReports.read(level, pos).isEmpty()
                && FactoryMonitor.sample(level, pos).isEmpty() && !level.isLoaded(pos),
                "Reading a missing machine or scanning a cold area must not load chunks");
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        if (phase.equals("standard")) {
            h.succeed();
            return;
        }
        checkSavedReadings(h, phase.equals("reopen"));
    }

    private static void checkSavedReadings(GameTestHelper h, boolean reopen) {
        var level = h.getLevel();
        // Dedicated restart fixture. Four original racks put a generator three chunks away
        // just in range, beyond the full chunks kept loaded by the desk's own ticket.
        var pos = new BlockPos(200_024, 96, 200_024);
        var target = pos.east(48);
        var home = new ChunkPos(pos);
        var remote = new ChunkPos(target);
        var running = new Sample(76, 0, 20_000, 20_000, 0, 0);
        var warning = new Sample(75, 0, 20_000, 20_000, 1, 0);
        var expected = List.of(running, warning);
        level.setChunkForced(home.x, home.z, true);
        level.getChunkAt(pos);
        if (!reopen) {
            level.setChunkForced(remote.x, remote.z, true);
            level.getChunkAt(target);
            var rack = BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id("server_rack")).orElseThrow();
            for (var side : Direction.Plane.HORIZONTAL) level.setBlockAndUpdate(pos.relative(side), rack.defaultBlockState());
            var block = BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id("desk_monitor")).orElseThrow();
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            level.setBlockAndUpdate(target.west(), Blocks.MAGMA_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(target.east(), Blocks.BLUE_ICE.defaultBlockState());
            Block generator = SinguloFabric.GENERATOR;
            level.setBlockAndUpdate(target, generator.defaultBlockState());
        }
        var desk = (FactoryMonitorBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(desk != null && desk.active() == reopen && desk.history().equals(reopen ? expected : List.of()),
                "Unexpected initial or reopened real telemetry");
        boolean[] released = {reopen};
        long[] unloadedAt = {-1};
        h.onEachTick(() -> {
            try {
                h.assertTrue(h.getTick() < 2380, "Timed out waiting for real generation or chunk unload");
                if (!released[0]) {
                    if (!desk.active()) {
                        // Wait for the real FE buffer to fill so persisted amounts are deterministic.
                        var report = MachineReports.read(level, target).orElseThrow();
                        if (report.energy() < 20_000) return;
                        var state = level.getBlockState(pos);
                        state.getBlock().setPlacedBy(level, pos, state, h.makeMockPlayer(GameType.SURVIVAL),
                                new ItemStack(state.getBlock()));
                    } else if (desk.history().size() == 1) {
                        h.assertTrue(desk.history().getFirst().equals(running), "Full generator must retain its rate");
                        if (level.getBlockState(target.east()).is(Blocks.BLUE_ICE)) {
                            level.setBlockAndUpdate(target.east(), Blocks.PACKED_ICE.defaultBlockState());
                        }
                    } else if (desk.history().size() >= 2) {
                        h.assertTrue(desk.history().equals(expected) && level.isLoaded(target)
                                && MachineReports.read(level, target).orElseThrow().state() == State.WARN,
                                "Expected two actual readings before unloading the generator");
                        level.setChunkForced(remote.x, remote.z, false);
                        released[0] = true;
                    }
                    return;
                }
                boolean cold = !level.isLoaded(target) && level.getChunkSource().getChunkNow(remote.x, remote.z) == null;
                if (unloadedAt[0] < 0) {
                    if (!cold && !reopen) return;
                    h.assertTrue(cold, "Reopening the desk loaded the generator");
                    if (!level.shouldTickBlocksAt(home.toLong())) return;
                    unloadedAt[0] = level.getGameTime();
                }
                h.assertTrue(cold && level.shouldTickBlocksAt(home.toLong())
                        && MachineReports.read(level, target).isEmpty() && !level.isLoaded(target)
                        && desk.active() && desk.history().equals(expected) && desk.signal() == 1 && desk.alarm() == 15,
                        "Unloaded generator was fetched or changed active desk history");
                long elapsed = level.getGameTime() - unloadedAt[0];
                if (elapsed > FactoryMonitorBlockEntity.SAMPLE_TICKS) {
                    SinguloFabric.LOGGER.info("Factory desk reopen={} generator unloaded for {} ticks: {}",
                            reopen, elapsed, desk.history());
                    level.setChunkForced(home.x, home.z, false);
                    h.succeed();
                }
            } catch (RuntimeException | AssertionError failure) {
                if (!released[0]) level.setChunkForced(remote.x, remote.z, false);
                level.setChunkForced(home.x, home.z, false);
                throw failure;
            }
        });
    }
}
