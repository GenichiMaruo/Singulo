package io.github.genichimaruo.singulo.cable;

import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import io.github.genichimaruo.singulo.test.harness.TestEnergy;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class CableSafetyGameTests {
    private static final BlockPos AT = new BlockPos(2, 2, 3);
    private static final class Sink extends ChestBlockEntity {
        int retry, callbacks, quotes;
        /** 上限なしの問い合わせの次に来る、額を決めた受け入れの何回目で経路を変えるか。0 は問い合わせの最中。 */
        int changeAt;
        Runnable change = () -> {};
        Runnable onQuery;
        final SimpleEnergyHandler energy;

        Sink(BlockPos pos, SimpleEnergyHandler storage) {
            super(pos, Blocks.CHEST.defaultBlockState());
            energy = storage;
        }

        /** 受け入れのたびに、同じ取引の中から導線へ折り返す。 */
        Sink(BlockPos pos, EnergyHandler input) {
            super(pos, Blocks.CHEST.defaultBlockState());
            energy = new SimpleEnergyHandler(10_000_000) {
                @Override
                public int insert(int amount, TransactionContext tx) {
                    callbacks++;
                    if (amount != Integer.MAX_VALUE) quotes++;
                    if (quotes == changeAt) {
                        var once = change;
                        change = () -> {};
                        once.run();
                    }
                    retry += input.insert(1_000_000, tx);
                    return super.insert(amount, tx);
                }
            };
        }
    }

    @SubscribeEvent
    public static void registerSink(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Energy.BLOCK, BlockEntityType.CHEST,
                (chest, side) -> {
                    if (!(chest instanceof Sink sink)) return null;
                    if (sink.onQuery != null) sink.onQuery.run();
                    return sink.energy;
                });
    }

    @GameTest(template = "empty")
    public static void cableChecksReceiverAfterLookup(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var at = h.absolutePos(AT);
        var input = TestEnergy.find(level, at, Direction.WEST);
        h.setBlock(AT.east(), Blocks.CHEST);
        var old = new Sink(at.east(), new SimpleEnergyHandler(1_000_000, 1_000_000, 0, 0));
        var next = new Sink(at.east(), new SimpleEnergyHandler(1_000_000, 1_000_000, 0, 0));
        level.setBlockEntity(old);
        level.invalidateCapabilities(at.east());
        old.onQuery = () -> {
            old.onQuery = null;
            level.setBlockEntity(next);
            level.invalidateCapabilities(at.east());
        };
        int paid = input.receiveEnergy(400_000, false);
        h.assertTrue(old.isRemoved(), "照会中に受電先を交換できなかった");
        h.assertTrue(paid == 0 && old.energy.getAmountAsInt() == 0 && next.energy.getAmountAsInt() == 0,
                "照会中に外れた相手に導線が送電した 支払=" + paid + " 旧=" + old.energy.getAmountAsInt()
                        + " 新=" + next.energy.getAmountAsInt());
        h.assertTrue(input.receiveEnergy(1_000_000, false) == 1_000_000 && next.energy.getAmountAsInt() == 1_000_000
                        && old.energy.getAmountAsInt() == 0 && input.receiveEnergy(1, false) == 0,
                "交換後の送電先か同じ tick の送電枠が正しくない");
        h.succeed();
    }

    private static void cycle(GameTestHelper h, boolean simulate) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var input = TestEnergy.find(level, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.east(), Blocks.CHEST);
        var receiver = new Sink(h.absolutePos(AT.east()), level.getCapability(Capabilities.Energy.BLOCK, h.absolutePos(AT), Direction.WEST));
        level.setBlockEntity(receiver);
        level.invalidateCapabilities(receiver.getBlockPos());
        int paid = input.receiveEnergy(1_000_000, simulate);
        h.assertTrue(paid == 1_000_000 && receiver.callbacks > 0 && receiver.retry == 0,
                "処理中の導線に折り返した電力を受け付けた " + paid + "+" + receiver.retry);
        h.assertTrue(receiver.energy.getAmountAsInt() == (simulate ? 0 : paid), "導線の上限を超えて電力が届いた");
        if (simulate) {
            h.assertTrue(input.receiveEnergy(paid, false) == paid, "見積もりで導線の枠が減った");
        }
        h.assertTrue(input.receiveEnergy(1, false) == 0, "同じ tick の導線の上限を超えた");
        h.startSequence().thenExecuteAfter(1, () -> {
            h.assertTrue(input.receiveEnergy(1, false) == 1 && receiver.energy.getAmountAsInt() == paid + 1,
                    "次の tick まで導線がふさがった");
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void cableReceiverCannotReenterTheSameBudget(GameTestHelper h) { cycle(h, false); }

    @GameTest(template = "empty")
    public static void cableSimulationRejectsRecursiveQueries(GameTestHelper h) { cycle(h, true); }

    @GameTest(template = "empty")
    public static void rebuildingCableDuringReceiptDoesNotReopenTheRoute(GameTestHelper h) {
        var level = h.getLevel();
        var wire = SinguloBlocks.SUPERCONDUCTING_CABLE.get();
        h.setBlock(AT, wire);
        var input = TestEnergy.find(level, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.east(), Blocks.CHEST);
        var receiver = new Sink(h.absolutePos(AT.east()), level.getCapability(Capabilities.Energy.BLOCK, h.absolutePos(AT), Direction.WEST));
        level.setBlockEntity(receiver);
        level.invalidateCapabilities(receiver.getBlockPos());
        // 1回目は見積もり、2回目が実際の受け入れ。
        receiver.changeAt = 2;
        receiver.change = () -> h.setBlock(AT.north(), wire);
        int paid = input.receiveEnergy(400_000, false);
        h.assertTrue(paid == 400_000 && receiver.callbacks > 0 && receiver.retry == 0
                && receiver.energy.getAmountAsInt() == paid, "送電先が導線を足すと処理中の経路を再使用できた");
        h.assertTrue(input.receiveEnergy(1_000_000, false) == 600_000, "受け渡し中の再接続で送電済みの量を失った");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cableStopsWhenAQuoteBreaksTheRoute(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        h.setBlock(AT.east(), SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var input = TestEnergy.find(level, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.east(2), Blocks.CHEST);
        var receiver = new Sink(h.absolutePos(AT.east(2)), level.getCapability(Capabilities.Energy.BLOCK, h.absolutePos(AT), Direction.WEST));
        level.setBlockEntity(receiver);
        level.invalidateCapabilities(receiver.getBlockPos());
        receiver.change = () -> h.setBlock(AT.east(), Blocks.AIR);
        int paid = input.receiveEnergy(500_000, false);
        h.assertTrue(receiver.callbacks > 0 && paid == 0 && receiver.energy.getAmountAsInt() == 0,
                "空きの見積もり中に導線が切れた後も送電した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void rebuiltCablePreservesUsageOfEachSurvivingWire(GameTestHelper h) {
        var level = h.getLevel();
        var start = new BlockPos(1, 2, 3);
        var wire = SinguloBlocks.SUPERCONDUCTING_CABLE.get();
        for (int i = 0; i < 5; i++) h.setBlock(start.east(i), wire);
        var cell = SinguloBlocks.SMES_MODULE.get().defaultBlockState()
                .setValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.FACING, Direction.SOUTH);
        h.setBlock(start.east(5), cell);
        var input = TestEnergy.find(level, h.absolutePos(start), Direction.WEST);
        h.assertTrue(input.receiveEnergy(400_000, false) == 400_000, "初期の送電が通らない");
        var branch = start.east(2).north();
        h.setBlock(branch, wire);
        var second = TestEnergy.find(level, h.absolutePos(branch), Direction.NORTH);
        h.assertTrue(second.receiveEnergy(1_000_000, true) == 600_000 && second.receiveEnergy(1_000_000, false) == 600_000,
                "分岐を足したら共有区間の残量が変わった");
        h.setBlock(branch, Blocks.AIR);
        h.setBlock(start.east(5), Blocks.AIR);
        h.setBlock(start.west(), cell);
        var left = TestEnergy.find(level, h.absolutePos(start.east()), Direction.NORTH);
        var right = TestEnergy.find(level, h.absolutePos(start.east(3)), Direction.NORTH);
        h.assertTrue(right.receiveEnergy(1, true) == 0 && left.receiveEnergy(1_000_000, false) == 600_000,
                "分岐を消したら使用量の違う区間が混ざった");
        h.runAfterDelay(1, () -> {
            h.assertTrue(right.receiveEnergy(1_000_000, false) == 1_000_000, "再接続した導線の上限が翌 tick に戻らない");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void cableQuotesSkipOnlyReceiversBeyondTheRemainingOffer(GameTestHelper h) {
        var level = h.getLevel();
        var wire = SinguloBlocks.SUPERCONDUCTING_CABLE.get();
        h.setBlock(AT, wire);
        h.setBlock(AT.south(), wire);
        h.setBlock(AT.east(), SinguloBlocks.SMES_MODULE.get().defaultBlockState()
                .setValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.FACING, Direction.EAST));
        io.github.genichimaruo.singulo.machine.SmesCellBlockEntity first = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT.east());
        var energy = first.energy();
        energy.setEnergy(energy.getMaxEnergyStored() - 500);
        var input = TestEnergy.find(level, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.south(2), Blocks.CHEST);
        var second = new Sink(h.absolutePos(AT.south(2)), level.getCapability(Capabilities.Energy.BLOCK, h.absolutePos(AT), Direction.WEST));
        level.setBlockEntity(second);
        level.invalidateCapabilities(second.getBlockPos());
        h.assertTrue(input.receiveEnergy(100, false) == 100, "初回の送電に失敗した");
        second.callbacks = 0;
        // 見積もりも確定も同じ取引なので、次の受け手には空きだけを問い合わせることがある。送電はしない。
        for (int i = 0; i < 3; i++) {
            h.assertTrue(input.receiveEnergy(400, true) == 400 && second.quotes == 0,
                    "手前の残り容量に収まる見積もりで次の受け手に送電した");
        }
        h.assertTrue(input.receiveEnergy(401, true) == 401 && second.callbacks > 0
                && energy.getEnergyStored() == energy.getMaxEnergyStored() - 400
                && second.energy.getAmountAsInt() == 0, "端数の見積もりで別の受け手を見落とすか、実際に送電した");
        h.assertTrue(input.receiveEnergy(401, false) == 401 && second.energy.getAmountAsInt() == 1
                && energy.getEnergyStored() == energy.getMaxEnergyStored(), "見積もりと実際の振り分けが異なる");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void repeatedQuotesStartWithOnlyActualPayments(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        h.setBlock(AT.east(), SinguloBlocks.SMES_MODULE.get().defaultBlockState()
                .setValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.FACING, Direction.EAST));
        io.github.genichimaruo.singulo.machine.SmesCellBlockEntity target = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT.east());
        var pos = h.absolutePos(AT);
        var west = TestEnergy.find(level, pos, Direction.WEST);
        var north = TestEnergy.find(level, pos, Direction.NORTH);
        h.assertTrue(west.receiveEnergy(200_000, false) == 200_000, "最初の送電が届かない");
        for (int i = 0; i < 10; i++) {
            h.assertTrue(north.receiveEnergy(1_000_000, true) == 800_000
                    && west.receiveEnergy(500_000, true) == 500_000, "別の見積もりの予約が残った");
        }
        h.assertTrue(target.energy().getEnergyStored() == 200_000 && north.receiveEnergy(700_000, false) == 700_000
                && west.receiveEnergy(500_000, true) == 100_000, "実際の送電だけが容量を使うはず");
        h.startSequence().thenExecuteAfter(1, () -> {
            h.assertTrue(north.receiveEnergy(1_000_000, true) == 1_000_000 && west.receiveEnergy(1_000_000, false) == 1_000_000
                    && target.energy().getEnergyStored() == 1_900_000, "前の tick の使用量が残った");
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void cableTopologySkipsPendingChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 96_000, p -> {
            EnergyNetwork.build(level, p);
            h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "導線の探索がチャンクの生成を待った");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cableRejectsReceiverReplacedDuringQuote(GameTestHelper h) {
        replaceOnInsert(h, true);
    }

    @GameTest(template = "empty")
    public static void cableRollsBackWhenTheReceiverRemovesItself(GameTestHelper h) {
        replaceOnInsert(h, false);
    }

    private static void replaceOnInsert(GameTestHelper h, boolean duringQuote) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var at = h.absolutePos(AT);
        var input = TestEnergy.find(level, at, Direction.WEST);
        var cable = level.getCapability(Capabilities.Energy.BLOCK, at, Direction.WEST);
        h.setBlock(AT.east(), Blocks.CHEST);
        var old = new Sink(at.east(), cable);
        level.setBlockEntity(old);
        level.invalidateCapabilities(at.east());
        old.changeAt = duringQuote ? 0 : 2;
        old.change = () -> {
            if (duringQuote) {
                // 同じ向きのまま中身だけ替わると、導線網は組み直されない。
                level.setBlockEntity(new Sink(at.east(), cable));
                level.invalidateCapabilities(at.east());
            } else {
                h.setBlock(AT.east(), Blocks.STONE);
            }
        };
        int paid = input.receiveEnergy(400_000, false);
        h.assertTrue(old.isRemoved(), "送電中に受け手が撤去されなかった");
        h.assertTrue(paid == 0 && old.energy.getAmountAsInt() == 0, "撤去済みの受け手に送電した " + paid);
        if (duringQuote) h.assertTrue(old.callbacks == 1, "取り外した窓口を呼び直した " + old.callbacks);
        h.setBlock(AT.east(), Blocks.CHEST);
        var next = new Sink(at.east(), cable);
        level.setBlockEntity(next);
        level.invalidateCapabilities(at.east());
        h.assertTrue(input.receiveEnergy(1_000_000, false) == 1_000_000 && next.energy.getAmountAsInt() == 1_000_000
                && input.receiveEnergy(1, false) == 0, "取り消した送電で導線の容量が変わった");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cableSkipsSupplierReplacedDuringQuote(GameTestHelper h) {
        replaceDuringPull(h, true);
    }

    @GameTest(template = "empty")
    public static void cableRollsBackWhenPullReplacesReceiver(GameTestHelper h) {
        replaceDuringPull(h, false);
    }

    private static void replaceDuringPull(GameTestHelper h, boolean replaceSupplier) {
        var level = h.getLevel();
        var junction = AT.east();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        h.setBlock(junction, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var at = h.absolutePos(AT);
        var cable = level.getCapability(Capabilities.Energy.BLOCK, at, Direction.WEST);
        var input = TestEnergy.find(level, at, Direction.WEST);
        h.setBlock(junction.north(), Blocks.CHEST);
        h.setBlock(junction.east(), Blocks.CHEST);
        var near = h.absolutePos(junction.north());
        var receiver = new Sink(h.absolutePos(junction.east()), cable);
        var next = new Sink(replaceSupplier ? near : receiver.getBlockPos(), new SimpleEnergyHandler(10_000, 10_000, 0));
        var supply = new SimpleEnergyHandler(4_000, 0, 4_000, 4_000) {
            int calls;
            @Override
            public int extract(int amount, TransactionContext tx) {
                calls++;
                if ((amount == Integer.MAX_VALUE) == replaceSupplier && level.getBlockEntity(next.getBlockPos()) != next) {
                    level.setBlockEntity(next);
                    level.invalidateCapabilities(next.getBlockPos());
                }
                return super.extract(amount, tx);
            }
        };
        var supplier = new Sink(near, supply);
        level.setBlockEntity(receiver);
        level.invalidateCapabilities(receiver.getBlockPos());
        level.setBlockEntity(supplier);
        level.invalidateCapabilities(near);
        int paid = input.receiveEnergy(1, false);
        h.assertTrue(supply.getAmountAsInt() == 4_000 && next.energy.getAmountAsInt() == 0, "取り消した引き出しが戻らない");
        if (replaceSupplier) {
            h.assertTrue(supplier.isRemoved() && paid == 1 && receiver.energy.getAmountAsInt() == 1,
                    "外れた供給元を除くと正しい量が届かない");
            h.assertTrue(supply.calls == 1, "見積もり中に外れた供給元を呼び直した " + supply.calls);
        } else {
            h.assertTrue(receiver.isRemoved() && paid == 0 && receiver.energy.getAmountAsInt() == 0,
                    "引き出し中に外れた機械に送電した");
            h.assertTrue(receiver.quotes == 1, "引き出し中に外れた受け手を呼び直した " + receiver.quotes);
        }
        h.succeed();
    }
}
