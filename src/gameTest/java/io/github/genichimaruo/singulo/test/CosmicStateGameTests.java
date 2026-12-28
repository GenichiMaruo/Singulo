package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CosmicStateGameTests {
    private static final BlockPos AT = new BlockPos(15, 1, 16);

    private static CosmicChamberBlockEntity build(GameTestHelper h, Blueprints.Kind kind) {
        TestBuild.build(h, kind, AT, Direction.NORTH, 7);
        CosmicChamberBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        h.assertTrue(be.ready(), "装置が完成していない");
        return be;
    }

    @GameTest(template = "forge")
    public static void retiredAccumulatorRejectsOldEnergyView(GameTestHelper h) {
        var be = build(h, Blueprints.Kind.PASTA_ACCUMULATOR);
        var energy = be.energyFor(null);
        h.assertTrue(energy.receiveEnergy(100, false) == 100, "蓄電できない");
        be.retireForRemoval();
        h.assertTrue(energy.extractEnergy(40, false) == 0 && energy.receiveEnergy(50, false) == 0 && be.stored() == 100,
                "撤去開始後も古い電力の口から出し入れできた");
        h.succeed();
    }

    @GameTest(template = "forge")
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

    @GameTest(template = "forge")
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

    private static void store(GameTestHelper h, CosmicChamberBlockEntity be, long energy) {
        var tag = be.saveWithoutMetadata(h.getLevel().registryAccess());
        tag.putLong("stored", energy);
        tag.putBoolean("core", true);
        be.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, h.getLevel().registryAccess(), tag));
    }

    /** 動作音の合図: 核があるだけでは立たず、紡いでいる間は素材の切れ目でも途切れず、終わると下りる。 */
    @GameTest(template = "forge", timeoutTicks = 400)
    public static void spindleReportsWorkOnlyWhileSpinning(GameTestHelper h) {
        var be = build(h, Blueprints.Kind.TIDAL_SPINDLE);
        store(h, be, 1_000_000_000L);
        boolean[] seen = {false};
        h.runAtTickTime(15, () -> {
            h.assertTrue(be.core() && h.getBlockState(AT).getValue(AbstractMachineBlock.LIT) && !be.working(), "素材のない紡糸機が動作中になった");
            be.items().setStackInSlot(0, new ItemStack(Items.WHITE_WOOL, 2));
        });
        h.onEachTick(() -> {
            boolean left = !be.reserved().isEmpty() || !be.items().getStackInSlot(0).isEmpty();
            if (be.working()) {
                seen[0] = true;
                h.assertTrue(be.getUpdateTag(h.getLevel().registryAccess()).getBooleanOr("working", false), "動作中が同期されない");
                h.assertFalse(be.saveWithoutMetadata(h.getLevel().registryAccess()).contains("working"), "動作中を保存した");
            } else if (seen[0]) {
                h.assertFalse(left, "素材の切れ目で動作中が途切れた");
            }
        });
        h.succeedWhen(() -> h.assertTrue(seen[0] && !be.working() && be.core() && be.items().getStackInSlot(3).getCount() == 8,
                "紡ぎ終わっても動作中のまま"));
    }

    /** 電力切れで止まっている間は動作中にせず、電力が戻ると再び動作中にする。 */
    @GameTest(template = "forge", timeoutTicks = 200)
    public static void stalledSpindleDoesNotReportWork(GameTestHelper h) {
        var be = build(h, Blueprints.Kind.TIDAL_SPINDLE);
        store(h, be, 1_000_000_000L);
        be.items().setStackInSlot(0, new ItemStack(Items.WHITE_WOOL, 1));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.working(), "紡ぎ始めない"))
                .thenExecute(() -> store(h, be, 0))
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(!be.reserved().isEmpty() && !be.working(), "電力切れの紡糸機が動作中のまま");
                    store(h, be, 1_000_000_000L);
                })
                .thenWaitUntil(() -> h.assertTrue(be.working(), "電力が戻っても動作中にならない"))
                .thenSucceed();
    }

    @GameTest(template = "forge")
    public static void idleChamberDoesNotDirtyTheChunkOnEverySync(GameTestHelper h) {
        var be = build(h, Blueprints.Kind.PASTA_ACCUMULATOR);
        var level = h.getLevel();
        var pos = be.getBlockPos();
        var chunk = level.getChunkAt(pos);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getGameTime() % 20 == 0, "同期 tick を待つ"))
                .thenExecute(() -> {
                    CosmicChamberBlockEntity.serverTick(level, pos, be.getBlockState(), be);
                    chunk.tryMarkSaved();
                    for (int i = 0; i < 20; i++) CosmicChamberBlockEntity.serverTick(level, pos, be.getBlockState(), be);
                    h.assertFalse(chunk.isUnsaved(), "停止中の装置が同期のたびにチャンクを未保存にした");
                    be.energyFor(null).receiveEnergy(10_000_000, false);
                    h.assertTrue(chunk.isUnsaved() && be.getUpdateTag(level.registryAccess()).getLongOr("stored", 0L) == 10_000_000,
                            "蓄電時の保存・同期が止まった");
                }).thenSucceed();
    }
}
