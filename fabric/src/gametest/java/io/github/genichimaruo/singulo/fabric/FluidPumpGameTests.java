package io.github.genichimaruo.singulo.fabric;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

public final class FluidPumpGameTests implements FabricGameTest {
    private static final BlockPos PUMP = new BlockPos(3, 2, 3);
    private static final BlockPos RESTART = new BlockPos(56, -57, 51);
    private static final long BUCKET = FluidConstants.BUCKET;
    private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);
    private static final net.minecraft.world.level.block.state.BlockState DRY_SLAB =
            Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
    private static final net.minecraft.world.level.block.state.BlockState WET_SLAB =
            DRY_SLAB.setValue(SlabBlock.WATERLOGGED, true);
    private static final Map<BlockPos, SourceTank> TEST_SOURCES = new HashMap<>();

    private static final Map<BlockPos, EnergyStorage> TEST_SUPPLIERS = new HashMap<>();

    static {
        EnergyStorage.SIDED.registerForBlocks((world,pos,state,be,face) -> TEST_SUPPLIERS.get(pos), Blocks.GOLD_BLOCK);
        FluidStorage.SIDED.registerForBlocks((world,pos,state,be,face) -> TEST_SOURCES.get(pos), Blocks.COPPER_BLOCK);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pumpMenuValidatesValveRequestsAndReadsDelivery(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(PUMP);
        var pump = place(h, pos, Direction.UP);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        var menu = pump.createMenu(1, player.getInventory(), player);
        int outlet = Direction.EAST.get3DDataValue();
        h.assertTrue(menu.stillValid(player) && menu.intake() == Direction.UP && menu.open(Direction.EAST)
                && menu.slots.size() == 36 && !menu.active(), "Invalid initial pump menu");
        h.assertTrue(!menu.clickMenuButton(player, outlet), "Unopened menu toggled the valve");
        player.containerMenu = menu;
        h.assertTrue(!menu.clickMenuButton(player, -1) && !menu.clickMenuButton(player, 6)
                && !menu.clickMenuButton(player, Direction.UP.get3DDataValue()), "Invalid direction or intake was accepted");
        h.assertTrue(menu.clickMenuButton(player, outlet) && !menu.open(Direction.EAST),
                "Opening the pump menu cannot close an output");
        var cooler = placeCooler(h, pos.east());
        level.setBlockAndUpdate(pos.above(), Blocks.WATER.defaultBlockState());
        h.assertTrue(offer(pump.energy(), 500, true) == 0 && water(cooler) == 0, "Closed menu valve leaked fluid");
        h.assertTrue(menu.clickMenuButton(player, outlet) && menu.open(Direction.EAST)
                && offer(pump.energy(), 500, true) == 105 && water(cooler) == BUCKET
                && menu.active() && menu.flowMb() == 1000 && menu.powerFe() == 105, "Menu differs from actual pump delivery");
        player.setPos(pos.getX() + 9, pos.getY(), pos.getZ());
        h.assertTrue(!menu.clickMenuButton(player, outlet) && menu.open(Direction.EAST), "Distant request toggled the valve");
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        var replacement = place(h, pos, Direction.UP);
        h.assertTrue(!menu.stillValid(player) && !menu.clickMenuButton(player, outlet) && replacement.open(Direction.EAST),
                "Old menu toggled the replacement block at the same coordinate");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pumpCraftsWithOriginalTagsAndExactTariff(GameTestHelper h) {
        var level = h.getLevel();
        var pipe = new ItemStack(SinguloFabric.FLUID_PIPE.asItem());
        var iron = new ItemStack(Items.IRON_INGOT);
        var input = CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, new ItemStack(Items.COPPER_INGOT), ItemStack.EMPTY,
                pipe, new ItemStack(Items.PISTON), pipe, iron, new ItemStack(Items.REDSTONE), iron));
        var result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        h.assertTrue(result.id().equals(SinguloFabric.id("crafting/fluid_pump"))
                && result.value().assemble(input, level.registryAccess()).is(SinguloFabric.FLUID_PUMP.asItem()),
                "Pump crafting does not match the original recipe");
        var price = PumpTariff.fromCredit(-1);
        h.assertTrue(price.affordable(99) == 0 && price.affordable(100) == 81 && price.charge(BUCKET) == 105
                && price.charge(2_100_000_000L * 81) == 10_000_000
                && price.affordable(Long.MAX_VALUE) == PumpTariff.MAX_OFFER
                && price.charge(PumpTariff.MAX_OFFER) == 10_226_111, "Pump's default tariff changed");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pumpConfigurationKeepsExactFractionalAndExtremePrices(GameTestHelper h) throws java.io.IOException {
        var path = h.getLevel().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("serverconfig").resolve(PumpBalance.FILE);
        h.assertTrue(PumpBalance.DEFAULT.equals(PumpBalance.read(path))
                && PumpBalance.DEFAULT.equals(PumpBalance.current(h.getLevel().getServer())),
                "Server lifecycle did not write and load the default world configuration");
        var properties = new java.util.Properties();
        properties.setProperty("pumpStartFe", "175");
        properties.setProperty("pumpFeAtHighFlow", "150");
        var flat = PumpBalance.parse(properties).quote(-1, 0);
        h.assertTrue(flat.affordable(174) == 0 && flat.affordable(175) == PumpTariff.MAX_OFFER
                && flat.charge(BUCKET) == 175, "Flat activation price is not honored");
        properties.setProperty("pumpFePerMb", "0.001");
        var fixed = PumpBalance.parse(properties);
        var quote = fixed.quote(-1, 0);
        long prepaid = quote.remainingCredit(1, quote.charge(1));
        var resumed = fixed.quote(-1, prepaid);
        h.assertTrue(quote.fixed() && quote.charge(1) == 1 && quote.charge(BUCKET) == 1
                && resumed.affordable(0) == BUCKET - 1 && resumed.charge(BUCKET - 1) == 0
                && resumed.remainingCredit(BUCKET - 1, 0) == 0,
                "One FE must pay for exactly one bucket, including cross-tick credit");
        properties.setProperty("pumpFePerMb", Integer.toString(Integer.MAX_VALUE));
        var extreme = PumpBalance.parse(properties).quote(-1, 0);
        long full = (long) Integer.MAX_VALUE * Integer.MAX_VALUE;
        h.assertTrue(extreme.charge(PumpTariff.MAX_OFFER) == full
                && extreme.affordable(full) == PumpTariff.MAX_OFFER
                && extreme.affordable(full - 1) == PumpTariff.MAX_OFFER - 1
                && extreme.remainingCredit(PumpTariff.MAX_OFFER, full) == 0,
                "Large fixed-rate arithmetic overflowed");
        properties.setProperty("pumpFePerMb", "NaN");
        boolean rejected = false;
        try { PumpBalance.parse(properties); }
        catch (IllegalArgumentException expected) { rejected = true; }
        h.assertTrue(rejected, "Invalid configuration was accepted");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pumpChargesWorldConfiguredRateAndRestoresPrepaidCredit(GameTestHelper h) throws java.io.IOException {
        var level = h.getLevel();
        var server = level.getServer();
        var path = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("serverconfig").resolve(PumpBalance.FILE);
        byte[] original = java.nio.file.Files.readAllBytes(path);
        var pos = h.absolutePos(PUMP);
        var source = pos.west();
        var pump = place(h, pos, Direction.WEST);
        var sink = placeCooler(h, pos.north());
        level.setBlockAndUpdate(source, Blocks.COPPER_BLOCK.defaultBlockState());
        var tank = new SourceTank(BUCKET + 1);
        TEST_SOURCES.put(source, tank);
        try {
            java.nio.file.Files.writeString(path, "pumpFePerMb=0.001\n");
            PumpBalance.start(server);
            h.assertTrue(offer(pump.energy(), 1, false) == 1 && tank.getAmount() == BUCKET + 1 && water(sink) == 0,
                    "Pricing a configured transfer must not change fuel credit or fluid");
            var out = FluidStorage.SIDED.find(level, pos, Direction.EAST);
            try (var tx = Transaction.openOuter()) {
                // No adjacent supplier yet: pulling may not spend a previously aborted receipt.
                h.assertTrue(out.extract(WATER, 1, tx) == 0, "Aborted FE purchase created credit");
            }
            var powerPos = pos.above();
            level.setBlockAndUpdate(powerPos, Blocks.GOLD_BLOCK.defaultBlockState());
            var power = new SimpleEnergyStorage(100, 100, 100);
            power.amount = 1;
            TEST_SUPPLIERS.put(powerPos, power);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(out.extract(WATER, 1, tx) == 1, "Fixed tariff charged more than 1 FE");
                tx.commit();
            } finally {
                TEST_SUPPLIERS.remove(powerPos);
            }
            var saved = pump.saveWithFullMetadata(level.registryAccess());
            // Reload the original pump, deliberately without its same-tick statistics.
            saved.remove("deliveryTick");
            pump.loadWithComponents(saved, level.registryAccess());
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(out.extract(WATER, BUCKET, tx) == BUCKET - 1, "Reload lost or duplicated prepaid FE");
                tx.commit();
            }
            h.assertTrue(tank.getAmount() == 1 && power.amount == 0,
                    "One FE should move exactly one bucket at a rate of 0.001 FE/mB");
        } finally {
            TEST_SOURCES.remove(source);
            java.nio.file.Files.write(path, original);
            PumpBalance.start(server);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void worldSourceRequiresWholeBucketAndRollsBack(GameTestHelper h) {
        var level = h.getLevel();
        var pump = place(h, h.absolutePos(PUMP), Direction.WEST);
        var source = pump.getBlockPos().west();
        level.setBlockAndUpdate(source, Blocks.WATER.defaultBlockState());
        var pipe = pump.getBlockPos().east();
        level.setBlockAndUpdate(pipe, SinguloFabric.FLUID_PIPE.defaultBlockState());
        var nearlyFull = placeCooler(h, pipe.east());
        fill(nearlyFull, 7 * BUCKET + BUCKET / 2);
        h.assertTrue(offer(pump.energy(), 20_000, true) == 0 && water(nearlyFull) == 7 * BUCKET + BUCKET / 2
                && level.getFluidState(source).isSource(), "A half-full opening must not eat a whole source block or FE");
        level.setBlockAndUpdate(pipe.east(), Blocks.AIR.defaultBlockState());
        var cooler = placeCooler(h, pipe.east());
        h.assertTrue(offer(pump.energy(), 104, true) == 0 && level.getFluidState(source).isSource(),
                "World-source activation took an underpayment");
        try (var tx = Transaction.openOuter()) {
            try (var nested = tx.openNested()) {
                h.assertTrue(pump.energy().insert(105, nested) == 105 && water(cooler) == BUCKET
                        && level.getFluidState(source).isSource(), "A nested delivery is not yet permission to remove water");
                nested.commit();
            }
        }
        h.assertTrue(water(cooler) == 0 && level.getFluidState(source).isSource(), "Abort leaked source, fluid or pump budget");
        h.assertTrue(offer(pump.energy(), 500, true) == 105 && water(cooler) == BUCKET
                && level.getFluidState(source).isEmpty(), "One source should arrive as exactly one paid bucket");
        h.assertTrue(offer(pump.energy(), 500, true) == 0 && pump.energy().getAmount() == 0
                && pump.energy().getCapacity() == 0, "Pump retained energy or used an absent source");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pumpsDoNotExtractOneSourceTwice(GameTestHelper h) {
        var level = h.getLevel();
        var source = h.absolutePos(PUMP);
        var west = place(h, source.west(), Direction.EAST);
        var east = place(h, source.east(), Direction.WEST);
        var left = placeCooler(h, source.west(2));
        var right = placeCooler(h, source.east(2));
        level.setBlockAndUpdate(source, Blocks.WATER.defaultBlockState());
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(west.energy().insert(105, tx) == 105 && east.energy().insert(105, tx) == 0,
                    "Two pumps reserved the same source in an outer transaction");
            tx.commit();
        }
        h.assertTrue(water(left) == BUCKET && water(right) == 0 && level.getFluidState(source).isEmpty(),
                "Source volume was duplicated or lost");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pipePumpUsesExactTankDropletsAndDoesNotReturnThem(GameTestHelper h) {
        var level = h.getLevel();
        var p = h.absolutePos(PUMP);
        var pump = place(h, p, Direction.WEST);
        var source = p.west();
        level.setBlockAndUpdate(source, Blocks.COPPER_BLOCK.defaultBlockState());
        var tank = new SourceTank(2 * BUCKET + 1);
        TEST_SOURCES.put(source, tank);
        try {
            // The pipe reaches the intake tank via a second route. Its own pump must never fill that tank.
            level.setBlockAndUpdate(p.north(), SinguloFabric.FLUID_PIPE.defaultBlockState());
            level.setBlockAndUpdate(source.north(), SinguloFabric.FLUID_PIPE.defaultBlockState());
            var sink = placeCooler(h, p.north(2));
            h.assertTrue(offer(pump.energy(), 500, false) == 110 && tank.getAmount() == 2 * BUCKET + 1 && water(sink) == 0,
                    "A power probe changed a tank or returned flow to its own source");
            h.assertTrue(offer(pump.energy(), 500, true) == 110 && tank.getAmount() == 0 && water(sink) == 2 * BUCKET + 1,
                    "Lossless routing did not deliver the exact final droplet");
        } finally {
            TEST_SOURCES.remove(source);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pumpCannotStarveOrdinaryCableLoads(GameTestHelper h) {
        var l = h.getLevel();
        var inlet = h.absolutePos(new BlockPos(1, 2, 3));
        var pump = place(h, inlet.north(), Direction.NORTH);
        var sink = placeCooler(h, inlet.north().west());
        var source = inlet.north(2);
        l.setBlockAndUpdate(source, Blocks.WATER.defaultBlockState());
        l.setBlockAndUpdate(inlet, SinguloFabric.HORIZON_BUS.defaultBlockState());
        l.setBlockAndUpdate(inlet.east(), SinguloFabric.HORIZON_BUS.defaultBlockState());
        var loadPos = inlet.east(2);
        l.setBlockAndUpdate(loadPos, SinguloFabric.SMES_CELL.defaultBlockState());
        var load = EnergyStorage.SIDED.find(l, loadPos, Direction.WEST);
        var bus = EnergyStorage.SIDED.find(l, inlet, Direction.WEST);
        long offered = offer(bus, 105, true);
        h.assertTrue(offered == 105 && load.getAmount() == 105 && water(sink) == 0
                && l.getFluidState(source).isSource(), "Expected 105 FE in SMES before pump; spent " + offered
                        + ", SMES " + load.getAmount() + ", water " + water(sink) + ", source " + l.getFluidState(source));
        h.assertTrue(pump.energy().getAmount() == 0, "Powered pump accumulated an idle reserve");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smesTicksPowerThroughCablesAndPump(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(3, 2, 1));
        var cell = pos.west(2);
        place(h, pos, Direction.UP);
        level.setBlockAndUpdate(pos.west(), SinguloFabric.HORIZON_BUS.defaultBlockState());
        level.setBlockAndUpdate(cell, SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.EAST));
        level.setBlockAndUpdate(pos.east(), SinguloFabric.FLUID_PIPE.defaultBlockState());
        var receiver = placeCooler(h, pos.east(2));
        level.setBlockAndUpdate(pos.above(), Blocks.WATER.defaultBlockState());
        var storage = EnergyStorage.SIDED.find(level, cell, Direction.WEST);
        h.assertTrue(offer(storage, 500, true) == 500, "SMES fixture would not charge");
        h.succeedWhen(() -> h.assertTrue(level.getFluidState(pos.above()).isEmpty()
                        && water(receiver) == BUCKET && storage.getAmount() == 395,
                "Real server ticks did not move one bucket for 105 FE, SMES " + storage.getAmount()
                        + ", water " + water(receiver)));
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void smesCablePumpFeedsCoolerAndPersistsAfterRestart(GameTestHelper h) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var pos = phase.equals("standard") ? h.absolutePos(PUMP) : RESTART;
        if (!phase.equals("standard")) level.getChunkAt(pos);
        BlockPos cell = pos.west(2);
        if (!phase.equals("reopen")) {
            var pump = place(h, pos, Direction.UP);
            h.assertTrue(pump.setOpen(Direction.NORTH, false) && !pump.setOpen(Direction.UP, false),
                    "A pump cannot turn its intake into a closed output");
            level.setBlockAndUpdate(pos.west(), SinguloFabric.HORIZON_BUS.defaultBlockState());
            level.setBlockAndUpdate(cell, SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.EAST));
            level.setBlockAndUpdate(pos.east(), SinguloFabric.FLUID_PIPE.defaultBlockState());
            placeCooler(h, pos.east(2));
        }
        var pump = (FluidPump) level.getBlockEntity(pos);
        var receiver = (ProcessingMachine) level.getBlockEntity(pos.east(2));
        var storage = EnergyStorage.SIDED.find(level, cell, Direction.WEST);
        long initialWater = phase.equals("reopen") ? BUCKET : 0;
        long initialEnergy = phase.equals("reopen") ? 395 : 0;
        h.assertTrue(pump.intake() == Direction.UP && !pump.open(Direction.NORTH) && pump.open(Direction.EAST)
                        && water(receiver) == initialWater && storage.getAmount() == initialEnergy,
                "Saved pump facing, valve bit, water or energy changed at startup");
        if (phase.equals("reopen")) {
            h.assertTrue(level.getBlockState(pos.above()) == DRY_SLAB,
                    "The drained slab's top orientation did not survive the saved-world restart");
        }
        // A new source must be debited exactly once after the world is loaded.
        level.setBlockAndUpdate(pos.above(), WET_SLAB);
        h.assertTrue(offer(storage, 500, true) == 500, "SMES fixture would not charge");
        // The fixed save fixture is outside the auto-ticking GameTest chunks.
        // Invoke the same SMES tick here; automatic ticks are covered independently.
        SmesStorage.tick(level, cell, level.getBlockState(cell), (SmesStorage) level.getBlockEntity(cell));
        h.assertTrue(level.getBlockState(pos.above()) == DRY_SLAB
                && water(receiver) == initialWater + BUCKET && storage.getAmount() == initialEnergy + 395,
                "Expected 105 FE for one bucket; phase " + phase + ", SMES " + storage.getAmount()
                        + ", water " + water(receiver) + ", source " + level.getFluidState(pos.above()));
        SinguloFabric.LOGGER.info("Pump restart probe {}: {} droplets at {} FE remaining", phase, water(receiver), storage.getAmount());
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pullOutletChargesAtomicallyAndSharesPushTariff(GameTestHelper h) {
        var world = h.getLevel();
        var pos = h.absolutePos(PUMP);
        var pump = place(h, pos, Direction.UP);
        world.setBlockAndUpdate(pos.west(), SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.EAST));
        var supplier = EnergyStorage.SIDED.find(world, pos.west(), Direction.WEST);
        offer(supplier, 500, true);
        world.setBlockAndUpdate(pos.above(), Blocks.COPPER_BLOCK.defaultBlockState());
        var tank = new SourceTank(2 * BUCKET + 1);
        TEST_SOURCES.put(pos.above(), tank);
        try {
            var outlet = FluidStorage.SIDED.find(world, pos, Direction.SOUTH);
            h.assertTrue(outlet != null && FluidStorage.SIDED.find(world, pos, Direction.UP) == null
                    && !outlet.supportsInsertion(), "Only an open outlet can extract");
            var view = outlet.iterator().next();
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(view.extract(WATER, BUCKET, tx) == BUCKET && supplier.getAmount() == 395,
                        "The view must pay 105 FE for the first bucket");
            }
            h.assertTrue(tank.getAmount() == 2 * BUCKET + 1 && supplier.getAmount() == 500,
                    "Rollback must restore source, energy and charge credit");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(outlet.extract(WATER, BUCKET, tx) == BUCKET && supplier.getAmount() == 395,
                        "Direct storage extraction should charge the same as its view");
                tx.commit();
            }
            var receiver = placeCooler(h, pos.east());
            h.assertTrue(offer(pump.energy(), 500, true) == 5 && water(receiver) == BUCKET + 1
                    && tank.getAmount() == 0 && supplier.getAmount() == 395, "The following push must share same-tick tariff credit");
            try (var refill = Transaction.openOuter()) {
                h.assertTrue(tank.insert(WATER, BUCKET, refill) == BUCKET, "Failed to refill test tank");
                refill.commit();
            }
            pump.setOpen(Direction.SOUTH, false);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(FluidStorage.SIDED.find(world, pos, Direction.SOUTH) == null
                        && view.extract(WATER, BUCKET, tx) == 0, "An old view must obey a closed valve");
            }
            h.succeed();
        } finally {
            TEST_SOURCES.remove(pos.above());
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pullWorldSourceRequiresPaymentAndWholeBucket(GameTestHelper h) {
        var world = h.getLevel();
        var pos = h.absolutePos(PUMP);
        place(h, pos, Direction.UP);
        world.setBlockAndUpdate(pos.above(), Blocks.WATER.defaultBlockState());
        var outlet = FluidStorage.SIDED.find(world, pos, Direction.EAST);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(outlet.extract(WATER, BUCKET, tx) == 0, "A visible source does not provide free liquid");
            tx.commit();
        }
        world.setBlockAndUpdate(pos.west(), SinguloFabric.SMES_CELL.defaultBlockState().setValue(SmesBlock.FACING, Direction.EAST));
        var supplier = EnergyStorage.SIDED.find(world, pos.west(), Direction.WEST);
        offer(supplier, 500, true);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(outlet.extract(WATER, BUCKET - 1, tx) == 0, "Do not partially break a water source");
            h.assertTrue(outlet.extract(WATER, BUCKET, tx) == BUCKET
                    && outlet.extract(WATER, BUCKET, tx) == 0 && world.getFluidState(pos.above()).isSource(),
                    "Source must be reserved exactly once and not removed early");
            tx.commit();
        }
        h.assertTrue(world.getFluidState(pos.above()).isEmpty() && supplier.getAmount() == 395,
                "Only one source and its exact energy charge should commit");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void waterloggedBlockRetainsShapeAndIsNotDrainedTwice(GameTestHelper h) {
        var level = h.getLevel();
        var source = h.absolutePos(PUMP);
        var pump = place(h, source.west(), Direction.EAST);
        var right = place(h, source.east(), Direction.WEST);
        var receiver = placeCooler(h, source.west(2));
        var other = placeCooler(h, source.east(2));
        level.setBlockAndUpdate(source, WET_SLAB);
        fill(receiver, 7 * BUCKET + BUCKET / 2);
        h.assertTrue(offer(pump.energy(), 500, true) == 0 && level.getBlockState(source) == WET_SLAB
                && water(receiver) == 7 * BUCKET + BUCKET / 2, "Partial receiver drained the waterlogged block");
        level.setBlockAndUpdate(source.west(2), Blocks.AIR.defaultBlockState());
        receiver = placeCooler(h, source.west(2));
        h.assertTrue(offer(pump.energy(), 104, true) == 0 && water(receiver) == 0
                && level.getBlockState(source) == WET_SLAB, "Underpaid waterlogged source changed");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(pump.energy().insert(105, tx) == 105 && right.energy().insert(105, tx) == 0
                    && level.getBlockState(source) == WET_SLAB, "Reserved waterlogged source became visible twice");
        }
        h.assertTrue(water(receiver) == 0 && water(other) == 0 && level.getBlockState(source) == WET_SLAB,
                "Aborted waterlogged source leaked fluid or changed shape");
        h.assertTrue(offer(pump.energy(), 105, true) == 105 && water(receiver) == BUCKET
                && level.getBlockState(source) == DRY_SLAB && offer(right.energy(), 500, true) == 0,
                "Whole-bucket drain must leave exactly the original dry block");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pullWaterloggedSourceDoesNotConsumeTheBlock(GameTestHelper h) {
        var world = h.getLevel();
        var pos = h.absolutePos(PUMP);
        place(h, pos, Direction.UP);
        world.setBlockAndUpdate(pos.above(), WET_SLAB);
        world.setBlockAndUpdate(pos.west(), SinguloFabric.SMES_CELL.defaultBlockState()
                .setValue(SmesBlock.FACING, Direction.EAST));
        var supplier = EnergyStorage.SIDED.find(world, pos.west(), Direction.WEST);
        offer(supplier, 500, true);
        var outlet = FluidStorage.SIDED.find(world, pos, Direction.EAST);
        var view = outlet.iterator().next();
        h.assertTrue(view.getResource().equals(WATER) && view.getAmount() == BUCKET,
                "Waterlogged block did not expose one whole water bucket");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(view.extract(WATER, BUCKET - 1, tx) == 0
                    && view.extract(WATER, BUCKET, tx) == BUCKET && supplier.getAmount() == 395
                    && world.getBlockState(pos.above()) == WET_SLAB, "Wrong quote or premature drain");
        }
        h.assertTrue(supplier.getAmount() == 500 && world.getBlockState(pos.above()) == WET_SLAB,
                "Abort destroyed a waterlogged block or kept its payment");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(outlet.extract(WATER, BUCKET, tx) == BUCKET, "Waterlogged outlet refused whole paid bucket");
            tx.commit();
        }
        h.assertTrue(supplier.getAmount() == 395 && world.getBlockState(pos.above()) == DRY_SLAB
                && !outlet.iterator().hasNext(), "Committed pull removed more than the source water");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pullRejectsSupplierThatPaysLessThanQuote(GameTestHelper h) {
        var world = h.getLevel();
        var pos = h.absolutePos(PUMP);
        place(h, pos, Direction.UP);
        world.setBlockAndUpdate(pos.above(), Blocks.COPPER_BLOCK.defaultBlockState());
        world.setBlockAndUpdate(pos.west(), Blocks.GOLD_BLOCK.defaultBlockState());
        var tank = new SourceTank(BUCKET);
        var supplier = new SimpleEnergyStorage(500, 500, 500) {
            @Override public long extract(long requested, net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext tx) {
                return super.extract(requested == 105 ? 104 : requested, tx);
            }
        };
        offer(supplier, 500, true);
        TEST_SOURCES.put(pos.above(), tank);
        TEST_SUPPLIERS.put(pos.west(), supplier);
        try {
            var outlet = FluidStorage.SIDED.find(world, pos, Direction.EAST);
            try (var tx = Transaction.openOuter()) {
                // Quoting 2 buckets asks for 110 FE; the tank actually draws only 1 bucket (105 FE).
                h.assertTrue(outlet.extract(WATER, 2 * BUCKET, tx) == 0, "An underpaid quote must not deliver fluid");
                tx.commit();
            }
            h.assertTrue(tank.getAmount() == BUCKET && supplier.getAmount() == 500,
                    "Aborted debit must restore both the water and the partial payment");
            h.succeed();
        } finally {
            TEST_SOURCES.remove(pos.above());
            TEST_SUPPLIERS.remove(pos.west());
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void savedPumpPowerMovesWaterOnlyAfterOutletOpens(GameTestHelper h) {
        var world = h.getLevel();
        var pos = h.absolutePos(PUMP);
        var pump = place(h, pos, Direction.UP);
        var receiver = placeCooler(h, pos.east());
        world.setBlockAndUpdate(pos.above(), WET_SLAB);
        pump.setOpen(Direction.EAST, false);
        var saved = pump.saveWithoutMetadata(world.registryAccess());
        saved.putInt("energy", 115);
        saved.putInt("prepaidMilliFe", 17);
        pump.loadWithComponents(saved, world.registryAccess());
        h.runAfterDelay(3, () -> {
            var blocked = pump.saveWithoutMetadata(world.registryAccess());
            h.assertTrue(water(receiver) == 0 && world.getBlockState(pos.above()) == WET_SLAB
                    && blocked.getInt("energy") == 115
                    && blocked.getLong("fabricPrepaidDropletCredit") == 17 * PumpTariff.DROPLETS_PER_MB,
                    "Closed output drained an intake or changed stored power");
            pump.loadWithComponents(blocked, world.registryAccess());
            pump.setOpen(Direction.EAST, true);
            h.runAfterDelay(3, () -> {
                h.assertTrue(water(receiver) == BUCKET && world.getBlockState(pos.above()) == DRY_SLAB
                        && pump.saveWithoutMetadata(world.registryAccess()).getInt("energy") == 10
                        && pump.energy().getAmount() == 0, "Saved power did not pay for exactly one autonomous bucket");
                world.setBlockAndUpdate(pos.above(), WET_SLAB);
                h.runAfterDelay(3, () -> {
                    h.assertTrue(water(receiver) == BUCKET && world.getBlockState(pos.above()) == WET_SLAB
                            && pump.saveWithoutMetadata(world.registryAccess()).getInt("energy") == 10,
                            "The pump moved a source without enough remaining power");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void abortedPumpPullRestoresItsSavedPower(GameTestHelper h) {
        var world = h.getLevel();
        var pos = h.absolutePos(PUMP);
        var pump = place(h, pos, Direction.UP);
        world.setBlockAndUpdate(pos.above(), WET_SLAB);
        var saved = pump.saveWithoutMetadata(world.registryAccess());
        saved.putInt("energy", 105);
        pump.loadWithComponents(saved, world.registryAccess());
        var outlet = FluidStorage.SIDED.find(world, pos, Direction.EAST);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(outlet.extract(WATER, BUCKET, tx) == BUCKET, "Existing pump power did not fund pull");
        }
        h.assertTrue(world.getBlockState(pos.above()) == WET_SLAB
                && pump.saveWithoutMetadata(world.registryAccess()).getInt("energy") == 105,
                "Aborting the pull spent existing power or changed the intake");
        h.succeed();
    }

    private static FluidPump place(GameTestHelper h, BlockPos pos, Direction intake) {
        var level = h.getLevel();
        level.setBlockAndUpdate(pos, SinguloFabric.FLUID_PUMP.defaultBlockState().setValue(FluidPumpBlock.INTAKE, intake));
        return (FluidPump) level.getBlockEntity(pos);
    }

    private static ProcessingMachine placeCooler(GameTestHelper h, BlockPos pos) {
        h.getLevel().setBlockAndUpdate(pos, SinguloFabric.PELTIER_COOLER.defaultBlockState());
        return (ProcessingMachine) h.getLevel().getBlockEntity(pos);
    }

    private static long offer(EnergyStorage energy, long fe, boolean commit) {
        try (var tx = Transaction.openOuter()) {
            long spent = energy.insert(fe, tx);
            if (commit) tx.commit();
            return spent;
        }
    }

    private static long water(ProcessingMachine machine) { return machine.waterInput().getAmount(); }

    private static void fill(ProcessingMachine machine, long volume) {
        try (var tx = Transaction.openOuter()) {
            if (machine.waterInput().insert(WATER, volume, tx) != volume) throw new IllegalStateException("Failed to fill test cooler");
            tx.commit();
        }
    }

    private static final class SourceTank extends SingleFluidStorage {
        SourceTank(long volume) { variant = WATER; amount = volume; }
        @Override protected long getCapacity(FluidVariant resource) { return 8 * BUCKET; }
    }
}
