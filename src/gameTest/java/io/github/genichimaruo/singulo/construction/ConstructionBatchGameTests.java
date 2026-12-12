package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.HOME;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 倉庫からの出庫・返却は実際に歩く作業員に任せ、倉庫・手持ち・設置済みの合計を追う。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionBatchGameTests {
    private static final int ENERGY = 10_000;

    private record Site(ConstructionStationBlockEntity be, ConstructionPlan plan, BarrelBlockEntity barrel,
                        List<RuinAndroid> crew) {
        int placed() {
            return (ENERGY - be.energy().getEnergyStored()) / ConstructionStationBlockEntity.COST;
        }

        void checkStock(GameTestHelper h, Block block, int initial) {
            int built = (int) plan.layers.getFirst().stream().filter(pos -> h.getLevel().getBlockState(pos).is(block)).count();
            int stored = barrel.countItem(block.asItem());
            int held = crew.stream().mapToInt(a -> a.inventory().countItem(block.asItem())).sum();
            h.assertTrue(stored + held + built == initial,
                    "Changed stock of " + block + " in storage, hands and world " + stored + "/" + held + "/" + built);
        }

        void checkReturned(GameTestHelper h, int built) {
            h.assertTrue(be.paused() && placed() == built, "Construction continued during pause");
            h.assertTrue(crew.stream().allMatch(a -> a.constructionStation() == null && !a.isWorking()),
                    "Pause did not release the crew");
            h.assertTrue(barrel.countItem(SinguloBlocks.SIMPLE.get("genesis_frame").get().asItem())
                    + barrel.countItem(SinguloBlocks.GENESIS_CORE.get().asItem()) == 9 - built,
                    "Unused materials did not return to the original barrel");
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty(), "Dropped building parts");
        }
    }

    private static RuinAndroid waitingGuard(GameTestHelper h, UUID owner, BlockPos dock) {
        var worker = guard(h, owner, dock);
        worker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(dock.south())), 0, 0);
        return worker;
    }

    private static Site site(GameTestHelper h) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xBA7C, h.absolutePos(STATION).asLong());
        var crew = List.of(waitingGuard(h, owner, HOME), waitingGuard(h, owner, HOME.east()),
                waitingGuard(h, owner, HOME.east(5)));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = h.getBlockEntity(STATION);
        be.setOwner(owner);
        h.setBlock(STATION.east(), Blocks.BARREL);
        BarrelBlockEntity barrel = h.getBlockEntity(STATION.east());
        var frame = SinguloBlocks.SIMPLE.get("genesis_frame").get();
        var core = SinguloBlocks.GENESIS_CORE.get();
        barrel.setItem(0, new ItemStack(frame, 8));
        barrel.setItem(1, new ItemStack(core));
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.GENESIS_ENGINE.id());
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        be.energy().receiveEnergy(ENERGY, false);
        h.assertTrue(be.inventory().insertItem(0, card, false).isEmpty(), "Rejected the blueprint");
        var site = new Site(be, plan, barrel, crew);
        h.onEachTick(() -> {
            site.checkStock(h, frame, 8);
            site.checkStock(h, core, 1);
            long built = plan.layers.getFirst().stream().filter(p -> plan.matches(h.getLevel(), p)).count();
            h.assertTrue(ENERGY - be.energy().getEnergyStored() == built * ConstructionStationBlockEntity.COST,
                    "Charged for a pickup, return or unplaced part");
        });
        return site;
    }

    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 160)
    public static void manualCrewRequiresStartAndRejectsOtherOwners(GameTestHelper h) {
        var site = site(h);
        var be = site.be;
        var foreign = waitingGuard(h, new UUID(0xBAD, be.getBlockPos().asLong()), HOME.east(7));
        var unselected = site.crew.getLast();
        var selected = site.crew.subList(0, 2);
        h.onEachTick(() -> h.assertTrue(foreign.constructionStation() == null && unselected.constructionStation() == null,
                "An unselected or foreign guard joined the job"));
        h.startSequence().thenIdle(25).thenExecute(() -> {
            h.assertTrue(!be.active() && site.placed() == 0 && site.crew.stream().noneMatch(RuinAndroid::isWorking)
                    && site.barrel.getItem(0).getCount() == 8 && site.barrel.getItem(1).getCount() == 1,
                    "Inserting the card started construction or removed stock");
            h.assertTrue(be.setAutomatic(false) && !be.start(), "Manual mode started without a selection");
            h.assertTrue(!be.candidates().contains(foreign) && !be.toggleWorker(foreign.getUUID()),
                    "Accepted another owner's guard");
            for (var a : selected) h.assertTrue(be.toggleWorker(a.getUUID()), "Could not select an idle guard");
            h.assertTrue(be.start() && !be.toggleWorker(unselected.getUUID()) && !be.setAutomatic(true),
                    "Failed to start with a fixed manual crew");
        }).thenWaitUntil(() -> h.assertTrue(selected.stream().allMatch(a -> be.getBlockPos().equals(a.constructionStation()))
                && selected.stream().anyMatch(a -> !a.constructionCargo().isEmpty()), "Selected guards did not collect parts"))
                .thenExecute(() -> h.assertTrue(be.pause(), "Could not pause the selected crew"))
                .thenWaitUntil(() -> h.assertTrue(be.paused(), "Manual crew did not finish returning"))
                .thenExecute(() -> site.checkReturned(h, 0)).thenSucceed();
    }

    private static int carried(RuinAndroid worker) {
        return worker.constructionCargo().stream().mapToInt(ItemStack::getCount).sum();
    }

    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 650)
    public static void singleFreeSlotDoesNotBlockTheMiddleComponent(GameTestHelper h) {
        var site = site(h);
        var be = site.be;
        var worker = site.crew.getFirst();
        var slots = worker.carrySlots();
        for (int i = 1; i < slots.length; i++) worker.inventory().setItem(slots[i], new ItemStack(Blocks.DIRT));
        h.assertTrue(worker.freeCarry() == 1 && be.setAutomatic(false) && be.toggleWorker(worker.getUUID()) && be.start(),
                "Could not assign a guard with one free slot");
        h.succeedWhen(() -> {
            h.assertTrue(be.layer() == 1 && site.placed() == 9, "Did not switch between frames and core " + be.status()
                    + " " + be.instruction(worker) + " " + worker.constructionCargo());
            h.assertTrue(worker.inventory().countItem(Blocks.DIRT.asItem()) == slots.length - 1, "Used personal slots");
        });
    }

    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 320)
    public static void queuedWorkersReturnBatchesAndResumeFromTheBarrel(GameTestHelper h) {
        var site = site(h);
        var be = site.be;
        var crew = site.crew;
        h.assertTrue(be.start(), "Could not start automatic construction");
        class QueueCheck implements Runnable {
            final int[][] together = new int[crew.size()][crew.size()];
            boolean sawQueue;
            int beforePause;

            @Override
            public void run() {
                int picking = 0;
                var waiting = new HashSet<BlockPos>();
                for (int i = 0; i < crew.size(); i++) {
                    var worker = crew.get(i);
                    for (int j = 0; j < i; j++) {
                        var other = crew.get(j);
                        if (worker.isWorking() && other.isWorking() && worker.blockPosition().equals(other.blockPosition())) {
                            h.assertTrue(++together[i][j] < 20, "Builders overlapped for a second at " + worker.blockPosition());
                        } else together[i][j] = 0;
                    }
                    var step = be.instruction(worker);
                    if (step == null) continue;
                    if (step.action() == Action.PICKUP) picking++;
                    if (step.action() == Action.WAIT) h.assertTrue(!step.stand().equals(be.shaft()) && waiting.add(step.stand()),
                            "The queue shared a stand or blocked the handover");
                }
                h.assertTrue(picking <= 1, "Multiple workers were called to collect parts together");
                sawQueue |= picking == 1 && waiting.size() == 2;
            }
        }
        var queue = new QueueCheck();
        h.onEachTick(queue);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(crew.stream().filter(a -> carried(a) > 1).count() >= 2,
                "Two workers never carried separate batches from the barrel")).thenExecute(() -> {
            h.assertTrue(queue.sawQueue, "Did not observe one handover and two distinct waiting spots");
            queue.beforePause = site.placed();
            h.assertTrue(be.pause() && !be.paused() && !be.resume(), "Paused or resumed before workers returned");
        }).thenWaitUntil(() -> h.assertTrue(be.paused(), "The loaded crew did not return"))
                .thenExecute(() -> site.checkReturned(h, queue.beforePause))
                .thenIdle(20).thenExecute(() -> {
                    site.checkReturned(h, queue.beforePause);
                    h.assertTrue(be.resume(), "Could not resume the paused job");
                }).thenWaitUntil(() -> h.assertTrue(site.placed() > queue.beforePause, "No new part was built after resuming"))
                .thenExecute(() -> {
                    queue.beforePause = site.placed();
                    h.assertTrue(be.pause(), "Could not pause after placing a part");
                }).thenWaitUntil(() -> h.assertTrue(be.paused(), "Resumed crew did not return " + be.status() + " "
                        + crew.stream().map(a -> a.position() + " cargo=" + carried(a) + " step=" + be.instruction(a)).toList()))
                .thenExecute(() -> site.checkReturned(h, queue.beforePause)).thenSucceed();
    }
}
