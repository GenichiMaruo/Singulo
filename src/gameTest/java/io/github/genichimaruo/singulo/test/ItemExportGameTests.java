package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.drone.DronePortBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.SideConfig;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class ItemExportGameTests {
    private static final BlockPos AT = new BlockPos(2, 2, 3);

    private static final class Sink extends ItemStackHandler {
        private final IItemHandler source;
        private final int slot;
        int pulled;

        Sink(IItemHandler source, int slot) {
            super(1);
            this.source = source;
            this.slot = slot;
        }

        @Override public int getSlotLimit(int i) { return 4; }

        @Override
        public ItemStack insertItem(int i, ItemStack stack, boolean simulate) {
            if (!simulate) pulled += source.extractItem(slot, 64, false).getCount();
            return super.insertItem(i, stack, simulate);
        }
    }

    private static final class Receiver extends SignBlockEntity {
        private final Sink sink;

        Receiver(BlockPos pos, Sink sink) {
            super(pos, Blocks.OAK_SIGN.defaultBlockState());
            this.sink = sink;
        }
    }

    @SubscribeEvent
    public static void registerItemSink(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BlockEntityType.SIGN,
                (sign, face) -> sign instanceof Receiver receiver ? receiver.sink : null);
    }

    private static void transfer(GameTestHelper h, ItemStackHandler source, int slot, IItemHandler automation) {
        var sink = new Sink(automation, slot);
        source.setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 10));
        h.assertTrue(automation.extractItem(slot, 64, true).getCount() == 10, "排出元から取り出せない");
        SideConfig.pushOut(source, slot, sink);
        int left = automation.extractItem(slot, 64, false).getCount();
        h.assertTrue(sink.getStackInSlot(0).getCount() == 4 && sink.pulled == 0 && left == 6,
                "10個の排出中に二重取り出しまたは消失 受入=" + sink.getStackInSlot(0).getCount() + " 引出=" + sink.pulled + " 残=" + left);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void machineReservesAutoEjectedItems(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        MachineBlockEntity be = h.getBlockEntity(AT);
        transfer(h, be.items(), be.type().outputSlot(), be.automationItems());
    }

    @GameTest(template = "empty")
    public static void machinePortReservesAutoEjectedItems(GameTestHelper h) {
        var level = h.getLevel();
        var pos = AT.east();
        var target = pos.east();
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        h.setBlock(pos, SinguloBlocks.MULTIBLOCK_PORT.get());
        MachineBlockEntity be = h.getBlockEntity(AT);
        MultiblockPortBlockEntity port = h.getBlockEntity(pos);
        int slot = be.type().outputSlot();
        h.startSequence().thenWaitUntil(() -> h.assertTrue((level.getGameTime() + port.getBlockPos().asLong()) % 8 == 0,
                "ポートの排出 tick を待つ")).thenExecute(() -> {
            h.setBlock(target.below(), Blocks.STONE);
            h.setBlock(target, Blocks.OAK_SIGN);
            var sink = new Sink(be.automationItems(), slot);
            level.setBlockEntity(new Receiver(h.absolutePos(target), sink));
            level.invalidateCapabilities(h.absolutePos(target));
            port.link(be.getBlockPos());
            be.items().setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 10));
            MultiblockPortBlockEntity.serverTick(level, port.getBlockPos(), port.getBlockState(), port);
            int left = be.automationItems().extractItem(slot, 64, false).getCount();
            h.assertTrue(sink.getStackInSlot(0).getCount() == 4 && sink.pulled == 0 && left == 6,
                    "ポートから10個を排出中に二重取り出しまたは消失 受入=" + sink.getStackInSlot(0).getCount()
                            + " 引出=" + sink.pulled + " 残=" + left);
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void dronePortReservesAutoEjectedItems(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.DRONE_PORT.get());
        DronePortBlockEntity be = h.getBlockEntity(AT);
        transfer(h, be.items(), DronePortBlockEntity.SLOT_RECEIVE, be.automationItems());
    }
}
