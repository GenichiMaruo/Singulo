package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.energy.EnergyResourceView;
import io.github.genichimaruo.singulo.energy.LongEnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import java.util.HashMap;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.gravity.GravityReceiverBlockEntity;
import io.github.genichimaruo.singulo.gravity.ImpactGeneratorBlockEntity;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.CreativeEnergyBlockEntity;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.Map;
import java.util.function.LongSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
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
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

/** 他の装置が受電処理の途中で同じ送り手から引き出しても、電力を二重に使わない。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = Singulo.MODID)
public final class EnergyDeliveryGameTests {
    private static final BlockPos AT = new BlockPos(2, 1, 2);
    /** 充電する品は写しを経由するので、実物ではなく名前で見分ける。 */
    private static final Map<String, Load> batteries = new HashMap<>();

    /** 受電のたびに、同じ取引の中で送り手からも引き出す。 */
    private static final class Load extends SnapshotJournal<int[]> implements LongEnergyHandler {
        private final EnergyHandler source;
        int stored, nested, queries;
        Runnable action, onQuery, disconnect;
        int calls, disconnectAt;

        private void checkConnection() {
            if (++calls == disconnectAt) disconnect.run();
        }

        Load(EnergyHandler source) { this.source = source; }

        @Override protected int[] createSnapshot() { return new int[]{stored, nested}; }
        @Override protected void revertToSnapshot(int[] saved) { stored = saved[0]; nested = saved[1]; }
        /** ブロックの変更は巻き戻せないので、受電が確定してから行う。 */
        @Override protected void onRootCommit(int[] before) { if (action != null) action.run(); }

        @Override public long insertLong(long amount, TransactionContext tx) {
            checkConnection();
            updateSnapshots(tx);
            if (source != null) nested += source.extract((int) Math.min(Integer.MAX_VALUE, amount), tx);
            int accepted = (int) Math.min(amount, 40 - stored);
            stored += accepted;
            return accepted;
        }
        @Override public long extractLong(long amount, TransactionContext tx) { return 0; }
        @Override public long getAmountAsLong() { return stored; }
        @Override public long getCapacityAsLong() { return 40; }
        @Override public boolean canReceive() { return true; }
        @Override public boolean canExtract() { return false; }

        void check(GameTestHelper h) {
            var rest = EnergyResourceView.of(source);
            int left = rest.getEnergyStored();
            h.assertTrue(stored == 40 && stored + nested + left == 100,
                    "受電=" + stored + " 再入時の取出=" + nested + " 残量=" + left);
            h.assertTrue(rest.extractEnergy(100, true) == left && rest.extractEnergy(100, false) == left,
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
        event.registerBlockEntity(Capabilities.Energy.BLOCK, BlockEntityType.CHEST,
                (chest, face) -> {
                    if (!(chest instanceof LoadChest test)) return null;
                    test.load.queries++;
                    if (test.load.onQuery != null) test.load.onQuery.run();
                    return test.load;
                });
        event.registerItem(Capabilities.Energy.ITEM, (stack, access) -> batteries.get(stack.getHoverName().getString()), Items.PRISMARINE_CRYSTALS);
    }

    private static Load neighbor(GameTestHelper h, EnergyHandler source) {
        return install(h, AT.east(), new Load(source));
    }

    private static Load install(GameTestHelper h, BlockPos at, Load load) {
        h.setBlock(at, Blocks.CHEST);
        var pos = h.absolutePos(at);
        h.getLevel().setBlockEntity(new LoadChest(pos, load));
        h.getLevel().invalidateCapabilities(pos);
        return load;
    }

    private static Load battery(GameTestHelper h, EnergyHandler source, ItemStackHandler slots) {
        var stack = new ItemStack(Items.PRISMARINE_CRYSTALS);
        var load = new Load(source);
        String name = java.util.UUID.randomUUID().toString();
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
        batteries.put(name, load);
        TestScope.of(h).defer(() -> batteries.remove(name));
        slots.setStackInSlot(0, stack);
        return load;
    }

    /** 受電先の照会、見積もり、実際の挿入のいずれかで相手が外れる。再入の影響は除く。 */
    private static void disconnectReceiver(GameTestHelper h, BlockPos at, int when, Runnable send, LongSupplier stored) {
        var old = install(h, at, new Load(null));
        Runnable remove = () -> h.setBlock(at, Blocks.STONE);
        if (when == 0) old.onQuery = remove;
        else {
            old.disconnectAt = when;
            old.disconnect = remove;
        }
        send.run();
        h.assertTrue(h.getLevel().getBlockState(h.absolutePos(at)).is(Blocks.STONE), "検査中に受電先が外れなかった");
        long left = stored == null ? 0 : stored.getAsLong();
        h.assertTrue(old.getEnergyStored() == 0 && (stored == null || left == 100) && old.calls == when,
                "撤去済みの受電先に送電した 受電=" + old.getEnergyStored() + " 残量=" + left + " 呼出=" + old.calls);
        var next = install(h, at, new Load(null));
        send.run();
        h.assertTrue(next.getEnergyStored() == 40 && old.getEnergyStored() == 0 && (stored == null || stored.getAsLong() == 60),
                "交換後の受電先に40 FEだけ送れなかった 受電=" + next.getEnergyStored());
        h.succeed();
    }

    private static void generatorWithLostReceiver(GameTestHelper h, int when) {
        h.setBlock(AT, SinguloBlocks.THERMOELECTRIC_GENERATOR.get());
        ThermoelectricGeneratorBlockEntity generator = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var energy = generator.energy();
        energy.setEnergy(100);
        disconnectReceiver(h, AT.east(), when,
                () -> energy.pushToNeighbors(h.getLevel(), generator.getBlockPos(), energy.exportLimit()), energy::getEnergyStored);
    }

    @GameTest(template = "empty")
    public static void generatorChecksReceiverAfterLookup(GameTestHelper h) {
        generatorWithLostReceiver(h, 0);
    }

    @GameTest(template = "empty")
    public static void generatorRejectsDetachedReceiver(GameTestHelper h) {
        generatorWithLostReceiver(h, 1);
    }

    @GameTest(template = "empty")
    public static void smesRejectsDetachedReceiver(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.SMES_CELL.get().defaultBlockState().setValue(AbstractMachineBlock.FACING, Direction.EAST));
        SmesCellBlockEntity cell = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        cell.energy().setEnergy(100);
        disconnectReceiver(h, AT.east(), 1,
                () -> SmesCellBlockEntity.serverTick(h.getLevel(), cell.getBlockPos(), cell.getBlockState(), cell),
                cell.energy()::getEnergyStored);
    }

    @GameTest(template = "empty")
    public static void smesDropsReceiverReplacedDuringLookup(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.SMES_CELL.get().defaultBlockState().setValue(AbstractMachineBlock.FACING, Direction.EAST));
        SmesCellBlockEntity cell = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        cell.energy().setEnergy(100);
        var old = install(h, AT.east(), new Load(null));
        var next = new Load(null);
        old.onQuery = () -> {
            old.onQuery = null;
            install(h, AT.east(), next);
        };
        for (int i = 0; i < 2; i++) {
            SmesCellBlockEntity.serverTick(h.getLevel(), cell.getBlockPos(), cell.getBlockState(), cell);
            int received = i == 0 ? 0 : 40;
            h.assertTrue(old.getEnergyStored() == 0 && next.getEnergyStored() == received
                            && cell.energy().getEnergyStored() == 100 - received,
                    "照会中に交換した受電先が残った 回=" + (i + 1) + " 旧=" + old.getEnergyStored()
                            + " 新=" + next.getEnergyStored() + " 残量=" + cell.energy().getEnergyStored());
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void smesChecksSourceAfterLookup(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.SMES_CELL.get().defaultBlockState().setValue(AbstractMachineBlock.FACING, Direction.EAST));
        SmesCellBlockEntity cell = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        cell.energy().setEnergy(100);
        var load = install(h, AT.east(), new Load(null));
        load.onQuery = () -> h.setBlock(AT, Blocks.STONE);
        SmesCellBlockEntity.serverTick(h.getLevel(), cell.getBlockPos(), cell.getBlockState(), cell);
        h.assertTrue(cell.isRemoved() && load.getEnergyStored() == 0 && cell.energy().getEnergyStored() == 100,
                "照会中に撤去したSMESから送電した 受電=" + load.getEnergyStored() + " 残量=" + cell.energy().getEnergyStored());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void creativeSourceRejectsDetachedReceiver(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
        CreativeEnergyBlockEntity source = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        disconnectReceiver(h, AT.east(), 2,
                () -> CreativeEnergyBlockEntity.serverTick(h.getLevel(), source.getBlockPos(), source.getBlockState(), source), null);
    }

    private static void accumulatorWithLostReceiver(GameTestHelper h, boolean viaPort, int when) {
        var at = new BlockPos(15, 1, 16);
        TestBuild.build(h, Blueprints.Kind.PASTA_ACCUMULATOR, at, Direction.NORTH, 7);
        CosmicChamberBlockEntity chamber = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        h.assertTrue(chamber.energyFor(null).receiveEnergy(100, false) == 100, "蓄電できない");
        if (viaPort) {
            MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at.east());
            port.link(chamber.getBlockPos());
            disconnectReceiver(h, at.east().south(), when,
                    () -> MultiblockPortBlockEntity.serverTick(h.getLevel(), port.getBlockPos(), port.getBlockState(), port),
                    chamber::stored);
        } else {
            disconnectReceiver(h, at.south(), when,
                    () -> CosmicChamberBlockEntity.serverTick(h.getLevel(), chamber.getBlockPos(), chamber.getBlockState(), chamber),
                    chamber::stored);
        }
    }

    @GameTest(template = "forge")
    public static void accumulatorFrontRejectsDetachedReceiver(GameTestHelper h) {
        accumulatorWithLostReceiver(h, false, 2);
    }

    @GameTest(template = "forge")
    public static void accumulatorPortRejectsDetachedReceiver(GameTestHelper h) {
        accumulatorWithLostReceiver(h, true, 2);
    }

    @GameTest(template = "forge")
    public static void accumulatorChecksReceiverAfterProbe(GameTestHelper h) {
        accumulatorWithLostReceiver(h, false, 1);
    }

    @GameTest(template = "empty")
    public static void generatorChecksItsSourceAgainAfterLookingUpTheReceiver(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.THERMOELECTRIC_GENERATOR.get());
        ThermoelectricGeneratorBlockEntity generator = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var energy = generator.energy();
        energy.setEnergy(100);
        var load = neighbor(h, energy);
        load.onQuery = () -> h.setBlock(AT, Blocks.STONE);
        energy.pushToNeighbors(h.getLevel(), generator.getBlockPos(), energy.exportLimit());
        h.assertTrue(generator.isRemoved() && load.getEnergyStored() == 0 && energy.getEnergyStored() == 100,
                "受電先の確認中に撤去した発電機から電力を取り出した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void generatorStopsAtTheFirstReceiverThatRemovesIt(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.THERMOELECTRIC_GENERATOR.get());
        ThermoelectricGeneratorBlockEntity generator = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var energy = generator.energy();
        energy.setEnergy(100);
        var last = neighbor(h, energy);
        var first = new Load(energy);
        var target = h.absolutePos(AT.above());
        h.setBlock(AT.above(), Blocks.CHEST);
        h.getLevel().setBlockEntity(new LoadChest(target, first));
        h.getLevel().invalidateCapabilities(target);
        first.action = () -> h.setBlock(AT, Blocks.STONE);
        energy.pushToNeighbors(h.getLevel(), generator.getBlockPos(), energy.exportLimit());
        h.assertTrue(generator.isRemoved() && first.getEnergyStored() == 40 && last.getEnergyStored() == 0
                        && energy.getEnergyStored() == 60 && !energy.canExtract() && energy.extractEnergy(60, false) == 0,
                "発電機を撤去した後も送電した 先=" + first.getEnergyStored() + " 次=" + last.getEnergyStored()
                        + " 残=" + energy.getEnergyStored());
        h.succeed();
    }

    private static void updateDuringExport(GameTestHelper h, boolean replace) {
        var state = SinguloBlocks.THERMOELECTRIC_GENERATOR.get().defaultBlockState().setValue(AbstractMachineBlock.LIT, true);
        h.setBlock(AT, state);
        ThermoelectricGeneratorBlockEntity generator = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        generator.energy().setEnergy(100);
        var load = neighbor(h, generator.energy());
        var changed = replace ? Blocks.STONE.defaultBlockState() : state.setValue(AbstractMachineBlock.FACING, Direction.WEST);
        load.action = () -> h.setBlock(AT, changed);
        ThermoelectricGeneratorBlockEntity.serverTick(h.getLevel(), generator.getBlockPos(), state, generator);
        h.assertTrue(load.getEnergyStored() == 40, "送電が起きなかった");
        var expected = replace ? changed : changed.setValue(AbstractMachineBlock.LIT, false);
        h.assertTrue(h.getBlockState(AT) == expected, "消灯時に送電中の変更を上書きした " + h.getBlockState(AT));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void generatorHonorsRemovalDuringExport(GameTestHelper h) {
        updateDuringExport(h, true);
    }

    @GameTest(template = "empty")
    public static void generatorHonorsRotationDuringExport(GameTestHelper h) {
        updateDuringExport(h, false);
    }

    @GameTest(template = "empty")
    public static void generatorReservesOutgoingFE(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.THERMOELECTRIC_GENERATOR.get());
        ThermoelectricGeneratorBlockEntity generator = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var energy = generator.energy();
        energy.setEnergy(100);
        var load = neighbor(h, energy);
        energy.pushToNeighbors(h.getLevel(), generator.getBlockPos(), energy.exportLimit());
        load.check(h);
    }

    @GameTest(template = "empty")
    public static void impactPanelReservesOutgoingFE(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.IMPACT_GENERATOR.get());
        ImpactGeneratorBlockEntity panel = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        panel.absorb(1);
        panel.output().extractEnergy(panel.output().getEnergyStored() - 100, false);
        var load = neighbor(h, panel.output());
        GravityReceiverBlockEntity.serverTick(h.getLevel(), panel.getBlockPos(), panel.getBlockState(), panel);
        load.check(h);
    }

    /** 発電量の設定を上げるとたまる量も増える。見せる容量はたまった量を下回らない（あとで設定を下げても）。 */
    @GameTest(template = "empty")
    public static void impactPanelCapacityCoversItsCharge(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.IMPACT_GENERATOR.get());
        ImpactGeneratorBlockEntity panel = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        int old = ServerConfig.IMPACT_ENERGY_PER_BLOCK.get();
        try {
            ServerConfig.IMPACT_ENERGY_PER_BLOCK.set(old * 10);
            panel.absorb(4000);
            long amount = panel.output().getAmountAsLong(), capacity = panel.output().getCapacityAsLong();
            h.assertTrue(amount > ImpactGeneratorBlockEntity.CAPACITY && capacity == amount, "ためた量 " + amount + "、見せる容量 " + capacity);
            ServerConfig.IMPACT_ENERGY_PER_BLOCK.set(old);
            h.assertTrue(panel.output().getCapacityAsLong() == amount, "設定を下げると、容量がたまった量を下回る: " + panel.output().getCapacityAsLong());
        } finally {
            ServerConfig.IMPACT_ENERGY_PER_BLOCK.set(old);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void smesReservesOutgoingFE(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.SMES_CELL.get().defaultBlockState().setValue(AbstractMachineBlock.FACING, Direction.EAST));
        SmesCellBlockEntity cell = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        cell.energy().setEnergy(100);
        var load = neighbor(h, cell.energyFor(Direction.EAST));
        SmesCellBlockEntity.serverTick(h.getLevel(), cell.getBlockPos(), cell.getBlockState(), cell);
        load.check(h);
    }

    @GameTest(template = "empty")
    public static void smesReusesItsFrontUntilTheTargetOrDirectionChanges(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.SMES_CELL.get().defaultBlockState().setValue(AbstractMachineBlock.FACING, Direction.EAST));
        SmesCellBlockEntity cell = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        cell.energy().setEnergy(200);
        var level = h.getLevel();
        var pos = cell.getBlockPos();
        var first = neighbor(h, cell.energy());
        first.queries = 0;
        for (int i = 0; i < 32; i++) SmesCellBlockEntity.serverTick(level, pos, cell.getBlockState(), cell);
        h.assertTrue(first.queries == 1 && first.getEnergyStored() == 40, "同じ送電先を繰り返し取得した " + first.queries);
        var next = neighbor(h, cell.energy());
        SmesCellBlockEntity.serverTick(level, pos, cell.getBlockState(), cell);
        h.assertTrue(next.getEnergyStored() == 40 && first.getEnergyStored() == 40, "交換した送電先に届かない");
        var turned = new Load(cell.energy());
        h.setBlock(AT.south(), Blocks.CHEST);
        level.setBlockEntity(new LoadChest(pos.south(), turned));
        level.invalidateCapabilities(pos.south());
        h.setBlock(AT, cell.getBlockState().setValue(AbstractMachineBlock.FACING, Direction.SOUTH));
        SmesCellBlockEntity.serverTick(level, pos, cell.getBlockState(), cell);
        h.assertTrue(turned.getEnergyStored() == 40 && cell.energy().getEnergyStored() == 80, "回転後も古い正面に送電した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void smesRetainedFacesTrackTheActualFront(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.SMES_MODULE.get().defaultBlockState().setValue(AbstractMachineBlock.FACING, Direction.EAST));
        SmesCellBlockEntity cell = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var east = EnergyResourceView.of(cell.energyFor(Direction.EAST));
        var west = EnergyResourceView.of(cell.energyFor(Direction.WEST));
        cell.energy().setEnergy(50);
        h.assertTrue(east.canExtract() && west.canReceive(), "回転前のポートが不正");
        h.setBlock(AT, cell.getBlockState().setValue(AbstractMachineBlock.FACING, Direction.WEST));
        h.assertTrue(!east.canExtract() && east.extractEnergy(30, false) == 0 && east.canReceive()
                && !west.canReceive() && west.receiveEnergy(10, false) == 0 && west.canExtract()
                && west.extractEnergy(15, false) == 15 && cell.energy().getEnergyStored() == 35,
                "向きを変えたあとも元の正面から取り出せる");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void smesReservesChargingFE(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.SMES_MODULE.get());
        SmesCellBlockEntity cell = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        cell.energy().setEnergy(100);
        var load = battery(h, cell.energyFor(null), cell.chargeSlots());
        SmesCellBlockEntity.serverTick(h.getLevel(), cell.getBlockPos(), cell.getBlockState(), cell);
        load.check(h);
    }

    @GameTest(template = "forge")
    public static void accumulatorPortReservesOutgoingFE(GameTestHelper h) {
        var at = new BlockPos(15, 1, 16);
        TestBuild.build(h, Blueprints.Kind.PASTA_ACCUMULATOR, at, Direction.NORTH, 7);
        CosmicChamberBlockEntity chamber = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at.east());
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
        CosmicChamberBlockEntity chamber = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        chamber.energyFor(null).receiveEnergy(100, false);
        var load = battery(h, chamber.energyFor(null), chamber.items());
        CosmicChamberBlockEntity.serverTick(h.getLevel(), chamber.getBlockPos(), chamber.getBlockState(), chamber);
        load.check(h);
    }
}
