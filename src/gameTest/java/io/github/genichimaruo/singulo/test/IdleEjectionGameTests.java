package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.drone.DronePortBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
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
import net.minecraftforge.items.ItemStackHandler;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class IdleEjectionGameTests {
    private static final BlockPos AT = new BlockPos(2, 2, 3);
    private static final class Counter extends SignBlockEntity {
        int queries;
        final ItemStackHandler items = new ItemStackHandler(1);

        Counter(BlockPos pos) { super(pos, Blocks.OAK_SIGN.defaultBlockState()); }
    }

    static {
        registerCounter(new RegisterCapabilitiesEvent());
    }

    private static void registerCounter(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BlockEntityType.SIGN, (sign, face) -> {
            if (!(sign instanceof Counter counter)) return null;
            counter.queries++;
            return counter.items;
        });
    }

    private static void check(GameTestHelper h, boolean port) {
        h.setBlock(AT, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        MachineBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        var level = h.getLevel();
        var out = port ? AT.east() : AT;
        if (port) h.setBlock(out, SinguloBlocks.MULTIBLOCK_PORT.get());
        var target = out.east();
        h.setBlock(target.below(), Blocks.STONE);
        h.setBlock(target, Blocks.OAK_SIGN);
        var counter = new Counter(h.absolutePos(target));
        level.setBlockEntity(counter);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, counter.getBlockPos());
        be.setEjectEnabled(0, !port);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(port
                ? (level.getGameTime() + h.absolutePos(out).asLong()) % 8 == 0 : level.getGameTime() % 10 == 0, "搬出 tick を待つ"))
                .thenExecute(() -> {
                    Runnable tick;
                    if (port) {
                        MultiblockPortBlockEntity outlet = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, out);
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

    @GameTest(setupTicks = 20, template = "empty")
    public static void emptyDronePortSkipsEjectionQueries(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.DRONE_PORT.get());
        DronePortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        var level = h.getLevel();
        var target = AT.east();
        h.setBlock(target.below(), Blocks.STONE);
        h.setBlock(target, Blocks.OAK_SIGN);
        var counter = new Counter(h.absolutePos(target));
        level.setBlockEntity(counter);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, counter.getBlockPos());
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

    @GameTest(setupTicks = 20, template = "empty")
    public static void emptyMachineSkipsEjectionQueries(GameTestHelper h) { check(h, false); }

    @GameTest(setupTicks = 20, template = "empty")
    public static void emptyMultiblockPortSkipsEjectionQueries(GameTestHelper h) { check(h, true); }
}
