package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.SideConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.HashSet;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class StorageEventsGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    private static void removeDuringCheck(GameTestHelper h, BlockPos target, Runnable probe) {
        boolean[] fired = {false};
        Consumer<PlayerInteractEvent.RightClickBlock> remove = event -> {
            if (event.getLevel() == h.getLevel() && event.getPos().equals(h.absolutePos(target))) {
                fired[0] = true;
                h.setBlock(target, Blocks.STONE);
            }
        };
        MinecraftForge.EVENT_BUS.addListener(remove);
        try {
            probe.run();
        } finally {
            MinecraftForge.EVENT_BUS.unregister(remove);
        }
        h.assertTrue(fired[0], "収納の権限を確認しなかった");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void detachedChestIsExcludedAfterPermissionChecks(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(AT.east(), Blocks.CHEST);
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        var center = console.getBlockPos();
        h.assertTrue(!console.storagesAt(center, new HashSet<>()).isEmpty(), "収納を見つけられない");
        removeDuringCheck(h, AT.east(), () -> h.assertTrue(console.storagesAt(center, new HashSet<>()).isEmpty(),
                "操作権限の確認中に外されたチェストを渡した"));
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void directFluidViewAlsoRequiresPermission(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(AT.above(), SinguloBlocks.MACHINES.get(MachineType.ELECTROLYZER).get());
        MachineBlockEntity tank = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.above());
        tank.setSide(2, SideConfig.Face.BOTTOM, SideConfig.OUTPUT, false);
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        var center = console.getBlockPos();
        h.assertTrue(console.fluidStoresAt(center, new HashSet<>()).size() == 1, "タンクを用意できない");
        removeDuringCheck(h, AT.above(), () -> {
            var seen = new HashSet<BlockPos>();
            h.assertTrue(console.fluidStoresAt(center, seen).isEmpty() && seen.isEmpty(), "撤去された流体の窓口を渡した");
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void detachedTankIsExcludedAfterPermissionChecks(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(AT.above(), SinguloBlocks.MACHINES.get(MachineType.ELECTROLYZER).get());
        MachineBlockEntity tank = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.above());
        tank.forceOutputTankForTest(new FluidStack(Fluids.LAVA, 1000));
        tank.setSide(2, SideConfig.Face.BOTTOM, SideConfig.OUTPUT, false);
        var center = h.absolutePos(AT);
        var level = h.getLevel();
        var lava = FluidSamples.of(new FluidStack(Fluids.LAVA, 1));
        h.assertTrue(LiquidStores.at(level, center).amount(lava) == 1000, "タンクに溶岩を用意できない");
        removeDuringCheck(h, AT.above(), () -> {
            var seen = new HashSet<BlockPos>();
            var current = LiquidStores.at(level, center, seen);
            h.assertTrue(!seen.contains(center.above()) && current.amount(lava) == 0, "操作権限の確認中に外されたタンクを渡した");
        });
    }
}
