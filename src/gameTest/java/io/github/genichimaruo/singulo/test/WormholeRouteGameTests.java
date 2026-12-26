package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.compat.TransactionalFluidTank;
import io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.wormhole.WormholeData;
import io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity;
import io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 同じ tick の中で、ワームホールの先の接続や相手が変わる場合。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class WormholeRouteGameTests {
    private static final BlockPos A = new BlockPos(1, 1, 1), B = new BlockPos(6, 1, 6);
    private static final BlockPos FROM = A.east(), TO = B.west(), SINK = TO.west();

    private static final class PowerChest extends ChestBlockEntity {
        int queries;
        SimpleEnergyHandler input = new SimpleEnergyHandler(1000);

        PowerChest(BlockPos pos) {
            super(pos, Blocks.CHEST.defaultBlockState());
        }
    }

    /** 最初の取引の途中で受け手自身を撤去する。 */
    private static final class TemporaryStore extends SignBlockEntity {
        final SimpleEnergyHandler energy;
        final TransactionalItemStackHandler items;
        final TransactionalFluidTank tank;

        TemporaryStore(GameTestHelper h) {
            super(h.absolutePos(SINK), Blocks.OAK_SIGN.defaultBlockState());
            energy = new SimpleEnergyHandler(1000) {
                @Override public int insert(int amount, TransactionContext tx) {
                    int sent = super.insert(amount, tx);
                    if (sent > 0) h.setBlock(SINK, Blocks.STONE);
                    return sent;
                }
            };
            items = new TransactionalItemStackHandler(1) {
                @Override public int extract(int index, ItemResource resource, int amount, TransactionContext tx) {
                    int got = super.extract(index, resource, amount, tx);
                    if (got > 0) h.setBlock(SINK, Blocks.STONE);
                    return got;
                }
            };
            items.setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 3));
            tank = new TransactionalFluidTank(1000) {
                @Override public int insert(int index, FluidResource resource, int amount, TransactionContext tx) {
                    int sent = super.insert(index, resource, amount, tx);
                    if (sent > 0) h.setBlock(SINK, Blocks.STONE);
                    return sent;
                }
            };
        }

        void install(GameTestHelper h) {
            h.setBlock(SINK.below(), Blocks.STONE);
            h.setBlock(SINK, Blocks.OAK_SIGN);
            h.getLevel().setBlockEntity(this);
            h.getLevel().invalidateCapabilities(getBlockPos());
        }
    }

    @SubscribeEvent
    public static void registerPowerChest(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Energy.BLOCK, BlockEntityType.SIGN,
                (sign, face) -> sign instanceof TemporaryStore store ? store.energy : null);
        event.registerBlockEntity(Capabilities.Item.BLOCK, BlockEntityType.SIGN,
                (sign, face) -> sign instanceof TemporaryStore store ? store.items : null);
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, BlockEntityType.SIGN,
                (sign, face) -> sign instanceof TemporaryStore store ? store.tank : null);
        event.registerBlockEntity(Capabilities.Energy.BLOCK, BlockEntityType.CHEST, (chest, face) -> {
            if (!(chest instanceof PowerChest test)) return null;
            test.queries++;
            return test.input;
        });
    }

    private static void link(GameTestHelper h, Consumer<WormholePortBlockEntity> run) {
        link(h, 27, () -> {}, run);
    }

    private static void link(GameTestHelper h, int slots, Runnable beforeQuery, Consumer<WormholePortBlockEntity> run) {
        long pair = h.getLevel().getRandom().nextLong();
        for (BlockPos at : new BlockPos[]{A, B}) {
            h.setBlock(at, SinguloBlocks.WORMHOLE_MOUTH.get());
            WormholeMouthBlockEntity mouth = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
            mouth.setData(new WormholeData(pair, 0));
        }
        h.setBlock(FROM, SinguloBlocks.WORMHOLE_PORT.get());
        h.setBlock(TO, SinguloBlocks.WORMHOLE_PORT.get());
        h.setBlock(SINK, Blocks.CHEST);
        h.runAtTickTime(5, () -> {
            var chest = new PowerChest(h.absolutePos(SINK));
            h.getLevel().setBlockEntity(chest);
            h.getLevel().invalidateCapabilities(chest.getBlockPos());
            beforeQuery.run();
            WormholePortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, FROM);
            h.assertTrue(port.items().getSlots() == slots, "接続先のチェストが見えない");
            run.accept(port);
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void remoteChannelChangesWithoutWaitingForNextTick(GameTestHelper h) {
        link(h, port -> {
            WormholePortBlockEntity remote = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, TO);
            remote.setChannel(1);
            h.assertFalse(port.connected(), "向こう側で番号を変える前のチェストが見える");
            remote.setChannel(0);
            h.assertTrue(port.connected(), "番号を戻してもチェストが見えない");
            remote.onChunkUnloaded();
            h.assertFalse(port.connected(), "読み込まれていないポートに転送できる");
            remote.onLoad();
            h.assertTrue(port.connected(), "ポートの再読み込みで接続が戻らない");
        });
    }

    @GameTest(template = "empty")
    public static void remoteStorageReplacementRedirectsAllCapabilities(GameTestHelper h) {
        link(h, port -> {
            var items = port.items();
            var iron = new ItemStack(Items.IRON_INGOT);
            h.assertTrue(items.insertItem(0, iron, true).isEmpty(), "搬入の見積もりに失敗した");
            h.setBlock(SINK, SinguloBlocks.CONTAINMENT_TANK.get());
            h.assertTrue(items.insertItem(0, iron, false).getCount() == 1 && items.getSlots() == 0,
                    "撤去済みのチェストに品物を渡してしまった");
            var energy = port.energy();
            var fluids = port.fluids();
            var dark = ContainmentTankBlockEntity.darkMatter(250);
            h.assertTrue(energy.receiveEnergy(100, true) == 100 && fluids.fill(dark, FluidAction.SIMULATE) == 250,
                    "交換後のタンクが使えない");
            h.setBlock(SINK, Blocks.AIR);
            h.assertTrue(energy.receiveEnergy(100, false) == 0 && fluids.fill(dark, FluidAction.EXECUTE) == 0,
                    "撤去済みのタンクに電力や液体を渡してしまった");
        });
    }

    @GameTest(template = "empty")
    public static void detachedPortCannotKeepUsingItsOldRoute(GameTestHelper h) {
        link(h, port -> {
            h.setBlock(FROM, Blocks.AIR);
            h.assertTrue(!port.active() && !port.connected() && port.items().getSlots() == 0, "手前のポート撤去後も旧接続が残った");
        });
    }

    @GameTest(template = "empty")
    public static void wormholeAbortsRemovedDestinationsDuringTransfer(GameTestHelper h) {
        var first = new PowerChest(h.absolutePos(TO.above()));
        boolean[] armed = {false};
        first.input = new SimpleEnergyHandler(40) {
            @Override
            public int insert(int amount, TransactionContext tx) {
                int accepted = super.insert(amount, tx);
                if (armed[0] && accepted > 0) h.setBlock(SINK, Blocks.AIR);
                return accepted;
            }
        };
        link(h, 54, () -> {
            h.setBlock(TO.above(), Blocks.CHEST);
            h.getLevel().setBlockEntity(first);
            h.getLevel().invalidateCapabilities(first.getBlockPos());
        }, port -> {
            PowerChest removed = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, SINK);
            h.assertTrue(port.energy().receiveEnergy(100, true) == 100, "2台分の見積もりができない");
            armed[0] = true;
            int sent = port.energy().receiveEnergy(100, false);
            h.assertTrue(sent == 40 && first.input.getAmountAsInt() == 40 && removed.input.getAmountAsInt() == 0,
                    "1台目の受け入れ中に撤去した2台目にも送った " + sent);
        });
    }

    @GameTest(template = "empty")
    public static void remoteMouthRemovalDetachesPort(GameTestHelper h) {
        link(h, port -> {
            h.setBlock(B, Blocks.AIR);
            h.assertTrue(!port.active() && !port.connected() && port.items().getSlots() == 0, "向こう側の口を撤去しても接続が残った");
        });
    }

    @GameTest(template = "empty")
    public static void wormholePortsShareQueriesUntilCapabilityInvalidation(GameTestHelper h) {
        h.setBlock(A.above(), SinguloBlocks.WORMHOLE_PORT.get());
        link(h, port -> {
            PowerChest chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, SINK);
            var level = h.getLevel();
            WormholePortBlockEntity another = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, A.above());
            for (int i = 0; i < 10; i++) {
                h.assertTrue(port.energy().canReceive() && another.energy().canReceive(), "同じ番号の口で別の接続先が見えた");
            }
            h.assertTrue(chest.queries == 1, "同じ口・同じ番号から接続先の電力を繰り返し取得した " + chest.queries);
            var old = chest.input;
            chest.input = new SimpleEnergyHandler(1000);
            level.invalidateCapabilities(chest.getBlockPos());
            h.assertTrue(port.energy().receiveEnergy(40, false) == 40 && another.energy().receiveEnergy(60, false) == 60
                    && chest.queries == 2 && old.getAmountAsInt() == 0 && chest.input.getAmountAsInt() == 100,
                    "電力の口の変更を同じ番号のポートに反映できない");
        });
    }

    @GameTest(template = "empty")
    public static void wormholeRollsBackEnergyOnReceiverRemoval(GameTestHelper h) {
        var store = new TemporaryStore(h);
        link(h, 1, () -> store.install(h), port -> {
            WormholeMouthBlockEntity a = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, A);
            WormholeMouthBlockEntity b = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, B);
            long from = a.energyBudget(), to = b.energyBudget();
            int paid = port.energy().receiveEnergy(100, false);
            h.assertTrue(store.isRemoved() && paid == 0 && store.energy.getAmountAsInt() == 0
                    && a.energyBudget() == from && b.energyBudget() == to, "撤去済みの受け手に送電した " + paid);
        });
    }

    @GameTest(template = "empty")
    public static void wormholeRollsBackItemsOnSourceRemoval(GameTestHelper h) {
        var store = new TemporaryStore(h);
        link(h, 1, () -> store.install(h), port -> {
            WormholeMouthBlockEntity a = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, A);
            WormholeMouthBlockEntity b = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, B);
            int from = a.itemBudget(), to = b.itemBudget();
            var got = port.items().extractItem(0, 1, false);
            h.assertTrue(store.isRemoved() && got.isEmpty() && store.items.getStackInSlot(0).getCount() == 3
                    && a.itemBudget() == from && b.itemBudget() == to, "撤去済みの倉庫から取り出した " + got);
        });
    }

    @GameTest(template = "empty")
    public static void wormholeRollsBackFluidOnReceiverRemoval(GameTestHelper h) {
        var store = new TemporaryStore(h);
        link(h, 1, () -> store.install(h), port -> {
            WormholeMouthBlockEntity a = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, A);
            WormholeMouthBlockEntity b = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, B);
            int from = a.fluidBudget(), to = b.fluidBudget();
            int sent = port.fluids().fill(ContainmentTankBlockEntity.darkMatter(250), FluidAction.EXECUTE);
            h.assertTrue(store.isRemoved() && sent == 0 && store.tank.isEmpty()
                    && a.fluidBudget() == from && b.fluidBudget() == to, "撤去済みの受け手に送液した " + sent);
        });
    }
}
