package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionRecallGameTests {
    @GameTest(template = "accelerator", batch = "construction_recall", timeoutTicks = 1800)
    public static void pausedGuardAtFarEndOfLongFloorCanResumeImmediately(GameTestHelper h) {
        var station = new BlockPos(20, 1, 7);
        for (var p : BlockPos.betweenClosed(16, 0, 1, 24, 0, 41)) h.setBlock(p, Blocks.STONE);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, station);
        var owner = new UUID(0xAC34, be.getBlockPos().asLong());
        be.setOwner(owner);
        var worker = guard(h, owner, station.north(4).west(2));
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(station.north(3).west(2))), 0, 0);
        var blocks = new HashMap<BlockPos, BlockState>();
        for (int i = 0; i < 32; i++) blocks.put(new BlockPos(0, 0, i), Blocks.GLASS.defaultBlockState());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, 1, 32, Direction.SOUTH, blocks));
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS, 32));
        be.energy().setEnergy(32 * ConstructionStationBlockEntity.COST);
        h.assertTrue(be.setAutomatic(false) && be.toggleWorker(worker.getUUID()) && be.start(), "Cannot assign worker");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(worker.getZ() - be.getBlockPos().getZ() > 22, "Still near station"))
                .thenExecute(() -> h.assertTrue(be.pause(), "Could not pause"))
                .thenWaitUntil(() -> h.assertTrue(be.paused(), "Stalled on recall " + be.status()))
                .thenExecute(() -> h.assertTrue(worker.carryEmpty() && be.candidates().contains(worker) && be.resume(),
                        "Released the selected worker outside recruitment range"))
                .thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED
                        && be.energy().getEnergyStored() == 0 && worker.carryEmpty()
                        && be.inventory().getStackInSlot(1).isEmpty(), "Failed to finish after recall " + be.status()))
                .thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_recall", timeoutTicks = 500)
    public static void pauseLiftsTrappedBuilderAndRestoresTheOriginalWorkDeck(GameTestHelper h) {
        recall(h, true);
    }

    @GameTest(template = "huge", batch = "construction_recall", timeoutTicks = 500)
    public static void cancelLiftsTrappedBuilderWithoutPowerAfterReload(GameTestHelper h) {
        recall(h, false);
    }

    private static void recall(GameTestHelper h, boolean pause) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xB13A, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var parts = new HashMap<BlockPos, BlockState>();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            parts.put(new BlockPos(x, 0, z), Blocks.COBBLESTONE.defaultBlockState());
        }
        for (int y = 1; y <= 2; y++) parts.put(new BlockPos(4, y, 4), Blocks.GLASS.defaultBlockState());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(5, 3, 5, Direction.SOUTH, parts));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        for (var p : plan.parts(0)) level.setBlock(p, plan.part(p), Block.UPDATE_ALL);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS, 2));
        be.energy().receiveEnergy(10_000, false);
        h.assertTrue(be.start(), "Could not start the three-layer build");
        var cell = plan.controller.offset(2, 1, 2);
        var registries = level.registryAccess();
        var sequence = h.startSequence().thenWaitUntil(() -> h.assertTrue(be.layer() == 1 && !worker.floating()
                        && worker.getBlockY() == cell.getY() && !worker.constructionCargo().isEmpty(),
                        "Builder did not reach the middle floor " + be.status() + " " + worker.position()))
                .thenExecute(() -> {
                    // 2段目の中に閉じ込めて停電させる。昇降路の上端には、3段目を越える余裕はない。
                    worker.getNavigation().stop();
                    worker.moveTo(Vec3.atBottomCenterOf(cell));
                    worker.setDeltaMovement(Vec3.ZERO);
                    worker.setOnGround(true);
                    for (var side : Direction.Plane.HORIZONTAL) {
                        level.setBlockAndUpdate(cell.relative(side), Blocks.STONE.defaultBlockState());
                    }
                    level.setBlockAndUpdate(plan.shaft.above(4), Blocks.GLASS.defaultBlockState());
                    be.energy().setEnergy(0);
                    if (pause) h.assertTrue(be.pause(), "Pause rejected");
                    else be.cancel();
                    be.load(be.saveWithoutMetadata());
                }).thenWaitUntil(() -> h.assertTrue(be.ownsFloor(cell) && be.landing().getY() == cell.getY() + 1,
                        "Missing temporary exit " + be.status() + " " + worker.position() + " " + be.instruction(worker)))
                .thenExecute(() -> {
                    h.assertTrue(be.layer() == 1 && (!pause || be.ownsFloor(plan.low)), "Lost the work layer on recall");
                    be.load(be.saveWithoutMetadata());
                }).thenWaitUntil(() -> h.assertTrue(pause ? be.paused() : !be.active(),
                        "Recall stalled " + be.status() + " " + worker.position() + " " + be.instruction(worker)))
                .thenExecute(() -> h.assertTrue(worker.constructionStation() == null && !worker.floating()
                        && worker.getY() < cell.getY() - 0.5 && !be.ownsFloor(cell) && level.isEmptyBlock(cell)
                        && be.ownsFloor(plan.low) == pause && be.inventory().getStackInSlot(1).getCount() == 2
                        && worker.constructionCargo().isEmpty() && level.getBlockState(plan.shaft.above(4)).is(Blocks.GLASS),
                        "Recall changed materials or left a temporary deck"));
        if (pause) {
            sequence.thenExecute(() -> {
                level.setBlockAndUpdate(plan.shaft.above(4), Blocks.AIR.defaultBlockState());
                be.energy().receiveEnergy(10_000, false);
                h.assertTrue(be.resume(), "Could not resume from the original floor");
            }).thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED
                    && be.inventory().getStackInSlot(1).isEmpty() && !be.ownsFloor(plan.low),
                    "Resume stalled " + be.status() + " " + worker.position()));
        }
        sequence.thenSucceed();
    }
}
