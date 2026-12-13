package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.LinkedHashMap;
import net.minecraft.core.BlockPos;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.HOME;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;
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

/** 実際の配分と施工を受け取り回数・持ち物・連続設置で検査する。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionEfficiencyGameTests {
    private static final int ENERGY = 32_000;

    /** 土の上面を取り除いてから同じ範囲に石材を敷く。3体とも十分な仕事がある。 */
    @GameTest(template = "huge", batch = "construction_efficiency", timeoutTicks = 1100)
    public static void threeWorkersShareBothAnOpenDigAndItsRebuild(GameTestHelper h) {
        var level = h.getLevel();
        var owner = new UUID(0x283, h.absolutePos(STATION).asLong());
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var crew = List.of(guard(h, owner), guard(h, owner, HOME.east()), guard(h, owner, HOME.east(4)));
        for (int i = 0; i < crew.size(); i++) {
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(crew.get(i), Vec3.atBottomCenterOf(h.absolutePos(STATION.offset(i * 3 - 3, 0, -1))), 0, 0);
        }
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 6, 0, 5)) blocks.put(p.immutable(), Blocks.STONE_BRICKS.defaultBlockState());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(7, 1, 6, Direction.SOUTH, blocks));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        for (var p : plan.parts(0)) level.setBlockAndUpdate(p, Blocks.DIRT.defaultBlockState());
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.STONE_BRICKS, blocks.size()));
        be.energy().setEnergy(ENERGY);
        h.assertTrue(be.start() && be.demolishing() && !be.excavating() && be.clearingTargets().size() == blocks.size(),
                "Starting the shared site skipped default clearance");
        var progress = new Object() { int digging, placing; };
        h.onEachTick(() -> {
            var jobs = be.placements();
            if (jobs.size() != 3) return;
            h.assertTrue(jobs.stream().flatMap(j -> java.util.stream.Stream.of(j.stand(), j.target())).distinct().count() == 6,
                    "Workers shared a reservation " + jobs);
            if (jobs.stream().allMatch(j -> j.action() == Action.CLEAR)) progress.digging++;
            if (jobs.stream().allMatch(j -> j.action() == Action.PLACE)) progress.placing++;
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                "Shared site stalled " + be.status() + " " + be.placements()))
                .thenExecute(() -> {
                    h.assertTrue(progress.digging >= 6 && progress.placing >= 6,
                            "Expected all three workers active for at least one work cycle " + progress.digging + "/" + progress.placing);
                    h.assertTrue(crew.stream().allMatch(a -> a.carryEmpty() && a.constructionStation() == null)
                            && plan.parts(0).stream().allMatch(p -> plan.matches(level, p))
                            && be.energy().getEnergyStored() == ENERGY - blocks.size() * 2 * ConstructionStationBlockEntity.COST,
                            "Incorrect recovery or construction cost");
                }).thenSucceed();
    }

    private static void build(GameTestHelper h, Blueprints.Kind kind, int offset) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0x28, h.absolutePos(STATION).asLong());
        var crew = List.of(guard(h, owner), guard(h, owner, HOME.east()), guard(h, owner, HOME.east(2)));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), kind.id());
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card, offset);
        be.inventory().insertItem(0, card, false);
        for (int i = 0; i < Math.abs(offset); i++) h.assertTrue(be.shift(Integer.signum(offset)), "Cannot adjust site");
        Map<Block, Integer> costs = new LinkedHashMap<>();
        for (var row : plan.layers) for (var pos : row) costs.merge(plan.layout.get(pos).getBlock(), 1, Integer::sum);
        int slot = 1;
        for (var entry : costs.entrySet()) {
            var rest = new ItemStack(entry.getKey(), entry.getValue());
            while (!rest.isEmpty()) rest = be.inventory().insertItem(slot++, rest, false);
        }
        be.energy().receiveEnergy(ENERGY, false);
        h.assertTrue(be.start(), "Could not start construction");

        class Progress implements Runnable {
            final int[] held = new int[3], loaded = new int[3], visits = new int[3];
            final long[] previous = new long[3];
            final BlockPos[] stands = new BlockPos[3];
            boolean consecutive, parallel, rising;

            @Override public void run() {
                int placing = 0;
                for (int i = 0; i < crew.size(); i++) {
                    RuinAndroid guard = crew.get(i);
                    var step = be.instruction(guard);
                    if (step != null) {
                        if (step.action() == ConstructionStationBlockEntity.Action.RISE) rising = true;
                        if (step.action() == ConstructionStationBlockEntity.Action.PLACE) placing++;
                    }
                    int count = guard.constructionCargo().stream().mapToInt(ItemStack::getCount).sum();
                    if (count > held[i]) {
                        visits[i]++;
                        loaded[i] += count - held[i];
                    } else if (count < held[i]) {
                        long now = h.getLevel().getGameTime();
                        if (guard.blockPosition().equals(stands[i]) && now - previous[i] <= 5) consecutive = true;
                        stands[i] = guard.blockPosition();
                        previous[i] = now;
                    }
                    held[i] = count;
                }
                parallel |= placing > 1;
            }
        }
        var progress = new Progress();
        h.onEachTick(progress);
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED, "Unfinished layer " + be.layer()
                    + " " + be.status() + " " + be.value(5) + "/" + plan.total + " "
                    + crew.stream().map(a -> a.position() + " " + be.instruction(a) + " " + a.constructionCargo()).toList());
            h.assertTrue(progress.rising && progress.parallel, "Scaffolding or parallel work was bypassed");
            if (kind == Blueprints.Kind.GENESIS_ENGINE) {
                for (int i = 0; i < crew.size(); i++) h.assertTrue(progress.visits[i] == 1 && progress.loaded[i] == 7,
                        "Expected one balanced load per guard " + java.util.Arrays.toString(progress.visits)
                                + " " + java.util.Arrays.toString(progress.loaded));
            } else h.assertTrue(progress.consecutive, "No consecutive placements from the same stand");
            h.assertTrue(ENERGY - be.energy().getEnergyStored() == plan.total * ConstructionStationBlockEntity.COST
                    && plan.layout.keySet().stream().allMatch(p -> plan.matches(h.getLevel(), p)), "Wrong site or cost");
            h.assertTrue(crew.stream().allMatch(a -> a.carryEmpty() && a.constructionStation() == null), "Crew still has parts");
        });
    }

    @GameTest(template = "huge", batch = "construction_efficiency", timeoutTicks = 800)
    public static void shiftedEngineTakesOneTripPerWorker(GameTestHelper h) {
        build(h, Blueprints.Kind.GENESIS_ENGINE, -3);
    }

    @GameTest(template = "huge", batch = "construction_efficiency", timeoutTicks = 1400)
    public static void denseSiteUsesConsecutivePlacements(GameTestHelper h) {
        build(h, Blueprints.Kind.DEGENERATE_COMPACTOR, 2);
    }
}
