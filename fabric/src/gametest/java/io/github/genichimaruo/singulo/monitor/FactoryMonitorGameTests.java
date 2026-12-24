package io.github.genichimaruo.singulo.monitor;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity.Sample;
import java.io.IOException;
import java.util.HashSet;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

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
}
