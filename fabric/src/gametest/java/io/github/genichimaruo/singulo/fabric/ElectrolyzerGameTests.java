package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ElectrolyzerGameTests implements FabricGameTest {
    private static final long MB = FluidConstants.BUCKET / 1000;
    private static final BlockPos CENTER = new BlockPos(2, 2, 2);
    private static final BlockPos RESTART = new BlockPos(46, -57, 54);
    private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);
    private static final FluidVariant OXYGEN = FluidVariant.of(SinguloFabric.OXYGEN);
    private static final FluidVariant HYDROGEN = FluidVariant.of(SinguloFabric.HYDROGEN);

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnMenuShowsActualOxygenAndPaidRate(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(CENTER);
        h.setBlock(CENTER, SinguloFabric.KILN);
        var kiln = (ProcessingMachine) level.getBlockEntity(pos);
        var input = FluidStorage.SIDED.find(level, pos, Direction.UP);
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(input != null && input.insert(OXYGEN, 1000 * MB, tx) == 1000 * MB, "Cannot load oxygen");
            tx.commit();
        }
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        var menu = (ProcessingMachineMenu) kiln.createMenu(1, player.getInventory(), player);
        var client = ProcessingMachineMenu.client(1, player.getInventory(), kiln.getScreenOpeningData(null));
        for (var view : java.util.List.of(menu, client)) {
            h.assertTrue(view.getSlot(0).x == 60 && view.getSlot(1).x == 78 && view.getSlot(2).x == 128
                    && view.getSlot(0).y == 44 && view.getSlot(1).y == 44 && view.getSlot(2).y == 44
                    && view.upgradeSlot().x == 178 && view.upgradeSlot().y == 31
                    && !view.getSlot(2).mayPlace(new ItemStack(Items.COAL)), "Incorrect kiln layout or output slot");
        }
        kiln.inventory().setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        kiln.inventory().setItem(1, new ItemStack(Items.COAL));
        setEnergy(level, kiln, 2400);
        step(level, pos, kiln, 41);
        h.assertTrue(menu.value(ProcessingMachineMenu.PROGRESS) == 40 && menu.value(ProcessingMachineMenu.DURATION) == 80
                && menu.value(ProcessingMachineMenu.ENERGY) == 0 && menu.value(ProcessingMachineMenu.KILN_USAGE) == 60
                && menu.value(ProcessingMachineMenu.WATER_MB) == 1000 && menu.waterCapacityMb() == 8000
                && kiln.state() == ProcessingMachine.NO_POWER, "Paused kiln diverged from oxygen/energy tooltip values");
        setEnergy(level, kiln, 2400);
        step(level, pos, kiln, 40);
        var result = menu.getSlot(2).getItem();
        h.assertTrue(result.is(BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_ingot"))) && result.getCount() == 2
                && menu.value(ProcessingMachineMenu.ENERGY) == 0 && menu.value(ProcessingMachineMenu.WATER_MB) == 750
                && kiln.saveWithoutMetadata(level.registryAccess()).getLong("oxygen_input_droplets") == 750 * MB,
                "Expected two steel and 750 mB after 4800 FE");
        h.assertTrue(menu.quickMoveStack(player, 2).getCount() == 2 && menu.getSlot(2).getItem().isEmpty(),
                "Shift-click did not collect both ingots");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnPowerPreservesPaidOxygenSteelAfterRestart(GameTestHelper h) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var pos = phase.equals("standard") ? h.absolutePos(CENTER) : RESTART.above(4);
        level.getChunkAt(pos);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, SinguloFabric.KILN.defaultBlockState());
            var kiln = machine(level, pos);
            var legacy = kiln.saveWithoutMetadata(level.registryAccess());
            legacy.remove("enabled");
            legacy.putInt("energy", 3000);
            legacy.putLong("oxygen_input_droplets", 750 * MB);
            kiln.loadWithComponents(legacy, level.registryAccess());
            kiln.inventory().setItem(0, new ItemStack(Items.IRON_INGOT, 2));
            kiln.inventory().setItem(1, new ItemStack(Items.COAL));
            step(level, pos, kiln, 40);
            var menu = (ProcessingMachineMenu) kiln.createMenu(1, player.getInventory(), player);
            h.assertTrue(menu.supportsPowerSwitch() && menu.powered() && kiln.progress() == 40 && kiln.energy().getAmount() == 600
                    && level.getBlockState(pos).getValue(ProcessingMachineBlock.LIT), "Legacy kiln must start enabled");
            player.setPos(pos.getX() + 10, pos.getY(), pos.getZ());
            h.assertTrue(!menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Remote kiln switch");
            player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Cannot pause kiln");
            step(level, pos, kiln, 80);
            h.assertTrue(!menu.powered() && kiln.progress() == 40 && kiln.energy().getAmount() == 600
                    && menu.gasAmountMb() == 750 && !level.getBlockState(pos).getValue(ProcessingMachineBlock.LIT),
                    "Stopped kiln kept processing or emitting heat");
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(kiln.energy().insert(1800, tx) == 1800, "Stopped kiln rejected FE");
                tx.commit();
            }
            var canister = new ItemStack(SinguloFabric.FLUID_CANISTER);
            canister.set(SinguloFabric.CANISTER_FLUID, new FluidCanister.Contents(OXYGEN, 250 * MB));
            player.setItemInHand(InteractionHand.MAIN_HAND, canister);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            var use = UseBlockCallback.EVENT.invoker();
            h.assertTrue(use.interact(player, level, InteractionHand.MAIN_HAND, hit).consumesAction()
                    && FluidCanister.contents(player.getMainHandItem()).amount() == 0 && menu.gasAmountMb() == 1000,
                    "Cannot top up oxygen while off");
            h.assertTrue(use.interact(player, level, InteractionHand.MAIN_HAND, hit) == InteractionResult.PASS
                    && menu.gasAmountMb() == 1000, "Input oxygen must not drain to the canister");
            var saved = kiln.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(saved.contains("enabled") && !saved.getBoolean("enabled"), "Missing saved OFF state");
            if (phase.equals("standard")) kiln.loadWithComponents(saved, level.registryAccess());
        }
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        var kiln = machine(level, pos);
        var menu = (ProcessingMachineMenu) kiln.createMenu(2, player.getInventory(), player);
        var client = ProcessingMachineMenu.client(2, player.getInventory(), kiln.getScreenOpeningData(null));
        menu.addSlotListener(new ContainerListener() {
            @Override public void slotChanged(AbstractContainerMenu menu, int index, ItemStack stack) {}
            @Override public void dataChanged(AbstractContainerMenu menu, int index, int value) {
                client.setData(index, (short) value);
            }
        });
        step(level, pos, kiln, 80);
        menu.broadcastChanges();
        h.assertTrue(client.supportsPowerSwitch() && !client.powered() && client.statusKey().equals("gui.singulo.status.off")
                && client.value(ProcessingMachineMenu.POWER_USAGE) == 0 && client.value(ProcessingMachineMenu.ENERGY) == 2400
                && client.value(ProcessingMachineMenu.PROGRESS) == 40 && client.value(ProcessingMachineMenu.DURATION) == 80
                && client.gasAmountMb() == 1000 && !level.getBlockState(pos).getValue(ProcessingMachineBlock.LIT)
                && menu.getSlot(0).getItem().is(Items.IRON_INGOT) && menu.getSlot(0).getItem().getCount() == 2
                && menu.getSlot(1).getItem().is(Items.COAL) && menu.getSlot(1).getItem().getCount() == 1
                && menu.getSlot(2).getItem().isEmpty(), "Stopped kiln lost work, FE, oxygen or inputs");
        if (!phase.equals("seed")) {
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Cannot resume kiln");
            step(level, pos, kiln, 39);
            menu.broadcastChanges();
            h.assertTrue(client.powered() && client.value(ProcessingMachineMenu.POWER_USAGE) == 60 && kiln.progress() == 79
                    && kiln.energy().getAmount() == 60 && client.gasAmountMb() == 1000 && menu.getSlot(2).getItem().isEmpty(),
                    "Resuming charged again or paid oxygen early");
            step(level, pos, kiln, 2);
            var result = menu.getSlot(2).getItem();
            var saved = kiln.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(saved.getBoolean("enabled") && kiln.energy().getAmount() == 0 && kiln.progress() == 0
                    && saved.getLong("oxygen_input_droplets") == 750 * MB && menu.getSlot(0).getItem().isEmpty()
                    && menu.getSlot(1).getItem().isEmpty() && result.is(BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_ingot")))
                    && result.getCount() == 2, "Expected one batch for 4800 FE and 250 mB");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void electrolyzerFeedsOxygenSteelThroughPipe(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(CENTER);
        var recipeManager = level.getRecipeManager();
        for (var id : new String[]{"crafting/electrolyzer", "electrolyzer/hydrogen", "kiln/steel_ingot_from_oxygen"}) {
            h.assertTrue(recipeManager.byKey(SinguloFabric.id(id)).isPresent(), "Missing original recipe " + id);
        }
        h.setBlock(CENTER, SinguloFabric.ELECTROLYZER);
        h.setBlock(CENTER.east(), SinguloFabric.FLUID_PIPE);
        h.setBlock(CENTER.east(2), SinguloFabric.KILN);
        var electro = machine(level, pos);
        var kilnPos = pos.east(2);
        var kiln = machine(level, kilnPos);
        var input = port(level, pos);
        var kilnInput = port(level, kilnPos);
        h.assertTrue(electro.inventory().getSlotsForFace(Direction.UP).length == 0 && SinguloFabric.OXYGEN.getBucket() == Items.AIR
                && SinguloFabric.HYDROGEN.getBucket() == Items.AIR, "Electrolyzer gained item slots or placeable gas");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(input.insert(WATER, 600 * MB, tx) == 600 * MB
                    && input.insert(OXYGEN, 20 * MB, tx) == 0
                    && kilnInput.insert(WATER, 20 * MB, tx) == 0, "Fluid port accepted the wrong input");
            tx.commit();
        }
        // A saved energy buffer lets this test exercise precisely 60 + 80 real
        // machine ticks without coupling to a generator or the 2 kFE/t input cap.
        setEnergy(level, electro, 4_800);
        setEnergy(level, kiln, 4_800);
        kiln.inventory().setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        kiln.inventory().setItem(1, new ItemStack(Items.COAL));
        h.runAfterDelay(65, () -> {
            var e = electro.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(e.getLong("water_droplets") == 0 && e.getLong("hydrogen_droplets") == 600 * MB
                    && e.getLong("oxygen_droplets") == 0 && electro.energy().getAmount() == 0,
                    "Three batches must transfer only oxygen and preserve all hydrogen");
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(input.extract(HYDROGEN, 600 * MB, tx) == 600 * MB
                        && input.extract(OXYGEN, 1, tx) == 0 && input.extract(WATER, 1, tx) == 0,
                        "Gas ports must expose only intended outputs");
            }
            h.assertTrue(electro.saveWithoutMetadata(level.registryAccess()).getLong("hydrogen_droplets") == 600 * MB,
                    "Aborted extraction lost hydrogen");
            step(level, kilnPos, kiln, 80);
            var steel = kiln.inventory().getItem(2);
            h.assertTrue(steel.is(BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_ingot"))) && steel.getCount() == 2
                    && kiln.inventory().getItem(0).isEmpty() && kiln.inventory().getItem(1).isEmpty()
                    && kiln.energy().getAmount() == 0 && kiln.saveWithoutMetadata(level.registryAccess())
                    .getLong("oxygen_input_droplets") == 50 * MB, "Oxygen steel must cost 250 mB and 4,800 FE");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void electrolyzerBlocksAtomicallyAndResumesGasProductionAfterRestart(GameTestHelper h) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var pos = phase.equals("standard") ? h.absolutePos(CENTER) : RESTART;
        level.getChunkAt(pos);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(pos).add(0, 0, 1));
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, SinguloFabric.ELECTROLYZER.defaultBlockState());
            var machine = machine(level, pos);
            var data = machine.saveWithoutMetadata(level.registryAccess());
            data.remove("enabled"); // Existing electrolyzers have no power flag.
            data.putLong("water_droplets", 201 * MB);
            data.putLong("hydrogen_droplets", 8_000 * MB);
            data.putLong("oxygen_droplets", 12 * MB + 1);
            data.putInt("energy", 800);
            machine.loadWithComponents(data, level.registryAccess());
            step(level, pos, machine, 5);
            data = machine.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && machine.progress() == 0
                    && data.getInt("energy") == 800 && data.getLong("water_droplets") == 201 * MB
                    && data.getLong("oxygen_droplets") == 12 * MB + 1, "Full hydrogen must block both products without spending power");
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(port(level, pos).extract(HYDROGEN, 201 * MB, tx) == 201 * MB, "Could not clear hydrogen output");
                tx.commit();
            }
            step(level, pos, machine, 10);
            h.assertTrue(machine.progress() == 10 && machine.energy().getAmount() == 0, "Expected ten paid ticks");
            var menu = (ProcessingMachineMenu) machine.createMenu(1, player.getInventory(), player);
            h.assertTrue(menu.supportsPowerSwitch() && menu.powered(), "Legacy electrolyzer must start enabled");
            h.assertTrue(!menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER) && menu.powered(),
                    "Inactive menu paused the electrolyzer");
            player.containerMenu = menu;
            player.setPos(Vec3.atCenterOf(pos).add(10, 0, 0));
            h.assertTrue(!menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER) && menu.powered(),
                    "Remote player paused the electrolyzer");
            player.setPos(Vec3.atCenterOf(pos).add(0, 0, 1));
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER) && !menu.powered(),
                    "Cannot pause the paid electrolyzer batch");
            try (Transaction tx = Transaction.openOuter()) {
                h.assertTrue(machine.energy().insert(800, tx) == 800, "Cannot replenish the stopped electrolyzer");
                tx.commit();
            }
            step(level, pos, machine, 20);
            data = machine.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(data.contains("enabled") && !data.getBoolean("enabled") && machine.progress() == 10
                    && machine.energy().getAmount() == 800, "Stopped electrolyzer spent power or lost its pause");
            if (phase.equals("standard")) machine.loadWithComponents(data, level.registryAccess());
        }
        var machine = machine(level, pos);
        var menu = (ProcessingMachineMenu) machine.createMenu(2, player.getInventory(), player);
        player.containerMenu = menu;
        var client = ProcessingMachineMenu.client(2, player.getInventory(), machine.getScreenOpeningData(null));
        menu.addSlotListener(new ContainerListener() {
            @Override public void slotChanged(AbstractContainerMenu menu, int index, ItemStack stack) {}
            @Override public void dataChanged(AbstractContainerMenu menu, int index, int value) {
                client.setData(index, (short) value);
            }
        });
        h.assertTrue(!menu.clickMenuButton(player, 999) && !menu.powered(), "Invalid action resumed electrolysis");
        step(level, pos, machine, 20);
        menu.broadcastChanges();
        var data = machine.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(client.supportsPowerSwitch() && !client.powered() && client.statusKey().equals("gui.singulo.status.off")
                && client.value(ProcessingMachineMenu.DURATION) == 20 && client.value(ProcessingMachineMenu.PROGRESS) == 10
                && client.value(ProcessingMachineMenu.ENERGY) == 800 && !level.getBlockState(pos).getValue(ProcessingMachineBlock.LIT)
                && machine.progress() == 10 && data.getLong("water_droplets") == 201 * MB
                && data.getLong("hydrogen_droplets") == 7_799 * MB && data.getLong("oxygen_droplets") == 12 * MB + 1,
                "Paused electrolyzer lost its status, paid work, FE or exact tank contents");
        if (!phase.equals("seed")) {
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Cannot restart electrolysis");
            step(level, pos, machine, 9);
            menu.broadcastChanges();
            h.assertTrue(client.powered() && machine.progress() == 19 && machine.energy().getAmount() == 80,
                    "Resumed electrolysis did not preserve paid ticks");
            step(level, pos, machine, 1);
            data = machine.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(data.getBoolean("enabled") && machine.progress() == 0 && machine.energy().getAmount() == 0
                    && data.getLong("water_droplets") == MB && data.getLong("hydrogen_droplets") == 7_999 * MB
                    && data.getLong("oxygen_droplets") == 112 * MB + 1, "Completion did not update both products exactly once");
        }
        h.succeed();
    }

    private static ProcessingMachine machine(Level level, BlockPos p) { return (ProcessingMachine) level.getBlockEntity(p); }
    private static Storage<FluidVariant> port(Level level, BlockPos p) { return FluidStorage.SIDED.find(level, p, Direction.UP); }
    private static void setEnergy(Level level, ProcessingMachine m, int amount) {
        var data = m.saveWithoutMetadata(level.registryAccess());
        data.putInt("energy", amount);
        m.loadWithComponents(data, level.registryAccess());
    }
    private static void step(Level l, BlockPos p, ProcessingMachine m, int ticks) {
        for (int i = 0; i < ticks; i++) ProcessingMachine.tick(l, p, l.getBlockState(p), m);
    }
}
