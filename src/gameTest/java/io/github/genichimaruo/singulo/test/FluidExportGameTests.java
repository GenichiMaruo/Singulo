package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity;
import io.github.genichimaruo.singulo.darkmatter.HaloCollectorBlockEntity;
import io.github.genichimaruo.singulo.drone.DronePortBlockEntity;
import io.github.genichimaruo.singulo.drone.FluidDronePortBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 排出先が受け入れ処理の途中で、別の面から同じ液体を引き出す場合。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class FluidExportGameTests {
    private static final BlockPos AT = new BlockPos(2, 2, 3);

    private static final class Sink extends ChestBlockEntity {
        int pulled;
        final FluidTank tank;

        Sink(BlockPos pos, IFluidHandler source) {
            super(pos, Blocks.CHEST.defaultBlockState());
            tank = new FluidTank(40) {
                @Override
                public int fill(FluidStack resource, FluidAction action) {
                    if (action.execute()) pulled += source.drain(resource, action).getAmount();
                    return super.fill(resource, action);
                }
            };
        }
    }

    @SubscribeEvent
    public static void registerFluidSink(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, BlockEntityType.CHEST,
                (chest, face) -> chest instanceof Sink sink ? sink.tank : null);
    }

    private static void transfer(GameTestHelper h, IFluidHandler source, Runnable export) {
        var pos = h.absolutePos(AT.east());
        h.setBlock(AT.east(), Blocks.CHEST);
        var sink = new Sink(pos, source);
        h.getLevel().setBlockEntity(sink);
        h.getLevel().invalidateCapabilities(pos);
        h.assertTrue(source.drain(100, FluidAction.SIMULATE).getAmount() == 100, "排出元が100 mBを持っていない");
        export.run();
        int left = source.drain(100, FluidAction.EXECUTE).getAmount();
        h.assertTrue(sink.tank.getFluidAmount() == 40 && sink.pulled == 0 && left == 60,
                "100 mBの排出中に二重取り出しまたは消失 受入=" + sink.tank.getFluidAmount() + " 引出=" + sink.pulled + " 残=" + left);
    }

    private static MachineBlockEntity machine(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.ELECTROLYZER).get());
        MachineBlockEntity be = h.getBlockEntity(AT);
        be.forceOutputTankForTest(new FluidStack(Fluids.WATER, 100));
        return be;
    }

    @GameTest(template = "empty")
    public static void machineReservesAutoEjectedFluid(GameTestHelper h) {
        var be = machine(h);
        transfer(h, be.automationFluids(), () -> MachineBlockEntity.serverTick(h.getLevel(), be.getBlockPos(), be.getBlockState(), be));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void machinePortReservesAutoEjectedFluid(GameTestHelper h) {
        var be = machine(h);
        transfer(h, be.automationFluids(), () -> MultiblockPortBlockEntity.pushFluids(h.getLevel(), h.absolutePos(AT.east()),
                Direction.WEST, be.ejectFluids()));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void containmentTankReservesAutoEjectedFluid(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.CONTAINMENT_TANK.get());
        ContainmentTankBlockEntity be = h.getBlockEntity(AT);
        be.tank().fill(ContainmentTankBlockEntity.darkMatter(100), FluidAction.EXECUTE);
        transfer(h, be.tank(), () -> MultiblockPortBlockEntity.pushFluids(h.getLevel(), h.absolutePos(AT.east()),
                Direction.WEST, be.tank()));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void collectorReservesAutoEjectedFluid(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.HALO_COLLECTOR.get());
        HaloCollectorBlockEntity be = h.getBlockEntity(AT);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getGameTime() % 5 != 0, "収集と漏出のない tick を待つ"))
                .thenExecute(() -> {
                    be.tank().fill(ContainmentTankBlockEntity.darkMatter(100), FluidAction.EXECUTE);
                    transfer(h, be.automationFluids(), () -> HaloCollectorBlockEntity.serverTick(h.getLevel(),
                            be.getBlockPos(), be.getBlockState(), be));
                }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void dronePortReservesAutoEjectedFluid(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.FLUID_DRONE_PORT.get());
        FluidDronePortBlockEntity be = h.getBlockEntity(AT);
        be.sides().setEjectEnabled(true);
        be.receiveTank().fill(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE);
        transfer(h, be.sidedFluids(null), () -> DronePortBlockEntity.serverTick(h.getLevel(), be.getBlockPos(), be.getBlockState(), be));
        h.succeed();
    }
}
