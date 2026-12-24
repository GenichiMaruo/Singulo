package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.gravity.GravityReceiverBlockEntity;
import io.github.genichimaruo.singulo.gravity.ImpactGeneratorBlockEntity;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.neoforged.neoforge.items.ItemStackHandler;

/** 他の装置が受電処理の途中で同じ送り手から引き出しても、電力を二重に使わない。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class EnergyDeliveryGameTests {
    private static final BlockPos AT = new BlockPos(2, 1, 2);
    private static final Map<ItemStack, Load> batteries = new IdentityHashMap<>();

    private static final class Load extends EnergyStorage {
        private final IEnergyStorage source;
        int nested, queries;

        Load(IEnergyStorage source) {
            super(40);
            this.source = source;
        }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            if (!simulate) nested += source.extractEnergy(amount, false);
            return super.receiveEnergy(amount, simulate);
        }

        void check(GameTestHelper h) {
            h.assertTrue(queries <= 1, "同じ充電対象の能力を複数回問い合わせた");
            h.assertTrue(getEnergyStored() == 40 && nested == 0 && source.getEnergyStored() == 60,
                    "受電=" + getEnergyStored() + " 再入時の取出=" + nested + " 残量=" + source.getEnergyStored());
            h.assertTrue(source.extractEnergy(100, true) == 60 && source.extractEnergy(100, false) == 60,
                    "未受領の電力が送電終了後も取り出せない");
            h.succeed();
        }
    }

    private static final class LoadChest extends ChestBlockEntity {
        final Load load;

        LoadChest(BlockPos pos, Load load) {
            super(pos, Blocks.CHEST.defaultBlockState());
            this.load = load;
        }
    }

    @SubscribeEvent
    public static void registerLoads(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BlockEntityType.CHEST,
                (chest, face) -> chest instanceof LoadChest test ? test.load : null);
        event.registerItem(Capabilities.EnergyStorage.ITEM, (stack, ctx) -> {
            Load load = batteries.get(stack);
            if (load != null) load.queries++;
            return load;
        }, Items.PRISMARINE_CRYSTALS);
    }

    private static Load neighbor(GameTestHelper h, IEnergyStorage source) {
        var load = new Load(source);
        h.setBlock(AT.east(), Blocks.CHEST);
        var pos = h.absolutePos(AT.east());
        h.getLevel().setBlockEntity(new LoadChest(pos, load));
        h.getLevel().invalidateCapabilities(pos);
        return load;
    }

    private static Load battery(GameTestHelper h, IEnergyStorage source, ItemStackHandler slots) {
        var stack = new ItemStack(Items.PRISMARINE_CRYSTALS);
        var load = new Load(source);
        batteries.put(stack, load);
        TestScope.of(h).defer(() -> batteries.remove(stack));
        slots.setStackInSlot(0, stack);
        return load;
    }

    @GameTest(template = "empty")
    public static void generatorReservesOutgoingFE(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.THERMOELECTRIC_GENERATOR.get());
        ThermoelectricGeneratorBlockEntity generator = h.getBlockEntity(AT);
        var energy = generator.energy();
        energy.setEnergy(100);
        var load = neighbor(h, energy);
        energy.pushToNeighbors(h.getLevel(), generator.getBlockPos(), energy.exportLimit());
        load.check(h);
    }

    @GameTest(template = "empty")
    public static void impactPanelReservesOutgoingFE(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.IMPACT_GENERATOR.get());
        ImpactGeneratorBlockEntity panel = h.getBlockEntity(AT);
        panel.absorb(1);
        panel.output().extractEnergy(panel.output().getEnergyStored() - 100, false);
        var load = neighbor(h, panel.output());
        GravityReceiverBlockEntity.serverTick(h.getLevel(), panel.getBlockPos(), panel.getBlockState(), panel);
        load.check(h);
    }

    @GameTest(template = "empty")
    public static void smesReservesOutgoingFE(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.SMES_CELL.get().defaultBlockState().setValue(AbstractMachineBlock.FACING, Direction.EAST));
        SmesCellBlockEntity cell = h.getBlockEntity(AT);
        cell.energy().setEnergy(100);
        var load = neighbor(h, cell.energyFor(Direction.EAST));
        SmesCellBlockEntity.serverTick(h.getLevel(), cell.getBlockPos(), cell.getBlockState(), cell);
        load.check(h);
    }

    @GameTest(template = "empty")
    public static void smesReservesChargingFE(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.SMES_MODULE.get());
        SmesCellBlockEntity cell = h.getBlockEntity(AT);
        cell.energy().setEnergy(100);
        var load = battery(h, cell.energyFor(null), cell.chargeSlots());
        SmesCellBlockEntity.serverTick(h.getLevel(), cell.getBlockPos(), cell.getBlockState(), cell);
        load.check(h);
    }

    @GameTest(template = "forge")
    public static void accumulatorPortReservesOutgoingFE(GameTestHelper h) {
        var at = new BlockPos(15, 1, 16);
        TestBuild.build(h, Blueprints.Kind.PASTA_ACCUMULATOR, at, Direction.NORTH, 7);
        CosmicChamberBlockEntity chamber = h.getBlockEntity(at);
        MultiblockPortBlockEntity port = h.getBlockEntity(at.east());
        port.link(chamber.getBlockPos());
        var energy = chamber.energyFor(null);
        h.assertTrue(energy.receiveEnergy(100, false) == 100, "蓄電できない");
        var load = new Load(energy);
        var sink = at.east().south();
        h.setBlock(sink, Blocks.CHEST);
        h.getLevel().setBlockEntity(new LoadChest(h.absolutePos(sink), load));
        h.getLevel().invalidateCapabilities(h.absolutePos(sink));
        MultiblockPortBlockEntity.serverTick(h.getLevel(), port.getBlockPos(), port.getBlockState(), port);
        load.check(h);
    }

    @GameTest(template = "forge")
    public static void accumulatorReservesChargingFE(GameTestHelper h) {
        var at = new BlockPos(15, 1, 16);
        TestBuild.build(h, Blueprints.Kind.PASTA_ACCUMULATOR, at, Direction.NORTH, 7);
        CosmicChamberBlockEntity chamber = h.getBlockEntity(at);
        chamber.energyFor(null).receiveEnergy(100, false);
        var load = battery(h, chamber.energyFor(null), chamber.items());
        CosmicChamberBlockEntity.serverTick(h.getLevel(), chamber.getBlockPos(), chamber.getBlockState(), chamber);
        load.check(h);
    }
}
