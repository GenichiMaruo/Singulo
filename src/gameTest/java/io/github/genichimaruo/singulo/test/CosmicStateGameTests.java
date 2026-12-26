package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CosmicStateGameTests {
    private static final BlockPos AT = new BlockPos(15, 1, 16);

    private static CosmicChamberBlockEntity build(GameTestHelper h, Blueprints.Kind kind) {
        TestBuild.build(h, kind, AT, Direction.NORTH, 7);
        CosmicChamberBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        h.assertTrue(be.ready(), "装置が完成していない");
        return be;
    }

    @GameTest(setupTicks = 20, template = "forge")
    public static void retiredAccumulatorRejectsOldEnergyView(GameTestHelper h) {
        var be = build(h, Blueprints.Kind.PASTA_ACCUMULATOR);
        var energy = be.energyFor(null);
        h.assertTrue(energy.receiveEnergy(100, false) == 100, "蓄電できない");
        be.retireForRemoval();
        h.assertTrue(energy.extractEnergy(40, false) == 0 && energy.receiveEnergy(50, false) == 0 && be.stored() == 100,
                "撤去開始後も古い電力の口から出し入れできた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "forge")
    public static void retiredReservoirRejectsOldFluidView(GameTestHelper h) {
        var be = build(h, Blueprints.Kind.SUSPENSION_RESERVOIR);
        var fluids = be.fluidFor(null);
        var water = new FluidStack(Fluids.WATER, 100);
        h.assertTrue(fluids.fill(water, FluidAction.EXECUTE) == 100, "液体が入らない");
        be.retireForRemoval();
        h.assertTrue(fluids.drain(100, FluidAction.EXECUTE).isEmpty() && fluids.fill(water, FluidAction.EXECUTE) == 0
                && be.tank().getFluidAmount() == 100, "撤去開始後も古い液体の口から出し入れできた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "forge")
    public static void retiredSpindleRejectsOldOutputView(GameTestHelper h) {
        var be = build(h, Blueprints.Kind.TIDAL_SPINDLE);
        var output = be.automation();
        be.items().setStackInSlot(3, new ItemStack(Items.IRON_INGOT, 3));
        h.assertTrue(output.extractItem(3, 3, true).getCount() == 3, "完成品を取り出せない");
        be.retireForRemoval();
        h.assertTrue(output.extractItem(3, 3, false).isEmpty() && be.items().getStackInSlot(3).getCount() == 3,
                "撤去開始後も古い搬出口から完成品を取り出せた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "forge")
    public static void idleChamberDoesNotDirtyTheChunkOnEverySync(GameTestHelper h) {
        var be = build(h, Blueprints.Kind.PASTA_ACCUMULATOR);
        var level = h.getLevel();
        var pos = be.getBlockPos();
        var chunk = level.getChunkAt(pos);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getGameTime() % 20 == 0, "同期 tick を待つ"))
                .thenExecute(() -> {
                    CosmicChamberBlockEntity.serverTick(level, pos, be.getBlockState(), be);
                    chunk.setUnsaved(false);
                    for (int i = 0; i < 20; i++) CosmicChamberBlockEntity.serverTick(level, pos, be.getBlockState(), be);
                    h.assertFalse(chunk.isUnsaved(), "停止中の装置が同期のたびにチャンクを未保存にした");
                    be.energyFor(null).receiveEnergy(10_000_000, false);
                    h.assertTrue(chunk.isUnsaved() && be.getUpdateTag().getLong("stored") == 10_000_000,
                            "蓄電時の保存・同期が止まった");
                }).thenSucceed();
    }
}
