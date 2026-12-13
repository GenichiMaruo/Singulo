package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 中央の欠けを囲む部材はすべて既設。地面・仮設床からの歩行と、部材上からの施工・帰還を通して見る。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionClimbGameTests {
    private enum Site { GROUND, SLAB, UPPER }

    @GameTest(template = "huge", batch = "construction_climb", timeoutTicks = 240)
    public static void guardClimbsOntoExistingFloorToFillAnEnclosedHole(GameTestHelper h) {
        build(h, Site.GROUND);
    }

    @GameTest(template = "huge", batch = "construction_climb", timeoutTicks = 320)
    public static void lowerSlabsRemainWalkableOnBothSidesOfFloorChange(GameTestHelper h) {
        build(h, Site.SLAB);
    }

    @GameTest(template = "huge", batch = "construction_climb", timeoutTicks = 320)
    public static void guardClimbsFromScaffoldAndDescendsViaLift(GameTestHelper h) {
        build(h, Site.UPPER);
    }

    private static void build(GameTestHelper h, Site site) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC11B, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = TestBlocks.get(h, STATION);
        be.setOwner(owner);

        int ring = site == Site.UPPER ? 1 : 0;
        int height = site == Site.GROUND ? 1 : 2;
        int missing = site == Site.SLAB ? 2 : 1;
        var blocks = new HashMap<BlockPos, BlockState>();
        var rim = site == Site.SLAB ? Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM)
                : Blocks.STONE.defaultBlockState();
        var middle = new BlockPos(1, 0, 1);
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) blocks.put(new BlockPos(x, ring, z), rim);
        if (site == Site.UPPER) blocks.put(middle, Blocks.STONE.defaultBlockState());
        for (int y = ring; y < height; y++) blocks.put(middle.above(y), Blocks.OAK_PLANKS.defaultBlockState());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(3, height, 3, Direction.SOUTH, blocks));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        plan.drawing().forEach((p, state) -> {
            if (!state.is(Blocks.OAK_PLANKS)) level.setBlock(p, state, Block.UPDATE_ALL);
        });
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.OAK_PLANKS, missing));
        be.energy().setEnergy(10_000);
        h.assertTrue(be.start(), "Could not start the enclosed repair");

        var placedFromRim = new HashSet<BlockPos>();
        int ground = be.getBlockPos().getY();
        double expected = ground + ring + (site == Site.SLAB ? 0.5 : 1);
        class Progress implements Runnable {
            boolean returnedByLift;

            @Override public void run() {
                if (worker.constructionStation() == null) return;
                var step = be.instruction(worker);
                if (step == null) return;
                if (step.action() == ConstructionStationBlockEntity.Action.RETURN && worker.floating()
                        && worker.blockPosition().atY(ground).equals(be.shaft())) returnedByLift = true;
                if (step.action() != ConstructionStationBlockEntity.Action.PLACE
                        || worker.state() != RuinAndroid.STATE_CRAFTING) return;
                var support = step.stand().atY(ground + ring);
                h.assertTrue(level.getBlockState(support).is(rim.getBlock()) && worker.onGround() && !worker.floating()
                                && worker.blockPosition().atY(support.getY()).equals(support)
                                && Math.abs(worker.getY() - expected) < 0.01,
                        "Guard did not stand on the existing rim " + worker.position() + " " + step);
                placedFromRim.add(step.target());
            }
        }
        var progress = new Progress();
        h.onEachTick(progress);
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    "Stopped at " + be.status() + " layer " + be.layer() + " " + worker.position() + " " + be.instruction(worker));
            h.assertTrue(placedFromRim.size() == missing && plan.drawing().keySet().stream().allMatch(p -> plan.matches(level, p)),
                    "Missing work from the rim " + placedFromRim);
            h.assertTrue((height == 1 || progress.returnedByLift) && worker.constructionStation() == null
                    && worker.getY() < ground + 0.1 && !worker.floating(), "Guard did not return to ground");
            for (var p : plan.floor(0)) {
                h.assertTrue(!level.getBlockState(p).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get()), "Scaffold left at " + p);
            }
            h.assertTrue(be.inventory().getStackInSlot(1).isEmpty() && worker.constructionCargo().isEmpty()
                    && be.energy().getEnergyStored() == 10_000 - missing * ConstructionStationBlockEntity.COST,
                    "Unexpected material or energy cost");
        });
    }
}
