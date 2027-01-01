package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import team.reborn.energy.api.EnergyStorage;

public final class FluidPipeGameTests implements FabricGameTest {
    private static final BlockPos INLET = new BlockPos(1, 2, 3);
    private static final BlockPos RESTART = new BlockPos(47, -57, 91);
    private static final long BUCKET = FluidConstants.BUCKET;
    private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);

    @GameTest(template = EMPTY_STRUCTURE)
    public void pipeCraftsWithOriginalTagsAndKeepsItsFrame(GameTestHelper h) {
        var level = h.getLevel();
        var copper = new ItemStack(Items.COPPER_INGOT);
        var glass = new ItemStack(Items.GLASS);
        var input = CraftingInput.of(3, 3, List.of(copper, copper, copper, glass, glass, glass, copper, copper, copper));
        var result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        var output = result.value().assemble(input, level.registryAccess());
        h.assertTrue(result.id().equals(SinguloFabric.id("crafting/fluid_pipe"))
                        && output.is(SinguloFabric.FLUID_PIPE.asItem()) && output.getCount() == 16,
                "Original copper and glass recipe should make sixteen pipes");
        var steel = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_plate")));
        var ceramic = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SinguloFabric.id("white_ceramic_composite")));
        var jacketGrid = CraftingInput.of(3, 3,
                List.of(steel, ceramic, steel, output.copyWithCount(1), output.copyWithCount(1),
                        output.copyWithCount(1), steel, ceramic, steel));
        var jacket = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, jacketGrid, level).orElseThrow();
        var jacketOutput = jacket.value().assemble(jacketGrid, level.registryAccess());
        h.assertTrue(jacket.id().equals(SinguloFabric.id("crafting/vacuum_jacketed_pipe"))
                        && jacketOutput.is(SinguloFabric.VACUUM_JACKETED_PIPE.asItem()) && jacketOutput.getCount() == 3,
                "Three normally crafted pipes, steel plates and ceramic should yield three vacuum-jacketed pipes");
        h.assertTrue(SinguloFabric.FLUID_PIPE.rateMb() == 2_000 && SinguloFabric.VACUUM_JACKETED_PIPE.rateMb() == 32_000
                        && SinguloFabric.SUPERFLUID_CONDUIT.rateMb() == 512_000 && SinguloFabric.HORIZON_DUCT.rateMb() == Long.MAX_VALUE,
                "Default pipe tier capacities changed");
        var pos = h.absolutePos(INLET);
        level.setBlockAndUpdate(pos, SinguloFabric.FLUID_PIPE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        var original = level.getBlockEntity(pos);
        var held = new ItemStack(SinguloFabric.COVER_FRAME);
        h.assertTrue(ConduitFrame.attach(held, level.getBlockState(pos), level, pos, h.makeMockPlayer(GameType.SURVIVAL))
                == ItemInteractionResult.CONSUME, "Original cover frame does not fit a pipe");
        var covered = level.getBlockState(pos);
        h.assertTrue(held.isEmpty() && covered.getFluidState().is(Fluids.WATER) && ConduitFrame.of(covered) == ConduitFrame.State.FRAME
                        && level.getBlockEntity(pos) == original, "Frame replaced the pipe or drained its waterlogging");
        h.assertTrue(covered.getShape(level, pos).bounds().getXsize() == 1
                        && covered.getCollisionShape(level, pos, CollisionContext.empty()) == ConduitFrame.HOLLOW,
                "Empty frame must keep the full outline and hollow collision");
        h.assertTrue(ConduitFrame.detach(level, pos, covered, h.makeMockPlayer(GameType.CREATIVE))
                        && level.getBlockEntity(pos) == original && ConduitFrame.of(level.getBlockState(pos)) == ConduitFrame.State.NONE,
                "Breaking a framed pipe should detach the frame first");
        h.assertTrue(EnergyStorage.SIDED.find(level, pos, Direction.WEST) == null, "A fluid pipe exposed an energy port");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void mixedPipeTiersShareCycleBudgetAndRollback(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos start = h.absolutePos(INLET), end = start.east(3);
        level.setBlockAndUpdate(start, SinguloFabric.HORIZON_DUCT.defaultBlockState());
        level.setBlockAndUpdate(start.east(), SinguloFabric.FLUID_PIPE.defaultBlockState());
        level.setBlockAndUpdate(start.east(2), SinguloFabric.VACUUM_JACKETED_PIPE.defaultBlockState());
        level.setBlockAndUpdate(end, SinguloFabric.SUPERFLUID_CONDUIT.defaultBlockState());
        level.setBlockAndUpdate(end.north(), SinguloFabric.PELTIER_COOLER.defaultBlockState());
        level.setBlockAndUpdate(end.south(), SinguloFabric.PELTIER_COOLER.defaultBlockState());
        var north = (ProcessingMachine) level.getBlockEntity(end.north());
        var south = (ProcessingMachine) level.getBlockEntity(end.south());
        var inlet = port(h, start, Direction.WEST);
        try (var outer = Transaction.openOuter()) {
            try (var leg = outer.openNested()) {
                h.assertTrue(inlet.insert(WATER, 11 * BUCKET, leg) == 10 * BUCKET, "Two sinks exceeded the copper interior's rate");
                leg.commit();
            }
            h.assertTrue(inlet.insert(WATER, BUCKET, outer) == 0, "Repeated callers did not share the capacity budget");
        }
        h.assertTrue(amount(north) == 0 && amount(south) == 0, "Parent rollback must undo both deliveries");
        h.assertTrue(((FluidPipe) level.getBlockEntity(start)).network.nodeCount() == 2,
                "An unbranched mixed-tier run was not compressed");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(inlet.insert(FluidVariant.of(Fluids.LAVA), BUCKET, tx) == 0, "Incompatible fluid was accepted");
            h.assertTrue(inlet.insert(WATER, 10 * BUCKET, tx) == 10 * BUCKET, "Rollback or rejected lava spent the cycle budget");
            h.assertTrue(!inlet.iterator().hasNext() && inlet.extract(WATER, BUCKET, tx) == 0,
                    "Pipe retained or exposed fluid");
            tx.commit();
        }
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(inlet.insert(WATER, 1, tx) == 0, "A later transaction got a fresh budget in the same cycle");
            tx.commit();
        }
        h.assertTrue(amount(north) + amount(south) == 10 * BUCKET, "Committed amount changed in transit");
        h.runAfterDelay(FluidPipeNetwork.INTERVAL, () -> {
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(inlet.insert(WATER, 10 * BUCKET, tx) == 6 * BUCKET, "New cycle did not fill close to capacity");
                h.assertTrue(inlet.insert(WATER, 1, tx) == 0, "A full endpoint must not accept fluid");
                tx.commit();
            }
            h.assertTrue(amount(north) == 8 * BUCKET && amount(south) == 8 * BUCKET, "Full sinks lost fluid");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pipeBreakAndReplacementInvalidateOldRoutes(GameTestHelper h) {
        var level = h.getLevel();
        var start = h.absolutePos(INLET);
        level.setBlockAndUpdate(start, SinguloFabric.FLUID_PIPE.defaultBlockState());
        level.setBlockAndUpdate(start.east(), SinguloFabric.FLUID_PIPE.defaultBlockState());
        level.setBlockAndUpdate(start.east(2), SinguloFabric.PELTIER_COOLER.defaultBlockState());
        var inlet = port(h, start, Direction.WEST);
        h.assertTrue(send(inlet, BUCKET) == BUCKET, "Connected pipe must deliver");
        level.setBlockAndUpdate(start.east(), Blocks.AIR.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(start.east(2));
        h.assertTrue(send(inlet, BUCKET) == 0 && amount(machine) == BUCKET, "Disconnected cached route still delivered");
        level.setBlockAndUpdate(start.east(), SinguloFabric.SUPERFLUID_CONDUIT.defaultBlockState());
        h.assertTrue(send(inlet, BUCKET + 1) == BUCKET + 1 && amount(machine) == 2 * BUCKET + 1,
                "Replaced pipe did not discover the destination again");
        level.setBlockAndUpdate(start.west(), SinguloFabric.PELTIER_COOLER.defaultBlockState());
        var source = (ProcessingMachine) level.getBlockEntity(start.west());
        h.assertTrue(send(inlet, BUCKET) == BUCKET && amount(source) == 0,
                "Pipe sent the fluid back to its own sender");
        level.setBlockAndUpdate(start, Blocks.AIR.defaultBlockState());
        h.assertTrue(send(inlet, BUCKET) == 0 && amount(machine) == 3 * BUCKET + 1,
                "A removed pipe's old insertion view remained live");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void framedPipeRoutesAcrossChunkBoundaryAfterRestart(GameTestHelper h) {
        String phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = h.getLevel();
        var inlet = phase.equals("standard") ? h.absolutePos(INLET) : RESTART;
        if (!phase.equals("standard")) {
            h.assertTrue(ChunkPos.asLong(inlet) != ChunkPos.asLong(inlet.east()), "Pipe fixture must cross a chunk boundary");
            level.getChunkAt(inlet);
            level.getChunkAt(inlet.east());
        }
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(inlet, SinguloFabric.FLUID_PIPE.defaultBlockState()
                    .setValue(ConduitFrame.PROPERTY, ConduitFrame.State.FRAME));
            level.setBlockAndUpdate(inlet.east(), SinguloFabric.SUPERFLUID_CONDUIT.defaultBlockState());
            level.setBlockAndUpdate(inlet.east(2), SinguloFabric.PELTIER_COOLER.defaultBlockState());
        }
        var receiver = (ProcessingMachine) level.getBlockEntity(inlet.east(2));
        long initially = phase.equals("reopen") ? BUCKET + 1 : 0;
        h.assertTrue(ConduitFrame.of(level.getBlockState(inlet)) == ConduitFrame.State.FRAME && amount(receiver) == initially,
                "Pipe frame and exact tank contents did not persist");
        h.assertTrue(send(port(h, inlet, Direction.WEST), BUCKET + 1) == BUCKET + 1
                        && amount(receiver) == initially + BUCKET + 1,
                "Pipe route did not reach the saved destination");
        SinguloFabric.LOGGER.info("Fluid pipe restart probe {}: framed pipe, initial {} droplets, after transfer {} droplets",
                phase, initially, amount(receiver));
        h.succeed();
    }

    private static Storage<FluidVariant> port(GameTestHelper h, BlockPos pos, Direction side) {
        return FluidStorage.SIDED.find(h.getLevel(), pos, side);
    }

    private static long amount(ProcessingMachine cooler) { return cooler.waterInput().getAmount(); }

    private static long send(Storage<FluidVariant> port, long amount) {
        try (var tx = Transaction.openOuter()) {
            long accepted = port.insert(WATER, amount, tx);
            tx.commit();
            return accepted;
        }
    }
}
