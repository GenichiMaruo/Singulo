package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import io.github.genichimaruo.singulo.compat.Capabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 加速器の加工結果と、リングに後付けした回収機の計数を照合する。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class StrangeMatterCollectorGameTests {
    private static final BlockPos CONTROLLER = new BlockPos(7, 1, 2);

    private StrangeMatterCollectorGameTests() {}

    @GameTest(template = "huge", timeoutTicks = 700)
    public static void eightMuonRunsYieldOneExtractableBlock(GameTestHelper h) {
        runAccelerator(h, false);
    }

    @GameTest(template = "huge", timeoutTicks = 700)
    public static void onlyOneExternalCollectorCountsEachRun(GameTestHelper h) {
        runAccelerator(h, true);
    }

    private static StrangeMatterCollectorBlockEntity place(GameTestHelper h, int x, int z) {
        BlockPos pos = new BlockPos(x, 1, z);
        h.setBlock(pos, SinguloBlocks.STRANGE_MATTER_COLLECTOR.get());
        return io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos);
    }

    private static void runAccelerator(GameTestHelper h, boolean multiple) {
        // リングは x=4..11、z=3..10。設計図どおりに建てた後で回収機を置く。
        Blueprints.layout(Blueprints.Kind.PARTICLE_ACCELERATOR, h.absolutePos(CONTROLLER), Direction.SOUTH, 8)
                .forEach(h.getLevel()::setBlockAndUpdate);
        AcceleratorControllerBlockEntity accelerator = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, CONTROLLER);
        var first = place(h, 9, 2);
        var outside = multiple ? List.of(first, place(h, 7, 11)) : List.of(first);
        var inside = place(h, 8, 4);
        var detached = place(h, 5, 12);
        var matter = SinguloBlocks.SIMPLE.get("strange_matter").get().asItem();
        var muon = BuiltInRegistries.ITEM.get(Singulo.id("muon_bundle"));
        var output = io.github.genichimaruo.singulo.compat.Capabilities.get(h.getLevel(), Capabilities.ItemHandler.BLOCK, first.getBlockPos(), Direction.DOWN);
        h.assertTrue(output != null && output.getSlots() == 1, "回収機の自動搬出用の1枠がない");
        h.assertTrue(output.insertItem(0, new ItemStack(matter), false).getCount() == 1 && output.getStackInSlot(0).isEmpty(),
                "出力枠にストレンジ物質を搬入できた");

        int filled = accelerator.automationFluids().fill(new FluidStack(SinguloFluids.get("hydrogen"), 400),
                IFluidHandler.FluidAction.EXECUTE);
        h.assertTrue(filled == 400, "ミュオン束8個分の水素を搬入できない");
        h.runAtTickTime(35, () -> {
            h.assertTrue(accelerator.structureSize() == 8, "一辺8の加速器が形成されない");
            for (var collector : outside) {
                h.assertTrue(collector.ringSize() == 8, "リング外側に接した回収機が接続されない");
            }
            h.assertTrue(inside.ringSize() == 0 && detached.ringSize() == 0, "リングの内側か離れた位置の回収機が接続された");
        });
        h.onEachTick(() -> {
            // 初めの40tickは電力を切る。増速や一括加工があっても、計数は実際のミュオン束の数に一致する。
            if (h.getTick() >= 40) accelerator.energy().setEnergy(accelerator.energy().getMaxEnergyStored());
            var bundles = accelerator.items().getStackInSlot(accelerator.type().outputSlot());
            int runs = bundles.getCount();
            h.assertTrue((bundles.isEmpty() || bundles.is(muon)) && runs <= 8, "加速器の通常出力が不正: " + bundles);
            h.assertTrue(h.getTick() >= 40 || runs == 0, "無給電でミュオン束ができた");
            int progress = 0;
            int recovered = 0;
            for (var collector : outside) {
                progress += collector.progress();
                ItemStack stack = collector.automationItems().getStackInSlot(0);
                h.assertTrue(stack.isEmpty() || stack.is(matter), "回収機に別のアイテムが出た: " + stack);
                recovered += stack.getCount();
            }
            h.assertTrue(progress == runs % 8 && recovered == runs / 8,
                    "加工 " + runs + " 回に対して計数の合計 " + progress + "、回収 " + recovered + " 個");
            h.assertTrue(inside.progress() == 0 && inside.automationItems().getStackInSlot(0).isEmpty()
                    && detached.progress() == 0 && detached.automationItems().getStackInSlot(0).isEmpty(),
                    "内側か離れた位置の回収機が加工を数えた");
            if (runs < 8) return;
            if (!multiple) {
                ItemStack taken = output.extractItem(0, 64, false);
                h.assertTrue(taken.is(matter) && taken.getCount() == 1 && output.getStackInSlot(0).isEmpty(),
                        "自動搬出で回収した1個を取り出せない");
            }
            h.succeed();
        });
    }
}
