package io.github.genichimaruo.singulo.fabric;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class KilnGameTests implements FabricGameTest {
    private static final BlockPos KILN = new BlockPos(3, 2, 3);
    private static final int OUTPUT = ProcessingStation.KILN.outputSlot();
    private static final BlockPos RESTART = new BlockPos(26, -57, 52);

    private static Item item(String id) { return BuiltInRegistries.ITEM.get(SinguloFabric.id(id)); }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnUsesOriginalRecipesAndRejectsUnportedRequirements(GameTestHelper helper) {
        var level = helper.getLevel();
        var recipes = level.getRecipeManager();
        for (String path : new String[]{"steel_ingot", "white_ceramic_composite", "ceramic_substrate",
                "copper_ingot_from_copper_wire", "android_teacup_from_kiln"}) {
            var recipe = recipes.byKey(SinguloFabric.id("kiln/" + path));
            helper.assertTrue(recipe.isPresent() && recipe.orElseThrow().value().getType() == SinguloFabric.MACHINE_RECIPE,
                    "Original kiln recipe missing: " + path);
        }
        helper.assertTrue(recipes.byKey(SinguloFabric.id("crafting/kiln")).isPresent(), "Kiln cannot be crafted in survival");
        var codec = SinguloFabric.MACHINE_SERIALIZER.codec().codec();
        var ops = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        JsonObject ceramic = JsonParser.parseString("""
                {"station":"kiln","time":50,"energy":40,
                 "ingredients":[{"ingredient":{"item":"singulo:unfired_ceramic"}}],
                 "result":{"id":"singulo:white_ceramic_composite"}}
                """).getAsJsonObject();
        helper.assertTrue(codec.parse(ops, ceramic).result().isPresent(), "Dry datapack recipe should parse");
        var fluid = ceramic.deepCopy();
        fluid.add("fluid_ingredients", JsonParser.parseString("[{\"fluid\":\"minecraft:water\",\"amount\":250}]"));
        helper.assertTrue(codec.parse(ops, fluid).error().isPresent(), "Fluid requirement was silently ignored");
        var catalyst = ceramic.deepCopy();
        catalyst.getAsJsonArray("ingredients").get(0).getAsJsonObject().addProperty("uses", 1);
        helper.assertTrue(codec.parse(ops, catalyst).error().isPresent(), "Catalyst cost was silently ignored");
        ceramic.addProperty("time", 2_147_483_648L);
        helper.assertTrue(codec.parse(ops, ceramic).error().isPresent(), "Recipe duration overflowed");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnKeepsOriginalStageTwoMeteorAndBismuthCosts(GameTestHelper h) {
        var kiln = place(h);
        var pos = h.absolutePos(KILN);
        var slots = kiln.inventory();
        slots.setItem(0, new ItemStack(item("raw_meteoric_iron")));
        paidTicks(h, pos, kiln, 60, 40, () -> {
            h.assertTrue(slots.getItem(0).isEmpty() && slots.getItem(OUTPUT).is(item("meteoric_iron_ingot"))
                    && slots.getItem(OUTPUT).getCount() == 1, "Original meteoric iron recipe failed");
            slots.setItem(OUTPUT, ItemStack.EMPTY);
            slots.setItem(0, new ItemStack(item("bismuth_ingot")));
            h.runAfterDelay(2, () -> paidTicks(h, pos, kiln, 100, 40, () -> {
                h.assertTrue(slots.getItem(0).isEmpty() && slots.getItem(OUTPUT).is(item("bismuth_crystal_block"))
                        && slots.getItem(OUTPUT).getCount() == 1, "Original bismuth crystal recipe failed");
                h.succeed();
            }));
        });
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
    public void reactorKeepsDualOutputsAndFluidAtomicAcrossSave(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(KILN);
        level.setBlockAndUpdate(pos, SinguloFabric.CATALYTIC_REACTOR.defaultBlockState());
        var reactor = (ProcessingMachine) level.getBlockEntity(pos);
        var slots = reactor.inventory();
        int primary = reactor.outputSlot(), secondary = primary + 1;
        h.assertTrue(primary == 5 && !slots.canPlaceItemThroughFace(secondary, new ItemStack(Items.STONE), Direction.UP)
                && slots.canTakeItemThroughFace(secondary, new ItemStack(item("bismuth_ingot")), Direction.DOWN), "Incorrect second output access");
        var water = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.WATER);
        var tank = net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.find(level, pos, Direction.EAST);
        long cost = net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET / 4;
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(tank != null && tank.insert(water, cost, tx) == cost, "Reactor refused water");
            tx.commit();
        }
        slots.setItem(0, new ItemStack(Items.RAW_COPPER, 8));
        slots.setItem(secondary, new ItemStack(Items.STONE));
        h.assertTrue(insert(reactor.energy(), 300, true) == 300, "Reactor refused energy");
        ProcessingMachine.tick(level, pos, level.getBlockState(pos), reactor);
        h.assertTrue(reactor.state() == ProcessingMachine.OUTPUT_FULL && reactor.energy().getAmount() == 300
                && slots.getItem(0).getCount() == 8 && slots.getItem(primary).isEmpty() && tank.iterator().next().getAmount() == cost,
                "A blocked bismuth output consumed inputs");
        slots.setItem(secondary, ItemStack.EMPTY);
        ProcessingMachine.tick(level, pos, level.getBlockState(pos), reactor);
        h.runAfterDelay(2, () -> paidTicks(h, pos, reactor, 199, 300, () -> {
            reactor.loadAdditional(reactor.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            h.assertTrue(reactor.progress() == 200 && tank.iterator().next().getAmount() == cost
                    && slots.getItem(0).getCount() == 8 && slots.getItem(secondary).isEmpty(), "Reload lost or prepaid refining");
            h.runAfterDelay(2, () -> paidTicks(h, pos, reactor, 200, 300, () -> {
                h.assertTrue(slots.getItem(0).isEmpty() && slots.getItem(primary).is(Items.COPPER_INGOT) && slots.getItem(primary).getCount() == 6
                        && slots.getItem(secondary).is(item("bismuth_ingot")) && slots.getItem(secondary).getCount() == 1
                        && tank.iterator().next().getAmount() == 0, "Expected 6 copper + 1 bismuth from 8 raw copper and 250 mB");
                slots.setItem(primary, ItemStack.EMPTY);
                slots.setItem(0, new ItemStack(Items.SAND, 2));
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(tank.insert(water, cost, tx) == cost, "Refill failed");
                    tx.commit();
                }
                h.runAfterDelay(2, () -> paidTicks(h, pos, reactor, 200, 200, () -> {
                    h.assertTrue(slots.getItem(0).isEmpty() && slots.getItem(primary).is(Items.QUARTZ) && slots.getItem(primary).getCount() == 1
                            && slots.getItem(secondary).is(item("bismuth_ingot")) && slots.getItem(secondary).getCount() == 1
                            && tank.iterator().next().getAmount() == 0, "Quartz recipe touched the independent byproduct");
                    h.succeed();
                }));
            }));
        }));
    }

    private static void paidTicks(GameTestHelper h, BlockPos pos, ProcessingMachine machine, int remaining, int fe, Runnable finished) {
        int batch = Math.min(remaining, ProcessingMachine.RECEIVE_RATE / fe);
        h.assertTrue(insert(machine.energy(), (long) batch * fe, true) == (long) batch * fe, "Failed bounded energy feed");
        for (int i = 0; i < batch; i++) ProcessingMachine.tick(h.getLevel(), pos, h.getLevel().getBlockState(pos), machine);
        h.assertTrue(machine.energy().getAmount() == 0, "Original charged FE/t was not consumed");
        if (remaining == batch) finished.run();
        else h.runAfterDelay(2, () -> paidTicks(h, pos, machine, remaining - batch, fe, finished));
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120)
    public void kilnWaitsWithoutLosingInputsAndUsesExactPower(GameTestHelper helper) {
        var kiln = place(helper);
        var slots = kiln.inventory();
        slots.setItem(0, new ItemStack(item("white_ceramic_composite"), 2));
        slots.setItem(1, new ItemStack(Items.REDSTONE, 2));
        slots.setItem(OUTPUT, new ItemStack(item("ceramic_substrate"), 64));
        helper.assertTrue(insert(kiln.energy(), 3_000, false) == 2_000, "Expected 2,000 FE server receipt cap");
        helper.assertTrue(kiln.energy().getAmount() == 0, "Aborting receipt must restore both energy and its budget");
        helper.assertTrue(insert(kiln.energy(), 2_000, true) == 2_000, "Cannot receive committed power");
        var pos = helper.absolutePos(KILN);
        var level = helper.getLevel();
        EnergyStorage secondFace = EnergyStorage.SIDED.find(level, pos, Direction.EAST);
        helper.assertTrue(secondFace != null && insert(secondFace, 2, true) == 0,
                "Faces must share the kiln's per-tick receipt cap");
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(kiln.state() == ProcessingMachine.OUTPUT_FULL && kiln.progress() == 0, "Full output did not block processing");
            helper.assertTrue(kiln.energy().getAmount() == 2_000 && slots.getItem(0).getCount() == 2
                    && slots.getItem(1).getCount() == 2, "Blocked kiln charged power or consumed ingredients");
            slots.removeItem(OUTPUT, 1);
            helper.runAfterDelay(51, () -> {
                helper.assertTrue(kiln.state() == ProcessingMachine.NO_POWER && kiln.progress() == 50, "Partial craft did not pause at 50 ticks");
                helper.assertTrue(slots.getItem(0).getCount() == 2 && slots.getItem(1).getCount() == 2
                        && slots.getItem(OUTPUT).getCount() == 63 && kiln.energy().getAmount() == 0,
                        "Partial processing consumed items, completed early or charged the wrong amount");
                helper.assertTrue(insert(kiln.energy(), 2_000, true) == 2_000, "Could not resume the kiln");
                helper.runAfterDelay(51, () -> {
                    helper.assertTrue(slots.getItem(0).isEmpty() && slots.getItem(1).getCount() == 1
                            && slots.getItem(OUTPUT).getCount() == 64, "Resumed recipe did not complete exactly once");
                    helper.assertTrue(kiln.energy().getAmount() == 0, "Ceramic substrate must cost 4,000 FE per craft");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnAcceptsCablePowerAndProvidesHeatOnlyWhileActive(GameTestHelper helper) {
        var kiln = place(helper);
        var level = helper.getLevel();
        var generator = KILN.west(2);
        helper.setBlock(generator, SinguloFabric.GENERATOR);
        helper.setBlock(generator.north(), Blocks.MAGMA_BLOCK);
        helper.setBlock(generator.south(), Blocks.BLUE_ICE);
        helper.setBlock(generator.east(), SinguloFabric.COPPER_WIRE);
        var pos = helper.absolutePos(KILN);
        helper.assertTrue(ThermalData.INSTANCE.hot(level.getBlockState(pos)) == null, "Idle kiln provides heat");
        kiln.inventory().setItem(0, new ItemStack(item("steel_blend")));
        helper.succeedWhen(() -> {
            var out = kiln.inventory().getItem(OUTPUT);
            helper.assertTrue(out.is(item("steel_ingot")) && out.getCount() == 1
                    && kiln.inventory().getItem(0).isEmpty(), "Generator and copper wire have not fired one steel ingot");
            helper.assertTrue(kiln.energy().getAmount() > 0, "Copper wire did not deliver FE to the kiln");
        });
        helper.runAfterDelay(12, () -> {
            var hot = ThermalData.INSTANCE.hot(level.getBlockState(pos));
            helper.assertTrue(hot != null && hot.temperature() == 900, "Active kiln must be a 900 K source");
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnAutomationAndMenuProtectOutput(GameTestHelper helper) {
        var machine = place(helper);
        var pos = helper.absolutePos(KILN);
        var level = helper.getLevel();
        var automation = ItemStorage.SIDED.find(level, pos, Direction.UP);
        helper.assertTrue(automation != null, "Missing Fabric item automation");
        var blend = ItemVariant.of(item("steel_blend"));
        var steel = ItemVariant.of(item("steel_ingot"));
        machine.inventory().setItem(OUTPUT, new ItemStack(item("steel_ingot"), 12));
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(automation.insert(blend, 2, tx) == 2, "Automation could not insert into kiln inputs");
            helper.assertTrue(automation.extract(blend, 1, tx) == 0, "Automation extracted an input");
            helper.assertTrue(automation.extract(steel, 5, tx) == 5, "Automation could not extract an output");
        }
        helper.assertTrue(machine.inventory().getItem(0).isEmpty() && machine.inventory().getItem(OUTPUT).getCount() == 12,
                "Aborting item transfer changed inventory");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(automation.insert(blend, 2, tx) == 2 && automation.extract(steel, 5, tx) == 5,
                    "Committed item transfer did not agree with the aborted probe");
            tx.commit();
        }
        helper.assertTrue(machine.inventory().getItem(0).getCount() == 2 && machine.inventory().getItem(OUTPUT).getCount() == 7,
                "Committed item transfer changed the wrong slots");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        var menu = machine.createMenu(1, player.getInventory(), player);
        helper.assertTrue(menu.stillValid(player) && !menu.getSlot(OUTPUT).mayPlace(new ItemStack(Items.DIRT)),
                "Nearby player cannot access kiln or output accepts an item");
        player.setPos(pos.getX() + 9.5, pos.getY(), pos.getZ());
        helper.assertTrue(!menu.stillValid(player), "Out-of-range player can use kiln");
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        helper.setBlock(KILN, Blocks.AIR);
        helper.setBlock(KILN, SinguloFabric.KILN);
        helper.assertTrue(!menu.stillValid(player), "Replacement leaves the old inventory menu accessible");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnResumesInSavedWorld(GameTestHelper helper) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = helper.getLevel();
        var pos = phase.equals("standard") ? helper.absolutePos(KILN) : RESTART;
        level.getChunkAt(pos);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, SinguloFabric.KILN.defaultBlockState());
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            // Two stacks of wire satisfy one count-based ingredient; no stack alone suffices.
            machine.inventory().setItem(0, new ItemStack(SinguloFabric.COPPER_WIRE, 3));
            machine.inventory().setItem(1, new ItemStack(SinguloFabric.COPPER_WIRE, 5));
            helper.assertTrue(insert(machine.energy(), 1_000, true) == 1_000, "Restart fixture did not receive energy");
            // Advance exactly 25 paid ticks, leaving no power to spend while the world is saved.
            for (int i = 0; i < 25; i++) ProcessingMachine.tick(level, pos, level.getBlockState(pos), machine);
            helper.assertTrue(machine.progress() == 25 && machine.energy().getAmount() == 0, "Restart fixture did not reach partial craft");
            SinguloFabric.LOGGER.info("Kiln restart fixture {}: 25/100 ticks paid and eight wire saved", phase);
            helper.succeed();
            return;
        }
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        helper.assertTrue(machine != null && machine.progress() == 25 && machine.energy().getAmount() == 0
                && machine.inventory().getItem(0).getCount() == 3 && machine.inventory().getItem(1).getCount() == 5,
                "Restart did not preserve recipe progress and both input stacks");
        helper.assertTrue(insert(machine.energy(), 2_000, true) == 2_000, "Restart could not receive 2,000 FE");
        for (int i = 0; i < 50; i++) ProcessingMachine.tick(level, pos, level.getBlockState(pos), machine);
        helper.assertTrue(machine.progress() == 75 && machine.inventory().getItem(OUTPUT).isEmpty(),
                "Reopened kiln did not continue exactly from the saved progress");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(insert(machine.energy(), 1_000, true) == 1_000, "Restart could not receive final 1,000 FE");
            for (int i = 0; i < 25; i++) ProcessingMachine.tick(level, pos, level.getBlockState(pos), machine);
            var out = machine.inventory().getItem(OUTPUT);
            helper.assertTrue(out.is(Items.COPPER_INGOT) && out.getCount() == 2 && machine.energy().getAmount() == 0
                    && machine.inventory().getItem(0).isEmpty() && machine.inventory().getItem(1).isEmpty(),
                    "Resumed kiln changed energy or duplicated/lost items");
            SinguloFabric.LOGGER.info("Kiln reopened at 25/100 ticks and finished two ingots with the remaining 3,000 FE");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnConsumesTwentyFeAtHalfSpeed(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(KILN);
        var kiln = place(h);
        kiln.inventory().setItem(0, new ItemStack(item("unfired_ceramic")));
        for (int i = 1; i <= 100; i++) {
            h.assertTrue(insert(kiln.energy(), 20, true) == 20, "Half-rate supply failed");
            ProcessingMachine.tick(level, pos, level.getBlockState(pos), kiln);
            h.assertTrue(kiln.energy().getAmount() == 0, "Kiln did not spend the supplied 20 FE");
            if (i < 100) h.assertTrue(kiln.progress() == i / 2 && kiln.inventory().getItem(OUTPUT).isEmpty(),
                    "Half-rate ceramic progress diverged at payment " + i);
        }
        var out = kiln.inventory().getItem(OUTPUT);
        h.assertTrue(out.is(item("white_ceramic_composite")) && out.getCount() == 1
                && kiln.inventory().getItem(0).isEmpty(), "Expected one ceramic after 100 half-rate payments");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnWaitsForLastFeBeforeSpendingOxygen(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(KILN);
        var kiln = place(h);
        long oxygen = net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET / 4;
        var data = kiln.saveWithoutMetadata(level.registryAccess());
        data.putLong("oxygen_input_droplets", oxygen);
        data.putInt("energy", 4799);
        kiln.loadWithComponents(data, level.registryAccess());
        kiln.inventory().setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        kiln.inventory().setItem(1, new ItemStack(Items.COAL));
        Runnable tick = () -> ProcessingMachine.tick(level, pos, level.getBlockState(pos), kiln);
        for (int i = 0; i < 80; i++) tick.run();
        data = kiln.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(kiln.progress() == 79 && kiln.energy().getAmount() == 0 && kiln.inventory().getItem(OUTPUT).isEmpty()
                && data.getLong("oxygen_input_droplets") == oxygen, "Partial final tick spent oxygen or produced steel");
        kiln.loadWithComponents(data, level.registryAccess());
        h.assertTrue(insert(kiln.energy(), 60, true) == 60, "Cannot finish oxygen steel");
        kiln.inventory().setItem(OUTPUT, new ItemStack(Items.STONE));
        tick.run();
        h.assertTrue(kiln.state() == ProcessingMachine.OUTPUT_FULL && kiln.energy().getAmount() == 60
                && kiln.progress() == 79 && kiln.inventory().getItem(OUTPUT).is(Items.STONE)
                && kiln.saveWithoutMetadata(level.registryAccess()).getLong("oxygen_input_droplets") == oxygen,
                "Blocked final payment consumed FE or oxygen or replaced the output");
        kiln.inventory().setItem(OUTPUT, ItemStack.EMPTY);
        tick.run();
        tick.run();
        var out = kiln.inventory().getItem(OUTPUT);
        h.assertTrue(out.is(item("steel_ingot")) && out.getCount() == 2 && kiln.energy().getAmount() == 59
                && kiln.saveWithoutMetadata(level.registryAccess()).getLong("oxygen_input_droplets") == 0,
                "Final 1 FE must finish exactly one oxygen steel batch");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnChargesOnlyRemainingFeAfterHalfTickRestart(GameTestHelper h) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = h.getLevel();
        var pos = phase.equals("standard") ? h.absolutePos(KILN) : RESTART.above(4);
        level.getChunkAt(pos);
        if (!phase.equals("reopen")) level.setBlockAndUpdate(pos, SinguloFabric.KILN.defaultBlockState());
        var kiln = (ProcessingMachine) level.getBlockEntity(pos);
        var slots = kiln.inventory();
        Runnable tick = () -> ProcessingMachine.tick(level, pos, level.getBlockState(pos), kiln);
        if (!phase.equals("reopen")) {
            slots.setItem(0, new ItemStack(item("unfired_ceramic")));
            h.assertTrue(insert(kiln.energy(), 20, true) == 20, "Cannot supply half a kiln tick");
            tick.run();
            var saved = kiln.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(kiln.state() == ProcessingMachine.RUNNING && kiln.progress() == 0
                    && saved.getDouble("work_fraction") == 0.5 && kiln.energy().getAmount() == 0,
                    "First half tick must be paid even with zero whole progress");
            if (phase.equals("standard")) kiln.loadWithComponents(saved, level.registryAccess());
        }
        tick.run();
        h.assertTrue(kiln.state() == ProcessingMachine.NO_POWER && kiln.progress() == 0
                && kiln.energy().getAmount() == 0 && slots.getItem(OUTPUT).isEmpty()
                && kiln.saveWithoutMetadata(level.registryAccess()).getDouble("work_fraction") == 0.5,
                "No-power tick or restart lost the half tick");
        if (phase.equals("seed")) {
            h.succeed();
            return;
        }
        slots.setItem(OUTPUT, new ItemStack(Items.STONE));
        h.assertTrue(insert(kiln.energy(), 20, true) == 20, "Cannot supply the second half");
        tick.run();
        h.assertTrue(kiln.state() == ProcessingMachine.OUTPUT_FULL && kiln.energy().getAmount() == 20,
                "Blocked kiln charged for work");
        slots.setItem(OUTPUT, ItemStack.EMPTY);
        h.assertTrue(kiln.togglePower(), "Cannot pause kiln");
        tick.run();
        h.assertTrue(kiln.energy().getAmount() == 20 && kiln.progress() == 0 && kiln.togglePower(),
                "Paused kiln spent energy or could not resume");
        tick.run();
        // 99 payments of 20 FE buy 49.5 ticks. Only the last 20 FE are owed.
        for (int i = 3; i <= 99; i++) {
            h.assertTrue(insert(kiln.energy(), 20, true) == 20, "Half-rate input failed");
            tick.run();
            h.assertTrue(kiln.energy().getAmount() == 0 && kiln.progress() == i / 2
                    && slots.getItem(OUTPUT).isEmpty(), "Half-rate kiln drifted at payment " + i);
        }
        h.runAfterDelay(1, () -> {
            h.assertTrue(insert(kiln.energy(), 40, true) == 40, "Cannot supply final rated tick");
            tick.run();
            tick.run();
            var out = slots.getItem(OUTPUT);
            h.assertTrue(out.is(item("white_ceramic_composite")) && out.getCount() == 1 && slots.getItem(0).isEmpty()
                    && kiln.energy().getAmount() == 20 && kiln.progress() == 0
                    && !kiln.saveWithoutMetadata(level.registryAccess()).contains("work_fraction"),
                    "Expected exactly one ceramic for 2000 FE with 20 FE left");
            h.succeed();
        });
    }

    private static ProcessingMachine place(GameTestHelper helper) {
        helper.setBlock(KILN, SinguloFabric.KILN);
        return (ProcessingMachine) helper.getLevel().getBlockEntity(helper.absolutePos(KILN));
    }

    private static long insert(EnergyStorage port, long amount, boolean commit) {
        try (Transaction tx = Transaction.openOuter()) {
            long accepted = port.insert(amount, tx);
            if (commit) tx.commit();
            return accepted;
        }
    }
}
