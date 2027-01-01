package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

public final class CableGameTests implements FabricGameTest {
    private static final BlockPos INLET = new BlockPos(2, 2, 2);
    // The first and second cables sit in different X chunks in the disposable restart world.
    private static final BlockPos RESTART_INLET = new BlockPos(31, -57, 36);

    private static EnergyStorage port(GameTestHelper h, BlockPos local, Direction side) {
        return EnergyStorage.SIDED.find(h.getLevel(), h.absolutePos(local), side);
    }

    private static void seedEnergy(GameTestHelper h, BlockPos local, int energy) {
        var level = h.getLevel();
        BlockEntity be = level.getBlockEntity(h.absolutePos(local));
        var nbt = new CompoundTag();
        nbt.putInt("energy", energy);
        be.loadWithComponents(nbt, level.registryAccess());
        be.setChanged();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void generationThroughCablesAndCellReachesConsumer(GameTestHelper h) {
        var generator = INLET.west();
        var cell = INLET.east(2);
        var consumer = cell.north();
        h.setBlock(generator, SinguloFabric.GENERATOR);
        h.setBlock(generator.north(), Blocks.MAGMA_BLOCK);
        h.setBlock(generator.south(), Blocks.BLUE_ICE);
        h.setBlock(INLET, SinguloFabric.COPPER_WIRE);
        h.setBlock(INLET.east(), SinguloFabric.SUPERCONDUCTING_CABLE);
        h.setBlock(cell, SinguloFabric.SMES_CELL);
        h.setBlock(consumer, SinguloFabric.SMES_CELL);
        h.runAfterDelay(23, () -> {
            long delivered = port(h, consumer, Direction.SOUTH).getAmount();
            h.assertTrue(delivered > 1_400 && delivered < 1_850, "Consumer must receive generated FE through cable and SMES, got " + delivered);
            var state = h.getLevel().getBlockState(h.absolutePos(INLET));
            h.assertTrue(state.getValue(CableBlock.CONNECTIONS.get(Direction.WEST)), "Missing visible source connection");
            h.assertTrue(state.getValue(CableBlock.CONNECTIONS.get(Direction.EAST)), "Missing mixed-tier connection");
            h.assertTrue(state.getValue(CableBlock.STRAIGHT) == io.github.genichimaruo.singulo.cable.CableProfile.Straight.X,
                    "Straight cable uses the wrong profile");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void routeCapacityAndLossRollBackWithOuterTransaction(GameTestHelper h) {
        var next = INLET.east();
        var sink = INLET.east(2);
        h.setBlock(INLET, SinguloFabric.COPPER_WIRE);
        h.setBlock(next, SinguloFabric.COPPER_WIRE);
        h.setBlock(sink, SinguloFabric.SMES_CELL);
        var wire = port(h, INLET, Direction.WEST);
        var receiver = port(h, sink, Direction.WEST);
        try (var outer = Transaction.openOuter()) {
            try (var nested = outer.openNested()) {
                h.assertTrue(wire.insert(7_000, nested) == 2_000, "Two copper cables must have a 2,000 FE budget");
                nested.commit();
            }
            h.assertTrue(receiver.getAmount() == 1_998, "Two copper cables must deliver 1,998 FE (the original excludes the ingress node)");
        }
        h.assertTrue(receiver.getAmount() == 0, "Aborted outer transaction credited the destination");
        try (var commit = Transaction.openOuter()) {
            h.assertTrue(wire.insert(7_000, commit) == 2_000, "Aborted transaction consumed network capacity");
            h.assertTrue(wire.insert(1_000, commit) == 0, "The same cable budget was used twice in one tick");
            commit.commit();
        }
        h.assertTrue(receiver.getAmount() == 1_998, "Committed cable transfer lost or created FE");
        h.runAfterDelay(2, () -> {
            h.setBlock(next, Blocks.AIR);
            try (var broken = Transaction.openOuter()) {
                h.assertTrue(wire.insert(7_000, broken) == 0, "A cut cable still routes through its old graph");
                broken.commit();
            }
            h.assertTrue(receiver.getAmount() == 1_998, "Cutting the cable changed stored energy");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void branchedPathsShareBottleneckAndKeepNearestReceiverFirst(GameTestHelper h) {
        var branch = INLET.east();
        var near = INLET.south();
        var far = branch.south();
        h.setBlock(INLET, SinguloFabric.COPPER_WIRE);
        h.setBlock(branch, SinguloFabric.COPPER_WIRE);
        h.setBlock(near, SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.SOUTH));
        h.setBlock(far, SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.SOUTH));
        seedEnergy(h, near, SmesStorage.CELL_CAPACITY - 400);
        var wire = port(h, INLET, Direction.WEST);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(wire.insert(3_000, tx) == 2_000, "Both branches must share the 2,000 FE entry limit");
            tx.commit();
        }
        h.assertTrue(port(h, near, Direction.NORTH).getAmount() == SmesStorage.CELL_CAPACITY,
                "Near receiver did not get its first 400 FE");
        h.assertTrue(port(h, far, Direction.NORTH).getAmount() == 1_598,
                "Far receiver should only get its share after the common bottleneck/loss");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void nearestSupplierWinsAndCanBeRolledBack(GameTestHelper h) {
        var farSource = INLET.west();
        var nearSource = INLET.east(3);
        var sink = INLET.east(2).south();
        h.setBlock(farSource, SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.EAST));
        h.setBlock(INLET, SinguloFabric.TOPOLOGICAL_WIRE);
        h.setBlock(INLET.east(), SinguloFabric.TOPOLOGICAL_WIRE);
        h.setBlock(INLET.east(2), SinguloFabric.TOPOLOGICAL_WIRE);
        h.setBlock(nearSource, SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.WEST));
        h.setBlock(sink, SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.SOUTH));
        seedEnergy(h, farSource, 100_000);
        seedEnergy(h, nearSource, 100_000);
        seedEnergy(h, sink, SmesStorage.CELL_CAPACITY - 60_000);
        var source = port(h, nearSource, Direction.WEST);
        var wire = port(h, INLET, Direction.WEST);
        var receiver = port(h, sink, Direction.NORTH);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(wire.insert(7_000, tx) == 0, "Far caller should not debit itself when a nearer supplier fills the target");
            h.assertTrue(source.getAmount() == 40_000, "Nearest supplier must supply the 60,000 FE demand");
        }
        h.assertTrue(source.getAmount() == 100_000, "Rollback did not restore the alternate source");
        h.assertTrue(receiver.getAmount() == SmesStorage.CELL_CAPACITY - 60_000, "Rollback did not restore the receiver");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(wire.insert(7_000, tx) == 0, "Nearer supplier must still win on the committed transfer");
            tx.commit();
        }
        h.assertTrue(source.getAmount() == 40_000, "Nearest supplier was not debited exactly once");
        h.assertTrue(port(h, farSource, Direction.EAST).getAmount() == 100_000, "Far source lost energy");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void losslessHorizonBusPreservesLargeAmountsAndCompressesRuns(GameTestHelper h) {
        var sink = INLET.east(4);
        for (int i=0; i<4; i++) h.setBlock(INLET.east(i), SinguloFabric.HORIZON_BUS);
        h.setBlock(sink, Blocks.IRON_BLOCK);
        var level = h.getLevel();
        var location = h.absolutePos(sink);
        // Register a test-only FE endpoint on a vanilla block, constrained to this exact
        // position and reset after the synchronous test so other worlds keep stock behavior.
        largeEndpoint = location;
        largeSink.amount = 0;
        try {
            var wire = port(h, INLET, Direction.WEST);
            long exact = (1L << 53) + 37;
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(wire.insert(exact, tx) == exact, "Lossless transport rounded or capped a large long");
                tx.commit();
            }
            h.assertTrue(largeSink.getAmount() == exact, "Sink did not receive the exact long");
            BlockEntity tile = level.getBlockEntity(h.absolutePos(INLET));
            var graph = ((CableBlockEntity) tile).network();
            h.assertTrue(graph.junctionCount() == 2 && graph.segmentCount() == 1,
                    "Four wires should be stored as one segment");
            h.succeed();
        } finally {
            largeEndpoint = null;
        }
    }

