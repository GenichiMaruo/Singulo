package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.multiblock.AcceleratorControllerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.AcceleratorPartBlock;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionAcceleratorClearanceGameTests {
    private static final BlockPos STATION = new BlockPos(20, 1, 6);
    private static final int ENERGY = 100_000;

    private record Site(ConstructionStationBlockEntity station, ConstructionPlan plan, ConstructionPlan ring,
                        AcceleratorControllerBlockEntity machine, UUID owner) {}

    private static Site site(GameTestHelper h, int side) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 39, 0, 41)) h.setBlock(p, Blocks.STONE);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        var owner = new UUID(0xACC, be.getBlockPos().asLong());
        be.setOwner(owner);
        be.energy().setEnergy(ENERGY);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        ConstructionBlueprintItem.design(card, Blueprints.Kind.PARTICLE_ACCELERATOR, side);
        var ring = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        ring.drawing().forEach(level::setBlockAndUpdate);
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < side; x++) for (int z = 0; z < side; z++) {
            blocks.put(new BlockPos(x, 0, z), Blocks.WHITE_CONCRETE.defaultBlockState());
        }
        var floor = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(floor, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(floor, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(side, 1, side, Direction.SOUTH, blocks));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, floor);
        be.inventory().setStackInSlot(0, floor);
        return new Site(be, plan, ring, (AcceleratorControllerBlockEntity) level.getBlockEntity(ring.controller), owner);
    }

    /** 展示の既存セーブと同じ、床931個・範囲内の加速器93個・奥の通路に32個。 */
    @GameTest(template = "accelerator", batch = "accelerator_clearance", timeoutTicks = 3600)
    public static void dismantlesOnlyTheOverlappingTrackBeforeFinishingTheFloor(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h, 32);
        var level = h.getLevel();
        var be = site.station;
        for (int i = 0; i < 3; i++) {
            var dock = STATION.west(5).north(2 * i);
            var worker = guard(h, site.owner, dock);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, net.minecraft.world.phys.Vec3.atBottomCenterOf(h.absolutePos(dock.above())), 0, 0);
        }
        var expected = new HashMap<Block, Integer>();
        for (var p : site.plan.parts(0)) {
            var part = site.ring.part(p);
            if (part == null) level.setBlockAndUpdate(p, site.plan.part(p));
            else expected.merge(part.getBlock(), 1, Integer::sum);
        }
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.WHITE_CONCRETE, 64));
        be.inventory().setStackInSlot(2, new ItemStack(Blocks.WHITE_CONCRETE, 29));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.machine.structureSize() == 32, "Ring did not form"))
                .thenExecute(() -> {
                    h.assertTrue(be.preview() && be.clearanceEnabled() && !be.excavating() && be.clearingTargets().size() == 93
                            && be.value(ConstructionMenu.EXCLUDED) == 0, "Wrong default ring selection " + be.clearingTargets().size());
                    h.assertTrue(be.toggleExcavation() && be.clearingTargets().size() == 125, "Did not include the rear edge");
                    h.assertTrue(be.toggleExcavation() && be.toggleClearance() && be.start() && be.demolishing(),
                            "Could not start the default area");
                }).thenWaitUntil(() -> h.assertTrue(be.clearingTargets().size() < 90 && be.clearingTargets().size() > 50,
                        "Track state changes lost pending parts"))
                .thenExecute(() -> {
                    var registries = level.registryAccess();
                    be.load(be.saveWithoutMetadata());
                }).thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                        "Stalled at " + be.value(5) + " " + be.status() + " pending " + be.clearingTargets().size()))
                .thenExecute(() -> {
                    var recovered = new HashMap<Block, Integer>();
                    for (int i = 1; i < be.inventory().getSlots(); i++) {
                        var stack = be.inventory().getStackInSlot(i);
                        if (!stack.isEmpty()) recovered.merge(RecordedPlacement.block(stack), stack.getCount(), Integer::sum);
                    }
                    long rear = site.ring.parts(0).stream().filter(p -> site.plan.part(p) == null
                            && site.ring.matches(level, p)).count();
                    h.assertTrue(rear == 32 && recovered.equals(expected) && site.plan.parts(0).stream().allMatch(p -> site.plan.matches(level, p))
                            && be.energy().getEnergyStored() == ENERGY - 186 * ConstructionStationBlockEntity.COST
                            && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Wrong rear edge, cost or drops " + recovered);
                }).thenSucceed();
        h.onEachTick(() -> {
            if (!be.active() || be.clearingTargets().isEmpty()) return;
            h.assertTrue(be.placements().stream().noneMatch(job -> job.action() == Action.PLACE)
                    && be.inventory().getStackInSlot(1).getCount() == 64 && be.inventory().getStackInSlot(2).getCount() == 29,
                    "Loaded floor material before the last approved part was dismantled");
        });
    }

    @GameTest(template = "accelerator", batch = "accelerator_clearance")
    public static void protectedOrUnapprovedRingPreventsPlacementEvenIfOtherCellsAreEmpty(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h, 8);
        var be = site.station;
        site.machine.energy().setEnergy(1);
        h.assertTrue(!be.start() && !be.active() && be.status() == Status.BLOCKED && be.clearingTargets().isEmpty()
                && be.value(ConstructionMenu.EXCLUDED) == 21, "Charged ring did not stop the build");
        site.machine.energy().setEnergy(0);
        h.assertTrue(be.toggleClearance() && !be.start() && be.status() == Status.NEEDS_CLEAR,
                "Disabled clearing silently started construction");
        var registries = h.getLevel().registryAccess();
        be.load(be.saveWithoutMetadata());
        h.assertTrue(be.preview() && !be.clearanceEnabled() && !be.start() && be.status() == Status.NEEDS_CLEAR,
                "Reload overrode the decision to keep the ring");
        h.assertTrue(be.toggleClearance() && be.clearingTargets().size() == 21, "Fresh selection did not recover the track");
        site.machine.energy().setEnergy(1);
        h.assertTrue(!be.start() && !be.active() && be.status() == Status.BLOCKED,
                "A controller charged after preview did not prevent starting");
        site.machine.energy().setEnergy(0);
        var pos = site.ring.controller.south();
        var replacement = h.getLevel().getBlockState(pos).is(SinguloBlocks.ACCELERATOR_TUBE.get())
                ? SinguloBlocks.FOCUSING_MAGNET.get() : SinguloBlocks.ACCELERATOR_TUBE.get();
        h.getLevel().setBlockAndUpdate(pos, replacement.defaultBlockState());
        h.assertTrue(!be.start() && !be.active() && !be.clearingTargets().contains(pos)
                && be.energy().getEnergyStored() == ENERGY, "Substituted an unapproved accelerator part");
        h.succeed();
    }

    @GameTest(template = "accelerator", batch = "accelerator_clearance")
    public static void oldBuildWaitsForNewApprovalAndPreviewSurvivesReload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h, 8);
        var be = site.station;
        var level = h.getLevel();
        var registries = level.registryAccess();
        // 旧版ではリングの全ブロックが対象外のまま建設が始まっていた。
        var old = be.saveWithoutMetadata();
        old.putBoolean("running", true);
        old.putBoolean("stopped", false);
        old.putString("workMode", "BUILD");
        old.put("clearance", new net.minecraft.nbt.ListTag());
        old.putInt("clearanceExcluded", 21);
        be.load(old);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.active() && be.status() == Status.NEEDS_CLEAR
                && be.clearingTargets().isEmpty() && be.placements().isEmpty(), "Old site continued or grew its approval"))
                .thenExecute(be::cancel)
                .thenWaitUntil(() -> h.assertTrue(!be.active() && be.preview() && be.clearingTargets().size() == 21,
                        "Cancel did not refresh the old approval"))
                .thenExecute(() -> {
                    var extra = site.ring.controller.south(3);
                    level.setBlockAndUpdate(extra, Blocks.STONE.defaultBlockState());
                    be.load(be.saveWithoutMetadata());
                    h.assertTrue(be.preview() && be.clearingTargets().size() == 21 && !be.clearingTargets().contains(extra)
                            && be.start() && be.demolishing() && be.energy().getEnergyStored() == ENERGY,
                            "Reload expanded the preview or prevented the new job");
                }).thenSucceed();
    }

    @GameTest(template = "accelerator", batch = "accelerator_clearance")
    public static void disconnectedTrackStillProtectsOriginalControllerAfterReload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h, 8);
        var level = h.getLevel();
        var selection = new ConstructionClearance();
        var pos = site.ring.controller.south();
        var remote = site.ring.controller.south(8);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.machine.structureSize() == 8
                && level.getBlockState(pos).getValue(AcceleratorPartBlock.SEGMENT) != AcceleratorPartBlock.Segment.NONE,
                "Missing connected track")).thenExecute(() -> {
            selection.selectSalvage(level, site.ring);
            h.assertTrue(selection.size() == 29 && selection.excluded() == 0, "Cannot dismantle matching accelerator");
            level.removeBlock(pos, false);
        }).thenWaitUntil(() -> h.assertTrue(level.getBlockState(remote).getValue(AcceleratorPartBlock.SEGMENT)
                == AcceleratorPartBlock.Segment.NONE, "Ring never disconnected")).thenExecute(() -> {
            var saved = new CompoundTag();
            selection.save(saved);
            selection.load(saved, site.ring);
            selection.discardChanged(level, site.ring);
            h.assertTrue(selection.size() == 28 && selection.refresh(level, site.ring, remote), "Lost track after disconnect");
            site.machine.energy().setEnergy(1);
            h.assertTrue(site.ring.controller.equals(selection.blockedTower(level)) && !selection.towerSafe(level, remote),
                    "Forgot which controller was attached");
        }).thenSucceed();
    }
}
