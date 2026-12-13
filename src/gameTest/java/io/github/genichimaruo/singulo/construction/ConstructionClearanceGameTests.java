package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionClearanceGameTests {
    private static final int ENERGY = 10_000;
    private static final int COST = ConstructionStationBlockEntity.COST;

    private record Site(ConstructionStationBlockEntity be, ConstructionPlan plan, RuinAndroid worker, BlockPos bottom,
                        ChestBlockEntity chest, Set<BlockPos> targets) {
        int stored(Block block) {
            int count = 0;
            for (int slot = 1; slot < be.inventory().getSlots(); slot++) {
                var stack = be.inventory().getStackInSlot(slot);
                if (stack.is(block.asItem())) count += stack.getCount();
            }
            return count;
        }

        void observe(GameTestHelper h) {
            var level = h.getLevel();
            h.assertTrue(level.getBlockState(bottom.east(2)).is(Blocks.OAK_PLANKS), "Removed a matching plank");
            h.assertTrue(level.getBlockEntity(chest.getBlockPos()) == chest && chest.countItem(Items.DIAMOND) == 3,
                    "Removed a chest or changed its contents");
            h.assertTrue(level.getBlockState(bottom.east().south()).is(Blocks.IRON_BLOCK), "Cleared a block added after selection");
            var step = be.instruction(worker);
            if (step != null && step.action() == Action.CLEAR && be.status() == Status.CLEARING) targets.add(step.target());
        }

        void finished(GameTestHelper h) {
            var level = h.getLevel();
            h.assertTrue(be.status() == Status.FINISHED, "Build stalled in " + be.status() + " at " + be.layer()
                    + ", targets " + targets + ", job " + be.instruction(worker) + ", guard " + worker.position());
            h.assertTrue(targets.equals(Set.of(bottom, bottom.above())), "Unexpected guard clearance targets " + targets);
            for (var p : plan.drawing().keySet()) h.assertTrue(plan.matches(level, p), "Missing part at " + p);
            h.assertTrue(level.isEmptyBlock(bottom.above()) && stored(Blocks.DIRT) == 1 && stored(Blocks.STONE) == 0
                    && stored(Blocks.GLASS) == 0, "Wrong clearance returns or stone was not reused");
            h.assertTrue(be.energy().getEnergyStored() == ENERGY - 4 * COST, "Expected two removals and two placements");
            h.assertTrue(worker.constructionStation() == null && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(),
                    "Worker remained assigned or materials dropped");
        }
    }

    /** 幅3、高さ2、奥行き2。上の石を回収して下の土の位置に建て直す。支給するのはガラスだけ。 */
    private static Site site(GameTestHelper h) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC1EA, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        var source = new BlockPos(1, 1, 8);
        h.setBlock(source, Blocks.STONE);
        h.setBlock(source.east(2), Blocks.OAK_PLANKS);
        h.setBlock(source.offset(2, 1, 1), Blocks.GLASS);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), RecordedStructure.capture(level, h.absolutePos(source),
                h.absolutePos(source.offset(2, 1, 1)), Direction.SOUTH));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        var bottom = plan.controller;
        level.setBlock(bottom, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(bottom.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(bottom.east(2), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        var box = bottom.east(2).south();
        level.setBlock(box, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        var chest = (ChestBlockEntity) level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        be.energy().receiveEnergy(ENERGY, false);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS));
        h.assertTrue(be.preview() && !be.active() && !be.excavating()
                && be.clearingTargets().equals(Set.of(bottom, bottom.above()))
                && be.value(ConstructionMenu.CLEAR_ENABLED) == 1 && be.value(ConstructionMenu.TO_REMOVE) == 2
                && be.value(ConstructionMenu.EXCLUDED) == 1, "Wrong removal preview for terrain, empty space or container");
        return new Site(be, plan, worker, bottom, chest, new HashSet<>());
    }

    @GameTest(template = "huge", batch = "construction_clearance", timeoutTicks = 400)
    public static void guardClearsTopDownAndReusesRecoveredMaterial(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var be = site.be;
        h.assertTrue(be.shift(-1) && be.value(ConstructionMenu.CLEAR_ENABLED) == 1 && !be.excavating()
                && be.clearingTargets().equals(Set.of(site.bottom.east(2))) && be.value(ConstructionMenu.EXCLUDED) == 1,
                "Moving the site did not replace the old removal targets");
        h.assertTrue(be.shift(1) && be.clearingTargets().equals(Set.of(site.bottom, site.bottom.above()))
                && be.value(ConstructionMenu.TO_REMOVE) == 2, "Could not reselect site");
        var level = h.getLevel();
        level.setBlock(site.bottom.east().south(), Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        h.onEachTick(() -> site.observe(h));
        h.assertTrue(be.start() && !be.toggleClearance(), "Could not start or could change clearance while building");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.isEmptyBlock(site.bottom.above())
                && level.getBlockState(site.bottom).is(Blocks.DIRT), "Did not remove the upper stone before the lower dirt"))
                .thenExecute(() -> h.assertTrue(site.stored(Blocks.STONE) == 1 && site.stored(Blocks.DIRT) == 0
                        && be.value(ConstructionMenu.TO_REMOVE) == 1 && be.energy().getEnergyStored() == ENERGY - COST,
                        "First removal did not return exactly one stone to the station"))
                .thenWaitUntil(() -> site.finished(h)).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_clearance")
    public static void alreadyClearedCellsDoNotRequireAnApproachOrReenterTheQueue(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var level = h.getLevel();
        var be = site.be;
        // 選択後に手で整地。周囲も塞いで作業員からは確認できない状態にする。
        level.setBlock(site.bottom, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(site.bottom.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        for (var side : Direction.values()) {
            if (side != Direction.DOWN) level.setBlock(site.bottom.above().relative(side),
                    Blocks.BRICKS.defaultBlockState(), Block.UPDATE_ALL);
        }
        h.assertTrue(be.start(), "Could not start after manual clearance");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.clearingTargets().isEmpty(),
                "An inaccessible stale target held up construction"))
                .thenExecute(() -> level.setBlock(site.bottom.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL))
                .thenIdle(25).thenExecute(() -> h.assertTrue(be.clearingTargets().isEmpty()
                        && level.getBlockState(site.bottom.above()).is(Blocks.STONE) && site.stored(Blocks.STONE) == 0
                        && site.stored(Blocks.DIRT) == 0, "Reauthorized a replacement or credited a manual removal"))
                .thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_clearance", timeoutTicks = 400)
    public static void fullMaterialSlotsStopClearingAndReloadKeepsOnlyApprovedTargets(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var be = site.be;
        var level = h.getLevel();
        var inventory = be.inventory();
        for (int i = 2; i < inventory.getSlots(); i++) inventory.setStackInSlot(i, new ItemStack(Blocks.COBBLESTONE, 64));
        level.setBlock(site.bottom.east().south(), Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        h.onEachTick(() -> site.observe(h));
        h.assertTrue(be.start(), "Could not start with a full return inventory");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.FULL, "Did not wait for return space"))
                .thenExecuteFor(110, () -> {
                    assertIdleWhileFull(h, site);
                    h.assertTrue(site.targets.isEmpty(), "Reserved a job before finding space");
                })
                .thenExecute(() -> {
                    h.assertTrue(level.getBlockState(site.bottom.above()).is(Blocks.STONE)
                            && level.getBlockState(site.bottom).is(Blocks.DIRT)
                            && be.energy().getEnergyStored() == ENERGY, "Removed or charged without storage");
                    h.assertTrue(be.pause(), "Could not pause clearance");
                }).thenWaitUntil(() -> h.assertTrue(be.paused(), "Worker did not return from clearance"))
                .thenExecute(() -> {
                    be.load(be.saveWithoutMetadata());
                    h.assertTrue(be.paused() && be.value(ConstructionMenu.CLEAR_ENABLED) == 1
                            && be.value(ConstructionMenu.TO_REMOVE) == 2 && be.value(ConstructionMenu.EXCLUDED) == 1
                            && !be.toggleClearance(), "Reload changed the approved area");
                    h.assertTrue(inventory.extractItem(2, 64, false).getCount() == 64
                            && inventory.extractItem(3, 64, false).getCount() == 64, "Failed to make room");
                    h.assertTrue(be.resume(), "Could not resume clearance");
                }).thenWaitUntil(() -> site.finished(h))
                .thenExecute(() -> h.assertTrue(site.stored(Blocks.COBBLESTONE) == 15 * 64, "Lost unrelated materials"))
                .thenSucceed();
    }

    private static void assertIdleWhileFull(GameTestHelper h, Site site) {
        var be = site.be;
        var worker = site.worker;
        h.assertTrue(be.status() == Status.FULL && be.placements().isEmpty()
                && be.getBlockPos().equals(worker.constructionStation()) && worker.activity() != RuinAndroid.ACT_MINE
                && worker.state() != RuinAndroid.STATE_MINING && !worker.swinging,
                "Retried mining or released the guard while full: " + be.status() + " " + be.instruction(worker));
    }

    @GameTest(template = "huge", batch = "construction_clearance", timeoutTicks = 500)
    public static void chestFillingDuringTravelStopsMiningUntilItHasSpaceAgain(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var be = site.be;
        var level = h.getLevel();
        for (int i = 2; i < be.inventory().getSlots(); i++) be.inventory().setStackInSlot(i, new ItemStack(Blocks.COBBLESTONE, 64));
        h.setBlock(STATION.east(), Blocks.CHEST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION.east());
        for (int i = 1; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Blocks.COBBLESTONE, 64));
        chest.setItem(0, new ItemStack(Blocks.STONE, 63));
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!be.placements().isEmpty(), "Guard did not see the last space"))
                .thenExecute(() -> chest.setItem(0, new ItemStack(Blocks.STONE, 64)))
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.FULL, "Did not notice chest filled during travel"))
                .thenExecuteFor(50, () -> {
                    assertIdleWhileFull(h, site);
                    h.assertTrue(be.energy().getEnergyStored() == ENERGY && level.getBlockState(site.bottom.above()).is(Blocks.STONE),
                            "Spent energy or broke stone while full");
                })
                .thenExecute(() -> chest.removeItem(0, 1))
                .thenWaitUntil(() -> h.assertTrue(be.clearingTargets().size() == 1 && be.status() == Status.FULL
                        && chest.getItem(0).getCount() == 64 && be.energy().getEnergyStored() == ENERGY - COST,
                        "Did not resume exactly one removal"))
                .thenIdle(10)
                .thenExecuteFor(30, () -> assertIdleWhileFull(h, site))
                .thenExecute(() -> chest.removeItem(1, 64))
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED, "Did not restart after freeing the chest"))
                .thenExecute(() -> h.assertTrue(chest.countItem(Items.DIRT) == 1 && chest.countItem(Items.STONE) == 63
                        && be.energy().getEnergyStored() == ENERGY - 4 * COST
                        && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Wrong recovered materials or energy"))
                .thenSucceed();
    }
}