    private static BlockPos largeEndpoint;
    private static final SimpleEnergyStorage largeSink = new SimpleEnergyStorage(Long.MAX_VALUE,Long.MAX_VALUE,0);

    static {
        EnergyStorage.SIDED.registerForBlocks((world,pos,state,be,side) ->
                pos.equals(largeEndpoint) ? largeSink : null, Blocks.IRON_BLOCK);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void framedCableRoutesAcrossChunkBoundaryAfterRestart(GameTestHelper h) {
        String phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = h.getLevel();
        var inlet = phase.equals("standard") ? h.absolutePos(INLET) : RESTART_INLET;
        var across = inlet.east();
        var receiver = across.east();
        if (!phase.equals("standard")) {
            h.assertTrue(net.minecraft.world.level.ChunkPos.asLong(inlet) != net.minecraft.world.level.ChunkPos.asLong(across),
                    "Restart probe must cross a chunk boundary");
            level.getChunkAt(inlet);
            level.getChunkAt(across);
        }
        if (!phase.equals("reopen")) {
            Block wire = SinguloFabric.COPPER_WIRE;
            level.setBlockAndUpdate(inlet, wire.defaultBlockState().setValue(ConduitFrame.PROPERTY, ConduitFrame.State.FRAME));
            level.setBlockAndUpdate(across, wire.defaultBlockState());
            Block cell = SinguloFabric.SMES_CELL;
            level.setBlockAndUpdate(receiver, cell.defaultBlockState());
        }
        h.assertTrue(ConduitFrame.of(level.getBlockState(inlet)) == ConduitFrame.State.FRAME,
                "Cover-frame state must survive the world reload");
        var cable = EnergyStorage.SIDED.find(level,inlet,Direction.WEST);
        var target = EnergyStorage.SIDED.find(level,receiver,Direction.WEST);
        long initial = phase.equals("reopen") ? 1_232 : 0;
        h.assertTrue(target.getAmount() == initial, "Stored FE changed on world reload");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(cable.insert(1_234, tx) == 1_234, "Network should rebuild and accept FE on both sides of the boundary");
            tx.commit();
        }
        h.assertTrue(target.getAmount() == initial + 1_232, "Restart route changed the original line loss");
        SinguloFabric.LOGGER.info("Cable restart probe {}: framed wire, initial {} FE, after transfer {} FE",
                phase, initial, target.getAmount());
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void attachingAndRemovingFrameKeepsWireAndFlow(GameTestHelper h) {
        var sink = INLET.east();
        h.setBlock(INLET, SinguloFabric.SUPERCONDUCTING_CABLE);
        h.setBlock(sink, SinguloFabric.SMES_CELL);
        var level = h.getLevel();
        var pos = h.absolutePos(INLET);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var creative = h.makeMockPlayer(GameType.CREATIVE);
        BlockEntity original = level.getBlockEntity(pos);
        var held = new ItemStack(SinguloFabric.COVER_FRAME);
        h.assertTrue(ConduitFrame.attach(held, level.getBlockState(pos), level, pos, player) == ItemInteractionResult.CONSUME,
                "Could not fit an original conduit cover frame");
        var covered = level.getBlockState(pos);
        h.assertTrue(held.isEmpty() && ConduitFrame.of(covered) == ConduitFrame.State.FRAME, "Frame did not consume exactly one item");
        h.assertTrue(level.getBlockEntity(pos) == original, "Frame replaced the cable entity");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port(h, INLET, Direction.WEST).insert(5_000, tx) == 5_000, "Frame interrupted power flow");
            tx.commit();
        }
        h.assertTrue(port(h, sink, Direction.WEST).getAmount() == 5_000, "Power did not go through the framed wire");
        h.assertTrue(ConduitFrame.detach(level,pos,covered,creative), "Breaking should remove a frame first");
        h.assertTrue(level.getBlockEntity(pos) == original && ConduitFrame.of(level.getBlockState(pos)) == ConduitFrame.State.NONE,
                "Removing the frame changed the underlying cable");
        h.succeed();
    }
    @GameTest(template = EMPTY_STRUCTURE)
    public void videoCableConnectsAndSupportsWaterAndFrame(GameTestHelper h) {
        var local = new BlockPos(2, 2, 2);
        var level = h.getLevel();
        var pos = h.absolutePos(local);
        var video = SinguloFabric.VIDEO_CABLE;
        h.setBlock(local.west(), SinguloFabric.CAMERA_REPEATER);
        h.setBlock(local.east(), video);
        h.setBlock(local.north(), SinguloFabric.COPPER_WIRE);
        h.setBlock(local.south(), SinguloFabric.FLUID_PIPE);
        h.setBlock(local, Blocks.WATER);
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        var hit = new net.minecraft.world.phys.BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
        var context = new net.minecraft.world.item.context.BlockPlaceContext(player, hand, new ItemStack(video), hit);
        var state = video.getStateForPlacement(context);
        h.assertTrue(state != null && state.getValue(CableBlock.CONNECTIONS.get(Direction.EAST))
                && state.getValue(CableBlock.CONNECTIONS.get(Direction.WEST))
                && !state.getValue(CableBlock.CONNECTIONS.get(Direction.NORTH))
                && !state.getValue(CableBlock.CONNECTIONS.get(Direction.SOUTH))
                && state.getValue(CableBlock.STRAIGHT) == io.github.genichimaruo.singulo.cable.CableProfile.Straight.X,
                "Video cable must connect only to wired video devices");
        h.setBlock(local, state);
        h.assertTrue(level.getFluidState(pos).is(net.minecraft.world.level.material.Fluids.WATER)
                && port(h, local, Direction.UP) == null
                && net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.find(level, pos, Direction.UP) == null,
                "Waterlogging must not create either a power or a liquid transport port");
        var frame = new ItemStack(SinguloFabric.COVER_FRAME);
        h.assertTrue(((SignalCableBlock) video).useItemOn(frame, level.getBlockState(pos), level, pos, player, hand, hit)
                .consumesAction() && frame.isEmpty(), "The cable did not accept the original cover frame");
        var covered = level.getBlockState(pos);
        h.assertTrue(covered.getValue(ConduitFrame.PROPERTY) == ConduitFrame.State.FRAME
                && covered.getShape(level, pos).bounds().equals(new net.minecraft.world.phys.AABB(0, 0, 0, 1, 1, 1))
                && !net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(covered.getCollisionShape(level, pos),
                        ConduitFrame.HOLLOW, net.minecraft.world.phys.shapes.BooleanOp.NOT_SAME),
                "Frame outline or hollow collision changed");
        h.assertTrue(ConduitFrame.detach(level, pos, covered, player)
                && level.getBlockState(pos).is(video)
                && level.getBlockState(pos).getValue(ConduitFrame.PROPERTY) == ConduitFrame.State.NONE,
                "Removing the frame also removed the cable");
        h.setBlock(local.west(), Blocks.AIR);
        h.assertTrue(!level.getBlockState(pos).getValue(CableBlock.CONNECTIONS.get(Direction.WEST))
                && level.getBlockState(pos).getValue(CableBlock.STRAIGHT) == io.github.genichimaruo.singulo.cable.CableProfile.Straight.NONE,
                "Removing a terminal left a phantom arm or straight state");
        player.discard();
        h.succeed();
    }

}
