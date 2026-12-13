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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionLavaSafetyGameTests {
    /** 横が閉じていても真上の青氷・水没したハーフに反応する。どちらも除けば同じ1杯で施工を終える。 */
    @GameTest(template = "huge", batch = "construction_lava_safety", timeoutTicks = 400)
    public static void lavaCannotLeaveFreeBasaltOrObsidian(GameTestHelper h) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        var id = new UUID(0x1A7A, be.getBlockPos().asLong());
        be.setOwner(id);
        var worker = guard(h, id);
        var center = new BlockPos(1, 0, 1);
        var cells = new HashMap<BlockPos, BlockState>();
        cells.put(center, Blocks.LAVA.defaultBlockState());
        for (var side : Direction.Plane.HORIZONTAL) cells.put(center.relative(side), Blocks.STONE.defaultBlockState());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(3, 1, 3, Direction.SOUTH, cells));
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Items.LAVA_BUCKET));
        be.energy().setEnergy(10_000);
        var level = h.getLevel();
        var pos = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card).controller.offset(center);
        for (var side : Direction.Plane.HORIZONTAL) level.setBlockAndUpdate(pos.relative(side), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.below(), Blocks.SOUL_SOIL.defaultBlockState());
        level.setBlockAndUpdate(pos.above(), Blocks.BLUE_ICE.defaultBlockState());
        h.assertTrue(be.start(), "Cannot start lava placement");
        Runnable check = () -> h.assertTrue(be.active() && level.isEmptyBlock(pos) && be.energy().getEnergyStored() == 10_000
                && be.inventory().getStackInSlot(1).is(Items.LAVA_BUCKET) && worker.constructionCargo().isEmpty(),
                "Unsafe lava placement created a block, spent power or removed the bucket: " + level.getBlockState(pos));
        h.startSequence().thenIdle(80).thenExecute(check).thenExecute(() -> {
            for (var side : Direction.Plane.HORIZONTAL) level.setBlockAndUpdate(pos.above().relative(side), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        }).thenIdle(80).thenExecute(check).thenExecute(() -> {
            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            for (var side : Direction.Plane.HORIZONTAL) level.setBlockAndUpdate(pos.above().relative(side), Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(!be.active() && level.getBlockState(pos).is(Blocks.LAVA)
                && be.inventory().getStackInSlot(1).is(Items.BUCKET) && worker.constructionCargo().isEmpty()
                && be.energy().getEnergyStored() == 10_000 - ConstructionSettings.placeFe(),
                "Safe placement did not use exactly one bucket and one charge: " + be.status()
                        + " center=" + level.getBlockState(pos) + " above=" + level.getBlockState(pos.above())
                        + " sides=" + java.util.Arrays.stream(Direction.values()).map(side -> level.getBlockState(pos.relative(side))).toList()
                        + " work=" + be.instruction(worker) + " worker=" + worker.position()
                        + " spare=" + be.inventory().getStackInSlot(1) + " cargo=" + worker.constructionCargo())).thenSucceed();
    }
}
