package io.github.genichimaruo.singulo.cable;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import io.github.genichimaruo.singulo.compat.Capabilities;
import io.github.genichimaruo.singulo.compat.RegisterCapabilitiesEvent;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CableSafetyGameTests {
    private static final BlockPos AT = new BlockPos(2, 2, 3);
    private static final class Sink extends ChestBlockEntity {
        int retry, callbacks;
        Runnable change = () -> {};
        Runnable onQuery;
        final IEnergyStorage energy;

        Sink(BlockPos pos, IEnergyStorage storage) {
            super(pos, Blocks.CHEST.defaultBlockState());
            energy = storage;
        }

        Sink(BlockPos pos, IEnergyStorage input, boolean duringSimulation) {
            super(pos, Blocks.CHEST.defaultBlockState());
            energy = new EnergyStorage(10_000_000) {
                @Override
                public int receiveEnergy(int amount, boolean simulate) {
                    if (simulate == duringSimulation && callbacks++ == 0) {
                        change.run();
                        retry = input.receiveEnergy(1_000_000, simulate);
                    }
                    return super.receiveEnergy(amount, simulate);
                }
            };
        }
    }

    static {
        registerSink(new RegisterCapabilitiesEvent());
    }

    private static void registerSink(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BlockEntityType.CHEST,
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
        var input = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, at, Direction.WEST);
        h.setBlock(AT.east(), Blocks.CHEST);
        var old = new Sink(at.east(), new EnergyStorage(1_000_000, 1_000_000, 0));
        var next = new Sink(at.east(), new EnergyStorage(1_000_000, 1_000_000, 0));
        level.setBlockEntity(old);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, at.east());
        old.onQuery = () -> {
            old.onQuery = null;
            level.setBlockEntity(next);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, at.east());
        };
        int paid = input.receiveEnergy(400_000, false);
        h.assertTrue(old.isRemoved(), "照会中に受電先を交換できなかった");
        h.assertTrue(paid == 0 && old.energy.getEnergyStored() == 0 && next.energy.getEnergyStored() == 0,
                "照会中に外れた相手に導線が送電した 支払=" + paid + " 旧=" + old.energy.getEnergyStored()
                        + " 新=" + next.energy.getEnergyStored());
        h.assertTrue(input.receiveEnergy(1_000_000, false) == 1_000_000 && next.energy.getEnergyStored() == 1_000_000
                        && old.energy.getEnergyStored() == 0 && input.receiveEnergy(1, false) == 0,
                "交換後の送電先か同じ tick の送電枠が正しくない");
        h.succeed();
    }

    private static void cycle(GameTestHelper h, boolean simulate) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var input = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.east(), Blocks.CHEST);
        var receiver = new Sink(h.absolutePos(AT.east()), input, simulate);
        level.setBlockEntity(receiver);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, receiver.getBlockPos());
        int paid = input.receiveEnergy(1_000_000, simulate);
        h.assertTrue(paid == 1_000_000 && receiver.callbacks > 0 && receiver.retry == 0,
                "処理中の導線に折り返した電力を受け付けた " + paid + "+" + receiver.retry);
        h.assertTrue(receiver.energy.getEnergyStored() == (simulate ? 0 : paid), "導線の上限を超えて電力が届いた");
        if (simulate) {
            h.assertTrue(input.receiveEnergy(paid, false) == paid, "見積もりで導線の枠が減った");
        }
        h.assertTrue(input.receiveEnergy(1, false) == 0, "同じ tick の導線の上限を超えた");
        h.startSequence().thenExecuteAfter(1, () -> {
            h.assertTrue(input.receiveEnergy(1, false) == 1 && receiver.energy.getEnergyStored() == paid + 1,
                    "次の tick まで導線がふさがった");
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cableReceiverCannotReenterTheSameBudget(GameTestHelper h) { cycle(h, false); }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cableSimulationRejectsRecursiveQueries(GameTestHelper h) { cycle(h, true); }

    @GameTest(setupTicks = 20, template = "empty")
    public static void rebuildingCableDuringReceiptDoesNotReopenTheRoute(GameTestHelper h) {
        var level = h.getLevel();
        var wire = SinguloBlocks.SUPERCONDUCTING_CABLE.get();
        h.setBlock(AT, wire);
        var input = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.east(), Blocks.CHEST);
        var receiver = new Sink(h.absolutePos(AT.east()), input, false);
        level.setBlockEntity(receiver);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, receiver.getBlockPos());
        receiver.change = () -> h.setBlock(AT.north(), wire);
        int paid = input.receiveEnergy(400_000, false);
        h.assertTrue(paid == 400_000 && receiver.callbacks > 0 && receiver.retry == 0
                && receiver.energy.getEnergyStored() == paid, "送電先が導線を足すと処理中の経路を再使用できた");
        h.assertTrue(input.receiveEnergy(1_000_000, false) == 600_000, "受け渡し中の再接続で送電済みの量を失った");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cableRejectsReceiverReplacedDuringQuote(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var input = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.east(), Blocks.CHEST);
        var receiver = new Sink(h.absolutePos(AT.east()), input, true);
        var next = new Sink(receiver.getBlockPos(), input, false);
        level.setBlockEntity(receiver);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, receiver.getBlockPos());
        receiver.change = () -> {
            level.setBlockEntity(next);
            io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, next.getBlockPos());
        };
        int paid = input.receiveEnergy(400_000, false);
        h.assertTrue(receiver.isRemoved() && paid == 0 && receiver.energy.getEnergyStored() == 0
                && next.energy.getEnergyStored() == 0, "見積もり中に入れ替わった相手に送電した " + paid);
        h.assertTrue(input.receiveEnergy(1_000_000, false) == 1_000_000 && next.energy.getEnergyStored() == 1_000_000
                && input.receiveEnergy(1, false) == 0, "送電の取り消しで同じ tick の送電枠が変わった");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cableSkipsSupplierReplacedDuringQuote(GameTestHelper h) {
        replaceDuringPull(h, true);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cableRetainsPowerWhenPullReplacesReceiver(GameTestHelper h) {
        replaceDuringPull(h, false);
    }

    private static void replaceDuringPull(GameTestHelper h, boolean replaceSupplier) {
        var level = h.getLevel();
        var junction = AT.east();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        h.setBlock(junction, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var input = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(AT), Direction.WEST);
        h.setBlock(junction.north(), Blocks.CHEST);
        h.setBlock(junction.east(), Blocks.CHEST);
        var near = h.absolutePos(junction.north());
        var receiver = new Sink(h.absolutePos(junction.east()), new EnergyStorage(10_000, 10_000, 0));
        var next = new Sink(replaceSupplier ? near : receiver.getBlockPos(), new EnergyStorage(10_000, 10_000, 0));
        var supplier = new Sink(near, new EnergyStorage(4_000, 0, 4_000, 4_000) {
            @Override
            public int extractEnergy(int amount, boolean simulate) {
                if (simulate == replaceSupplier && level.getBlockEntity(next.getBlockPos()) != next) {
                    level.setBlockEntity(next);
                    io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, next.getBlockPos());
                }
                return super.extractEnergy(amount, simulate);
            }
        });
        level.setBlockEntity(receiver);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, receiver.getBlockPos());
        level.setBlockEntity(supplier);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, near);
        int paid = input.receiveEnergy(1, false);
        if (replaceSupplier) {
            h.assertTrue(supplier.isRemoved() && supplier.energy.getEnergyStored() == 4_000
                    && paid == 1 && receiver.energy.getEnergyStored() == 1,
                    "見積もり中に外れた供給元から引き出した " + supplier.energy.getEnergyStored());
            h.succeed();
            return;
        }
        var inlet = (CableBlockEntity) h.getBlockEntity(junction);
        h.assertTrue(receiver.isRemoved() && supplier.energy.getEnergyStored() == 0 && paid == 0
                && receiver.energy.getEnergyStored() == 0 && next.energy.getEnergyStored() == 0 && inlet.pullPending(),
                "引き出す間に外れた受け手への送電を保留しなかった " + receiver.energy.getEnergyStored());
        h.startSequence().thenExecuteAfter(1, () -> {
            h.assertTrue(!inlet.pullPending() && next.energy.getEnergyStored() == 4_000,
                    "保留分が新しい受け手に過不足なく届かなかった");
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cableStopsWhenAQuoteBreaksTheRoute(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        h.setBlock(AT.east(), SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var input = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.east(2), Blocks.CHEST);
        var receiver = new Sink(h.absolutePos(AT.east(2)), input, true);
        level.setBlockEntity(receiver);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, receiver.getBlockPos());
        receiver.change = () -> h.setBlock(AT.east(), Blocks.AIR);
        int paid = input.receiveEnergy(500_000, false);
        h.assertTrue(receiver.callbacks > 0 && paid == 0 && receiver.energy.getEnergyStored() == 0,
                "空きの見積もり中に導線が切れた後も送電した");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void rebuiltCablePreservesUsageOfEachSurvivingWire(GameTestHelper h) {
        var level = h.getLevel();
        var start = new BlockPos(1, 2, 3);
        var wire = SinguloBlocks.SUPERCONDUCTING_CABLE.get();
        for (int i = 0; i < 5; i++) h.setBlock(start.east(i), wire);
        var cell = SinguloBlocks.SMES_MODULE.get().defaultBlockState()
                .setValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.FACING, Direction.SOUTH);
        h.setBlock(start.east(5), cell);
        var input = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(start), Direction.WEST);
        h.assertTrue(input.receiveEnergy(400_000, false) == 400_000, "初期の送電が通らない");
        var branch = start.east(2).north();
        h.setBlock(branch, wire);
        var second = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(branch), Direction.NORTH);
        h.assertTrue(second.receiveEnergy(1_000_000, true) == 600_000 && second.receiveEnergy(1_000_000, false) == 600_000,
                "分岐を足したら共有区間の残量が変わった");
        h.setBlock(branch, Blocks.AIR);
        h.setBlock(start.east(5), Blocks.AIR);
        h.setBlock(start.west(), cell);
        var left = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(start.east()), Direction.NORTH);
        var right = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(start.east(3)), Direction.NORTH);
        h.assertTrue(right.receiveEnergy(1, true) == 0 && left.receiveEnergy(1_000_000, false) == 600_000,
                "分岐を消したら使用量の違う区間が混ざった");
        h.runAfterDelay(1, () -> {
            h.assertTrue(right.receiveEnergy(1_000_000, false) == 1_000_000, "再接続した導線の上限が翌 tick に戻らない");
            h.succeed();
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cableQuotesSkipOnlyReceiversBeyondTheRemainingOffer(GameTestHelper h) {
        var level = h.getLevel();
        var wire = SinguloBlocks.SUPERCONDUCTING_CABLE.get();
        h.setBlock(AT, wire);
        h.setBlock(AT.south(), wire);
        h.setBlock(AT.east(), SinguloBlocks.SMES_MODULE.get().defaultBlockState()
                .setValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.FACING, Direction.EAST));
        io.github.genichimaruo.singulo.machine.SmesCellBlockEntity first = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.east());
        var energy = first.energy();
        energy.setEnergy(energy.getMaxEnergyStored() - 500);
        var input = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.south(2), Blocks.CHEST);
        var second = new Sink(h.absolutePos(AT.south(2)), input, true);
        level.setBlockEntity(second);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, second.getBlockPos());
        h.assertTrue(input.receiveEnergy(100, false) == 100, "初回の送電に失敗した");
        second.callbacks = 0;
        for (int i = 0; i < 3; i++) {
            h.assertTrue(input.receiveEnergy(400, true) == 400 && second.callbacks == 0,
                    "手前の残り容量に収まる見積もりで次の受け手を呼び出した");
        }
        h.assertTrue(input.receiveEnergy(401, true) == 401 && second.callbacks > 0
                && energy.getEnergyStored() == energy.getMaxEnergyStored() - 400
                && second.energy.getEnergyStored() == 0, "端数の見積もりで別の受け手を見落とすか、実際に送電した");
        h.assertTrue(input.receiveEnergy(401, false) == 401 && second.energy.getEnergyStored() == 1
                && energy.getEnergyStored() == energy.getMaxEnergyStored(), "見積もりと実際の振り分けが異なる");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void repeatedQuotesStartWithOnlyActualPayments(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        h.setBlock(AT.east(), SinguloBlocks.SMES_MODULE.get().defaultBlockState()
                .setValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.FACING, Direction.EAST));
        io.github.genichimaruo.singulo.machine.SmesCellBlockEntity target = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT.east());
        var pos = h.absolutePos(AT);
        var west = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, pos, Direction.WEST);
        var north = io.github.genichimaruo.singulo.compat.Capabilities.get(level, Capabilities.EnergyStorage.BLOCK, pos, Direction.NORTH);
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

    @GameTest(setupTicks = 20, template = "empty")
    public static void cableTopologySkipsPendingChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 96_000, p -> {
            EnergyNetwork.build(level, p);
            h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "導線の探索がチャンクの生成を待った");
        });
        h.succeed();
    }
}
