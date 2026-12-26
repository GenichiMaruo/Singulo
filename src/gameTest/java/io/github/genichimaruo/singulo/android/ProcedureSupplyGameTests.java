package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.FluidSamples;
import io.github.genichimaruo.singulo.android.work.LiquidStores;
import io.github.genichimaruo.singulo.android.work.ProcedureStep;
import io.github.genichimaruo.singulo.android.work.RecipeData;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.SideConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ProcedureSupplyGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    private static boolean usedUp(ServerLevel level, BlockPos pos, ItemStack input) {
        var step = new ProcedureStep(ProcedureStep.INSERT, pos, null, input).recordedIn(level);
        var recipe = RecipeData.procedure(List.of(step), new ItemStack(Items.IRON_INGOT));
        try {
            var check = AndroidWorkGoal.class.getDeclaredMethod("insertsUsedUp", ServerLevel.class, RecipeData.class);
            check.setAccessible(true);
            return (boolean) check.invoke(null, level, recipe);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void unknownInputIsNotSpent(GameTestHelper h) throws ReflectiveOperationException {
        PendingChunks.check(h, 226_000, pos -> {
            boolean consumed = usedUp(h.getLevel(), pos, new ItemStack(Items.RAW_IRON));
            var chunks = h.getLevel().getChunkSource();
            h.assertTrue(!consumed && chunks.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null, "投入先の準備中に素材を使用済みと判定した");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void missingInputBoxIsNotAnEmptyInputBox(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(AT);
        var iron = new ItemStack(Items.RAW_IRON);
        h.setBlock(AT, Blocks.BARREL);
        BarrelBlockEntity box = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        box.setItem(0, iron.copy());
        h.assertFalse(usedUp(level, pos, iron), "まだ素材がある");
        box.clearContent();
        h.assertTrue(usedUp(level, pos, iron), "投入先が空になったのに検出できない");
        h.setBlock(AT, Blocks.AIR);
        h.assertFalse(usedUp(level, pos, iron), "なくなった樽へ再投入しようとした");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void remainingFluidDelaysAdditionalRuns(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.ELECTROLYZER).get());
        MachineBlockEntity machine = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        machine.setSide(2, SideConfig.Face.TOP, SideConfig.INPUT, false);
        var level = h.getLevel();
        var pos = h.absolutePos(AT);
        var input = LiquidStores.machine(level, pos, Direction.UP);
        var water = FluidSamples.of(new FluidStack(Fluids.WATER, 1));
        h.assertTrue(usedUp(level, pos, water), "空のタンクで追加投入できない");
        h.assertTrue(input.fill(water, 750, false) == 750 && input.amount(water) == 750, "装置に水を用意できない");
        h.assertFalse(usedUp(level, pos, water), "水が残っているのに追加の加工を始めた");
        h.succeed();
    }
}
