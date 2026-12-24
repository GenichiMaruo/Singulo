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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class CableSafetyGameTests {
    private static final BlockPos AT = new BlockPos(2, 2, 3);
    private static final class Sink extends ChestBlockEntity {
        int retry, callbacks;
        final IEnergyStorage energy;

        Sink(BlockPos pos, IEnergyStorage input, boolean duringSimulation) {
            super(pos, Blocks.CHEST.defaultBlockState());
            energy = new EnergyStorage(10_000_000) {
                @Override
                public int receiveEnergy(int amount, boolean simulate) {
                    if (simulate == duringSimulation && callbacks++ == 0) retry = input.receiveEnergy(1_000_000, simulate);
                    return super.receiveEnergy(amount, simulate);
                }
            };
        }
    }

    @SubscribeEvent
    public static void registerSink(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BlockEntityType.CHEST,
                (chest, side) -> chest instanceof Sink sink ? sink.energy : null);
    }

    private static void cycle(GameTestHelper h, boolean simulate) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        var input = level.getCapability(Capabilities.EnergyStorage.BLOCK, h.absolutePos(AT), Direction.WEST);
        h.setBlock(AT.east(), Blocks.CHEST);
        var receiver = new Sink(h.absolutePos(AT.east()), input, simulate);
        level.setBlockEntity(receiver);
        level.invalidateCapabilities(receiver.getBlockPos());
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

    @GameTest(template = "empty")
    public static void cableReceiverCannotReenterTheSameBudget(GameTestHelper h) { cycle(h, false); }

    @GameTest(template = "empty")
    public static void cableSimulationRejectsRecursiveQueries(GameTestHelper h) { cycle(h, true); }

    @GameTest(template = "empty")
    public static void repeatedQuotesStartWithOnlyActualPayments(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(AT, SinguloBlocks.SUPERCONDUCTING_CABLE.get());
        h.setBlock(AT.east(), SinguloBlocks.SMES_MODULE.get().defaultBlockState()
                .setValue(io.github.genichimaruo.singulo.machine.AbstractMachineBlock.FACING, Direction.EAST));
        io.github.genichimaruo.singulo.machine.SmesCellBlockEntity target = h.getBlockEntity(AT.east());
        var pos = h.absolutePos(AT);
        var west = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.WEST);
        var north = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.NORTH);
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
}
