package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.SyncedInts;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyItem;

public final class SmesGameTests implements FabricGameTest {
    private static final BlockPos CELL = new BlockPos(3, 2, 3);
    private static final BlockPos RESTART_CELL = new BlockPos(28, -57, 24);

    static {
        // Testing an ordinary Fabric energy item without making production depend on another mod.
        EnergyStorage.ITEM.registerForItems((stack, context) -> SimpleEnergyItem.createStorage(context, 35, 35, 35),
                Items.CLOCK);
        EnergyStorage.ITEM.registerForItems((stack, context) -> SimpleEnergyItem.createStorage(context, 80_000, 80_000, 80_000),
                Items.COMPASS);
    }

    private static EnergyStorage port(GameTestHelper helper, BlockPos offset, Direction side) {
        return EnergyStorage.SIDED.find(helper.getLevel(), helper.absolutePos(offset), side);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void thermoelectricChargesSmes(GameTestHelper helper) {
        helper.setBlock(CELL, SinguloFabric.SMES_CELL);
        var generator = CELL.south();
        helper.setBlock(generator, SinguloFabric.GENERATOR);
        helper.setBlock(generator.west(), Blocks.MAGMA_BLOCK);
        helper.setBlock(generator.east(), Blocks.BLUE_ICE);
        helper.runAfterDelay(20, () -> {
            var cell = port(helper, CELL, Direction.SOUTH);
            var source = port(helper, generator, Direction.NORTH);
            long stored = cell.getAmount();
            helper.assertTrue(stored > 1_200 && stored < 1_800, "SMES must receive generated power, got " + stored);
            helper.assertTrue(source.getAmount() == 0, "Generator should push all newly generated FE");
            helper.assertTrue(cell.getCapacity() == 10_000_000, "Wrong SMES cell capacity");
            var level = helper.getLevel();
            var pos = helper.absolutePos(CELL);
            BlockEntity old = level.getBlockEntity(pos);
            CompoundTag saved = old.saveWithoutMetadata(level.registryAccess());
            BlockEntity copy = new SmesStorage(pos, level.getBlockState(pos));
            copy.loadWithComponents(saved, level.registryAccess());
            helper.assertTrue(((SmesStorage) copy).port(Direction.SOUTH).getAmount() == stored, "SMES NBT lost energy");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smesSidesAndBudgetAreTransactional(GameTestHelper helper) {
        helper.setBlock(CELL, SinguloFabric.SMES_CELL);
        var in = port(helper, CELL, Direction.SOUTH);
        var anotherIn = port(helper, CELL, Direction.WEST);
        var front = port(helper, CELL, Direction.NORTH);
        helper.assertTrue(in.supportsInsertion() && !in.supportsExtraction(), "Non-front sides must receive only");
        helper.assertTrue(!front.supportsInsertion() && front.supportsExtraction(), "Front must export only");
        try (Transaction cancelled = Transaction.openOuter()) {
            helper.assertTrue(in.insert(100_000, cancelled) == 100_000, "Could not probe shared input");
        }
        helper.assertTrue(front.getAmount() == 0, "Cancelled input changed charge");
        try (Transaction committed = Transaction.openOuter()) {
            helper.assertTrue(in.insert(60_000, committed) == 60_000, "First input was throttled");
            helper.assertTrue(anotherIn.insert(60_000, committed) == 40_000, "Sides must share the tick budget");
            helper.assertTrue(anotherIn.insert(1, committed) == 0, "Input exceeded 100,000 FE per tick");
            committed.commit();
        }
        try (Transaction cancelled = Transaction.openOuter()) {
            helper.assertTrue(front.extract(20_000, cancelled) == 20_000, "Could not probe extraction");
        }
        helper.assertTrue(front.getAmount() == 100_000, "Probe debited stored energy");
        helper.runAfterDelay(2, () -> {
            try (Transaction committed = Transaction.openOuter()) {
                helper.assertTrue(in.insert(1, committed) == 1, "Input budget did not reset on the next tick");
                helper.assertTrue(front.extract(100_001, committed) == 100_000, "Output exceeded 100,000 FE per tick");
                helper.assertTrue(front.extract(1, committed) == 0, "Could extract again in the same tick");
                committed.commit();
            }
            helper.assertTrue(front.getAmount() == 1, "Power was duplicated or lost");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smesChargesItemAndKeepsSidedSlots(GameTestHelper helper) {
        helper.setBlock(CELL, SinguloFabric.SMES_MODULE);
        var level = helper.getLevel();
        var pos = helper.absolutePos(CELL);
        var port = port(helper, CELL, Direction.SOUTH);
        helper.assertTrue(port.getCapacity() == 2_000_000_000, "Wrong SMES module capacity");
        var inventory = ItemStorage.SIDED.find(level, pos, Direction.UP);
        var clock = ItemVariant.of(new ItemStack(Items.CLOCK));
        try (Transaction committed = Transaction.openOuter()) {
            helper.assertTrue(port.insert(100_000_001, committed) == 100_000_000, "Wrong module input budget");
            helper.assertTrue(inventory.insert(ItemVariant.of(Items.STONE), 1, committed) == 0,
                    "Non-energy item must not enter the SMES");
            helper.assertTrue(inventory.insert(clock, 2, committed) == 1, "One input item only");
            helper.assertTrue(inventory.extract(clock, 1, committed) == 0, "Automation must not take the input item");
            committed.commit();
        }
        helper.runAfterDelay(2, () -> {
            BlockEntity be = level.getBlockEntity(pos);
            var storage = (SmesStorage) be;
            helper.assertTrue(storage.chargeSlots().getItem(SmesStorage.IN).isEmpty(), "Charged item remains in input");
            var output = storage.chargeSlots().getItem(SmesStorage.OUT);
            helper.assertTrue(output.is(Items.CLOCK), "Charged item missing from output");
            helper.assertTrue(output.get(EnergyStorage.ENERGY_COMPONENT) == 35, "Incorrect item charge");
            helper.assertTrue(port.getAmount() == 99_999_965, "Charging did not debit exact amount");
            var data = be.saveWithoutMetadata(level.registryAccess());
            BlockEntity restored = new SmesStorage.Module(pos, level.getBlockState(pos));
            restored.loadWithComponents(data, level.registryAccess());
            ItemStack restoredItem = ((SmesStorage) restored).chargeSlots().getItem(SmesStorage.OUT);
            helper.assertTrue(ItemStack.matches(output, restoredItem), "NBT lost charged item components or slot");
            try (Transaction committed = Transaction.openOuter()) {
                helper.assertTrue(inventory.extract(ItemVariant.of(output), 1, committed) == 1, "Automation cannot take output");
                committed.commit();
            }
            helper.assertTrue(storage.chargeSlots().getItem(SmesStorage.OUT).isEmpty(), "Automation duplicated output");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smesSharesOutputBetweenNeighborAndItem(GameTestHelper helper) {
        Block cell = SinguloFabric.SMES_CELL;
        var receiver = CELL.north();
        helper.setBlock(CELL, cell);
        helper.setBlock(receiver, cell.defaultBlockState().setValue(SmesBlock.FACING, Direction.EAST));
        var level = helper.getLevel();
        var sourcePos = helper.absolutePos(CELL);
        BlockEntity source = level.getBlockEntity(sourcePos);
        BlockEntity target = level.getBlockEntity(helper.absolutePos(receiver));
        var sourceNbt = new CompoundTag();
        sourceNbt.putInt("energy", 200_000);
        source.loadWithComponents(sourceNbt, level.registryAccess());
        var targetNbt = new CompoundTag();
        targetNbt.putInt("energy", SmesStorage.CELL_CAPACITY - 60_000);
        target.loadWithComponents(targetNbt, level.registryAccess());
        var smes = (SmesStorage) source;
        smes.chargeSlots().setItem(SmesStorage.IN, new ItemStack(Items.COMPASS));

        // A single tick: the block can take 60,000 FE and the item has space
        // for 80,000 FE, but both share the source cell's 100,000 FE budget.
        SmesStorage.tick(level, sourcePos, level.getBlockState(sourcePos), smes);
        helper.assertTrue(port(helper, receiver, Direction.SOUTH).getAmount() == SmesStorage.CELL_CAPACITY,
                "The front receiver should get 60,000 FE first");
        long itemCharge = smes.chargeSlots().getItem(SmesStorage.IN).getOrDefault(EnergyStorage.ENERGY_COMPONENT, 0L);
        helper.assertTrue(itemCharge == 40_000, "Item should get the remaining 40,000 FE, got " + itemCharge);
        helper.assertTrue(port(helper, CELL, Direction.NORTH).getAmount() == 100_000,
                "Exactly 100,000 FE should be debited between the two consumers");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smesFeedsItsFrontNeighbor(GameTestHelper helper) {
        Block storageBlock = SinguloFabric.SMES_CELL;
        helper.setBlock(CELL, storageBlock);
        helper.setBlock(CELL.north(), storageBlock.defaultBlockState().setValue(SmesBlock.FACING, Direction.EAST));
        try (Transaction committed = Transaction.openOuter()) {
            helper.assertTrue(port(helper, CELL, Direction.SOUTH).insert(17_402, committed) == 17_402, "Seed input failed");
            committed.commit();
        }
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(port(helper, CELL.north(), Direction.SOUTH).getAmount() == 17_402, "Front push lost energy");
            helper.assertTrue(port(helper, CELL, Direction.NORTH).getAmount() == 0, "Front push did not debit the sender");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smesMenuClosesOutOfReachOrAfterReplacement(GameTestHelper helper) {
        helper.setBlock(CELL, SinguloFabric.SMES_CELL);
        var pos = helper.absolutePos(CELL);
        var storage = (SmesStorage) helper.getLevel().getBlockEntity(pos);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        var menu = storage.createMenu(1, player.getInventory(), player);
        helper.assertTrue(menu.getType() == SinguloFabric.SMES_MENU, "Wrong registered menu type");
        helper.assertTrue(menu.stillValid(player), "Near player cannot use menu");
        player.setPos(pos.getX() + 9, pos.getY(), pos.getZ());
        helper.assertTrue(!menu.stillValid(player), "Menu still usable out of range");
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        helper.setBlock(CELL, Blocks.AIR);
        helper.setBlock(CELL, SinguloFabric.SMES_CELL);
        helper.assertTrue(!menu.stillValid(player), "Old menu still usable after replacing the SMES");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smesWorldRestartPreservesChargeAndItem(GameTestHelper helper) {
        String phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = helper.getLevel();
        var pos = phase.equals("standard") ? helper.absolutePos(CELL) : RESTART_CELL;
        if (!phase.equals("standard")) level.getChunkAt(pos);
        if (!phase.equals("reopen")) {
            Block module = SinguloFabric.SMES_MODULE;
            level.setBlockAndUpdate(pos, module.defaultBlockState());
            CompoundTag nbt = new CompoundTag();
            nbt.putInt("energy", 987_654_321);
            ItemStack clock = new ItemStack(Items.CLOCK);
            clock.set(EnergyStorage.ENERGY_COMPONENT, 35L);
            var item = (CompoundTag) clock.save(level.registryAccess());
            item.putInt("Slot", SmesStorage.OUT);
            var items = new net.minecraft.nbt.ListTag();
            items.add(item);
            var inventory = new CompoundTag();
            inventory.putInt("Size", 2);
            inventory.put("Items", items);
            nbt.put("charge", inventory);
            BlockEntity be = level.getBlockEntity(pos);
            be.loadWithComponents(nbt, level.registryAccess());
            be.setChanged();
        }
        BlockEntity be = level.getBlockEntity(pos);
        helper.assertTrue(be instanceof SmesStorage.Module, "Saved SMES module is missing");
        var smes = (SmesStorage) be;
        helper.assertTrue(smes.port(Direction.NORTH).getAmount() == 987_654_321, "Saved world changed SMES charge");
        ItemStack item = smes.chargeSlots().getItem(SmesStorage.OUT);
        helper.assertTrue(item.is(Items.CLOCK) && item.getOrDefault(EnergyStorage.ENERGY_COMPONENT, 0L) == 35,
                "Saved world changed the item in the SMES output");
        SinguloFabric.LOGGER.info("SMES restart probe {}: 987,654,321 FE and charged item", phase);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void menuDataPreservesSignedValuesAndExactRate(GameTestHelper helper) {
        double rate = 75.7;
        int[] values = {2_000_000_000, -1, SyncedInts.doubleWord(rate, 0), SyncedInts.doubleWord(rate, 1)};
        var server = SyncedInts.server(values.length, i -> values[i]);
        var client = SyncedInts.client(values.length);
        // A vanilla ContainerSetData packet serializes a signed short.
        for (int i = 0; i < server.getCount(); i++) client.set(i, (short) server.get(i));
        helper.assertTrue(client.getInt(0) == 2_000_000_000, "Quantization clipped the SMES energy");
        helper.assertTrue(client.getInt(1) == -1, "Quantization changed unavailable coolant");
        helper.assertTrue(client.getDouble(2) == rate, "Quantization clipped the thermoelectric rate");
        helper.succeed();
    }
}
