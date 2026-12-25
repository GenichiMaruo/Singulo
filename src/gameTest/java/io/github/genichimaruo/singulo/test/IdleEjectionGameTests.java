package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.drone.DronePortBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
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
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class IdleEjectionGameTests {
    private static final BlockPos AT = new BlockPos(2, 2, 3);
    private static final class Counter extends SignBlockEntity {
        int queries;
        final TransactionalItemStackHandler items = new TransactionalItemStackHandler(1);

        Counter(BlockPos pos) { super(pos, Blocks.OAK_SIGN.defaultBlockState()); }
    }

    @SubscribeEvent
    public static void registerCounter(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Item.BLOCK, BlockEntityType.SIGN, (sign, face) -> {
            if (!(sign instanceof Counter counter)) return null;
            counter.queries++;
            return counter.items;
        });
    }

    private static void check(GameTestHelper h, boolean port) {
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        MachineBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var level = h.getLevel();
        var out = port ? AT.east() : AT;
        if (port) h.setBlock(out, SinguloBlocks.MULTIBLOCK_PORT.get());
        var target = out.east();
        h.setBlock(target.below(), Blocks.STONE);
        h.setBlock(target, Blocks.OAK_SIGN);
        var counter = new Counter(h.absolutePos(target));
        level.setBlockEntity(counter);
        level.invalidateCapabilities(counter.getBlockPos());
        be.setEjectEnabled(0, !port);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(port
                ? (level.getGameTime() + h.absolutePos(out).asLong()) % 8 == 0 : level.getGameTime() % 10 == 0, "搬出 tick を待つ"))
                .thenExecute(() -> {
                    Runnable tick;
                    if (port) {
                        MultiblockPortBlockEntity outlet = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, out);
                        outlet.link(be.getBlockPos());
                        tick = () -> MultiblockPortBlockEntity.serverTick(level, outlet.getBlockPos(), outlet.getBlockState(), outlet);
                    } else {
                        tick = () -> MachineBlockEntity.serverTick(level, be.getBlockPos(), be.getBlockState(), be);
                    }
                    counter.queries = 0;
                    for (int i = 0; i < 20; i++) tick.run();
                    h.assertTrue(counter.queries == 0, "品物がないときにも搬入先を調べた " + counter.queries);
                    be.items().setStackInSlot(be.type().outputSlot(), new ItemStack(Items.IRON_INGOT, 2));
                    tick.run();
                    h.assertTrue(counter.queries == 1 && counter.items.getStackInSlot(0).getCount() == 2,
                            "完成品があってもすぐに搬出されない");
                }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void emptyDronePortSkipsEjectionQueries(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.DRONE_PORT.get());
        DronePortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var level = h.getLevel();
        var target = AT.east();
        h.setBlock(target.below(), Blocks.STONE);
        h.setBlock(target, Blocks.OAK_SIGN);
        var counter = new Counter(h.absolutePos(target));
        level.setBlockEntity(counter);
        level.invalidateCapabilities(counter.getBlockPos());
        port.setEjectEnabled(DronePortBlockEntity.CHANNEL_ITEMS, true);
        port.setEjectEnabled(DronePortBlockEntity.CHANNEL_CRATES, true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getGameTime() % 10 == 0, "搬出 tick を待つ"))
                .thenExecute(() -> {
                    Runnable tick = () -> DronePortBlockEntity.serverTick(level, port.getBlockPos(), port.getBlockState(), port);
                    counter.queries = 0;
                    for (int i = 0; i < 20; i++) tick.run();
                    h.assertTrue(counter.queries == 0, "空のポートが搬入先を調べた " + counter.queries);
                    port.items().setStackInSlot(DronePortBlockEntity.SLOT_RECEIVE, new ItemStack(Items.IRON_INGOT, 3));
                    tick.run();
                    tick.run();
                    h.assertTrue(counter.queries == 1 && counter.items.getStackInSlot(0).getCount() == 3,
                            "荷物が届いた時だけ搬出先を調べるはず");
                }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void emptyMachineSkipsEjectionQueries(GameTestHelper h) { check(h, false); }

    @GameTest(template = "empty")
    public static void emptyMultiblockPortSkipsEjectionQueries(GameTestHelper h) { check(h, true); }
}
