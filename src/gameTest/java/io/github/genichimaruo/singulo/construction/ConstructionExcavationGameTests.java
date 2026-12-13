package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.CoolingTowerControllerBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionExcavationGameTests {
    private static final int ENERGY = 30_000;

    private record Site(ConstructionStationBlockEntity be, ConstructionPlan plan, List<RuinAndroid> workers) {
        int count(Block block) {
            int total = 0;
            for (int i = 1; i < be.inventory().getSlots(); i++) {
                var stack = be.inventory().getStackInSlot(i);
                if (stack.is(block.asItem())) total += stack.getCount();
            }
            return total;
        }

        void done(GameTestHelper h, int removed) {
            var level = h.getLevel();
            h.assertTrue(be.status() == Status.FINISHED, "Stopped at " + be.status() + " " + be.layer()
                    + " pending=" + be.clearingTargets().size() + " " + workers.stream()
                    .map(a -> a.position() + " " + be.instruction(a)).toList());
            h.assertTrue(plan.drawing().keySet().stream().allMatch(p -> plan.matches(level, p))
                    && count(Blocks.STONE) == removed && count(Blocks.OAK_PLANKS) == 0
                    && be.energy().getEnergyStored() == ENERGY - (removed + 2) * ConstructionStationBlockEntity.COST,
                    "Incorrect build, recovery or energy");
            clean(h);
        }

        void clean(GameTestHelper h) {
            for (var p : BlockPos.betweenClosed(plan.low.below(), plan.high.above(2))) {
                h.assertTrue(!h.getLevel().getBlockState(p).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get())
                        && !be.ownsFloor(p), "Temporary scaffold left at " + p);
            }
            h.assertTrue(workers.stream().allMatch(a -> a.constructionStation() == null)
                    && h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Worker or cargo left behind");
        }
    }

    private static Site prepare(GameTestHelper h, int size, int height, int crew) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xDECC, h.absolutePos(STATION).asLong());
        var workers = new ArrayList<RuinAndroid>();
        for (int i = 0; i < crew; i++) {
            var worker = guard(h, owner, new BlockPos(3 + i * 2, 1, 1));
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4 + i * 2, 1, 2))), 0, 0);
            workers.add(worker);
        }
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        be.energy().setEnergy(ENERGY);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        var plank = Blocks.OAK_PLANKS.defaultBlockState();
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(size, height, size, Direction.SOUTH,
                Map.of(BlockPos.ZERO, plank, new BlockPos(size - 1, height - 1, size - 1), plank)));
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.OAK_PLANKS, 2));
        return new Site(be, new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card), workers);
    }

    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 500)
    public static void anotherWorkerTakesOverAStalledGroundDig(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 3, 1, 2);
        var be = site.be;
        var level = h.getLevel();
        var target = site.plan.controller;
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        h.assertTrue(be.start() && be.demolishing() && be.clearingTargets().contains(target), "Cannot start ground clearance");
        var cell = new BlockPos(12, 1, 2);
        var stalled = new Object() { RuinAndroid worker; long since; };
        h.startSequence().thenWaitUntil(() -> {
            for (var worker : site.workers) {
                var step = be.instruction(worker);
                if (step != null && step.action() == Action.CLEAR && step.target().equals(target)) stalled.worker = worker;
            }
            h.assertTrue(stalled.worker != null, "No initial reservation");
        }).thenExecute(() -> {
            for (var side : Direction.Plane.HORIZONTAL) {
                h.setBlock(cell.relative(side), Blocks.STONE);
                h.setBlock(cell.relative(side).above(), Blocks.STONE);
            }
            stalled.worker.getNavigation().stop();
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(stalled.worker, Vec3.atBottomCenterOf(h.absolutePos(cell)), 0, 0);
            stalled.worker.setDeltaMovement(Vec3.ZERO);
            stalled.since = level.getGameTime();
        }).thenWaitUntil(() -> h.assertTrue(site.workers.stream().anyMatch(worker -> {
            var step = be.instruction(worker);
            return worker != stalled.worker && step != null && step.action() == Action.CLEAR && step.target().equals(target);
        }), "No handover while the first worker was stuck"))
                .thenExecute(() -> {
                    h.assertTrue(level.getGameTime() - stalled.since < 55 && !be.deferred(target),
                            "The whole crew waited for a single route failure");
                    for (var side : Direction.Plane.HORIZONTAL) {
                        h.setBlock(cell.relative(side), Blocks.AIR);
                        h.setBlock(cell.relative(side).above(), Blocks.AIR);
                    }
                }).thenWaitUntil(() -> site.done(h, 1)).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 500)
    public static void workerStraddlingShaftDoesNotBlockNextFloor(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 3, 2, 2);
        var be = site.be;
        var worker = io.github.genichimaruo.singulo.compat.Legacy.last(site.workers);
        h.assertTrue(be.start(), "Cannot start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.layer() == 0 && be.value(5) == 1, "No first placement"))
                .thenExecute(() -> {
                    worker.getNavigation().stop();
                    io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(be.shaft()).add(0, 0, 0.28), 0, 0);
                    worker.setDeltaMovement(Vec3.ZERO);
                    h.assertTrue(worker.blockPosition().equals(be.shaft()) && worker.getBoundingBox().intersects(site.plan.bounds),
                            "Expected feet overlapping the future floor from outside");
                }).thenWaitUntil(() -> site.done(h, 0)).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 900)
    public static void clearanceDeckDescendsBeforeFirstPickup(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 3, 3, 3);
        var level = h.getLevel();
        var be = site.be;
        var p = site.plan.controller;
        var edge = site.plan.low;
        for (var pos : List.of(p, p.east().above(), p.east(2).south().above(2), p.south(2).above(2))) {
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        }
        h.assertTrue(be.preview() && be.clearingTargets().size() == 4 && be.start(), "Cannot clear");
        var worked = new HashSet<Integer>();
        h.onEachTick(() -> {
            if (!be.demolishing()) return;
            h.assertTrue(site.count(Blocks.OAK_PLANKS) == 2, "Took materials during clearance");
            for (var job : be.placements()) {
                int y = job.target().getY() - edge.getY();
                h.assertTrue(job.action() == Action.CLEAR && be.clearingTargets().stream()
                        .noneMatch(t -> t.getY() > job.target().getY()), "Started lower level while upper targets remained");
                if (y > 0) h.assertTrue(be.ownsFloor(edge.above(y - 1)), "Started before scaffold was ready");
                h.assertTrue(!be.ownsFloor(edge.above(y)), "Kept an upper scaffold during demolition");
                worked.add(y);
            }
        });
        h.succeedWhen(() -> {
            site.done(h, 4);
            h.assertTrue(worked.size() == 3, "Did not work all three layers " + worked);
        });
    }

    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 1300)
    public static void crewExcavatesBeneathUnbrokenCeilingAndBuildsInside(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 1, 2, 2);
        var be = site.be;
        var level = h.getLevel();
        var roof = site.plan.high.above(3);
        for (var p : BlockPos.betweenClosed(site.plan.low, roof)) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        }
        h.assertTrue(be.preview() && !be.excavating() && be.clearingTargets().size() == 2,
                "Normal clearance exceeded the footprint");
        h.assertTrue(be.toggleExcavation() && be.excavating() && be.clearingTargets().size() == 36
                && be.start(), "Wrong excavation limits");
        h.succeedWhen(() -> {
            site.done(h, 36);
            for (var p : BlockPos.betweenClosed(site.plan.low.atY(roof.getY()), roof)) {
                h.assertTrue(level.getBlockState(p).is(Blocks.STONE), "Excavated above the selected ceiling");
            }
        });
    }

    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 1300)
    public static void sealedSiteOpensOnlyTheApprovedShaftAndBuildsAfterReload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 1, 2, 2);
        var be = site.be;
        var level = h.getLevel();
        // 正面のステーション以外は、昇降口も外周通路も天井もすべて地山で塞ぐ。
        var min = site.plan.low.north().west();
        var max = site.plan.high.south().east().above(3);
        for (var p : BlockPos.betweenClosed(min, max)) {
            if (!p.equals(be.getBlockPos())) level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        }
        h.assertTrue(be.preview() && be.clearingTargets().size() == 2 && !be.clearingTargets().contains(be.shaft()),
                "Normal clearance included the shaft");
        h.assertTrue(be.toggleExcavation() && be.clearingTargets().size() == 40 && be.start(), "Wrong sealed volume");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.count(Blocks.STONE) >= 2, "Shaft never opened " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(be.shaft()) && level.isEmptyBlock(be.shaft().above())
                            && level.getBlockState(site.plan.high.above(2)).is(Blocks.STONE), "Did not open the entrance first");
                    be.load(be.saveWithoutMetadata());
                    h.assertTrue(be.clearingTargets().contains(be.shaft().above(3)), "Lost shaft approval on reload");
                })
                .thenWaitUntil(() -> site.done(h, 40))
                .thenExecute(() -> {
                    for (var p : BlockPos.betweenClosed(min, max)) {
                        if (p.equals(be.getBlockPos())) continue;
                        if (p.atY(min.getY()).equals(be.shaft()) && p.getY() < max.getY()) {
                            h.assertTrue(level.isEmptyBlock(p), "Shaft left blocked");
                        } else if (p.getY() == max.getY() || !site.plan.onFloor(p.atY(min.getY()), 0)) {
                            h.assertTrue(level.getBlockState(p).is(Blocks.STONE), "Unapproved excavation at " + p);
                        }
                    }
                }).thenSucceed();
    }

    /** 昇降口の手前も壁。最初の2マスはステーション正面の地上からしか掘れない。 */
    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 1300)
    public static void fullySealedPassageOpensFromStationFrontAfterReload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 1, 2, 2);
        var level = h.getLevel();
        var be = site.be;
        var front = be.getBlockPos().north();
        var shaft = be.shaft();
        var passage = shaft.north();
        for (int i = 0; i < site.workers.size(); i++) {
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(site.workers.get(i), Vec3.atBottomCenterOf(front.north().east(i)), 0, 0);
        }
        var entry = List.of(passage.above(), passage, shaft.above(), shaft, shaft.above(2), shaft.above(3));
        var approved = new HashSet<>(entry);
        for (var p : BlockPos.betweenClosed(site.plan.low, site.plan.high.above(2))) approved.add(p.immutable());

        var stone = new HashSet<BlockPos>();
        for (var p : BlockPos.betweenClosed(site.plan.low.north(2).west(), site.plan.high.south().east().above(3))) {
            if (!p.equals(be.getBlockPos()) && !p.equals(front) && !p.equals(front.above())) stone.add(p.immutable());
        }
        // 手前の壁の正面から掘る近道も塞ぐ。この列や入口上の天井は最後まで残す。
        for (int i = 0; i <= 4; i++) stone.add(passage.north().above(i));
        for (var p : stone) level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(approved.size() == 42 && be.toggleExcavation() && be.excavating()
                && be.clearingTargets().equals(approved) && be.start(), "Wrong sealed excavation limits");
        be.load(be.saveWithoutMetadata());
        h.assertTrue(be.excavating() && be.clearingTargets().equals(approved), "Reload changed approved cells");

        var sequence = h.startSequence();
        for (int i = 0; i < entry.size(); i++) {
            var p = entry.get(i);
            int removed = i + 1;
            sequence.thenWaitUntil(() -> h.assertTrue(level.isEmptyBlock(p),
                    "Stuck opening " + p + " at " + be.status() + " next=" + be.entranceTarget()))
                    .thenExecute(() -> h.assertTrue(site.count(Blocks.STONE) == removed
                                    && be.clearingTargets().size() == approved.size() - removed,
                            "Wrong excavation order at " + p + ", recovered " + site.count(Blocks.STONE)));
        }
        sequence.thenWaitUntil(() -> site.done(h, approved.size())).thenExecute(() -> {
            for (var p : stone) {
                if (!approved.contains(p)) h.assertTrue(level.getBlockState(p).is(Blocks.STONE), "Dug outside approval at " + p);
                else if (site.plan.part(p) == null) h.assertTrue(level.isEmptyBlock(p), "Left blocked passage at " + p);
            }
        }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 500)
    public static void normalClearanceReachesUnderExistingLowRoof(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 1, 2, 1);
        var level = h.getLevel();
        var be = site.be;
        var column = site.plan.controller;
        level.setBlock(column, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(column.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var roof = site.plan.high.above();
        for (var p : BlockPos.betweenClosed(site.plan.low.atY(roof.getY()), roof)) {
            level.setBlock(p, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
        }
        h.assertTrue(be.preview() && be.clearingTargets().size() == 2 && be.start(), "Wrong approval");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.count(Blocks.STONE) == 2,
                        "Could not enter two-block gap below existing roof " + be.status()))
                .thenExecute(() -> {
                    for (var p : BlockPos.betweenClosed(site.plan.low.atY(roof.getY()), roof)) {
                        h.assertTrue(level.getBlockState(p).is(Blocks.GLASS), "Removed the existing roof");
                    }
                    be.cancel();
                }).thenWaitUntil(() -> h.assertTrue(!be.active(), "Could not leave site"))
                .thenExecute(() -> site.clean(h)).thenSucceed();
    }

    /** 検証ワールドと同じく、5段の予定地に高さ7の冷却塔が残っている。 */
    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 1800)
    public static void crewReclaimsIdleTowerAndRebuildsFiveLayerPlan(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 5, 5, 3);
        var be = site.be;
        var level = h.getLevel();
        var controller = be.getBlockPos().south(2).above();
        var tower = Blueprints.layout(Blueprints.Kind.COOLING_TOWER, controller, Direction.SOUTH, 7);
        var expected = new java.util.HashMap<Block, Integer>();
        tower.forEach((pos, state) -> {
            if (state.isAir()) return;
            level.setBlock(pos, state, Block.UPDATE_ALL);
            expected.merge(state.getBlock(), 1, Integer::sum);
        });
        int total = expected.values().stream().mapToInt(Integer::intValue).sum();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.getBlockEntity(controller) instanceof CoolingTowerControllerBlockEntity machine
                        && machine.structureSize() == 7, "Tower not formed"))
                .thenExecute(() -> {
                    h.assertTrue(be.preview() && be.clearingTargets().size() == 77, "Wrong overlap with the 5-layer plan");
                    h.assertTrue(be.toggleExcavation() && be.clearingTargets().size() == total && be.start(),
                            "Excavation missed tower parts");
                }).thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                        "Tower rebuild stalled " + be.status() + " layer=" + be.layer() + " left=" + be.clearingTargets().size()
                                + " " + be.clearingTargets().stream().limit(2).toList() + " " + site.workers.stream()
                                .map(a -> a.position() + " " + be.instruction(a)).toList()))
                .thenExecute(() -> {
                    h.assertTrue(site.plan.drawing().keySet().stream().allMatch(p -> site.plan.matches(level, p))
                            && site.count(Blocks.OAK_PLANKS) == 0 && level.isEmptyBlock(controller)
                            && be.energy().getEnergyStored() == ENERGY - (total + 2) * ConstructionStationBlockEntity.COST,
                            "Wrong materials or FE cost after tower removal");
                    expected.forEach((block, count) -> h.assertTrue(site.count(block) == count, "Lost tower part " + block));
                    site.clean(h);
                }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 700)
    public static void roofReturnSurvivesReloadDuringAndAfterPaving(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 7, 2, 1);
        var be = site.be;
        var level = h.getLevel();
        var plan = site.plan;
        var top = plan.high.getY();
        var head = plan.shaft.atY(top + 2);
        var ceiling = head.above();
        var obstacles = List.of(head, plan.controller.atY(top + 1), plan.controller.atY(top + 2));
        for (var pos : obstacles) level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(ceiling, Blocks.GLASS.defaultBlockState());
        h.assertTrue(!be.start() && be.status() == Status.NEEDS_DIG && be.clearingTargets().isEmpty(),
                "No warning for blocked return above the lift");
        h.assertTrue(be.toggleExcavation() && be.clearingTargets().equals(new HashSet<>(obstacles)) && be.start(),
                "Wrong headroom approval");
        var registries = level.registryAccess();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.raisingForReturn() && be.ownsFloor(plan.low.above())
                        && !be.ownsFloor(plan.high) && be.ownsFloor(plan.low), "No partial roof deck " + be.status()
                        + " layer=" + be.layer() + " left=" + be.clearingTargets() + " " + site.workers.stream()
                        .map(a -> a.position() + " " + be.instruction(a)).toList()))
                .thenExecute(() -> be.load(be.saveWithoutMetadata()))
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.RETURNING && be.landing().getY() == top + 1
                        && be.ownsFloor(plan.high) && !be.ownsFloor(plan.low), "Final deck did not finish after reload"))
                .thenExecute(() -> {
                    h.assertTrue(be.layer() == 1 && be.height() == 2 && be.value(5) == plan.total,
                            "Return changed plan progress");
                    be.load(be.saveWithoutMetadata());
                })
                .thenWaitUntil(() -> site.done(h, obstacles.size()))
                .thenExecute(() -> h.assertTrue(level.getBlockState(ceiling).is(Blocks.GLASS)
                        && level.isEmptyBlock(head), "Excavation exceeded the two-block clearance"))
                .thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 700)
    public static void partialDeckSurvivesReloadPauseAndCancellation(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 7, 4, 1);
        var be = site.be;
        var level = h.getLevel();
        var high = site.plan.controller.above(3);
        level.setBlock(high, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(high.south(6).east(6), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(be.toggleExcavation() && be.start(), "Failed to start excavation");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.ownsFloor(site.plan.low.above(2))
                        && !be.ownsFloor(site.plan.high.below()), "No partial scaffold"))
                .thenExecute(() -> {
                    h.assertTrue(be.placements().isEmpty(), "Started work on an unfinished deck");
                    be.load(be.saveWithoutMetadata());
                })
                .thenWaitUntil(() -> h.assertTrue(be.excavating() && be.clearingTargets().size() == 1,
                        "Did not finish first removal after reload"))
                .thenExecute(() -> h.assertTrue(be.pause(), "Pause rejected"))
                .thenWaitUntil(() -> h.assertTrue(be.paused(), "Failed to land on pause " + be.status()))
                .thenExecute(() -> {
                    be.load(be.saveWithoutMetadata());
                    h.assertTrue(be.clearingTargets().size() == 1 && be.resume(), "Did not retain clearance");
                })
                .thenWaitUntil(() -> h.assertTrue(!be.placements().isEmpty(), "Did not resume excavation"))
                .thenExecute(be::cancel)
                .thenWaitUntil(() -> h.assertTrue(!be.active(), "Stuck returning from clearance"))
                .thenExecute(() -> {
                    h.assertTrue(site.count(Blocks.STONE) == 1 && site.count(Blocks.OAK_PLANKS) == 2
                            && be.energy().getEnergyStored() == ENERGY - ConstructionStationBlockEntity.COST, "Loss after cancel");
                    site.clean(h);
                }).thenSucceed();
    }

    /** 地山に囲まれた既設の床。撤去済みの通路から縁を登り、最後に残った穴も埋める。 */
    @GameTest(template = "huge", batch = "construction_excavation", timeoutTicks = 1800)
    public static void excavationRetainsRingAndCrewFillsItsCenter(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = prepare(h, 3, 2, 3);
        var be = site.be;
        var level = h.getLevel();
        var blocks = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        for (var p : site.plan.excavationVolume()) level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var roof = site.plan.high.above(3);
        for (var p : BlockPos.betweenClosed(site.plan.low.atY(roof.getY()), roof)) {
            level.setBlock(p, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
        }
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) {
            var local = new BlockPos(x, 0, z);
            boolean center = x == 1 && z == 1;
            if (!center) level.setBlock(site.plan.controller.offset(local), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
            blocks.put(local, (center ? Blocks.OAK_PLANKS : Blocks.STONE_BRICKS).defaultBlockState());
            if (x != 1 && z != 1) blocks.put(local.above(), Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState());
        }
        var card = be.inventory().getStackInSlot(0).copy();
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(3, 2, 3, Direction.SOUTH, blocks));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.OAK_PLANKS));
        be.inventory().setStackInSlot(2, new ItemStack(Blocks.LIGHT_BLUE_STAINED_GLASS, 4));
        h.assertTrue(be.toggleExcavation() && be.clearingTargets().size() == 92 && be.start(), "Unexpected excavation area");
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == Status.FINISHED, "Excavation stalled " + be.status() + " layer=" + be.layer()
                    + " remaining=" + be.clearingTargets().size() + " " + be.clearingTargets().stream().limit(3).toList()
                    + " " + site.workers.stream().map(a -> a.position() + " " + be.instruction(a)).toList());
            h.assertTrue(site.count(Blocks.STONE) == 92 && be.energy().getEnergyStored() == ENERGY - 97 * ConstructionStationBlockEntity.COST
                    && plan.drawing().keySet().stream().allMatch(p -> plan.matches(level, p)), "Lost terrain or consumed a matching block");
            for (var p : BlockPos.betweenClosed(site.plan.low.atY(roof.getY()), roof)) {
                h.assertTrue(level.getBlockState(p).is(Blocks.GLASS), "Damaged the ceiling");
            }
            site.clean(h);
        });
    }
}
