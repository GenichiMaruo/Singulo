package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.DeliveryPortBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.drone.DronePortBlockEntity;
import io.github.genichimaruo.singulo.forge.JetForgeBlockEntity;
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
import io.github.genichimaruo.singulo.compat.Capabilities;
import io.github.genichimaruo.singulo.compat.RegisterCapabilitiesEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ItemExportGameTests {
    private static final BlockPos AT = new BlockPos(2, 2, 3);

    private static final class Sink extends ItemStackHandler {
        private final IItemHandler source;
        private final int slot;
        int pulled;
        Runnable action;

        Sink(IItemHandler source, int slot) {
            this(source, slot, 1);
        }

        Sink(IItemHandler source, int slot, int slots) {
            super(slots);
            this.source = source;
            this.slot = slot;
        }

        @Override public int getSlotLimit(int i) { return 4; }

        @Override
        public ItemStack insertItem(int i, ItemStack stack, boolean simulate) {
            if (!simulate) {
                if (action != null) action.run();
                else pulled += source.extractItem(slot, 64, false).getCount();
            }
            return super.insertItem(i, stack, simulate);
        }
    }

    private static final class Receiver extends SignBlockEntity {
        private final Sink sink;
        Runnable onQuery;

        Receiver(BlockPos pos, Sink sink) {
            super(pos, Blocks.OAK_SIGN.defaultBlockState());
            this.sink = sink;
        }
    }

    static {
        registerItemSink(new RegisterCapabilitiesEvent());
    }

    private static void registerItemSink(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BlockEntityType.SIGN,
                (sign, face) -> {
                    if (!(sign instanceof Receiver receiver)) return null;
                    if (receiver.onQuery != null) receiver.onQuery.run();
                    return receiver.sink;
                });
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

    @GameTest(setupTicks = 20, template = "empty")
    public static void litMachineCannotReplaceItsSuccessorAfterEjection(GameTestHelper h) {
        var level = h.getLevel();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getGameTime() % 10 == 0, "自動搬出の周期を待つ")).thenExecute(() -> {
            var lit = io.github.genichimaruo.singulo.machine.AbstractMachineBlock.LIT;
            h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.KILN).get().defaultBlockState().setValue(lit, true));
            MachineBlockEntity machine = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
            int slot = machine.type().outputSlot();
            var dest = AT.south();
            h.setBlock(dest.below(), Blocks.STONE);
            h.setBlock(dest, Blocks.OAK_SIGN);
            var sink = new Sink(machine.automationItems(), slot);
            level.setBlockEntity(new Receiver(h.absolutePos(dest), sink));
            io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, h.absolutePos(dest));
            sink.action = () -> h.setBlock(AT, Blocks.STONE);
            machine.setSide(0, SideConfig.Face.BACK, SideConfig.OUTPUT, true);
            machine.setEjectEnabled(0, true);
            machine.items().setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 10));
            MachineBlockEntity.serverTick(level, machine.getBlockPos(), machine.getBlockState(), machine);
            h.assertTrue(sink.getStackInSlot(0).getCount() == 4 && dropped(h) == 6, "搬出した数と残りの数が合わない");
            h.assertTrue(machine.isRemoved() && h.getBlockState(AT).is(Blocks.STONE), "搬出後の消灯で撤去した装置が復活した");
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void machineReservesAutoEjectedItems(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        MachineBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        transfer(h, be.items(), be.type().outputSlot(), be.automationItems());
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void machinePortReservesAutoEjectedItems(GameTestHelper h) {
        var level = h.getLevel();
        var pos = AT.east();
        var target = pos.east();
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        h.setBlock(pos, SinguloBlocks.MULTIBLOCK_PORT.get());
        MachineBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos);
        int slot = be.type().outputSlot();
        h.startSequence().thenWaitUntil(() -> h.assertTrue((level.getGameTime() + port.getBlockPos().asLong()) % 8 == 0,
                "ポートの排出 tick を待つ")).thenExecute(() -> {
            h.setBlock(target.below(), Blocks.STONE);
            h.setBlock(target, Blocks.OAK_SIGN);
            var sink = new Sink(be.automationItems(), slot);
            level.setBlockEntity(new Receiver(h.absolutePos(target), sink));
            io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, h.absolutePos(target));
            port.link(be.getBlockPos());
            be.items().setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 10));
            MultiblockPortBlockEntity.serverTick(level, port.getBlockPos(), port.getBlockState(), port);
            int left = be.automationItems().extractItem(slot, 64, false).getCount();
            h.assertTrue(sink.getStackInSlot(0).getCount() == 4 && sink.pulled == 0 && left == 6,
                    "ポートから10個を排出中に二重取り出しまたは消失 受入=" + sink.getStackInSlot(0).getCount()
                            + " 引出=" + sink.pulled + " 残=" + left);
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void dronePortReservesAutoEjectedItems(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.DRONE_PORT.get());
        DronePortBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        transfer(h, be.items(), DronePortBlockEntity.SLOT_RECEIVE, be.automationItems());
    }

    private enum Removal { NONE, SOURCE, RECEIVER, LOOKUP }

    private static void workshop(GameTestHelper h, boolean console, Removal removal) {
        boolean remove = removal == Removal.SOURCE;
        boolean removeReceiver = removal == Removal.RECEIVER;
        var level = h.getLevel();
        h.setBlock(AT, console ? SinguloBlocks.ANDROID_WORK_CONSOLE.get() : SinguloBlocks.ANDROID_DELIVERY_PORT.get());
        var pos = h.absolutePos(AT);
        var block = level.getBlockEntity(pos);
        var source = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.ItemHandler.BLOCK, pos, net.minecraft.core.Direction.NORTH);
        int phase = console ? Math.floorMod(pos.hashCode(), 20) : 0;
        h.startSequence().thenWaitUntil(() -> h.assertTrue((level.getGameTime() + phase + 5) % 10 == 0,
                "納品箱の搬出 tick を待つ")).thenExecute(() -> {
            var target = AT.east();
            h.setBlock(target.below(), Blocks.STONE);
            h.setBlock(target, Blocks.OAK_SIGN);
            var sink = new Sink(source, 0, removeReceiver ? 2 : 1);
            if (remove) sink.action = () -> h.setBlock(AT, Blocks.AIR);
            if (removeReceiver) sink.action = () -> h.setBlock(target, Blocks.STONE);
            var receiver = new Receiver(h.absolutePos(target), sink);
            level.setBlockEntity(receiver);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, h.absolutePos(target));
            if (removal == Removal.LOOKUP) receiver.onQuery = () -> h.setBlock(target, Blocks.STONE);
            h.assertTrue(source.insertItem(0, new ItemStack(Items.IRON_INGOT, 10), false).isEmpty(), "納品箱を準備できない");
            if (removeReceiver) {
                h.assertTrue(source.insertItem(1, new ItemStack(Items.GOLD_INGOT), false).isEmpty(), "次の枠を準備できない");
            }
            if (block instanceof WorkConsoleBlockEntity be) WorkConsoleBlockEntity.serverTick(level, pos, be.getBlockState(), be);
            else DeliveryPortBlockEntity.serverTick(level, pos, block.getBlockState(), (DeliveryPortBlockEntity) block);
            int received = sink.getStackInSlot(0).getCount();
            int left = source.extractItem(0, 64, false).getCount();
            int dropped = dropped(h);
            if (removal == Removal.LOOKUP) {
                h.assertTrue(receiver.isRemoved() && h.getBlockState(target).is(Blocks.STONE), "納品先の照会中に撤去できなかった");
                h.assertTrue(received == 0 && sink.pulled == 0 && left == 10 && dropped == 0,
                        "照会中に撤去した納品先に渡した 受入=" + received + " 引出=" + sink.pulled + " 残=" + left);
                return;
            }
            h.assertTrue(received == 4 && sink.pulled == 0 && left == (remove ? 0 : 6) && dropped == (remove ? 6 : 0),
                    "搬出中の納品箱で過不足 受入=" + received + " 引出=" + sink.pulled + " 残=" + left + " 撤去=" + dropped);
            if (removeReceiver) {
                h.assertTrue(h.getBlockState(target).is(Blocks.STONE) && sink.getStackInSlot(1).isEmpty()
                        && source.getStackInSlot(1).getCount() == 1, "撤去した納品先へ残りや次の枠も渡した");
            }
            if (remove) {
                var offer = new ItemStack(Items.GOLD_INGOT, 3);
                h.assertTrue(source.insertItem(0, offer, false).getCount() == 3, "取り外した納品箱への搬入を受け付けた");
            }
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void consoleOutboxCannotBeExtractedTwice(GameTestHelper h) {
        workshop(h, true, Removal.NONE);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void deliveryPortCannotBeExtractedTwice(GameTestHelper h) {
        workshop(h, false, Removal.NONE);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void breakingAnExportingConsoleDropsOnlyTheRemainder(GameTestHelper h) {
        workshop(h, true, Removal.SOURCE);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void breakingAnExportingDeliveryPortDropsOnlyTheRemainder(GameTestHelper h) {
        workshop(h, false, Removal.SOURCE);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void deliveryPortStopsAfterReceiverRemoval(GameTestHelper h) {
        workshop(h, false, Removal.RECEIVER);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void workConsoleStopsAfterReceiverRemoval(GameTestHelper h) {
        workshop(h, true, Removal.RECEIVER);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void deliveryPortChecksReceiverAfterLookup(GameTestHelper h) {
        workshop(h, false, Removal.LOOKUP);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void workConsoleChecksReceiverAfterLookup(GameTestHelper h) {
        workshop(h, true, Removal.LOOKUP);
    }

    private static int dropped(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(h.absolutePos(AT)).inflate(1)).stream()
                .filter(e -> e.getItem().is(Items.IRON_INGOT)).mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static void breakSource(GameTestHelper h, ItemStackHandler items, int slot, IItemHandler automation) {
        var sink = new Sink(automation, slot);
        items.setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 10));
        sink.action = () -> h.setBlock(AT, Blocks.AIR);
        SideConfig.pushOut(items, slot, sink);
        int left = automation.extractItem(slot, 64, false).getCount();
        h.assertTrue(sink.getStackInSlot(0).getCount() == 4 && dropped(h) == 6 && left == 0,
                "搬出中に排出元を撤去 受入=" + sink.getStackInSlot(0).getCount() + " 残=" + left + " 撤去=" + dropped(h));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void machineBrokenDuringExportDropsOnlyTheRemainder(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        MachineBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        breakSource(h, be.items(), be.type().outputSlot(), be.automationItems());
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void dronePortBrokenDuringExportDropsOnlyTheRemainder(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.DRONE_PORT.get());
        DronePortBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        breakSource(h, be.items(), DronePortBlockEntity.SLOT_RECEIVE, be.automationItems());
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void forgeBrokenDuringPortExportDropsOnlyTheRemainder(GameTestHelper h) {
        var level = h.getLevel();
        var pos = AT.east();
        var target = pos.east();
        h.setBlock(AT, SinguloBlocks.JET_FORGE_CORE.get());
        h.setBlock(pos, SinguloBlocks.MULTIBLOCK_PORT.get());
        JetForgeBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos);
        int slot = JetForgeBlockEntity.SLOT_OUT;
        h.startSequence().thenWaitUntil(() -> h.assertTrue((level.getGameTime() + port.getBlockPos().asLong()) % 8 == 0,
                "ポートの排出 tick を待つ")).thenExecute(() -> {
            h.setBlock(target.below(), Blocks.STONE);
            h.setBlock(target, Blocks.OAK_SIGN);
            var sink = new Sink(be.automationItems(), slot);
            sink.action = () -> h.setBlock(AT, Blocks.AIR);
            level.setBlockEntity(new Receiver(h.absolutePos(target), sink));
            io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, h.absolutePos(target));
            port.link(be.getBlockPos());
            be.items().setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 10));
            MultiblockPortBlockEntity.serverTick(level, port.getBlockPos(), port.getBlockState(), port);
            int left = be.items().getStackInSlot(slot).getCount();
            h.assertTrue(sink.getStackInSlot(0).getCount() == 4 && dropped(h) == 6 && left == 0,
                    "鍛造炉から搬出中に撤去 受入=" + sink.getStackInSlot(0).getCount() + " 残=" + left + " 撤去=" + dropped(h));
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void packedMachineKeepsItsUnsentStockOnRemoval(GameTestHelper h) {
        var kiln = SinguloBlocks.MACHINES.get(MachineType.KILN).get();
        h.setBlock(AT, kiln);
        MachineBlockEntity machine = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        int slot = machine.type().outputSlot();
        machine.items().setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 65));
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        var sink = new Sink(machine.automationItems(), slot);
        sink.action = () -> level.destroyBlock(pos, true);
        SideConfig.pushOut(machine.items(), slot, sink);
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(pos).inflate(1));
        h.assertTrue(drops.size() == 1 && drops.get(0).getItem().getTagElement("BlockEntityTag") != null, "搬出中の大容量機械が一つにまとまらない");
        h.setBlock(AT, kiln);
        MachineBlockEntity restored = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        restored.load(drops.get(0).getItem().getTagElement("BlockEntityTag").copy());
        h.assertTrue(sink.getStackInSlot(0).getCount() == 4 && restored.items().getStackInSlot(slot).getCount() == 61,
                "搬出済みの品が機械に残った、または残りを失った");
        h.succeed();
    }

    /** 照会中の撤去なら全量、1枠目での撤去なら受け取られなかった分を送り元に残す。 */
    private static void exportDuringRemoval(GameTestHelper h, Removal removal, BlockPos target, ItemStackHandler items,
                                            int slot, Runnable eject) {
        var level = h.getLevel();
        h.setBlock(target.below(), Blocks.STONE);
        h.setBlock(target, Blocks.OAK_SIGN);
        var sink = new Sink(items, slot, 2);
        var receiver = new Receiver(h.absolutePos(target), sink);
        level.setBlockEntity(receiver);
        if (removal == Removal.LOOKUP) receiver.onQuery = () -> h.setBlock(target, Blocks.STONE);
        else sink.action = () -> h.setBlock(target, Blocks.STONE);
        items.setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 6));
        items.setStackInSlot(slot + 1, new ItemStack(Items.IRON_INGOT));
        eject.run();
        if (removal == Removal.LOOKUP) {
            h.assertTrue(receiver.isRemoved() && h.getBlockState(target).is(Blocks.STONE), "照会中に受け手を撤去できなかった");
            int sent = sink.getStackInSlot(0).getCount() + sink.getStackInSlot(1).getCount();
            h.assertTrue(sent == 0 && sink.pulled == 0 && items.getStackInSlot(slot).getCount() == 6
                            && items.getStackInSlot(slot + 1).getCount() == 1,
                    "照会中に撤去した相手に搬出した 受入=" + sent + " 残=" + items.getStackInSlot(slot).getCount());
            return;
        }
        h.assertTrue(h.getBlockState(target).is(Blocks.STONE) && sink.getStackInSlot(0).getCount() == 4, "最初の搬出が行われなかった");
        h.assertTrue(sink.getStackInSlot(1).isEmpty() && items.getStackInSlot(slot).getCount() == 2
                && items.getStackInSlot(slot + 1).getCount() == 1, "撤去済みの搬入先へ残りや次の枠も搬出した");
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void machineItemExportStopsAfterReceiverRemoval(GameTestHelper h) {
        machineItemExportDuringRemoval(h, Removal.RECEIVER);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void machineItemExportChecksReceiverAfterLookup(GameTestHelper h) {
        machineItemExportDuringRemoval(h, Removal.LOOKUP);
    }

    private static void machineItemExportDuringRemoval(GameTestHelper h, Removal removal) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.CATALYTIC_REACTOR).get());
        MachineBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        be.setEjectEnabled(0, true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getGameTime() % 10 == 0, "搬出 tick を待つ"))
                .thenExecute(() -> exportDuringRemoval(h, removal, AT.east(), be.items(), be.type().outputSlot(),
                        () -> MachineBlockEntity.serverTick(level, be.getBlockPos(), be.getBlockState(), be))).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void portItemExportStopsAfterReceiverRemoval(GameTestHelper h) {
        portItemExportDuringRemoval(h, Removal.RECEIVER);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void portItemExportChecksReceiverAfterLookup(GameTestHelper h) {
        portItemExportDuringRemoval(h, Removal.LOOKUP);
    }

    private static void portItemExportDuringRemoval(GameTestHelper h, Removal removal) {
        var level = h.getLevel();
        var out = AT.east();
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.CATALYTIC_REACTOR).get());
        h.setBlock(out, SinguloBlocks.MULTIBLOCK_PORT.get());
        MachineBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, out);
        h.startSequence().thenWaitUntil(() -> h.assertTrue((level.getGameTime() + port.getBlockPos().asLong()) % 8 == 0,
                "ポートの搬出 tick を待つ")).thenExecute(() -> {
            port.link(be.getBlockPos());
            exportDuringRemoval(h, removal, out.east(), be.items(), be.type().outputSlot(),
                    () -> MultiblockPortBlockEntity.serverTick(level, port.getBlockPos(), port.getBlockState(), port));
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void droneItemExportStopsAfterReceiverRemoval(GameTestHelper h) {
        droneItemExportDuringRemoval(h, Removal.RECEIVER);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void droneItemExportChecksReceiverAfterLookup(GameTestHelper h) {
        droneItemExportDuringRemoval(h, Removal.LOOKUP);
    }

    private static void droneItemExportDuringRemoval(GameTestHelper h, Removal removal) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.DRONE_PORT.get());
        DronePortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        port.setEjectEnabled(DronePortBlockEntity.CHANNEL_ITEMS, true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getGameTime() % 10 == 0, "搬出 tick を待つ"))
                .thenExecute(() -> exportDuringRemoval(h, removal, AT.east(), port.items(), DronePortBlockEntity.SLOT_RECEIVE,
                        () -> DronePortBlockEntity.serverTick(level, port.getBlockPos(), port.getBlockState(), port))).thenSucceed();
    }
}
