package io.github.genichimaruo.singulo.sky;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class ArtificialSkyPowerGameTests implements FabricGameTest, net.fabricmc.api.ModInitializer {
    @Override public void onInitialize() { ArtificialSkyBlocks.registerIsolated(); }
    @GameTest(template = EMPTY_STRUCTURE)
    public void actualCeilingPanelProjectsSkyAndClearsOnChange(GameTestHelper h) {
        var ceiling = new BlockPos(2, 4, 2);
        var under = ceiling.below();
        var level = h.getLevel();
        var unpowered = ArtificialSkyBlocks.panel.defaultBlockState();
        var dawn = unpowered.setValue(ArtificialSkyBlocks.LIT, true);
        h.setBlock(ceiling, dawn);
        var absolute = h.absolutePos(under);
        h.assertTrue(RayleighSky.sample(level, absolute).sky() == 15
                        && RayleighSky.light(level, absolute) > 0
                        && level.getLightEngine().getRawBrightness(absolute, 15) > 0,
                "Powered original ceiling ID did not project sky through the engine");
        h.setBlock(under, Blocks.OBSIDIAN);
        h.assertTrue(level.getBlockState(absolute).is(Blocks.OBSIDIAN)
                        && level.getBlockState(absolute).getLightBlock(level, absolute) > 0,
                "Opaque fixture was not installed");
        h.assertTrue(RayleighSky.sample(level, absolute).sky() == 0,
                "Opaque block failed to invalidate the projected field");
        h.setBlock(under, Blocks.AIR);
        h.assertTrue(RayleighSky.sample(level, absolute).sky() == 15,
                "Removing the blocker did not restore projected sky");
        h.setBlock(ceiling, dawn.setValue(ArtificialSkyBlocks.FACING, Direction.NORTH));
        h.assertTrue(RayleighSky.sample(level, absolute).sky() == 0, "Wall panel projected through the floor");
        h.setBlock(ceiling, dawn);
        h.setBlock(ceiling, unpowered);
        h.assertTrue(RayleighSky.sample(level, absolute).sky() == 0, "Unpowered panel left stale sunlight");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void skyCableAndCeilingCornerPayOnlyWholePanels(GameTestHelper h) {
        var graph = new TestArea();
        var source = new BlockPos(8, 32, 0);
        var cable = source.east();
        var ceiling = cable.east();
        var wall = ceiling.below().east();
        graph.states.put(source, Blocks.IRON_BLOCK.defaultBlockState());
        graph.states.put(cable, Blocks.COPPER_BLOCK.defaultBlockState());
        graph.states.put(ceiling, panel(Direction.DOWN));
        graph.states.put(wall, panel(Direction.WEST));
        graph.states.put(ceiling.below().north(), panel(Direction.NORTH)); // Wrong orientation for inner corner.
        var connected = ArtificialSkyPower.discover(graph, source);
        h.assertTrue(connected.complete() && connected.panels().equals(java.util.List.of(ceiling, wall)),
                "Cable/corner order or wrong-facing neighbor");
        h.assertTrue(ArtificialSkyPower.tick(graph, connected, java.util.List.of(), 39) == 20
                && graph.powered.getOrDefault(ceiling, false) && !graph.powered.getOrDefault(wall, false),
                "A fractional second panel was lit");
        h.assertTrue(ArtificialSkyPower.tick(graph, connected, connected.panels(), 40) == 40
                && graph.powered.getOrDefault(wall, false),
                "Two whole panel costs do not light both faces");
        graph.states.remove(cable);
        var detached = ArtificialSkyPower.discover(graph, source);
        h.assertTrue(detached.panels().isEmpty() && ArtificialSkyPower.tick(graph, detached, connected.panels(), 40) == 0
                && !graph.powered.getOrDefault(ceiling, false) && !graph.powered.getOrDefault(wall, false),
                "Unavailable cable was crossed or disconnected panels stayed lit");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void realSkyReceiverClearsUnfundedPanelsAfterReload(GameTestHelper h) {
        var receiver = new BlockPos(0, 1, 0);
        var cable = receiver.east();
        var ceiling = cable.east();
        var wall = ceiling.below().east();
        var level = h.getLevel();
        h.setBlock(receiver, ArtificialSkyBlocks.receiver);
        h.setBlock(cable, ArtificialSkyBlocks.cable);
        h.setBlock(ceiling, ArtificialSkyBlocks.panel.defaultBlockState().setValue(ArtificialSkyBlocks.FACING, Direction.DOWN));
        h.setBlock(wall, ArtificialSkyBlocks.panel.defaultBlockState().setValue(ArtificialSkyBlocks.FACING, Direction.WEST)
                .setValue(ArtificialSkyBlocks.SKY, ArtificialSkyBlocks.Sky.SUNSET));
        var box = (ArtificialSkyBlocks.Receiver) h.getBlockEntity(receiver);
        var side = team.reborn.energy.api.EnergyStorage.SIDED.find(level, h.absolutePos(receiver), Direction.NORTH);
        h.assertTrue(side != null, "Live receiver FE capability missing");
        h.runAfterDelay(4, () -> {
            try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
                h.assertTrue(side.insert(50, tx) == 40 && side.extract(40, tx) == 0, "Receiver accepted beyond group demand or supplied FE");
                tx.commit();
            }
            box.distribute(level);
            h.assertTrue(box.spentLastTick() == 40 && side.getAmount() == 0
                    && h.getBlockState(ceiling).getValue(ArtificialSkyBlocks.LIT)
                    && h.getBlockState(wall).getValue(ArtificialSkyBlocks.LIT)
                    && h.getBlockState(wall).getLightEmission() == 11,
                    "Live receiver failed to power both panels for their original cost");
            var tag = box.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(!tag.contains("SkyPendingFe"), "Receiver persisted already spent energy");
            box.loadWithComponents(tag, level.registryAccess());
            var tile = (ArtificialSkyBlocks.Panel) h.getBlockEntity(wall);
            tile.loadWithComponents(tile.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            tile.expire(level, h.absolutePos(wall), h.getBlockState(wall));
            h.assertTrue(!h.getBlockState(wall).getValue(ArtificialSkyBlocks.LIT)
                    && h.getBlockState(wall).getValue(ArtificialSkyBlocks.SKY) == ArtificialSkyBlocks.Sky.SUNSET
                    && h.getBlockState(wall).getValue(ArtificialSkyBlocks.FACING) == Direction.WEST,
                    "Restored panel retained free light or lost its sky/facing");
            h.setBlock(cable, Blocks.AIR);
            box.distribute(level);
            h.assertTrue(box.spentLastTick() == 0 && side.getAmount() == 0, "Broken graph consumed energy");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void realSkyReceiverRetainsPartialAndDetachedCredit(GameTestHelper h) {
        var receiver = new BlockPos(0, 1, 0);
        var cable = receiver.east();
        var ceiling = cable.east();
        var level = h.getLevel();
        h.setBlock(receiver, ArtificialSkyBlocks.receiver);
        h.setBlock(cable, ArtificialSkyBlocks.cable);
        h.setBlock(ceiling, ArtificialSkyBlocks.panel);
        var box = (ArtificialSkyBlocks.Receiver) h.getBlockEntity(receiver);
        var side = team.reborn.energy.api.EnergyStorage.SIDED.find(level, h.absolutePos(receiver), Direction.NORTH);
        h.assertTrue(side != null, "Live receiver FE capability missing");
        h.runAfterDelay(4, () -> {
            fund(h, side, 19);
            box.distribute(level);
            h.assertTrue(box.spentLastTick() == 0 && side.getAmount() == 19
                    && !h.getBlockState(ceiling).getValue(ArtificialSkyBlocks.LIT), "Partial credit was spent, lost, or lit a panel");
            fund(h, side, 1);
            box.distribute(level);
            h.assertTrue(box.spentLastTick() == 20 && side.getAmount() == 0
                    && h.getBlockState(ceiling).getValue(ArtificialSkyBlocks.LIT), "Nineteen plus one did not pay exactly one panel");

            fund(h, side, 20);
            h.setBlock(cable, Blocks.AIR);
            box.distribute(level);
            h.assertTrue(box.spentLastTick() == 0 && side.getAmount() == 20, "Cut cable consumed already accepted credit");
            var saved = box.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(saved.getLong("SkyPendingFe") == 20, "Pending credit missing from save");
            box.loadWithComponents(saved, level.registryAccess());
            box.distribute(level);
            h.assertTrue(box.spentLastTick() == 0 && side.getAmount() == 20, "Reload changed pending credit while disconnected");

            h.setBlock(cable, ArtificialSkyBlocks.cable);
            box.distribute(level);
            h.assertTrue(box.spentLastTick() == 20 && side.getAmount() == 0
                    && h.getBlockState(ceiling).getValue(ArtificialSkyBlocks.LIT), "Restored path could not consume saved credit once");
            box.distribute(level);
            h.assertTrue(box.spentLastTick() == 0 && side.getAmount() == 0, "Restored credit was spent twice");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void realSkySurfaceRespectsSharedFacesAndDeniedLinks(GameTestHelper h) {
        var first = new BlockPos(0, 1, 0);
        var sameFace = first.south();
        var corner = sameFace.below().east();
        var cable = corner.south();
        var other = cable.east();
        var blocked = first.above();
        var receiver = first.east();
        var isolated = receiver.east();
        var dawn = ArtificialSkyBlocks.panel.defaultBlockState();
        var night = ArtificialSkyBlocks.Sky.NIGHT;
        var sunset = ArtificialSkyBlocks.Sky.SUNSET;
        h.setBlock(first, dawn);
        h.setBlock(sameFace, dawn);
        h.setBlock(corner, dawn.setValue(ArtificialSkyBlocks.FACING, Direction.WEST));
        h.setBlock(cable, ArtificialSkyBlocks.cable);
        h.setBlock(other, dawn.setValue(ArtificialSkyBlocks.SKY, sunset));
        h.setBlock(blocked, dawn);
        h.setBlock(receiver, ArtificialSkyBlocks.receiver);
        h.setBlock(isolated, dawn);
        var level = h.getLevel();
        var start = h.absolutePos(first);
        var link = h.absolutePos(cable);
        h.assertTrue(!ArtificialSkySurface.change(level, start, p -> true, night, 2)
                && h.getBlockState(first).getValue(ArtificialSkyBlocks.SKY) == ArtificialSkyBlocks.Sky.DAWN
                && h.getBlockState(sameFace).getValue(ArtificialSkyBlocks.SKY) == ArtificialSkyBlocks.Sky.DAWN,
                "Over-budget change modified part of the surface");
        h.assertTrue(ArtificialSkySurface.change(level, start, p -> !p.equals(link), night, 20),
                "Could not change the connected surface before a denied cable");
        h.assertTrue(h.getBlockState(first).getValue(ArtificialSkyBlocks.SKY) == night
                && h.getBlockState(sameFace).getValue(ArtificialSkyBlocks.SKY) == night
                && h.getBlockState(corner).getValue(ArtificialSkyBlocks.SKY) == night
                && h.getBlockState(other).getValue(ArtificialSkyBlocks.SKY) == sunset
                && h.getBlockState(blocked).getValue(ArtificialSkyBlocks.SKY) == ArtificialSkyBlocks.Sky.DAWN
                && h.getBlockState(isolated).getValue(ArtificialSkyBlocks.SKY) == ArtificialSkyBlocks.Sky.DAWN,
                "Wrong projection geometry or changed across a denied cable or power receiver");
        h.assertTrue(ArtificialSkySurface.change(level, link, p -> true, null, 20),
                "Joined cable did not inherit an existing connected panel");
        h.assertTrue(h.getBlockState(other).getValue(ArtificialSkyBlocks.SKY) == night
                && h.getBlockState(corner).getValue(ArtificialSkyBlocks.FACING) == Direction.WEST
                && !h.getBlockState(other).getValue(ArtificialSkyBlocks.LIT),
                "Cable failed to unify skies, changed orientation, or granted power");
        h.succeed();
    }

    private static void fund(GameTestHelper h, team.reborn.energy.api.EnergyStorage side, long amount) {
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            h.assertTrue(side.insert(amount, tx) == amount, "FE transfer rejected accepted capacity");
            tx.commit();
        }
    }

    private static BlockState panel(Direction face) {
        return Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, face);
    }

    private static final class TestArea implements ArtificialSkyPower.Area {
        final Map<BlockPos, BlockState> states = new HashMap<>();
        final Map<BlockPos, Boolean> powered = new HashMap<>();

        @Override public BlockState loaded(BlockPos pos) { return states.get(pos); }
        @Override public ArtificialSkyPower.Kind kind(BlockState state) {
            if (state.is(Blocks.IRON_BLOCK)) return ArtificialSkyPower.Kind.RECEIVER;
            if (state.is(Blocks.COPPER_BLOCK)) return ArtificialSkyPower.Kind.CABLE;
            if (state.is(Blocks.DISPENSER)) return ArtificialSkyPower.Kind.PANEL;
            return ArtificialSkyPower.Kind.NONE;
        }
        @Override public void powered(BlockPos pos, boolean on) {
            if (states.containsKey(pos) && kind(states.get(pos)) == ArtificialSkyPower.Kind.PANEL) powered.put(pos, on);
        }
    }
}
