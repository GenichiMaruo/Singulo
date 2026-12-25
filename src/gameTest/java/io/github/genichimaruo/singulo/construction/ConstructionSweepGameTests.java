package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestReports;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionSweepGameTests {
    private static ItemStack floor(int width, int depth) {
        var colors = List.of(Blocks.BLACK_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.CYAN_CONCRETE,
                Blocks.LIGHT_BLUE_CONCRETE, Blocks.ORANGE_CONCRETE);
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++) {
            var color = colors.get((x / 4 + z / 4) % colors.size());
            blocks.put(new BlockPos(x, 0, z), color.defaultBlockState());
        }
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(width, 1, depth, Direction.SOUTH, blocks));
        return card;
    }

    @GameTest(template = "accelerator", batch = "construction_sweep")
    public static void oddAndEvenRowsLeaveTheCenterOpenUntilBothSidesAreDone(GameTestHelper h) {
        var level = h.getLevel();
        var center = h.absolutePos(new BlockPos(20, 1, 20));
        for (var back : Direction.Plane.HORIZONTAL) {
            for (int width = 1; width <= 12; width++) {
                var plan = new ConstructionPlan(center.relative(back, -5), back, floor(width, 7));
                var filled = new HashSet<BlockPos>();
                for (var stop : ConstructionStop.sweep(plan, plan.parts(0))) {
                    h.assertTrue(plan.onFloor(stop.stand(), 0) && !filled.contains(stop.stand())
                            && stop.targets().size() <= 6, "Bad stand " + stop);
                    for (var p : stop.targets()) {
                        h.assertTrue(plan.inReach(level, stop.stand(), p) && filled.add(p), "Bad target " + p + " at " + stop);
                        level.setBlockAndUpdate(p, plan.part(p));
                    }
                }
                h.assertTrue(filled.size() == width * 7, "Missed some edge cells");
                for (var p : filled) level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            }
        }
        h.succeed();
    }

    /** 工期だけでなく、荷物・担当・実際に歩いた距離・離れた場所への飛び移りを追う。 */
    @GameTest(template = "accelerator", batch = "construction_sweep", timeoutTicks = 4000)
    public static void threeGuardsSweepFiveColorFloorWithoutTradingAreas(GameTestHelper h) {
        sweep(h, 3);
    }

    /** 検証ワールドと同じ左右各4台から出発。32×32を1機128マスずつ担当する。 */
    @GameTest(template = "accelerator", batch = "construction_sweep", timeoutTicks = 4000)
    public static void eightGuardsSweepFiveColorFloorFromBothBanksOfDocks(GameTestHelper h) {
        sweep(h, 8);
    }

    private static void sweep(GameTestHelper h, int count) {
        var level = h.getLevel();
        var station = new BlockPos(20, 1, 7);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 39, 0, 41)) h.setBlock(p, Blocks.STONE);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, station);
        var owner = new UUID(0x532, be.getBlockPos().asLong());
        be.setOwner(owner);
        while (be.crewLimit() < count) h.assertTrue(be.changeCrewLimit(1), "Cannot expand the crew");
        var card = floor(32, 32);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        var crew = new ArrayList<RuinAndroid>();
        for (int i = 0; i < count; i++) {
            var dock = count == 3 ? station.west(5).north(6 - 3 * i)
                    : station.relative(i < 4 ? Direction.WEST : Direction.EAST, 6).north(6 - 2 * (i % 4));
            var a = guard(h, owner, dock);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(a, Vec3.atBottomCenterOf(h.absolutePos(dock.above())), 0, 0);
            crew.add(a);
        }
        h.setBlock(station.east(), Blocks.CHEST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, station.east());
        var counts = new LinkedHashMap<Block, Integer>();
        for (var p : plan.parts(0)) counts.merge(plan.part(p).getBlock(), 1, Integer::sum);
        int slot = 0;
        for (var entry : counts.entrySet()) {
            for (int n = entry.getValue(); n > 0; n -= 64) chest.setItem(slot++, new ItemStack(entry.getKey(), Math.min(n, 64)));
        }
        be.inventory().setStackInSlot(0, card);
        be.energy().setEnergy(ConstructionStationBlockEntity.CAPACITY);
        h.assertTrue(be.start(), "Cannot start the floor");
        var last = crew.stream().map(RuinAndroid::position).toArray(Vec3[]::new);
        var previous = new BlockPos[count];
        var pending = new BlockPos[count];
        var placed = new int[count];
        var distance = new double[count];
        h.onEachTick(() -> {
            for (int i = 0; i < crew.size(); i++) {
                var worker = crew.get(i);
                distance[i] += last[i].distanceTo(worker.position());
                last[i] = worker.position();
                var p = pending[i];
                if (p != null && plan.matches(level, p)) {
                    h.assertTrue(previous[i] == null || previous[i].distSqr(p) <= 25, "Long detour " + previous[i] + " -> " + p);
                    previous[i] = p;
                    placed[i]++;
                    int verified = Arrays.stream(placed).sum();
                    h.assertTrue(verified <= 1024, "More placements than floor blocks");
                    if (verified % 128 == 0) TestReports.checkpoint(h, verified, 1024);
                }
                var step = be.instruction(worker);
                pending[i] = step != null && step.action() == Action.PLACE ? step.target() : null;
                h.assertTrue(pending[i] == null || be.inZone(worker.getUUID(), pending[i]), "Left assigned area " + pending[i]);
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                "Floor stalled at " + be.value(5) + " " + be.status() + " " + be.placements()))
                .thenExecute(() -> {
                    Arrays.sort(placed);
                    h.assertTrue(Arrays.stream(placed).sum() == 1024 && placed[count - 1] - placed[0] <= 1,
                            "Unbalanced areas " + Arrays.toString(placed));
                    h.assertTrue(Arrays.stream(distance).sum() < 1100, "Too much walking " + Arrays.toString(distance));
                    h.assertTrue(plan.parts(0).stream().allMatch(p -> plan.matches(level, p))
                            && crew.stream().allMatch(a -> a.carryEmpty() && a.constructionStation() == null) && chest.isEmpty()
                            && be.energy().getEnergyStored() == ConstructionStationBlockEntity.CAPACITY - 1024 * ConstructionStationBlockEntity.COST,
                            "Incorrect floor, cargo or power");
                }).thenSucceed();
    }
}
