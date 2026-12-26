package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.darkmatter.ContainmentTankBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.wormhole.WormholeData;
import io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity;
import io.github.genichimaruo.singulo.wormhole.WormholePortBlockEntity;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import io.github.genichimaruo.singulo.compat.Capabilities;
import io.github.genichimaruo.singulo.compat.RegisterCapabilitiesEvent;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 同じ tick の中で、ワームホールの先の接続や相手が変わる場合。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class WormholeRouteGameTests {
    private static final BlockPos A = new BlockPos(1, 1, 1), B = new BlockPos(6, 1, 6);
    private static final BlockPos FROM = A.east(), TO = B.west(), SINK = TO.west();

    private static final class PowerChest extends ChestBlockEntity {
        int queries;
        EnergyStorage input = new EnergyStorage(1000);

        PowerChest(BlockPos pos) {
            super(pos, Blocks.CHEST.defaultBlockState());
        }
    }

    static {
        registerPowerChest(new RegisterCapabilitiesEvent());
    }

    private static void registerPowerChest(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BlockEntityType.CHEST, (chest, face) -> {
            if (!(chest instanceof PowerChest test)) return null;
            test.queries++;
            return test.input;
        });
    }

    private static void link(GameTestHelper h, Consumer<WormholePortBlockEntity> run) {
        link(h, 27, () -> {}, run);
    }

    private static void link(GameTestHelper h, int slots, Runnable beforeQuery, Consumer<WormholePortBlockEntity> run) {
        long pair = h.getLevel().random.nextLong();
        for (BlockPos at : new BlockPos[]{A, B}) {
            h.setBlock(at, SinguloBlocks.WORMHOLE_MOUTH.get());
            WormholeMouthBlockEntity mouth = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, at);
            mouth.setData(new WormholeData(pair, 0));
        }
        h.setBlock(FROM, SinguloBlocks.WORMHOLE_PORT.get());
        h.setBlock(TO, SinguloBlocks.WORMHOLE_PORT.get());
        h.setBlock(SINK, Blocks.CHEST);
        h.runAtTickTime(5, () -> {
            var chest = new PowerChest(h.absolutePos(SINK));
            h.getLevel().setBlockEntity(chest);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(h.getLevel(), chest.getBlockPos());
            beforeQuery.run();
            WormholePortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, FROM);
            h.assertTrue(port.items().getSlots() == slots, "接続先のチェストが見えない");
            run.accept(port);
            h.succeed();
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void remoteChannelChangesWithoutWaitingForNextTick(GameTestHelper h) {
        link(h, port -> {
            WormholePortBlockEntity remote = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, TO);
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

    @GameTest(setupTicks = 20, template = "empty")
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

    @GameTest(setupTicks = 20, template = "empty")
    public static void detachedPortCannotKeepUsingItsOldRoute(GameTestHelper h) {
        link(h, port -> {
            h.setBlock(FROM, Blocks.AIR);
            h.assertTrue(!port.active() && !port.connected() && port.items().getSlots() == 0, "手前のポート撤去後も旧接続が残った");
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void wormholeAbortsRemovedDestinationsDuringTransfer(GameTestHelper h) {
        var first = new PowerChest(h.absolutePos(TO.above()));
        first.input = new EnergyStorage(40) {
            @Override
            public int receiveEnergy(int amount, boolean simulate) {
                int accepted = super.receiveEnergy(amount, simulate);
                if (!simulate && accepted > 0) h.setBlock(SINK, Blocks.AIR);
                return accepted;
            }
        };
        link(h, 54, () -> {
            h.setBlock(TO.above(), Blocks.CHEST);
            h.getLevel().setBlockEntity(first);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(h.getLevel(), first.getBlockPos());
        }, port -> {
            PowerChest removed = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, SINK);
            h.assertTrue(port.energy().receiveEnergy(100, true) == 100, "2台分の見積もりができない");
            int sent = port.energy().receiveEnergy(100, false);
            h.assertTrue(sent == 40 && first.input.getEnergyStored() == 40 && removed.input.getEnergyStored() == 0,
                    "1台目の受け入れ中に撤去した2台目にも送った " + sent);
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void remoteMouthRemovalDetachesPort(GameTestHelper h) {
        link(h, port -> {
            h.setBlock(B, Blocks.AIR);
            h.assertTrue(!port.active() && !port.connected() && port.items().getSlots() == 0, "向こう側の口を撤去しても接続が残った");
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void wormholePortsShareQueriesUntilCapabilityInvalidation(GameTestHelper h) {
        h.setBlock(A.above(), SinguloBlocks.WORMHOLE_PORT.get());
        link(h, port -> {
            PowerChest chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, SINK);
            var level = h.getLevel();
            WormholePortBlockEntity another = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, A.above());
            for (int i = 0; i < 10; i++) {
                h.assertTrue(port.energy().canReceive() && another.energy().canReceive(), "同じ番号の口で別の接続先が見えた");
            }
            h.assertTrue(chest.queries == 1, "同じ口・同じ番号から接続先の電力を繰り返し取得した " + chest.queries);
            var old = chest.input;
            chest.input = new EnergyStorage(1000);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, chest.getBlockPos());
            h.assertTrue(port.energy().receiveEnergy(40, false) == 40 && another.energy().receiveEnergy(60, false) == 60
                    && chest.queries == 2 && old.getEnergyStored() == 0 && chest.input.getEnergyStored() == 100,
                    "電力の口の変更を同じ番号のポートに反映できない");
        });
    }
}
