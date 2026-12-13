package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.HOME;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 現場の一部が止まったときも、実際に歩く護衛がほかの列を進め、残った予約を引き継ぐ。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionAutonomyGameTests {
    private static final int ENERGY = 10_000;

    private record Site(ConstructionStationBlockEntity be, ConstructionPlan plan, List<BlockPos> gaps,
                        List<RuinAndroid> crew, int initial) {
        int placed(GameTestHelper h) {
            return (int) gaps.stream().filter(pos -> plan.matches(h.getLevel(), pos)).count();
        }

        void checkStock(GameTestHelper h) {
            int built = placed(h);
            var tube = SinguloBlocks.ACCELERATOR_TUBE.get().asItem();
            int held = crew.stream().mapToInt(a -> a.inventory().countItem(tube)).sum();
            int stored = 0;
            for (int i = 1; i < be.inventory().getSlots(); i++) {
                var stack = be.inventory().getStackInSlot(i);
                if (stack.is(tube)) stored += stack.getCount();
            }
            h.assertTrue(built + held + stored == initial, "Tube count changed in world, hands and station: "
                    + built + "/" + held + "/" + stored);
            h.assertTrue(ENERGY - be.energy().getEnergyStored() == built * ConstructionStationBlockEntity.COST,
                    "Charged power for a failed or repeated placement");
        }

        void checkFinished(GameTestHelper h) {
            h.assertTrue(be.status() == Status.FINISHED, "Unfinished ring: " + be.status() + ", placed " + placed(h));
            h.assertTrue(Blueprints.formedSize(h.getLevel(), plan.controller, plan.kind) == 8, "Ring did not form");
            h.assertTrue(crew.stream().allMatch(a -> a.constructionStation() == null
                            && a.inventory().countItem(SinguloBlocks.ACCELERATOR_TUBE.get().asItem()) == 0),
                    "Worker kept an assignment or materials after completion");
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Dropped a tube");
            checkStock(h);
        }
    }

    /** 辺8の加速器の手前だけ、別々の列に同じチューブ4本分の空きを残す。 */
    private static Site site(GameTestHelper h, int count) {
        return site(h, count, false);
    }

    private static Site site(GameTestHelper h, int count, boolean oneColumn) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xA070, h.absolutePos(STATION).asLong());
        var crew = new ArrayList<RuinAndroid>();
        for (int i = 0; i < count; i++) {
            var dock = HOME.east(i);
            var worker = guard(h, owner, dock);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(dock.south())), 0, 0);
            crew.add(worker);
        }
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.PARTICLE_ACCELERATOR.id());
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        var front = plan.controller.south();
        var gaps = oneColumn ? plan.parts(0).stream().filter(p -> p.getX() == plan.low.getX() + 1
                        && plan.layout.get(p).is(SinguloBlocks.ACCELERATOR_TUBE.get())).limit(4).toList()
                : List.of(front.west(2), front.west(), front.east(), front.east(2));
        h.assertTrue(gaps.size() == 4 && gaps.stream().allMatch(p -> plan.layout.get(p).is(SinguloBlocks.ACCELERATOR_TUBE.get())),
                "Expected four straight tube positions");
        for (var entry : plan.layout.entrySet()) {
            if (!gaps.contains(entry.getKey())) h.getLevel().setBlock(entry.getKey(), entry.getValue(), Block.UPDATE_ALL);
        }
        // 予備は置かない。停止した護衛の手持ちも回収できて初めて全てそろう。
        var site = new Site(be, plan, gaps, crew, gaps.size());
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(SinguloBlocks.ACCELERATOR_TUBE.get(), site.initial));
        be.energy().receiveEnergy(ENERGY, false);
        h.assertTrue(be.start(), "Construction did not start");
        h.onEachTick(() -> site.checkStock(h));
        return site;
    }

    @GameTest(template = "huge", batch = "construction_autonomy", timeoutTicks = 400)
    public static void rejectedPlacementDoesNotBlockOtherColumns(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h, 1);
        // 経路の選び方によらず、最初に設置を試みたマスだけを拒否し続ける。
        var gate = new Object() {
            BlockPos denied;
            boolean released;
        };
        Consumer<BlockEvent.EntityPlaceEvent> deny = event -> {
            if (gate.released || event.getLevel() != h.getLevel() || !site.gaps.contains(event.getPos())) return;
            if (gate.denied == null) gate.denied = event.getPos().immutable();
            if (gate.denied.equals(event.getPos())) event.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(deny);
        TestScope.of(h).defer(() -> MinecraftForge.EVENT_BUS.unregister(deny));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(gate.denied != null && site.placed(h) == site.gaps.size() - 1,
                "Other columns stalled at " + gate.denied + ", placed " + site.placed(h) + ", " + site.be.status()))
                .thenExecute(() -> {
                    h.assertTrue(h.getLevel().isEmptyBlock(gate.denied) && site.be.active(), "Ignored denied placement");
                    gate.released = true;
                })
                .thenWaitUntil(() -> site.checkFinished(h)).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_autonomy", timeoutTicks = 400)
    public static void obstructionDoesNotStopTheRestOfTheSameColumn(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h, 1, true);
        var last = site.gaps.get(0);
        h.getLevel().setBlock(last, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.placed(h) == 3 && site.be.status() == Status.BLOCKED,
                "Guard waited for the far end of this column, placed " + site.placed(h) + ", " + site.be.status()))
                .thenExecute(() -> {
                    h.assertTrue(h.getLevel().getBlockState(last).is(Blocks.STONE), "Replaced the existing block");
                    h.getLevel().setBlock(last, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }).thenWaitUntil(() -> site.checkFinished(h)).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_autonomy", timeoutTicks = 400)
    public static void anotherGuardTakesTheStoppedWorkersReservation(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        interrupt(h, false);
    }

    @GameTest(template = "huge", batch = "construction_autonomy", timeoutTicks = 400)
    public static void anotherGuardTakesOverWhenAllPathsAreCut(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        interrupt(h, true);
    }

    private static void interrupt(GameTestHelper h, boolean trap) {
        var site = site(h, 2);
        var stop = new Object() {
            RuinAndroid worker, replacement;
            BlockPos target;
        };
        h.startSequence().thenWaitUntil(() -> {
            for (var worker : site.crew) {
                var step = site.be.instruction(worker);
                if (step == null || step.action() != Action.PLACE || worker.blockPosition().equals(site.be.shaft())) continue;
                stop.worker = worker;
                stop.replacement = worker == site.crew.get(0) ? io.github.genichimaruo.singulo.compat.Legacy.last(site.crew) : site.crew.get(0);
                stop.target = step.target();
                break;
            }
            h.assertTrue(stop.worker != null, "No guard left the pickup point carrying a reservation");
        }).thenExecute(() -> {
            h.assertTrue(!stop.worker.constructionCargo().isEmpty() && h.getLevel().isEmptyBlock(stop.target),
                    "No live placement to interrupt");
            stop.worker.getNavigation().stop();
            stop.worker.setDeltaMovement(Vec3.ZERO);
            if (trap) {
                // AIは動いたまま。受取口と作業床の外で、別の立ち位置を選んでも届かない状況を作る。
                var cell = STATION.east(4).north();
                for (var side : Direction.Plane.HORIZONTAL) {
                    h.setBlock(cell.relative(side), Blocks.STONE);
                    h.setBlock(cell.relative(side).above(), Blocks.STONE);
                }
                io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(stop.worker, Vec3.atBottomCenterOf(h.absolutePos(cell)), 0, 0);
            } else stop.worker.setNoAi(true);
        }).thenWaitUntil(() -> {
            var next = site.be.instruction(stop.replacement);
            h.assertTrue(next != null && next.action() == Action.PLACE && next.target().equals(stop.target),
                    "Second guard did not take over " + stop.target + ", current task " + next + ", " + site.be.status());
        }).thenWaitUntil(() -> h.assertTrue(site.plan.matches(h.getLevel(), stop.target), "Replacement never placed the tube"))
                .thenExecute(() -> {
                    if (trap) {
                        h.assertTrue(!stop.worker.isNoAi() && stop.worker.blockPosition().equals(h.absolutePos(STATION.east(4).north())),
                                "Trapped guard escaped before handover");
                    } else {
                        h.assertTrue(stop.worker.isNoAi(), "Stopped guard resumed before handover");
                        stop.worker.setNoAi(false);
                    }
                })
                .thenWaitUntil(() -> site.checkFinished(h)).thenSucceed();
    }
}
