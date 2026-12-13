package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 最下段の下にだけ穴がある。足場の生成も撤去もステーションに任せ、実機を往復させる。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionGroundGameTests {
    @GameTest(template = "huge", batch = "construction_ground", timeoutTicks = 500)
    public static void guardBuildsTwoLayersOverOpenAirAndReturnsToLand(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        build(h, false);
    }

    @GameTest(template = "huge", batch = "construction_ground", timeoutTicks = 650)
    public static void clearanceDeckChangesKeepFoundationAndRealTerrain(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        build(h, true);
    }

    private static void build(GameTestHelper h, boolean clear) {
        var level = h.getLevel();
        var plank = Blocks.OAK_PLANKS.defaultBlockState();
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(3, 2, 4, Direction.SOUTH,
                Map.of(BlockPos.ZERO, plank, new BlockPos(0, 0, 3), plank, new BlockPos(2, 0, 3), plank,
                        new BlockPos(2, 1, 3), Blocks.GLASS.defaultBlockState())));
        var plan = new ConstructionPlan(h.absolutePos(STATION), Direction.SOUTH, card);
        var entrance = plan.shaft.below();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, STATION.getZ())) {
            if (!h.absolutePos(p).equals(entrance)) h.setBlock(p, Blocks.STONE);
        }
        var terrain = new HashSet<BlockPos>();
        if (clear) {
            // 整地用の床を上から張り替える間も、基礎の市松模様の既存部分はそのまま残す。
            for (var p : plan.floor(-1)) {
                if ((p.getX() + p.getZ()) % 2 != 0) continue;
                terrain.add(p.immutable());
                level.setBlockAndUpdate(p, Blocks.STONE_BRICKS.defaultBlockState());
            }
            var far = plan.controller.offset(2, 0, 3);
            level.setBlockAndUpdate(far, Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(far.above(), Blocks.DIRT.defaultBlockState());
        }
        var owner = new UUID(0xB453, plan.controller.asLong());
        var worker = guard(h, owner);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.OAK_PLANKS, 3));
        be.inventory().setStackInSlot(2, new ItemStack(Blocks.GLASS));
        be.energy().setEnergy(10_000);
        h.assertTrue(be.preview() && be.clearanceEnabled() && !be.excavating()
                && be.clearingTargets().size() == (clear ? 2 : 0), "Wrong clearance area");
        h.assertTrue(be.start(), "Construction did not start over the gap");

        var scaffold = SinguloBlocks.CONSTRUCTION_SCAFFOLD.get();
        var actions = EnumSet.noneOf(Action.class);
        var carried = new BitSet();
        h.onEachTick(() -> {
            if (!be.active()) return;
            var step = be.instruction(worker);
            if (step != null) {
                actions.add(step.action());
                if (step.action() == Action.PLACE && !worker.constructionCargo().isEmpty()) carried.set(be.layer());
            }
            if (actions.isEmpty()) return;
            h.assertTrue(level.getBlockState(entrance).is(scaffold) && be.ownsFloor(entrance),
                    "Lift lost its footing before the guard returned");
            for (var p : plan.floor(-1)) {
                if (terrain.contains(p)) {
                    h.assertTrue(level.getBlockState(p).is(Blocks.STONE_BRICKS) && !be.ownsFloor(p),
                            "Replaced an existing foundation block at " + p);
                } else if (be.layer() == 0) {
                    h.assertTrue(level.getBlockState(p).is(scaffold) && be.ownsFloor(p),
                            "Gap under the site during " + be.status() + " at " + p);
                }
            }
        });
        var sequence = h.startSequence();
        sequence.thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                "Stopped at " + be.status() + " layer " + be.layer() + " " + worker.position() + " " + be.instruction(worker)));
        sequence.thenExecute(() -> {
            h.assertTrue(actions.contains(Action.CLEAR) == clear && actions.contains(Action.RETURN)
                    && carried.get(0) && carried.get(1), "Missing construction phase " + actions + " " + carried);
            h.assertTrue(worker.constructionStation() == null && worker.carryEmpty() && !worker.floating()
                    && level.getBlockState(worker.blockPosition().below()).is(Blocks.STONE), "Did not return to solid land");
            h.assertTrue(level.isEmptyBlock(entrance) && !be.ownsFloor(entrance), "Lift footing left behind");
            for (var p : BlockPos.betweenClosed(plan.low.below(), plan.high.above())) {
                boolean correct = terrain.contains(p) ? level.getBlockState(p).is(Blocks.STONE_BRICKS)
                        : plan.drawing().containsKey(p) ? plan.matches(level, p) : level.isEmptyBlock(p);
                h.assertTrue(correct && !be.ownsFloor(p), "Unexpected block or scaffold left at " + p);
            }
            int dirt = 0;
            for (int i = 1; i < be.inventory().getSlots(); i++) {
                var stack = be.inventory().getStackInSlot(i);
                if (stack.is(Blocks.DIRT.asItem())) dirt += stack.getCount();
                else h.assertTrue(stack.isEmpty(), "Extra material " + stack);
            }
            h.assertTrue(dirt == (clear ? 2 : 0) && be.energy().getEnergyStored() == 10_000
                    - (plan.total + dirt) * ConstructionStationBlockEntity.COST
                    && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Unexpected recovery or cost");
        }).thenSucceed();
    }
}
