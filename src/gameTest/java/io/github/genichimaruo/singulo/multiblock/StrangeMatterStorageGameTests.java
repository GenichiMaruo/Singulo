package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import io.github.genichimaruo.singulo.test.harness.TestNbt;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class StrangeMatterStorageGameTests {
    private StrangeMatterStorageGameTests() {}

    private static StrangeMatterCollectorBlockEntity collector(GameTestHelper h, BlockPos pos, int runs) {
        h.setBlock(pos, SinguloBlocks.STRANGE_MATTER_COLLECTOR.get());
        StrangeMatterCollectorBlockEntity be = TestBlocks.get(h, pos);
        for (int i = 0; i < runs; i++) h.assertTrue(be.collect(), "Collector refused run " + i);
        return be;
    }

    @GameTest(template = "empty")
    public static void collectorPacksInventoryAndPartialRunOnce(GameTestHelper h) {
        var pos = new BlockPos(1, 1, 1);
        var be = collector(h, pos, 15);
        var level = h.getLevel();
        var registries = level.registryAccess();
        be.linked(32);
        var saved = be.saveWithoutMetadata(registries);
        be.automationItems().extractItem(0, 1, false);
        be.collect();
        TestNbt.load(be, saved, registries);
        h.assertTrue(be.ringSize() == 0 && be.progress() == 7 && be.automationItems().getStackInSlot(0).getCount() == 1,
                "Reload lost output or progress, or restored a stale link");
        var drops = Block.getDrops(be.getBlockState(), level, be.getBlockPos(), be);
        h.assertTrue(drops.size() == 1 && drops.getFirst().is(SinguloBlocks.STRANGE_MATTER_COLLECTOR.get().asItem()),
                "Harvest should retain everything inside the collector");
        h.setBlock(pos, Blocks.AIR);
        var placed = collector(h, pos, 0);
        BlockItem.updateCustomBlockEntityTag(level, null, placed.getBlockPos(), drops.getFirst());
        var handler = placed.automationItems();
        h.assertTrue(placed.progress() == 7 && placed.collect() && placed.progress() == 0,
                "Placement did not restore the seventh run");
        var taken = handler.extractItem(0, 64, false);
        h.assertTrue(taken.is(SinguloBlocks.SIMPLE.get("strange_matter").get().asItem()) && taken.getCount() == 2
                && handler.getStackInSlot(0).isEmpty(), "Harvest or extraction changed the amount");
        h.succeed();
    }

    @GameTest(template = "accelerator", batch = "strange_matter")
    public static void maxRingUsesSpareThenContinuesWithFullCollectors(GameTestHelper h) {
        var pos = new BlockPos(20, 1, 3);
        Blueprints.layout(Blueprints.Kind.PARTICLE_ACCELERATOR, h.absolutePos(pos), Direction.SOUTH, 32)
                .forEach(h.getLevel()::setBlockAndUpdate);
        AcceleratorControllerBlockEntity accelerator = TestBlocks.get(h, pos);
        var first = collector(h, new BlockPos(10, 1, 3), 64 * 8);
        var spare = collector(h, new BlockPos(30, 1, 36), 64 * 8 - 1);
        h.assertTrue(!first.collect() && first.progress() == 0, "A full collector consumed a run");
        var hydrogen = new FluidStack(SinguloFluids.get("hydrogen"), 150);
        accelerator.automationFluids().fill(hydrogen, IFluidHandler.FluidAction.EXECUTE);
        h.onEachTick(() -> {
            accelerator.energy().setEnergy(accelerator.energy().getMaxEnergyStored());
            var runs = accelerator.items().getStackInSlot(accelerator.type().outputSlot()).getCount();
            if (runs == 0) return;
            h.assertTrue(first.ringSize() == 32 && spare.ringSize() == 32
                    && spare.automationItems().getStackInSlot(0).getCount() == 64
                    && first.progress() == Math.max(0, runs - 2) && spare.progress() == 0,
                    "Full collectors lost a run or blocked ordinary output at run " + runs);
            if (runs == 2 && first.automationItems().getStackInSlot(0).getCount() == 64) {
                first.automationItems().extractItem(0, 1, false);
            }
            if (runs == 3) h.succeed();
        });
    }
}
