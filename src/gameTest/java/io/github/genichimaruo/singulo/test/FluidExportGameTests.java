package io.github.genichimaruo.singulo.test;

import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import io.github.genichimaruo.singulo.compat.TransactionalFluidTank;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity;
import io.github.genichimaruo.singulo.darkmatter.HaloCollectorBlockEntity;
import io.github.genichimaruo.singulo.drone.DronePortBlockEntity;
import io.github.genichimaruo.singulo.drone.FluidCapsuleItem;
import io.github.genichimaruo.singulo.drone.FluidDronePortBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 排出先が受け入れ処理の途中で、別の面から同じ液体を引き出す場合。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class FluidExportGameTests {
    private static final BlockPos AT = new BlockPos(2, 2, 3);

    private static final class Sink extends ChestBlockEntity {
        int pulled;
        Runnable onQuery;
        final TransactionalFluidTank tank;

        Sink(BlockPos pos, TransactionalFluidTank target) {
            super(pos, Blocks.CHEST.defaultBlockState());
            tank = target;
        }

        Sink(BlockPos pos, IFluidHandler source) {
            super(pos, Blocks.CHEST.defaultBlockState());
            @SuppressWarnings("unchecked")
            var outlet = (net.neoforged.neoforge.transfer.ResourceHandler<FluidResource>) source;
            tank = new TransactionalFluidTank(40) {
                @Override
                public int insert(int index, FluidResource resource, int amount, TransactionContext tx) {
                    pulled += outlet.extract(resource, amount, tx);
                    return super.insert(index, resource, amount, tx);
                }
            };
        }
    }

    @SubscribeEvent
    public static void registerFluidSink(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, BlockEntityType.CHEST,
                (chest, face) -> {
                    if (!(chest instanceof Sink sink)) return null;
                    if (sink.onQuery != null) sink.onQuery.run();
                    return sink.tank;
                });
    }

    private static void transfer(GameTestHelper h, IFluidHandler source, Runnable export) {
        transfer(h, source, false, export);
    }

    private static void transfer(GameTestHelper h, IFluidHandler source, boolean removeOnQuery, Runnable export) {
        var pos = h.absolutePos(AT.east());
        h.setBlock(AT.east(), Blocks.CHEST);
        var sink = new Sink(pos, source);
        h.getLevel().setBlockEntity(sink);
        h.getLevel().invalidateCapabilities(pos);
        h.assertTrue(source.drain(100, FluidAction.SIMULATE).getAmount() == 100, "排出元が100 mBを持っていない");
        if (removeOnQuery) sink.onQuery = () -> h.setBlock(AT.east(), Blocks.STONE);
        export.run();
        int left = source.drain(100, FluidAction.EXECUTE).getAmount();
        if (removeOnQuery) {
            h.assertTrue(sink.isRemoved() && h.getBlockState(AT.east()).is(Blocks.STONE), "照会中にタンクを撤去できなかった");
            h.assertTrue(sink.tank.getFluidAmount() == 0 && sink.pulled == 0 && left == 100,
                    "照会中に撤去した相手へ送液した 受入=" + sink.tank.getFluidAmount() + " 引出=" + sink.pulled + " 残=" + left);
            return;
        }
        h.assertTrue(sink.tank.getFluidAmount() == 40 && sink.pulled == 0 && left == 60,
                "100 mBの排出中に二重取り出しまたは消失 受入=" + sink.tank.getFluidAmount() + " 引出=" + sink.pulled + " 残=" + left);
    }

    /** 同じ操作の再利用、注入先からの再入、手に持つ物の交代があっても、注いだ分だけ元の1個から減る。 */
    private static void pour(GameTestHelper h, FluidAction during, BiConsumer<ServerPlayer, UseOnContext> callback, int expected, boolean switched) {
        var player = TestScope.player(h);
        try {
            var capsule = FluidCapsuleItem.pack(new ItemStack(SinguloItems.FLUID_CAPSULE.get()), new FluidStack(Fluids.WATER, 1_000));
            player.setItemInHand(InteractionHand.OFF_HAND, capsule);
            var pos = h.absolutePos(AT);
            var context = new UseOnContext(player, InteractionHand.OFF_HAND, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
            var tank = new TransactionalFluidTank(2_000) {
                int calls;

                /** 1回目は見積もり、2回目は実際の注入。 */
                @Override
                public int insert(int index, FluidResource resource, int amount, TransactionContext tx) {
                    calls++;
                    if (during == FluidAction.SIMULATE && calls == 1 || during == FluidAction.EXECUTE && calls == 2) callback.accept(player, context);
                    return super.insert(index, resource, amount, tx);
                }
            };
            h.setBlock(AT, Blocks.CHEST);
            h.getLevel().setBlockEntity(new Sink(pos, tank));
            h.getLevel().invalidateCapabilities(pos);
            capsule.getItem().onItemUseFirst(capsule, context);
            if (during == null) callback.accept(player, context);
            h.assertTrue(during == null || tank.calls >= (during == FluidAction.EXECUTE ? 2 : 1), "注入先の処理が呼ばれていない");
            int left = FluidCapsuleItem.fluid(capsule).getAmount();
            h.assertTrue(tank.getFluidAmount() == expected && left + expected == 1_000,
                    "カプセル1個の水量が変化した 受入=" + tank.getFluidAmount() + " 残=" + left);
            h.assertTrue(switched ? player.getOffhandItem().is(Items.STICK) : player.getOffhandItem() == capsule,
                    "注入後に手の中身を上書きした");
        } finally {
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void reusedCapsuleClickCannotPourTwice(GameTestHelper h) {
        pour(h, null, (player, click) -> click.getItemInHand().getItem().useOn(click), 1_000, false);
    }

    @GameTest(template = "empty")
    public static void fillingTankCannotPourSameCapsuleAgain(GameTestHelper h) {
        pour(h, FluidAction.EXECUTE, (player, click) -> click.getItemInHand().getItem().useOn(click), 1_000, false);
    }

    @GameTest(template = "empty")
    public static void capsuleSwitchDuringProbeAbortsPour(GameTestHelper h) {
        pour(h, FluidAction.SIMULATE, (player, click) -> player.setItemInHand(click.getHand(), new ItemStack(Items.STICK)), 0, true);
    }

    @GameTest(template = "empty")
    public static void capsuleSwitchDuringFillKeepsNewItem(GameTestHelper h) {
        pour(h, FluidAction.EXECUTE, (player, click) -> player.setItemInHand(click.getHand(), new ItemStack(Items.STICK)), 1_000, true);
    }

    @GameTest(template = "empty")
    public static void capsuleDoesNotFillRemovedTank(GameTestHelper h) {
        pour(h, FluidAction.SIMULATE, (player, click) -> h.setBlock(AT, Blocks.AIR), 0, false);
    }

    private static MachineBlockEntity machine(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.ELECTROLYZER).get());
        MachineBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        be.forceOutputTankForTest(new FluidStack(Fluids.WATER, 100));
        return be;
    }

    @GameTest(template = "empty")
    public static void machineReservesAutoEjectedFluid(GameTestHelper h) {
        machineFluidTransfer(h, false);
    }

    @GameTest(template = "empty")
    public static void machineFluidChecksReceiverAfterLookup(GameTestHelper h) {
        machineFluidTransfer(h, true);
    }

    private static void machineFluidTransfer(GameTestHelper h, boolean removeOnQuery) {
        var be = machine(h);
        transfer(h, be.automationFluids(), removeOnQuery, () -> MachineBlockEntity.serverTick(h.getLevel(), be.getBlockPos(), be.getBlockState(), be));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void machinePortReservesAutoEjectedFluid(GameTestHelper h) {
        machinePortFluidTransfer(h, false);
    }

    @GameTest(template = "empty")
    public static void machinePortFluidChecksReceiverAfterLookup(GameTestHelper h) {
        machinePortFluidTransfer(h, true);
    }

    private static void machinePortFluidTransfer(GameTestHelper h, boolean removeOnQuery) {
        var be = machine(h);
        transfer(h, be.automationFluids(), removeOnQuery, () -> MultiblockPortBlockEntity.pushFluids(h.getLevel(), h.absolutePos(AT.east()),
                Direction.WEST, be.ejectFluids()));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void containmentTankReservesAutoEjectedFluid(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.CONTAINMENT_TANK.get());
        ContainmentTankBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        be.tank().fill(ContainmentTankBlockEntity.darkMatter(100), FluidAction.EXECUTE);
        transfer(h, be.tank(), () -> MultiblockPortBlockEntity.pushFluids(h.getLevel(), h.absolutePos(AT.east()),
                Direction.WEST, be.tank()));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void collectorReservesAutoEjectedFluid(GameTestHelper h) {
        collectorFluidTransfer(h, false);
    }

    @GameTest(template = "empty")
    public static void collectorFluidChecksReceiverAfterLookup(GameTestHelper h) {
        collectorFluidTransfer(h, true);
    }

    private static void collectorFluidTransfer(GameTestHelper h, boolean removeOnQuery) {
        h.setBlock(AT, SinguloBlocks.HALO_COLLECTOR.get());
        HaloCollectorBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getGameTime() % 5 != 0, "収集と漏出のない tick を待つ"))
                .thenExecute(() -> {
                    be.tank().fill(ContainmentTankBlockEntity.darkMatter(100), FluidAction.EXECUTE);
                    transfer(h, be.automationFluids(), removeOnQuery, () -> HaloCollectorBlockEntity.serverTick(h.getLevel(),
                            be.getBlockPos(), be.getBlockState(), be));
                }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void dronePortReservesAutoEjectedFluid(GameTestHelper h) {
        dronePortFluidTransfer(h, false);
    }

    @GameTest(template = "empty")
    public static void dronePortFluidChecksReceiverAfterLookup(GameTestHelper h) {
        dronePortFluidTransfer(h, true);
    }

    private static void dronePortFluidTransfer(GameTestHelper h, boolean removeOnQuery) {
        h.setBlock(AT, SinguloBlocks.FLUID_DRONE_PORT.get());
        FluidDronePortBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        be.sides().setEjectEnabled(true);
        be.receiveTank().fill(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE);
        transfer(h, be.sidedFluids(null), removeOnQuery, () -> DronePortBlockEntity.serverTick(h.getLevel(), be.getBlockPos(), be.getBlockState(), be));
        h.succeed();
    }

    /** 1本目の出力タンクを受け取った後に受け手が消えたら、2本目の液体は機械に残る。 */
    private static void removeAfterFirstTank(GameTestHelper h, boolean port) throws ReflectiveOperationException {
        var be = machine(h);
        var field = MachineBlockEntity.class.getDeclaredField("tanks");
        field.setAccessible(true);
        var tanks = (io.github.genichimaruo.singulo.pipe.FluidOutlet.Tank[]) field.get(be);
        tanks[2].setFluid(new FluidStack(Fluids.WATER, 100));
        var level = h.getLevel();
        var target = AT.east();
        var pos = h.absolutePos(target);
        var tank = new TransactionalFluidTank(500) {
            @Override protected void onContentsChanged() {
                h.setBlock(target, Blocks.STONE);
            }
        };
        h.setBlock(target, Blocks.CHEST);
        level.setBlockEntity(new Sink(pos, tank));
        level.invalidateCapabilities(pos);
        if (port) MultiblockPortBlockEntity.pushFluids(level, pos, Direction.WEST, be.ejectFluids());
        else MachineBlockEntity.serverTick(level, be.getBlockPos(), be.getBlockState(), be);
        h.assertTrue(h.getBlockState(target).is(Blocks.STONE) && tanks[1].isEmpty(), "最初の送液が行われなかった");
        h.assertTrue(tank.getFluidAmount() == 100 && tanks[2].getFluidAmount() == 100, "撤去済みのタンクへ次の液体も送った");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void machineFluidExportStopsAfterReceiverRemoval(GameTestHelper h) throws ReflectiveOperationException {
        removeAfterFirstTank(h, false);
    }

    @GameTest(template = "empty")
    public static void portFluidExportStopsAfterReceiverRemoval(GameTestHelper h) throws ReflectiveOperationException {
        removeAfterFirstTank(h, true);
    }
}
