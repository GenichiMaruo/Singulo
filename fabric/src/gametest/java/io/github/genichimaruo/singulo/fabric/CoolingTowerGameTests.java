package io.github.genichimaruo.singulo.fabric;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

public final class CoolingTowerGameTests implements FabricGameTest {
    private static void checkCoolingProgress(GameTestHelper h, ServerPlayer player, int completed) {
        var manager = h.getLevel().getServer().getAdvancements();
        String parent = "circuit";
        for (String id : new String[]{"thermo", "compressor", "tower"}) {
            var goal = manager.get(SinguloFabric.id(id));
            h.assertTrue(goal != null && manager.tree().get(goal) != null
                    && goal.value().parent().orElseThrow().equals(SinguloFabric.id(parent)), "Wrong parent for " + id);
            h.assertTrue(player.getAdvancements().getOrStartProgress(goal).isDone() == (completed > 0),
                    "Wrong progress for " + id);
            parent = id;
            completed--;
        }
    }

    @GameTest(template = "singulo:cold_chain")
    public void coolingProgressFollowsActualPickupAndFormation(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 2, 5));
        // Both teleports leave the test structure. The milestone queries tracked players.
        var outside = pos.offset(34, 0, 0);
        var diagonal = pos.offset(24, 0, 24);
        var destinations = java.util.List.of(outside, diagonal);
        var added = new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        for (var target : destinations) {
            var chunk = new net.minecraft.world.level.ChunkPos(target);
            System.out.println("SINGULO_TOWER_TRACKING beforeTicket offset=" + target.subtract(pos)
                    + " loaded=" + level.areEntitiesLoaded(chunk.toLong()) + " ticking=" + level.isPositionEntityTicking(target));
            if (level.setChunkForced(chunk.x, chunk.z, true)) added.add(chunk);
        }
        h.startSequence().thenWaitUntil(() -> {
            for (var target : destinations) h.assertTrue(
                    level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(target))
                            && level.isPositionEntityTicking(target), "Waiting for cooling milestone player tracking");
        }).thenExecute(() -> {
            try {
                checkTowerMilestone(h, pos);
            } finally {
                for (var chunk : added) level.setChunkForced(chunk.x, chunk.z, false);
            }
        }).thenSucceed();
    }

    private static void checkTowerMilestone(GameTestHelper h, BlockPos pos) {
        var level = h.getLevel();
        var players = level.getServer().getPlayerList();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "CoolingPath"), false);
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        players.placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.teleportTo(pos.getX() - 1.5, pos.getY(), pos.getZ() + .5);
            checkCoolingProgress(h, player, 0);
            int count = 0;
            for (String id : new String[]{"thermoelectric_generator", "compressor", "cooling_tower_controller"}) {
                var drop = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), item(id, 1));
                h.assertTrue(level.addFreshEntity(drop), "Missing drop " + id);
                drop.playerTouch(player);
                player.inventoryMenu.broadcastChanges();
                h.assertTrue(drop.isRemoved() && player.getInventory().countItem(item(id, 1).getItem()) == 1,
                        "Failed to pick up " + id);
                checkCoolingProgress(h, player, Math.min(++count, 2));
            }

            var drawing = CoolingTower.blueprint(pos, Direction.EAST, 10);
            var corner = CoolingTower.position(pos, Direction.EAST, 0, 0, 0);
            drawing.forEach(level::setBlockAndUpdate);
            level.removeBlock(corner, false);
            var tower = (ProcessingMachine) level.getBlockEntity(pos);
            Runnable tick = () -> ProcessingMachine.tick(level, pos, level.getBlockState(pos), tower);
            tick.run();
            h.assertTrue(tower.towerHeight() == 0, "Incomplete base accepted");
            checkCoolingProgress(h, player, 2);

            // Re-read the real controller save to perform a fresh recognition on this tick.
            Runnable reload = () -> tower.loadWithComponents(tower.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            player.teleportTo(pos.getX() + 34.5, pos.getY(), pos.getZ() + .5);
            h.assertTrue(level.getEntitiesOfClass(ServerPlayer.class, player.getBoundingBox()).contains(player),
                    "Cooling milestone player not tracked at destination");
            level.setBlockAndUpdate(corner, drawing.get(corner));
            reload.run();
            tick.run();
            h.assertTrue(tower.towerHeight() == 10, "Tower did not form");
            checkCoolingProgress(h, player, 2);
            // Inside the original expanded box but outside a spherical 32-block radius.
            player.teleportTo(pos.getX() + 24.5, pos.getY(), pos.getZ() + 24.5);
            h.assertTrue(level.getEntitiesOfClass(ServerPlayer.class, player.getBoundingBox()).contains(player),
                    "Cooling milestone player not tracked at destination");
            tick.run();
            checkCoolingProgress(h, player, 2);
            reload.run();
            tick.run();
            checkCoolingProgress(h, player, 3);
        } finally {
            players.remove(player);
            channel.finishAndReleaseAll();
        }
    }

    @GameTest(template = "singulo:cold_chain")
    public void tenLevelTowerRunsConsecutiveNitrogenBatches(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 2, 5));
        CoolingTower.blueprint(pos, Direction.EAST, 10).forEach(level::setBlockAndUpdate);
        var tower = (ProcessingMachine) level.getBlockEntity(pos);
        var power = EnergyStorage.SIDED.find(level, pos, Direction.DOWN);
        int[] supplied = {0};
        h.onEachTick(() -> {
            if (tower.towerHeight() != 10) return;
            int ticks = supplied[0];
            h.assertTrue(tower.progress() == ticks % 10 && tower.nitrogenAmount() == mb(100 * (ticks / 10))
                    && power.getAmount() == 0, "Interrupted 2,500 FE/t nitrogen run after " + ticks + " ticks");
            if (ticks == 20) {
                h.succeed();
                return;
            }
            supply(h, tower, power, 2_500);
            supplied[0]++;
        });
    }

    @GameTest(template = "singulo:cold_chain")
    public void towerCanStopNitrogenAndStillMill(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 2, 5));
        CoolingTower.blueprint(pos, Direction.EAST, 10).forEach(level::setBlockAndUpdate);
        var tower = (ProcessingMachine) level.getBlockEntity(pos);
        var power = EnergyStorage.SIDED.find(level, pos, Direction.DOWN);
        var legacy = tower.saveWithoutMetadata(level.registryAccess());
        legacy.remove("make_free");
        tower.loadWithComponents(legacy, level.registryAccess());
        Runnable tick = () -> ProcessingMachine.tick(level, pos, level.getBlockState(pos), tower);
        tick.run();

        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var menu = (ProcessingMachineMenu) tower.createMenu(1, player.getInventory(), player);
        var client = ProcessingMachineMenu.client(1, player.getInventory(), tower.getScreenOpeningData(null));
        menu.addSlotListener(new ContainerListener() {
            @Override public void slotChanged(AbstractContainerMenu menu, int index, ItemStack stack) {}
            @Override public void dataChanged(AbstractContainerMenu menu, int index, int value) {
                client.setData(index, (short) value);
            }
        });
        int button = ProcessingMachineMenu.TOGGLE_MAKE_FREE;
        player.setPos(pos.getX() + 10, pos.getY(), pos.getZ());
        h.assertTrue(!menu.clickMenuButton(player, button), "Remote tower switch accepted");
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        menu.broadcastChanges();
        h.assertTrue(client.showsFreeSwitch() && client.makesFree() && !client.clickMenuButton(player, button),
                "Legacy towers must default to automatic production under server control");

        processPaidTicks(h, pos, tower, power, 10, 2_500, () -> h.runAfterDelay(2, () -> {
            supply(h, tower, power, 7_500);
            tick.run();
            h.assertTrue(tower.progress() == 1 && tower.nitrogenAmount() == mb(100)
                    && menu.clickMenuButton(player, button), "Could not stop the second nitrogen batch");
            menu.broadcastChanges();
            var saved = tower.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(client.showsFreeSwitch() && !client.makesFree() && saved.contains("make_free")
                    && !saved.getBoolean("make_free"), "Disabled state was not synchronized and saved");
            tower.loadWithComponents(saved, level.registryAccess());
            for (int i = 0; i < 20; i++) tick.run();
            menu.broadcastChanges();
            h.assertTrue(client.showsFreeSwitch() && !client.makesFree() && tower.progress() == 0
                    && power.getAmount() == 5_000 && tower.nitrogenAmount() == mb(100),
                    "Reload refunded spent FE or ran a disabled recipe");

            tower.inventory().setItem(0, new ItemStack(Items.BONE));
            tick.run();
            h.assertTrue(tower.progress() == 1 && menu.clickMenuButton(player, button), "Milling failed to start");
            tick.run();
            h.assertTrue(tower.progress() == 2 && menu.clickMenuButton(player, button), "Switch reset milling");
            for (int i = 0; i < 8; i++) tick.run();
            var meal = tower.inventory().removeItem(tower.outputSlot(), 64);
            h.assertTrue(meal.is(Items.BONE_MEAL) && meal.getCount() == 6 && tower.inventory().getItem(0).isEmpty()
                    && tower.nitrogenAmount() == mb(90) && power.getAmount() == 4_000,
                    "Wrong material, output or energy cost while skipping ingredient-free recipes");
            h.assertTrue(menu.clickMenuButton(player, button), "Could not restore automatic production");
            tick.run();
            menu.broadcastChanges();
            h.assertTrue(client.makesFree() && tower.progress() == 1 && power.getAmount() == 1_500
                    && tower.nitrogenAmount() == mb(90), "Automatic production did not start a fresh paid batch");

            level.setBlockAndUpdate(pos, SinguloFabric.KILN.defaultBlockState());
            var kiln = (ProcessingMachine) level.getBlockEntity(pos);
            var other = (ProcessingMachineMenu) kiln.createMenu(2, player.getInventory(), player);
            h.assertTrue(!menu.clickMenuButton(player, button) && !other.clickMenuButton(player, button)
                    && !kiln.saveWithoutMetadata(level.registryAccess()).contains("make_free"),
                    "Stale menu or other station accepted the tower switch");
            System.out.println("SINGULO_TOWER_SWITCH_OK legacy=on reload=off spent=2500 milling=6/10mB/1000FE resume=2500");
            h.succeed();
        }));
    }

    @GameTest(template = "singulo:cold_chain")
    public void towerPowerPausesPaidWorkAcrossReload(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 2, 5));
        CoolingTower.blueprint(pos, Direction.EAST, 10).forEach(level::setBlockAndUpdate);
        var tower = (ProcessingMachine) level.getBlockEntity(pos);
        var legacy = tower.saveWithoutMetadata(level.registryAccess());
        legacy.remove("enabled");
        tower.loadWithComponents(legacy, level.registryAccess());
        var power = EnergyStorage.SIDED.find(level, pos, Direction.DOWN);
        processPaidTicks(h, pos, tower, power, 10, 2_500, () -> h.runAfterDelay(2, () -> {
            var server = level.getServer();
            var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "TowerPower"), false);
            var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            var channel = new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            try {
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(pos.getX() - 1.5, pos.getY(), pos.getZ() + .5);
                player.getInventory().selected = 8;
                var menu = openTower(h, pos, player);
                int button = ProcessingMachineMenu.TOGGLE_POWER;
                h.assertTrue(menu.supportsPowerSwitch() && menu.powered() && menu.makesFree()
                        && tower.nitrogenAmount() == mb(100), "Legacy tower did not start enabled");
                player.setPos(pos.getX() - 10, pos.getY(), pos.getZ());
                h.assertTrue(!menu.clickMenuButton(player, button), "Distant power change");
                player.setPos(pos.getX() - 1.5, pos.getY(), pos.getZ() + .5);
                h.assertTrue(menu.clickMenuButton(player, button), "Could not pause automatic nitrogen");
                supply(h, tower, power, 2_500);
                ProcessingMachine.tick(level, pos, level.getBlockState(pos), tower);
                h.assertTrue(menu.makesFree() && !menu.powered() && tower.progress() == 0 && power.getAmount() == 2_500
                        && tower.nitrogenAmount() == mb(100) && menu.clickMenuButton(player, button),
                        "Paused tower ran the automatic recipe or lost its setting");
                h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_MAKE_FREE)
                        && menu.powered() && !menu.makesFree(), "Automatic production and power are independent");
                tower.inventory().setItem(0, new ItemStack(Items.BONE));
                for (int i = 0; i < 4; i++) ProcessingMachine.tick(level, pos, level.getBlockState(pos), tower);
                h.assertTrue(tower.progress() == 4 && menu.clickMenuButton(player, button), "Could not pause milling");
                supply(h, tower, power, 1_600);
                ProcessingMachine.tick(level, pos, level.getBlockState(pos), tower);
                var saved = tower.saveWithoutMetadata(level.registryAccess());
                h.assertTrue(saved.contains("enabled") && !saved.getBoolean("enabled") && !saved.getBoolean("make_free")
                        && !level.getBlockState(pos).getValue(ProcessingMachineBlock.LIT), "Tower power not saved or still lit");
                player.closeContainer();
                h.assertTrue(!menu.clickMenuButton(player, button), "Closed tower menu changed power");
                var restored = AcceleratorGameTests.reloadProcessor(h, pos);
                var reopened = openTower(h, pos, player);
                var client = ProcessingMachineMenu.client(reopened.containerId, player.getInventory(),
                        restored.getScreenOpeningData(player));
                // Opening the server menu already sent its initial values. Attach the mirror before
                // its own first broadcast, and keep all button actions on the player's live menu.
                var mirror = restored.createMenu(reopened.containerId, player.getInventory(), player);
                mirror.addSlotListener(new ContainerListener() {
                    @Override public void slotChanged(AbstractContainerMenu m, int i, ItemStack stack) {}
                    @Override public void dataChanged(AbstractContainerMenu m, int i, int value) {
                        client.setData(i, (short) value);
                    }
                });
                Runnable tick = () -> ProcessingMachine.tick(level, pos, level.getBlockState(pos), restored);
                tick.run();
                mirror.broadcastChanges();
                h.assertTrue(client.supportsPowerSwitch() && !client.powered() && !client.makesFree()
                        && !client.clickMenuButton(player, button) && client.statusKey().equals("gui.singulo.status.off")
                        && client.value(ProcessingMachineMenu.PROGRESS) == 4 && client.value(ProcessingMachineMenu.DURATION) == 10
                        && client.value(ProcessingMachineMenu.ENERGY) == 3_700 && restored.nitrogenAmount() == mb(100)
                        && restored.inventory().getItem(0).is(Items.BONE), "Paused work changed on reload");
                h.assertTrue(reopened.clickMenuButton(player, button), "Could not resume milling");
                for (int i = 0; i < 6; i++) tick.run();
                mirror.broadcastChanges();
                var output = restored.inventory().removeItem(restored.outputSlot(), 64);
                h.assertTrue(client.powered() && client.showsFreeSwitch() && !client.makesFree()
                        && output.is(Items.BONE_MEAL) && output.getCount() == 6 && restored.inventory().isEmpty()
                        && restored.energy().getAmount() == 3_100 && restored.nitrogenAmount() == mb(90),
                        "Resume charged the wrong work or changed the nitrogen switch");

                restored.inventory().setItem(0, new ItemStack(Items.BONE));
                tick.run();
                h.assertTrue(restored.progress() == 1 && reopened.clickMenuButton(player, button), "Second pause");
                level.setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
                tick.run();
                h.assertTrue(restored.state() == ProcessingMachine.OFF && restored.progress() == 1
                        && reopened.clickMenuButton(player, button), "Frame check overrode OFF");
                tick.run();
                h.assertTrue(restored.state() == ProcessingMachine.UNFORMED && restored.progress() == 0
                        && restored.energy().getAmount() == 3_000 && restored.nitrogenAmount() == mb(90)
                        && restored.inventory().getItem(0).is(Items.BONE), "Broken tower continued or refunded milling");
                level.setBlockAndUpdate(pos.below(), CoolingTower.BASE.defaultBlockState());
                h.assertTrue(reopened.clickMenuButton(player, button) && reopened.clickMenuButton(player, button),
                        "Repaired controller did not switch");
                for (int i = 0; i < 9; i++) tick.run();
                h.assertTrue(restored.progress() == 9 && restored.energy().getAmount() == 2_100
                        && restored.inventory().getItem(restored.outputSlot()).isEmpty(), "Reused canceled work");
                tick.run();
                var second = restored.inventory().removeItem(restored.outputSlot(), 64);
                h.assertTrue(second.is(Items.BONE_MEAL) && second.getCount() == 6 && restored.inventory().isEmpty()
                        && restored.nitrogenAmount() == mb(80) && restored.energy().getAmount() == 2_000, "Repair settlement");
                System.out.println("SINGULO_TOWER_POWER_OK legacy=on free=off saved=4+6 chargeOff=4100"
                        + " broken=cancelled repair=10 millingFE=2100 coolant=20mB output=12");
            } finally {
                player.closeContainer();
                server.getPlayerList().remove(player);
                channel.finishAndReleaseAll();
            }
            h.succeed();
        }));
    }

    private static ProcessingMachineMenu openTower(GameTestHelper h, BlockPos pos, ServerPlayer player) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(-.5, 0, 0), Direction.WEST, pos, false);
        h.assertTrue(player.getMainHandItem().isEmpty(), "Expected empty-hand interaction");
        player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        h.assertTrue(player.containerMenu instanceof ProcessingMachineMenu menu && menu.isCoolingTower()
                && menu.stillValid(player), "Controller did not open");
        return (ProcessingMachineMenu) player.containerMenu;
    }

    @GameTest(template = "singulo:cold_chain")
    public void towerQuenchesBothHandFedBuckets(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 2, 5));
        CoolingTower.blueprint(pos, Direction.EAST, 10).forEach(level::setBlockAndUpdate);
        var tower = (ProcessingMachine) level.getBlockEntity(pos);
        var power = EnergyStorage.SIDED.find(level, pos, Direction.DOWN);
        // Generate one batch normally. Allow the power port a fresh tick before paying for both jobs.
        processPaidTicks(h, pos, tower, power, 10, 2_500, () -> h.runAfterDelay(2, () -> {
            h.assertTrue(tower.nitrogenAmount() == mb(100), "Expected one paid nitrogen batch");
            var server = level.getServer();
            var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "TowerBuckets"), false);
            var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            var channel = new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            try {
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(pos.getX() - 1.5, pos.getY(), pos.getZ() + .5);
                player.getInventory().selected = 8;
                useBucket(h, pos, player, Items.WATER_BUCKET, true);
                useBucket(h, pos, player, Items.LAVA_BUCKET, false);
                // A blocked output must not select another automatic nitrogen job.
                h.assertTrue(player.containerMenu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_MAKE_FREE),
                        "Cannot pause nitrogen from the controller opened by the rejected bucket");
                player.closeContainer();
                tower.inventory().setItem(tower.outputSlot(), new ItemStack(Items.STICK, 64));
                supply(h, tower, power, 4_000);
                Runnable tick = () -> ProcessingMachine.tick(level, pos, level.getBlockState(pos), tower);
                tick.run();
                h.assertTrue(tower.state() == ProcessingMachine.OUTPUT_FULL && power.getAmount() == 4_000
                        && tower.nitrogenAmount() == mb(100), "Blocked bucket job spent resources");
                tower.inventory().setItem(tower.outputSlot(), ItemStack.EMPTY);
                for (int i = 0; i < 5; i++) tick.run();
                var saved = tower.saveWithoutMetadata(level.registryAccess());
                h.assertTrue(saved.getLong("tower_feed_water_droplets") == FluidConstants.BUCKET
                        && saved.getLong("tower_feed_lava_droplets") == 0 && power.getAmount() == 3_500
                        && tower.progress() == 5, "Bucket contents or paid work changed before reload");
                tower.loadWithComponents(saved, level.registryAccess());
                for (int i = 0; i < 15; i++) tick.run();
                var ice = tower.inventory().removeItem(tower.outputSlot(), 64);
                h.assertTrue(ice.is(Items.PACKED_ICE) && ice.getCount() == 1 && power.getAmount() == 2_000
                        && tower.nitrogenAmount() == mb(50), "Water bucket did not yield one correctly paid packed ice");

                useBucket(h, pos, player, Items.LAVA_BUCKET, true);
                for (int i = 0; i < 20; i++) tick.run();
                var obsidian = tower.inventory().removeItem(tower.outputSlot(), 64);
                h.assertTrue(obsidian.is(Items.OBSIDIAN) && obsidian.getCount() == 1 && power.getAmount() == 0
                        && tower.nitrogenAmount() == 0, "Lava bucket did not yield one correctly paid obsidian");
                var port = FluidStorage.SIDED.find(level, pos, Direction.DOWN);
                long partial = 7 * FluidConstants.BUCKET + 1;
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(port.insert(FluidVariant.of(Fluids.WATER), partial, tx) == partial, "Residual quenching feed");
                    tx.commit();
                }
                useBucket(h, pos, player, Items.WATER_BUCKET, false);
                player.closeContainer();
                h.assertTrue(tower.saveWithoutMetadata(level.registryAccess()).getLong("tower_feed_water_droplets") == partial,
                        "A bucket was partly accepted with one droplet too little space");
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(port.insert(FluidVariant.of(Fluids.WATER), FluidConstants.BUCKET, tx) == FluidConstants.BUCKET - 1,
                            "Wrong remaining space in shared feed");
                    tx.commit();
                }
                useBucket(h, pos, player, Items.WATER_BUCKET, false);
                h.assertTrue(tower.saveWithoutMetadata(level.registryAccess()).getLong("tower_feed_water_droplets") == 8 * FluidConstants.BUCKET,
                        "Full feed tank changed on bucket use");
                System.out.println("SINGULO_TOWER_BUCKETS_OK packed_ice=1 obsidian=1 nitrogen=100mB quench=4000FE reload=5 mixed=blocked partial=blocked full=blocked");
            } finally {
                player.closeContainer();
                server.getPlayerList().remove(player);
                channel.finishAndReleaseAll();
            }
            h.succeed();
        }));
    }

    private static void useBucket(GameTestHelper h, BlockPos pos, ServerPlayer player, Item bucket, boolean accepted) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(bucket));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(-.5, 0, 0), Direction.WEST, pos, false);
        player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        h.assertTrue(player.getMainHandItem().is(accepted ? Items.BUCKET : bucket) && player.getMainHandItem().getCount() == 1
                && player.getInventory().countItem(Items.BUCKET) == (accepted ? 1 : 0)
                && h.getLevel().getFluidState(pos.west()).isEmpty(), "Incorrect held bucket exchange or spilled fluid");
        if (accepted) h.assertTrue(player.containerMenu == player.inventoryMenu, "Successful feed opened the screen");
        else h.assertTrue(player.containerMenu instanceof ProcessingMachineMenu, "Rejected bucket lost normal menu access");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void stageTwoBuffersShareReceiptAcrossFacesAndReload(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        for (var block : java.util.List.of(SinguloFabric.CATALYTIC_REACTOR, SinguloFabric.COOLING_TOWER_CONTROLLER)) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            var top = EnergyStorage.SIDED.find(level, pos, Direction.UP);
            var side = EnergyStorage.SIDED.find(level, pos, Direction.WEST);
            h.assertTrue(top.getCapacity() == 100_000, "Wrong stage-two buffer for " + block);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(top.insert(10_001, tx) == 10_000, "Wrong simulated receipt for " + block);
            }
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(top.insert(6_000, tx) == 6_000 && side.insert(5_000, tx) == 4_000
                        && top.insert(1, tx) == 0, "Faces must share one 10,000 FE tick budget for " + block);
                tx.commit();
            }
            var saved = machine.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(saved.getInt("energy") == 10_000, "Aborted transfer changed stored energy");
            saved.putInt("energy", 99_999);
            machine.loadWithComponents(saved, level.registryAccess());
            h.assertTrue(top.getAmount() == 99_999, "Reload truncated stage-two energy for " + block);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(side.insert(2, tx) == 1, "Stage-two buffer overfilled");
                tx.commit();
            }
            machine.loadWithComponents(machine.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            h.assertTrue(top.getAmount() == 100_000, "Full stage-two buffer did not survive save and load");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void kilnAndAssemblerKeepOriginalPowerLimits(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, SinguloFabric.KILN.defaultBlockState());
        var kiln = EnergyStorage.SIDED.find(level, pos, Direction.UP);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(kiln.getCapacity() == 20_000 && kiln.insert(2_001, tx) == 2_000,
                    "A higher-stage recipe must not change the kiln's stage-one limits");
        }
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var assembler = (ProcessingMachine) level.getBlockEntity(pos);
        var port = EnergyStorage.SIDED.find(level, pos, Direction.UP);
        var station = ProcessingStation.PRECISION_ASSEMBLER;
        h.assertTrue(port.getCapacity() == 100_000 && station.receiveRate() == 4_000_000,
                "Assembler lost its independent reception limit");
        assembler.inventory().setItem(station.capacitySlot(), new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        supply(h, assembler, port, 1_000_000);
        var saved = assembler.saveWithoutMetadata(level.registryAccess());
        assembler.inventory().setItem(station.capacitySlot(), ItemStack.EMPTY);
        assembler.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(port.getCapacity() == 1_000_000 && port.getAmount() == 1_000_000
                && station.acceptsCapacity(assembler.inventory().getItem(station.capacitySlot())),
                "Reload lost the Mk1 capacity override or its stored FE");
        h.succeed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 800)
    public void towerTurnsPowerAndNitrogenIntoCoils(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(5, 2, 5));
        var controller = SinguloFabric.COOLING_TOWER_CONTROLLER;
        var back = Direction.EAST;
        level.setBlockAndUpdate(pos, controller.defaultBlockState().setValue(ProcessingMachineBlock.FACING, back.getOpposite()));
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var energy = EnergyStorage.SIDED.find(level, pos, Direction.DOWN);
        var nitrogenPort = FluidStorage.SIDED.find(level, pos, Direction.DOWN);
        h.assertTrue(energy != null && nitrogenPort != null, "Missing tower ports");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(nitrogenPort.insert(FluidVariant.of(SinguloFabric.NITROGEN), mb(1), tx) == 0, "Tower allowed external insertion into nitrogen output");
        }

        h.runAfterDelay(2, () -> {
            h.assertTrue(machine.towerHeight() == 0 && machine.state() == ProcessingMachine.UNFORMED, "Controller ran without a tower");
            for (int y = 0; y < 7; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
                Block required = CoolingTower.expected(x, y, z, 7, controller);
                if (required != null && required != controller)
                    level.setBlockAndUpdate(CoolingTower.position(pos, back, x, y, z), required.defaultBlockState());
            }
            var roof = CoolingTower.position(pos, back, 2, 6, 2);
            level.setBlockAndUpdate(roof, Blocks.AIR.defaultBlockState());
            h.runAfterDelay(22, () -> {
                h.assertTrue(CoolingTower.recognize(level, pos, controller) == 0, "Missing exhaust grate accepted");
                level.setBlockAndUpdate(roof, CoolingTower.GRATE.defaultBlockState());
                h.runAfterDelay(22, () -> {
                    h.assertTrue(machine.towerHeight() == 7, "Rotated seven-level original tower did not form");
                    // 20 / 1.4 rounds to 14 ticks at 1786 FE/t, power supplied through Fabric's actual port.
                    processPaidTicks(h, pos, machine, energy, 14, 1786, () -> {
                        h.assertTrue(amount(nitrogenPort) == mb(100) && energy.getAmount() == 0, "Nitrogen=" + amount(nitrogenPort) + " FE=" + energy.getAmount() + " status=" + machine.state() + " height=" + machine.towerHeight() + " progress=" + machine.progress());
                        var bag = machine.inventory();
                        bag.setItem(0, new ItemStack(Items.COPPER_INGOT, 8));
                        bag.setItem(1, new ItemStack(Items.REDSTONE, 4));
                        bag.setItem(2, item("steel_plate", 2));
                        bag.setItem(3, item("ceramic_substrate", 2));
                        var unit = new ItemStack(SinguloFabric.CONTROL_UNIT);
                        unit.set(SinguloFabric.USES, new io.github.genichimaruo.singulo.item.UsesData(15, 16, 0));
                        bag.setItem(4, unit);
                        // 600 / 1.4 rounds to 429 ticks; nitrogen is paid from this tower's own product tank.
                        h.runAfterDelay(2, () -> processPaidTicks(h, pos, machine, energy, 429, 300, () -> {
                            var consumed = bag.getItem(4).get(SinguloFabric.USES);
                            h.assertTrue(bag.getItem(machine.outputSlot()).is(item("superconducting_coil", 1).getItem())
                                    && bag.getItem(machine.outputSlot()).getCount() == 4 && amount(nitrogenPort) == mb(60)
                                    && bag.getItem(0).isEmpty() && bag.getItem(1).isEmpty() && bag.getItem(2).isEmpty() && bag.getItem(3).isEmpty()
                                    && bag.getItem(4).is(SinguloFabric.DEGRADED_CONTROL_UNIT) && consumed != null && consumed.repairs() == 1
                                    && energy.getAmount() == 0, "Coil recipe changed the item, fluid, use-count or energy cost");
                            var port = ItemStorage.SIDED.find(level, pos, Direction.DOWN);
                            var spent = ItemVariant.of(bag.getItem(4));
                            try (var tx = Transaction.openOuter()) {
                                h.assertTrue(port.extract(spent, 2, tx) == 1, "Cannot collect a blocked control unit");
                                tx.commit();
                            }
                            h.assertTrue(bag.getItem(4).isEmpty() && bag.getItem(machine.outputSlot()).getCount() == 4,
                                    "Extracting the degraded unit touched the coil output");
                            System.out.println("SINGULO_TOWER_RETURN_OK degraded=1 repairs=1 coils=4 nitrogen=60");
                            var coils = bag.removeItem(machine.outputSlot(), 4);
                            var plate = item("steel_plate", 1);
                            // The same four coils have two alternative uses; looking up a grid does not consume them.
                            var coil = coils.copyWithCount(1);
                            var cellGrid = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, java.util.List.of(
                                    plate.copy(), coil.copy(), plate.copy(), coil.copy(), item("basic_frame", 1), coil.copy(),
                                    plate.copy(), coil.copy(), plate.copy()));
                            var cell = level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,
                                    cellGrid, level).orElseThrow();
                            var craftedCell = cell.value().assemble(cellGrid, level.registryAccess());
                            h.assertTrue(cell.id().equals(SinguloFabric.id("crafting/smes_cell"))
                                    && craftedCell.is(SinguloFabric.SMES_CELL.asItem()) && craftedCell.getCount() == 1,
                                    "Four actual tower coils did not match the original SMES Cell grid");
                            var redstone = new ItemStack(Items.REDSTONE);
                            var circuit = item("basic_circuit", 1);
                            var grid = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, java.util.List.of(
                                    coils.split(1), plate, coils.split(1), redstone, circuit, redstone.copy(),
                                    coils.split(1), plate.copy(), coils.split(1)));
                            var mk1 = level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, level).orElseThrow();
                            h.assertTrue(mk1.id().equals(SinguloFabric.id("crafting/capacity_upgrade_1"))
                                    && mk1.value().assemble(grid, level.registryAccess()).is(SinguloFabric.CAPACITY_UPGRADE_1)
                                    && coils.isEmpty(), "Four actual tower coils did not match the original Mk1 grid");
                            mill(h, pos, machine, energy, nitrogenPort, new ItemStack(Items.BLAZE_ROD),
                                    Items.BLAZE_POWDER, 4, 50, () ->
                                mill(h, pos, machine, energy, nitrogenPort, new ItemStack(Items.BONE),
                                        Items.BONE_MEAL, 6, 40, () ->
                                    mill(h, pos, machine, energy, nitrogenPort, new ItemStack(Items.WHITE_WOOL),
                                            Items.STRING, 4, 30, () ->
                                        makeCable(h, pos, machine, energy, nitrogenPort, coil, () -> {
                                        level.setBlockAndUpdate(roof, Blocks.AIR.defaultBlockState());
                                        h.runAfterDelay(22, () -> {
                                            h.assertTrue(machine.towerHeight() == 0 && machine.state() == ProcessingMachine.UNFORMED
                                                    && amount(nitrogenPort) == mb(30), "A broken tower kept running or lost nitrogen");
                                            h.succeed();
                                        });
                                    }))));
                        }));
                    });
                });
            });
        });
    }

    private static void makeCable(GameTestHelper h, BlockPos pos, ProcessingMachine machine, EnergyStorage energy,
                                  net.fabricmc.fabric.api.transfer.v1.storage.Storage<FluidVariant> nitrogenPort,
                                  ItemStack coil, Runnable done) {
        var level = h.getLevel();
        var bag = machine.inventory();
        // An alternative use of a copy of the coil produced above, not another material source.
        bag.setItem(0, coil.copy());
        // The original 200-tick recipe runs in 143 paid ticks in this seven-level tower.
        h.runAfterDelay(2, () -> processPaidTicks(h, pos, machine, energy, 143, 200, () -> {
            var wire = bag.removeItem(machine.outputSlot(), 3);
            h.assertTrue(wire.is(item("superconducting_wire", 1).getItem()) && wire.getCount() == 3
                            && bag.getItem(0).isEmpty() && amount(nitrogenPort) == mb(30),
                    "The normal wire recipe changed the output, consumed input or nitrogen cost");
            var ceramic = item("white_ceramic_composite", 1);
            var grid = net.minecraft.world.item.crafting.CraftingInput.of(3, 1,
                    java.util.List.of(ceramic, wire.split(1), ceramic.copy()));
            var cable = level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,
                    grid, level).orElseThrow();
            var output = cable.value().assemble(grid, level.registryAccess());
            h.assertTrue(cable.id().equals(SinguloFabric.id("crafting/superconducting_cable"))
                            && output.is(SinguloFabric.SUPERCONDUCTING_CABLE.asItem()) && output.getCount() == 4,
                    "Tower wire did not match the original four-cable crafting recipe");
            done.run();
        }));
    }

    private static void mill(GameTestHelper h, BlockPos pos, ProcessingMachine machine, EnergyStorage energy,
                             net.fabricmc.fabric.api.transfer.v1.storage.Storage<FluidVariant> nitrogenPort,
                             ItemStack input, net.minecraft.world.item.Item output, int count, int remainingMb,
                             Runnable done) {
        var bag = machine.inventory();
        bag.setItem(0, input);
        h.runAfterDelay(2, () -> processPaidTicks(h, pos, machine, energy, 14, 100, () -> {
            var result = bag.removeItem(machine.outputSlot(), count);
            h.assertTrue(result.is(output) && result.getCount() == count && bag.getItem(0).isEmpty()
                            && amount(nitrogenPort) == mb(remainingMb),
                    "Cryogenic milling changed the output, consumed input or nitrogen cost: " + output);
            done.run();
        }));
    }

    private static long amount(net.fabricmc.fabric.api.transfer.v1.storage.Storage<FluidVariant> storage) {
        var nitrogen = FluidVariant.of(SinguloFabric.NITROGEN);
        try (var tx = Transaction.openOuter()) {
            return storage.extract(nitrogen, Long.MAX_VALUE, tx); // deliberately roll back the read
        }
    }

    private static long mb(int amount) { return amount * (FluidConstants.BUCKET / 1000); }
    private static ItemStack item(String id, int count) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)), count); }

    // Remote GameTest chunks can tick block entities intermittently. Pay a bounded batch via
    // the real energy port and drive the same production ticker; the empty buffer prevents extra native progress.
    private static void processPaidTicks(GameTestHelper h, BlockPos pos, ProcessingMachine machine,
                                         EnergyStorage storage, int remaining, int fe, Runnable done) {
        int batch = Math.min(remaining, ProcessingStation.COOLING_TOWER.receiveRate() / fe);
        supply(h, machine, storage, (long) batch * fe);
        for (int tick = 0; tick < batch; tick++)
            ProcessingMachine.tick(h.getLevel(), pos, h.getLevel().getBlockState(pos), machine);
        h.assertTrue(storage.getAmount() == 0, "The machine did not pay its advertised FE/t");
        if (remaining == batch) done.run();
        else h.runAfterDelay(2, () -> processPaidTicks(h, pos, machine, storage, remaining - batch, fe, done));
    }

    private static void supply(GameTestHelper h, ProcessingMachine machine, EnergyStorage storage, long amount) {
        try (var tx = Transaction.openOuter()) {
            long accepted = storage.insert(amount, tx);
            h.assertTrue(accepted == amount, "Power accepted=" + accepted + " requested=" + amount + " buffer=" + storage.getAmount()
                    + " state=" + machine.state() + " progress=" + machine.progress() + " levelTick=" + h.getLevel().getGameTime());
            tx.commit();
        }
    }
}
