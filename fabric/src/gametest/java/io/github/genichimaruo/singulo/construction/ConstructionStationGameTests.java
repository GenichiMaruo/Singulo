package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class ConstructionStationGameTests implements FabricGameTest, ModInitializer {
    private static ConstructionStationBlock stationBlock;
    private static ConstructionScaffoldBlock scaffoldBlock;
    private static io.github.genichimaruo.singulo.fabric.ShieldTower shieldTower;

    @Override public void onInitialize() {
        io.github.genichimaruo.singulo.android.PendingConstructionCargo.registerIsolatedDelivery();
        ConstructionStationBlockEntity.Protection protection = (level, pos, player) -> {
            if (player.getTags().contains("deny-observed-door-upper") && level.isLoaded(pos.below())
                    && level.getBlockState(pos.below()).is(Blocks.OAK_DOOR)) {
                player.addTag("door-upper-write-refused");
                return false;
            }
            return !player.getTags().contains("station-denied");
        };
        stationBlock = ConstructionStationBlock.registerIsolated(protection);
        scaffoldBlock = ConstructionScaffoldBlock.registerIsolated(protection);
        shieldTower = io.github.genichimaruo.singulo.fabric.ShieldTower.registerIsolated();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 240)
    public void installedModulesChargeOnlyTheAssignedCrewWithoutSpendingWorkReserve(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity station = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        stationBlock.setPlacedBy(level, pos, station.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        h.assertTrue(station.insert(actor, 0, card) == 1, "Could not stock the authored card");
        var menu = station.createMenu(73, actor.getInventory(), actor);
        actor.containerMenu = menu;
        var pickup = net.minecraft.world.inventory.ClickType.PICKUP;
        var wirelessType = BuiltInRegistries.ITEM.get(SinguloFabric.id("wireless_power_module"));
        var speedType = BuiltInRegistries.ITEM.get(SinguloFabric.id("mining_speed_module"));
        var antiType = BuiltInRegistries.ITEM.get(SinguloFabric.id("antigravity_module"));
        menu.setCarried(new ItemStack(wirelessType));
        menu.clicked(60, 0, pickup, actor);
        h.assertTrue(menu.getCarried().isEmpty() && station.module(5).is(wirelessType),
                "The last appended slot was not accessible to the owner");
        menu.setCarried(new ItemStack(antiType));
        menu.clicked(55, 0, pickup, actor);
        h.assertTrue(menu.getCarried().is(antiType) && station.module(0).isEmpty(), "Pit-only item entered construction");
        menu.setCarried(ItemStack.EMPTY);
        actor.getInventory().setItem(9, new ItemStack(speedType, 2));
        h.assertTrue(!menu.quickMoveStack(actor, 19).isEmpty() && station.module(0).is(speedType)
                && station.module(1).is(speedType) && actor.getInventory().getItem(9).isEmpty(), "Shift transfer lost or duplicated modules");
        h.assertTrue(!menu.quickMoveStack(actor, 56).isEmpty() && station.module(1).isEmpty(), "Could not retrieve a module by shift transfer");
        var original = station.saveWithoutMetadata(level.registryAccess());
        station.loadWithComponents(original, level.registryAccess());
        h.assertTrue(station.module(5).is(wirelessType) && station.module(0).is(speedType) && station.module(1).isEmpty()
                && station.item(0).has(ConstructionComponents.RECORD) && station.item(1).isEmpty()
                && station.removalFe() == 250 && station.removalSpeedPercent() == 150 && menu.value(ConstructionMenu.PLACE_FE) == 200,
                "Reload, slot identity or placement/removal balance changed");
        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var guestBlade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var state = new net.minecraft.nbt.CompoundTag();
        state.putBoolean("guard", true);
        state.putUUID("owner", actor.getUUID());
        state.putInt("charge", 1000);
        blade.readAdditionalSaveData(state);
        guestBlade.readAdditionalSaveData(state);
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        guestBlade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() + 2.5);
        guestBlade.setNoAi(true);
        level.addFreshEntity(blade);
        level.addFreshEntity(guestBlade);
        h.assertTrue(station.selectWorker(actor, blade) && station.startDryJob(actor, blade),
                "Could not bind the live owned worker to the authenticated job");
        try (var tx = Transaction.openOuter()) { station.power().insert(749, tx); tx.commit(); }
        guestBlade.receiveConstructionSiteCharge(station, 10);
        h.startSequence().thenIdle(12).thenExecute(() -> {
                    h.assertTrue(blade.charge() == 1000 && guestBlade.charge() == 1000 && station.power().getAmount() == 749,
                            "Wirelessly charged a foreign worker or spent the one-action reserve");
                    try (var tx = Transaction.openOuter()) { station.power().insert(1, tx); tx.commit(); }
                }).thenWaitUntil(() -> h.assertTrue(station.power().getAmount() == 250, "Server ticker did not pay exact 500 FE batch"))
                .thenExecute(() -> {
                    h.assertTrue(blade.charge() == 1140 && guestBlade.charge() == 1000 && station.dryProgress() == 0,
                            "Wrong wireless gain, foreign worker touched, or free placement");
                    h.assertTrue(menu.clickMenuButton(actor, ConstructionMenu.PAUSE), "Could not pause live charging job");
                    try (var tx = Transaction.openOuter()) { station.power().insert(500, tx); tx.commit(); }
                }).thenIdle(12).thenExecute(() ->
                    h.assertTrue(blade.charge() == 1140 && station.power().getAmount() == 750, "Paused station still charged the crew"))
                .thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 240)
    public void shieldTowerPowerProtectsExactAreaUntilExpiryOrCrownBreak(GameTestHelper h) {
        var level = h.getLevel();
        // Test the actual tower above the other tests so its real 32-block volume cannot affect them.
        var origin = h.absolutePos(new BlockPos(3, 2, 3)).above(100);
        var owner = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var back = Direction.EAST; // Formation is detected rather than inferred from default controller FACING.
        for (int x = 0; x < 5; x++) for (int y = 0; y < 9; y++) for (int z = 0; z < 5; z++) {
            var part = shieldTower.expected(x, y, z);
            if (part != null) level.setBlockAndUpdate(io.github.genichimaruo.singulo.fabric.ShieldTower.position(origin, back, x, y, z),
                    part.defaultBlockState());
        }
        var crown = io.github.genichimaruo.singulo.fabric.ShieldTower.position(origin, back, 2, 8, 2);
        var axis = io.github.genichimaruo.singulo.fabric.ShieldTower.position(origin, back, 2, 1, 2);
        var missing = io.github.genichimaruo.singulo.fabric.ShieldTower.position(origin, back, 1, 2, 2);
        var inside = axis.south(5);
        var outside = axis.south(33);
        level.setBlockAndUpdate(missing, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(inside, Blocks.SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(outside, Blocks.SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(origin.offset(-2, -1, 0), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(inside.offset(-2, -1, 0), Blocks.STONE.defaultBlockState());
        owner.setPos(origin.getX() - 1.5, origin.getY(), origin.getZ() + 0.5);
        guest.setPos(inside.getX() - 1.5, inside.getY(), inside.getZ() + 0.5);
        var tower = (io.github.genichimaruo.singulo.fabric.ShieldTower.Controller) level.getBlockEntity(origin);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("shield_permit")));
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(card, owner);
        var catalyst = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("singularity_core")));
        boolean permitInstalled = tower.install(owner, card), catalystInstalled = tower.install(owner, catalyst);
        h.assertTrue(permitInstalled && catalystInstalled && card.isEmpty() && catalyst.isEmpty(),
                "Shield slot transfer failed: permit=" + permitInstalled + "/" + card + ", catalyst=" + catalystInstalled + "/" + catalyst
                        + ", eligible=" + owner.isAlive() + "/" + owner.isSpectator() + "/" + owner.getAbilities().mayBuild
                        + ", liveOwner=" + (level.getPlayerByUUID(owner.getUUID()) == owner)
                        + ", distance=" + owner.distanceToSqr(origin.getCenter()) + ", interaction=" + level.mayInteract(owner, origin)
                        + ", loaded=" + level.isLoaded(origin));
        try (var tx = Transaction.openOuter()) { tower.power().insert(116_000, tx); tx.commit(); }
        h.startSequence().thenIdle(5).thenExecute(() -> {
                    h.assertTrue(!tower.formed() && tower.lastUsage() == 0 && tower.power().getAmount() == 116_000,
                            "Incomplete real shape activated or drew FE");
                    level.setBlockAndUpdate(missing, shieldTower.expected(1, 2, 2).defaultBlockState());
                }).thenWaitUntil(() -> h.assertTrue(tower.formed() && tower.protectionLevel() == 5, "Complete powered tower never formed"))
                .thenExecute(() -> {
                    h.assertTrue(tower.lastUsage() == 16384 && tower.power().getAmount() < 116_000
                                    && !tower.catalyst().getComponentsPatch().isEmpty(),
                            "Tower did not draw authentic radius² FE and age the real catalyst");
                    h.assertTrue(!io.github.genichimaruo.singulo.fabric.ShieldTower.locked(level, inside, owner)
                                    && io.github.genichimaruo.singulo.fabric.ShieldTower.locked(level, inside, guest)
                                    && !io.github.genichimaruo.singulo.fabric.ShieldTower.locked(level, outside, guest)
                                    && !guest.gameMode.destroyBlock(inside) && level.getBlockState(inside).is(Blocks.SANDSTONE),
                            "Powered tower lock did not map to permit ownership, radius or native block breaking");
                    h.assertTrue(io.github.genichimaruo.singulo.fabric.ShieldTower.protectsTerrain(level, inside)
                                    && !io.github.genichimaruo.singulo.fabric.ShieldTower.protectsTerrain(level, outside),
                            "Environmental protection must ignore owner permits and respect the live radius");
                    var saved = tower.saveWithoutMetadata(level.registryAccess());
                    tower.loadWithComponents(saved, level.registryAccess());
                    h.assertTrue(!io.github.genichimaruo.singulo.fabric.ShieldTower.locked(level, inside, guest)
                                    && io.github.genichimaruo.singulo.item.ShieldPermitItem.allows(tower.permit(), owner),
                            "Reload leaked an old runtime lock or lost the real permit");
                }).thenWaitUntil(() -> h.assertTrue(tower.protectionLevel() == 5, "Reloaded tower did not revalidate live formation and power"))
                .thenWaitUntil(() -> h.assertTrue(tower.power().getAmount() == 0, "Tower did not consume actual stored FE"))
                .thenIdle(2).thenExecute(() -> {
                    h.assertTrue(tower.protectionLevel() == 0 && guest.gameMode.destroyBlock(inside), "Expired FE still denied a native break");
                    try (var tx = Transaction.openOuter()) { tower.power().insert(100_000, tx); tx.commit(); }
                }).thenWaitUntil(() -> h.assertTrue(tower.protectionLevel() == 5, "Repowered tower did not reactivate"))
                .thenExecute(() -> {
                    guest.setPos(crown.getX() + 1.5, crown.getY(), crown.getZ() + 0.5);
                    h.assertTrue(guest.gameMode.destroyBlock(crown)
                            && !io.github.genichimaruo.singulo.fabric.ShieldTower.locked(level, inside, guest),
                            "Exact crown exception did not sever its own lock immediately");
                    level.setBlockAndUpdate(origin, Blocks.AIR.defaultBlockState());
                    h.assertTrue(tower.protectionLevel() == 0, "A replaced source retained its active lease");
                }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 420)
    public void stationMenuAuthorizesPauseResumeCancelWithoutRefund(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity start = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        stationBlock.setPlacedBy(level, pos, start.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 1, 3, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState(), BlockPos.ZERO.south(), Blocks.OAK_PLANKS.defaultBlockState(),
                        BlockPos.ZERO.south(2), Blocks.OAK_PLANKS.defaultBlockState())));

        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var state = new net.minecraft.nbt.CompoundTag();
        state.putBoolean("guard", true);
        state.putUUID("owner", actor.getUUID());
        state.putInt("charge", 1000);
        blade.readAdditionalSaveData(state);
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        level.addFreshEntity(blade);
        var guest = h.makeMockServerPlayerInLevel();
        guest.setPos(pos.getX() + 3.5, pos.getY(), pos.getZ() + 1.5);
        h.assertTrue(start.createMenu(62, guest.getInventory(), guest) == null, "Foreign client acquired the server menu");
        var menu = start.createMenu(63, actor.getInventory(), actor);
        h.assertTrue(menu != null && menu.slots.size() == 61 && menu.station().equals(pos) && menu.getSlot(55).index == 55 && menu.getSlot(55).getMaxStackSize() == 1,
                "Original slot layout, station opening data or reserved module index shifted");
        actor.containerMenu = menu;
        var pickup = net.minecraft.world.inventory.ClickType.PICKUP;
        menu.setCarried(card);
        menu.clicked(0, 0, pickup, actor);
        menu.setCarried(new ItemStack(Items.OAK_PLANKS, 8));
        menu.clicked(1, 0, pickup, actor);
        h.assertTrue(menu.getCarried().isEmpty() && start.item(1).getCount() == 8 && !start.item(0).isEmpty(),
                "Authorized stock transfer did not store the original counts/card");
        h.assertTrue(!menu.clickMenuButton(guest, ConstructionMenu.START) && !menu.pick(guest, blade.getUUID())
                && !menu.clickMenuButton(actor, 12), "Foreign input or an unavailable action was accepted");
        h.assertTrue(menu.clickMenuButton(actor, ConstructionMenu.SELECT)
                && !menu.pick(actor, java.util.UUID.randomUUID()) && menu.pick(actor, blade.getUUID()),
                "Manual crew selection was not tied to the current session and real owned worker");
        try (var tx = Transaction.openOuter()) { start.power().insert(800, tx); tx.commit(); }
        h.assertTrue(menu.clickMenuButton(actor, ConstructionMenu.START) && menu.value(7) == 1,
                "Owner START did not bind the real build executor");
        menu.clicked(0, 0, pickup, actor);
        h.assertTrue(menu.getCarried().isEmpty() && !start.item(0).isEmpty(), "Running card was extracted");
        var resumed = start.createMenu(64, actor.getInventory(), actor);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(start.dryProgress() == 1, "First block did not complete via START"))
                .thenExecute(() -> {
                    h.assertTrue(menu.clickMenuButton(actor, ConstructionMenu.PAUSE) && !menu.clickMenuButton(actor, ConstructionMenu.RESUME),
                            "PAUSE ignored in-flight return or allowed premature RESUME");
                    h.assertTrue(start.power().getAmount() == 600 && start.locked(0), "Pause refunded placed FE or unlocked the active card");
                    var saved = start.saveWithoutMetadata(level.registryAccess());
                    start.loadWithComponents(saved, level.registryAccess());
                    actor.containerMenu = resumed;
                    h.assertTrue(!menu.clickMenuButton(actor, ConstructionMenu.CANCEL)
                            && menu.quickMoveStack(actor, 1).isEmpty() && !menu.pick(actor, blade.getUUID()), "Stale menu retained authority");
                }).thenWaitUntil(() -> h.assertTrue(!blade.hasConstructionCargo() && resumed.value(0) == 11,
                        "Paused worker did not return unused stock"))
                .thenIdle(8).thenExecute(() -> {
                    h.assertTrue(start.dryProgress() == 1 && start.item(1).getCount() == 7 && start.power().getAmount() == 600,
                            "Pause resumed on its own or returned spent materials/FE");
                    h.assertTrue(resumed.clickMenuButton(actor, ConstructionMenu.RESUME), "Fresh owner session could not resume");
                }).thenWaitUntil(() -> h.assertTrue(start.dryProgress() == 2, "Real worker did not resume to the next recorded block"))
                .thenExecute(() -> {
                    h.assertTrue(resumed.clickMenuButton(actor, ConstructionMenu.CANCEL), "Fresh owner session could not cancel");
                    h.assertTrue(!resumed.clickMenuButton(actor, ConstructionMenu.RESUME), "Cancelled job resumed");
                }).thenWaitUntil(() -> h.assertTrue(!blade.hasConstructionCargo() && !start.locked(0), "Cancel did not finish the physical return"))
                .thenExecute(() -> {
                    var plan = start.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD).plan();
                    long actual = plan.drawing().keySet().stream().filter(p -> level.getBlockState(p).is(Blocks.OAK_PLANKS)).count();
                    h.assertTrue(actual == 2 && start.item(1).getCount() == 6 && start.power().getAmount() == 400 && !start.dryComplete(),
                            "Cancel reverted completed blocks, refunded paid FE, lost cargo or continued work");
                    resumed.clicked(0, 0, pickup, actor);
                    h.assertTrue(resumed.getCarried().getItem() instanceof ConstructionBlueprintItem && start.item(0).isEmpty(),
                            "Completed return did not unlock the original blueprint slot");
                    blade.discard();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 620)
    public void originalScaffoldCarriesRealWorkerAndRecoversOnlyItsAnchor(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity start = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        stationBlock.setPlacedBy(level, pos, start.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        h.assertTrue(start.insert(actor, 0, card) == 1, "Could not load the original authored card");
        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var state = new net.minecraft.nbt.CompoundTag();
        state.putBoolean("guard", true);
        state.putUUID("owner", actor.getUUID());
        state.putInt("charge", 1000);
        blade.readAdditionalSaveData(state);
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        level.addFreshEntity(blade);
        var guest = h.makeMockServerPlayerInLevel();
        guest.setPos(pos.getX() + 3.5, pos.getY(), pos.getZ() + 1.5);
        h.assertTrue(start.selectWorker(actor, blade), "Could not bind the real Android to its station");
        var approach = start.workerApproach(blade);
        var floor = approach.below();
        var unrelated = floor.west();
        var existing = level.getBlockState(unrelated);
        h.assertTrue(!start.stageScaffold(guest, blade, floor) && !start.stageScaffold(actor, blade, floor)
                && level.getBlockState(floor).is(Blocks.STONE), "Guest or authorized actor overwrote existing terrain");
        level.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
        guest.setPos(approach.getX() + 0.5, approach.getY(), approach.getZ() + 0.5);
        h.assertTrue(!start.stageScaffold(actor, blade, floor), "Occupied scaffold cell was installed");
        guest.setPos(pos.getX() + 3.5, pos.getY(), pos.getZ() + 1.5);
        actor.addTag("station-denied");
        h.assertTrue(!start.stageScaffold(actor, blade, floor), "Denied scaffold cell was installed");
        actor.removeTag("station-denied");
        h.assertTrue(start.stageScaffold(actor, blade, floor) && start.keepsScaffold(floor), "The genuine staging floor was not anchored");
        var anchor = (ConstructionScaffoldBlock.Anchor) level.getBlockEntity(floor);
        var anchorData = anchor.saveWithoutMetadata(level.registryAccess());
        var stationData = start.saveWithoutMetadata(level.registryAccess());
        start.loadWithComponents(stationData, level.registryAccess());
        anchor.loadWithComponents(anchorData, level.registryAccess());
        h.assertTrue(anchor.belongs(start) && start.keepsScaffold(floor) && !scaffoldBlock.recover(level, floor),
                "Reload lost the exact live station ownership or permitted premature cleanup");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(blade.onGround() && blade.blockPosition().equals(approach),
                        "Real Android did not stand on the scaffold at " + approach + "; actual " + blade.position()))
                .thenExecute(() -> {
                    h.assertTrue(start.cancelWorker(actor, blade.getUUID()) && !scaffoldBlock.recover(level, floor),
                            "Recovery removed floor under the Android");
                    blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
                    actor.addTag("station-denied");
                    h.assertTrue(!scaffoldBlock.recover(level, floor) && level.getBlockState(floor).is(scaffoldBlock),
                            "Revoked permission did not prevent recovery");
                    actor.removeTag("station-denied");
                    // A replacement at the same coordinates has a distinct identity, so original scheduled orphan recovery applies.
                    h.setBlock(relative, Blocks.AIR);
                    h.setBlock(relative, stationBlock);
                    ConstructionStationBlockEntity replacement = h.getBlockEntity(relative);
                    stationBlock.setPlacedBy(level, pos, replacement.getBlockState(), actor, ItemStack.EMPTY);
                    h.assertTrue(!anchor.belongs(replacement), "Replacement station inherited the old anchor");
                }).thenWaitUntil(() -> h.assertTrue(level.isEmptyBlock(floor), "Original scheduled tick did not recover the orphaned floor"))
                .thenExecute(() -> {
                    h.assertTrue(level.getBlockState(unrelated) == existing, "Cleanup altered unrelated terrain");
                    blade.discard();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 240)
    public void actualWorkerBuildsDrySlabBeforeWaterloggingRecordedCell(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity start = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        stationBlock.setPlacedBy(level, pos, start.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        var source = new BlockPos(1, 0, 1);
        card.set(ConstructionComponents.RECORD, new RecordedStructure(3, 1, 3, Direction.SOUTH,
                Map.of(source, Blocks.STONE_SLAB.defaultBlockState().setValue(
                            net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true), source.north(), Blocks.STONE.defaultBlockState(),
                        source.south(), Blocks.STONE.defaultBlockState(), source.east(), Blocks.STONE.defaultBlockState(),
                        source.west(), Blocks.STONE.defaultBlockState())));
        h.assertTrue(start.insert(actor, 0, card) == 1 && start.insert(actor, 1, new ItemStack(Items.WATER_BUCKET)) == 1
                        && start.insert(actor, 2, new ItemStack(Items.STONE_SLAB, 2)) == 2,
                "Could not insert recorded pool and genuine water bucket");
        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var state = new net.minecraft.nbt.CompoundTag();
        state.putBoolean("guard", true);
        state.putUUID("owner", actor.getUUID());
        state.putInt("charge", 1000);
        blade.readAdditionalSaveData(state);
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        level.addFreshEntity(blade);
        var plan = start.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD).plan();
        var target = plan.drawing().entrySet().stream().filter(e -> e.getValue().is(Blocks.STONE_SLAB)).findFirst().orElseThrow().getKey();
        var gap = target.west();
        for (var e : plan.drawing().entrySet()) {
            if (e.getValue().is(Blocks.STONE) && !e.getKey().equals(gap)) level.setBlockAndUpdate(e.getKey(), e.getValue());
        }
        level.setBlockAndUpdate(target.below(), Blocks.AIR.defaultBlockState());
        h.assertTrue(start.selectWorker(actor, blade) && start.startDryJob(actor, blade), "Could not start recorded waterlogged slab");
        try (var tx = Transaction.openOuter()) { start.power().insert(600, tx); tx.commit(); }
        h.startSequence().thenIdle(30).thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(target) && start.item(2).getCount() == 2
                            && start.item(1).is(Items.WATER_BUCKET) && start.power().getAmount() == 600,
                            "Unsupported base consumed items or energy");
                    level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
                }).thenWaitUntil(() -> h.assertTrue(level.getBlockState(target).is(Blocks.STONE_SLAB),
                        "Actual Android did not place dry slab; cargo=" + blade.constructionCargo() + " pos=" + blade.position()
                                + " target=" + target + " approach=" + start.workerApproach(blade)))
                .thenIdle(12).thenExecute(() -> {
                    h.assertTrue(level.getFluidState(target).isEmpty() && start.dryProgress() == 0 && !start.dryComplete()
                            && start.item(2).getCount() == 1 && start.item(1).is(Items.WATER_BUCKET) && start.power().getAmount() == 400,
                            "Dry base completed the order or open wall allowed a water debit");
                    level.setBlockAndUpdate(gap, Blocks.STONE.defaultBlockState());
                }).thenWaitUntil(() -> h.assertTrue(start.dryComplete(), "Closed pool did not waterlog and return the bucket"))
                .thenExecute(() -> {
                    h.assertTrue(plan.matches(level, target) && level.getFluidState(target).isSource() && start.dryProgress() == 1
                            && start.item(1).is(Items.BUCKET) && start.item(1).getCount() == 1 && start.item(2).getCount() == 1
                            && start.power().getAmount() == 200 && !blade.hasConstructionCargo(),
                            "Two-phase layout did not use one slab, one water bucket and two exact FE charges");
                    blade.discard();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 240)
    public void actualWorkerFillsEnclosedPoolAndReturnsPersistedBucket(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity start = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        stationBlock.setPlacedBy(level, pos, start.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        var source = new BlockPos(1, 0, 1);
        card.set(ConstructionComponents.RECORD, new RecordedStructure(3, 1, 3, Direction.SOUTH,
                Map.of(source, Blocks.WATER.defaultBlockState(), source.north(), Blocks.STONE.defaultBlockState(),
                        source.south(), Blocks.STONE.defaultBlockState(), source.east(), Blocks.STONE.defaultBlockState(),
                        source.west(), Blocks.STONE.defaultBlockState())));
        h.assertTrue(start.insert(actor, 0, card) == 1 && start.insert(actor, 1, new ItemStack(Items.WATER_BUCKET)) == 1,
                "Could not insert recorded pool and genuine water bucket");
        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var state = new net.minecraft.nbt.CompoundTag();
        state.putBoolean("guard", true);
        state.putUUID("owner", actor.getUUID());
        state.putInt("charge", 1000);
        blade.readAdditionalSaveData(state);
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        level.addFreshEntity(blade);
        var preview = start.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD);
        var plan = preview.plan();
        var target = plan.drawing().entrySet().stream().filter(e -> e.getValue().is(Blocks.WATER)).findFirst().orElseThrow().getKey();
        var missing = target.west();
        for (var e : plan.drawing().entrySet()) {
            if (e.getValue().is(Blocks.STONE) && !e.getKey().equals(missing))
                level.setBlockAndUpdate(e.getKey(), e.getValue());
        }
        h.assertTrue(start.selectWorker(actor, blade) && start.startDryJob(actor, blade),
                "Valid recorded pool job rejected");
        try (var tx = Transaction.openOuter()) { start.power().insert(400, tx); tx.commit(); }
        h.startSequence().thenIdle(25).thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(target) && start.item(1).is(Items.WATER_BUCKET)
                            && start.power().getAmount() == 400 && start.dryProgress() == 0,
                            "Open enclosure allowed a fill or charged materials");
                    level.setBlockAndUpdate(missing, Blocks.STONE.defaultBlockState());
                }).thenWaitUntil(() -> h.assertTrue(blade.constructionCargo().is(Items.WATER_BUCKET), "Water pickup not observed"))
                .thenExecute(() -> actor.addTag("station-denied"))
                .thenIdle(10).thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(target) && blade.constructionCargo().is(Items.WATER_BUCKET)
                            && start.power().getAmount() == 400, "Denied fill charged or put water into the world");
                    actor.removeTag("station-denied");
                }).thenWaitUntil(() -> h.assertTrue(blade.constructionCargo().is(Items.BUCKET),
                        "Real worker never filled the closed pool and retained its empty bucket; carry=" + blade.constructionCargo()
                                + " worker=" + blade.position() + " stand=" + start.workerApproach(blade)
                                + " pool=" + plan.pool(target) + " target=" + target))
                .thenExecute(() -> {
                    h.assertTrue(level.getFluidState(target).isSource() && start.item(1).isEmpty()
                            && start.power().getAmount() == 200 && start.dryProgress() == 1,
                            "Fill did not spend exactly one bucket of water and 200 FE");
                    var stationSave = start.saveWithoutMetadata(level.registryAccess());
                    var workerSave = new net.minecraft.nbt.CompoundTag();
                    blade.addAdditionalSaveData(workerSave);
                    start.loadWithComponents(stationSave, level.registryAccess());
                    blade.readAdditionalSaveData(workerSave);
                    h.assertTrue(blade.constructionCargo().is(Items.BUCKET) && start.item(1).isEmpty(),
                            "Reload duplicated or lost the residual bucket");
                }).thenWaitUntil(() -> h.assertTrue(start.dryComplete(), "Residual-bucket return did not finish"))
                .thenExecute(() -> {
                    h.assertTrue(start.item(1).is(Items.BUCKET) && start.item(1).getCount() == 1
                            && !blade.hasConstructionCargo() && start.power().getAmount() == 200 && !start.locked(0)
                            && level.getFluidState(target).isSource() && level.isEmptyBlock(missing.west()),
                            "The same empty bucket did not return, or water leaked/spent extra FE");
                    blade.discard();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 240)
    public void actualWorkerRollsBackDeniedDoorThenPlacesPair(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity start = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        stationBlock.setPlacedBy(level, pos, start.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        var lower = Blocks.OAK_DOOR.defaultBlockState();
        var upper = lower.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER);
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 2, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, lower, BlockPos.ZERO.above(), upper)));
        h.assertTrue(start.insert(actor, 0, card) == 1 && start.insert(actor, 1, new ItemStack(Items.OAK_DOOR, 3)) == 3,
                "Could not insert recorded pair and real doors");
        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var state = new net.minecraft.nbt.CompoundTag();
        state.putBoolean("guard", true);
        state.putUUID("owner", actor.getUUID());
        state.putInt("charge", 1000);
        blade.readAdditionalSaveData(state);
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        level.addFreshEntity(blade);
        h.assertTrue(start.selectWorker(actor, blade), "Could not recruit actual paired-build worker");
        var plan = start.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD).plan();
        var target = plan.parts(0).getFirst();
        try (var tx = Transaction.openOuter()) { start.power().insert(400, tx); tx.commit(); }
        actor.addTag("deny-observed-door-upper");
        h.assertTrue(start.startDryJob(actor, blade), "Valid recorded door job rejected");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(actor.getTags().contains("door-upper-write-refused"),
                        "Did not observe permission denial at the upper write after temporarily setting the lower"))
                .thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(target) && level.isEmptyBlock(target.above())
                            && blade.constructionCargo().getCount() == 1 && start.power().getAmount() == 400 && start.dryProgress() == 0,
                            "Rejected upper write did not restore both positions, cargo and FE");
                    actor.removeTag("deny-observed-door-upper");
                    level.setBlockAndUpdate(target.above(), Blocks.STONE.defaultBlockState());
                }).thenIdle(8).thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(target) && level.getBlockState(target.above()).is(Blocks.STONE)
                            && blade.constructionCargo().is(Items.OAK_DOOR) && start.power().getAmount() == 400,
                            "A superseded upper cell was replaced or charged");
                    level.setBlockAndUpdate(target.above(), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(target.below(), Blocks.AIR.defaultBlockState());
                }).thenIdle(8).thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(target) && level.isEmptyBlock(target.above())
                            && blade.constructionCargo().is(Items.OAK_DOOR) && start.power().getAmount() == 400,
                            "Removing the original door support did not stop work");
                    level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
                }).thenWaitUntil(() -> h.assertTrue(start.dryComplete(), "Authorized door pair did not finish"))
                .thenExecute(() -> {
                    h.assertTrue(plan.matches(level, target) && start.dryProgress() == 1 && start.power().getAmount() == 200
                            && start.item(1).getCount() == 2 && !blade.hasConstructionCargo() && !start.locked(0),
                            "Door halves did not complete together for one door and 200 FE");
                    blade.discard();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 240)
    public void actualWorkerCompletesAutomaticRecordedDryLayers(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity start = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        stationBlock.setPlacedBy(level, pos, start.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 2, 2, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState(), BlockPos.ZERO.south(), Blocks.OAK_PLANKS.defaultBlockState(),
                        BlockPos.ZERO.above(), Blocks.STONE.defaultBlockState())));
        h.assertTrue(start.insert(actor, 0, card) == 1 && start.insert(actor, 1, new ItemStack(Items.OAK_PLANKS, 8)) == 8,
                "Actual permitted stock insertion failed");
        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var state = new net.minecraft.nbt.CompoundTag();
        state.putBoolean("guard", true);
        state.putUUID("owner", actor.getUUID());
        state.putInt("charge", 1000);
        blade.readAdditionalSaveData(state);
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        level.addFreshEntity(blade);
        h.assertTrue(start.insert(actor, 2, new ItemStack(Items.STONE, 4)) == 4 && start.selectWorker(actor, blade),
                "Mixed plan could not recruit an actual worker");
        var plan = start.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD).plan();
        var upper = plan.parts(1).getFirst();
        try (var tx = Transaction.openOuter()) { start.power().insert(1000, tx); tx.commit(); }
        h.assertTrue(start.startDryJob(actor, blade), "Could not start one authenticated dry job");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(start.dryProgress() >= 1, "First dry block never placed"))
                .thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(upper) && start.dryLayer() == 0, "Upper layer advanced before the lower layer");
                    var saved = start.saveWithoutMetadata(level.registryAccess());
                    start.loadWithComponents(saved, level.registryAccess());
                }).thenWaitUntil(() -> h.assertTrue(start.dryComplete(), "Automatic build stuck at layer " + start.dryLayer()
                        + " completed=" + start.dryProgress() + " worker=" + blade.position() + " cargo=" + blade.constructionCargo()
                        + " stand=" + start.workerApproach(blade) + " upper=" + upper))
                .thenExecute(() -> {
                    h.assertTrue(plan.drawing().entrySet().stream().allMatch(e -> level.getBlockState(e.getKey()) == e.getValue())
                            && start.dryProgress() == 3 && start.dryLayer() == 2 && start.item(1).getCount() == 6
                            && start.item(2).getCount() == 3 && start.power().getAmount() == 400
                            && !blade.hasConstructionCargo() && !start.locked(0),
                            "Autonomous build finished without exact physical progress and material/FE conservation");
                    blade.discard();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 240)
    public void realWorkerPlacesAuthorizedDryCellOnce(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity start = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        stationBlock.setPlacedBy(level, pos, start.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 1, 3, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState(), BlockPos.ZERO.south(), Blocks.OAK_PLANKS.defaultBlockState(),
                        BlockPos.ZERO.south(2), Blocks.OAK_PLANKS.defaultBlockState())));
        h.assertTrue(start.insert(actor, 0, card) == 1 && start.insert(actor, 1, new ItemStack(Items.OAK_PLANKS, 8)) == 8,
                "Actual permitted stock insertion failed");
        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var state = new net.minecraft.nbt.CompoundTag();
        state.putBoolean("guard", true);
        state.putUUID("owner", actor.getUUID());
        state.putInt("charge", 1000);
        blade.readAdditionalSaveData(state);
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        level.addFreshEntity(blade);
        h.assertTrue(start.selectWorker(actor, blade) && start.reservePickup(actor, blade, 1, 64)
                && !start.reservePickup(actor, blade, 1, 3) && !blade.hasConstructionCargo() && start.item(1).getCount() == 8,
                "A reservation duplicated ownership, bypassed plan quantity, or prematurely removed stock");
        var plan = start.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD).plan();
        var target = plan.controller;
        var stand = target.west();
        h.assertTrue(plan.part(target) == Blocks.OAK_PLANKS.defaultBlockState() && level.isEmptyBlock(target),
                "Fixture did not select a real recorded cell: " + target);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(blade.hasConstructionCargo(), "Worker never picked up real stock"))
                .thenExecute(() -> {
                    h.assertTrue(start.orderDryPlacement(actor, blade, target, stand), "Valid dry instruction was rejected");
                    h.assertTrue(!start.orderDryPlacement(actor, blade, target, stand), "Duplicate instruction accepted");
                }).thenIdle(35).thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(target) && blade.constructionCargo().getCount() == 3 && start.dryProgress() == 0,
                            "Unpowered work wrote a block or removed cargo");
                    actor.addTag("station-denied");
                    try (var tx = Transaction.openOuter()) {
                        start.power().insert(400, tx);
                        tx.commit();
                    }
                }).thenIdle(10).thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(target) && blade.constructionCargo().getCount() == 3 && start.power().getAmount() == 400,
                            "Denied work charged resources or wrote into the world");
                    actor.removeTag("station-denied");
                    level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
                }).thenIdle(10).thenExecute(() -> {
                    h.assertTrue(level.getBlockState(target).is(Blocks.STONE) && blade.constructionCargo().getCount() == 3
                            && start.power().getAmount() == 400, "Changed target overwritten or charged");
                    level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
                    var record = start.saveWithoutMetadata(level.registryAccess());
                    start.loadWithComponents(record, level.registryAccess());
                }).thenWaitUntil(() -> h.assertTrue(level.getBlockState(target).is(Blocks.OAK_PLANKS),
                        "Authorized worker never executed the saved job at " + target + " stand=" + stand + " position=" + blade.position()))
                .thenExecute(() -> {
                    h.assertTrue(start.power().getAmount() == 200 && blade.constructionCargo().getCount() == 2 && start.dryProgress() == 1,
                            "A dry cell did not spend exactly one block and 200 FE");
                    var saved = start.saveWithoutMetadata(level.registryAccess());
                    start.loadWithComponents(saved, level.registryAccess());
                    h.assertTrue(start.dryProgress() == 1 && !start.orderDryPlacement(actor, blade, target, stand),
                            "Reload lost progress or scheduled the same completed cell again");
                    h.assertTrue(start.cancelWorker(actor, blade.getUUID()), "Could not return the remainder after partial job");
                }).thenWaitUntil(() -> h.assertTrue(!blade.hasConstructionCargo(), "Remainder not returned"))
                .thenExecute(() -> {
                    h.assertTrue(start.item(1).getCount() == 7 && start.power().getAmount() == 200,
                            "Cancel duplicated or consumed remaining stock/energy");
                    blade.discard();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 240)
    public void actualWorkerPicksUpOnceAndReturnsPersistedConstructionCargo(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity start = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        stationBlock.setPlacedBy(level, pos, start.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 1, 3, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState(), BlockPos.ZERO.south(), Blocks.OAK_PLANKS.defaultBlockState(),
                        BlockPos.ZERO.south(2), Blocks.OAK_PLANKS.defaultBlockState())));
        h.assertTrue(start.insert(actor, 0, card) == 1 && start.insert(actor, 1, new ItemStack(Items.OAK_PLANKS, 8)) == 8,
                "Actual permitted stock insertion failed");
        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var state = new net.minecraft.nbt.CompoundTag();
        state.putBoolean("guard", true);
        state.putUUID("owner", actor.getUUID());
        state.putInt("charge", 1000);
        blade.readAdditionalSaveData(state);
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        level.addFreshEntity(blade);
        h.assertTrue(start.selectWorker(actor, blade) && start.reservePickup(actor, blade, 1, 64)
                && !start.reservePickup(actor, blade, 1, 3) && !blade.hasConstructionCargo() && start.item(1).getCount() == 8,
                "A reservation duplicated ownership, bypassed plan quantity, or prematurely removed stock");
        var parkedReserve = start.saveWithoutMetadata(level.registryAccess());
        h.setBlock(relative, Blocks.AIR);
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity pickupStation = h.getBlockEntity(relative);
        pickupStation.loadWithComponents(parkedReserve, level.registryAccess());
        h.assertTrue(pickupStation.custodyIdentity().equals(blade.constructionStationIdentity()) && pickupStation.workerApproach(blade) != null,
                "Same station save/load lost binding");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(blade.hasConstructionCargo(), "Pickup did not complete at " + blade.position() + " target=" + pickupStation.workerApproach(blade)
                + " bound=" + blade.constructionStation() + " active=" + blade.active() + " path=" + blade.getNavigation().getPath()
                + " reservation=" + pickupStation.saveWithoutMetadata(level.registryAccess()).get("fabric_worker_reservations")))
                .thenExecute(() -> {
                    h.assertTrue(blade.constructionCargo().getCount() == 3 && pickupStation.item(1).getCount() == 5,
                            "Actual pickup should move exactly the plan's three blocks once");
                    var five = pickupStation.take(actor, 1, 64);
                    h.assertTrue(five.getCount() == 5, "Unused physical stock is missing");
                    for (int slot = 1; slot < ConstructionStationBlockEntity.SLOTS; slot++)
                        h.assertTrue(pickupStation.insert(actor, slot, new ItemStack(Items.OBSIDIAN, 64)) == 64,
                                "Could not fill station to check blocked returns");
                    h.assertTrue(pickupStation.cancelWorker(actor, blade.getUUID()) && pickupStation.locked(0),
                            "Cancel skipped outstanding custody");
                    var savedWorker = new net.minecraft.nbt.CompoundTag();
                    blade.addAdditionalSaveData(savedWorker);
                    blade.readAdditionalSaveData(savedWorker);
                    pickupStation.workerArrived(blade);
                    h.assertTrue(blade.constructionCargo().getCount() == 3 && pickupStation.locked(0),
                            "Full storage dropped, duplicated or unlocked held cargo after reload");
                    var checkpoint = pickupStation.saveWithoutMetadata(level.registryAccess());
                    h.setBlock(relative, Blocks.AIR);
                    h.setBlock(relative, stationBlock);
                    ConstructionStationBlockEntity restored = h.getBlockEntity(relative);
                    restored.loadWithComponents(checkpoint, level.registryAccess());
                    h.assertTrue(restored.take(actor, 2, 64).is(Items.OBSIDIAN), "Could not free the fallback stock slot");
                    blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
                    h.assertTrue(restored.item(2).isEmpty() && blade.hasConstructionCargo(),
                            "A remote worker returned cargo without reaching the approach");
                }).thenWaitUntil(() -> h.assertTrue(!blade.hasConstructionCargo(), "Returning worker did not complete pickup return at " + blade.position()))
                .thenExecute(() -> {
                    ConstructionStationBlockEntity restored = h.getBlockEntity(relative);
                    h.assertTrue(blade.constructionStation() == null && !restored.locked(0)
                            && restored.item(1).is(Items.OBSIDIAN) && restored.item(2).getCount() == 3
                            && restored.item(2).is(Items.OAK_PLANKS) && restored.item(2).getCount() + 5 == 8,
                            "Actual restored cancellation did not return the single physical cargo to available stock");
                    restored.workerArrived(blade);
                    h.assertTrue(restored.item(2).getCount() == 3 && level.isEmptyBlock(pos.south(2)),
                            "Repeated arrival duplicated cargo or placed blocks");
                    blade.discard();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 240)
    public void ownedAndroidBindsRealStationAndCancelsWithoutChangingGuard(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(7, 2, 6);
        var pos = h.absolutePos(relative);
        for (var p : BlockPos.betweenClosed(pos.offset(-6, -1, -5), pos.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        h.setBlock(relative, stationBlock);
        ConstructionStationBlockEntity be = h.getBlockEntity(relative);
        var actor = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        actor.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 1.5);
        guest.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 2.5);
        stationBlock.setPlacedBy(level, pos, be.getBlockState(), actor, ItemStack.EMPTY);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        h.assertTrue(be.insert(actor, 0, card) == 1, "Could not load authored plan into real station");
        var bladeType = BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        var before = new net.minecraft.nbt.CompoundTag();
        before.putBoolean("guard", true);
        before.putUUID("owner", actor.getUUID());
        before.putInt("mode", io.github.genichimaruo.singulo.android.RuinAndroid.MODE_FOLLOW);
        before.putInt("charge", 1000);
        var items = new net.minecraft.nbt.CompoundTag();
        var slots = new ListTag();
        var personal = (net.minecraft.nbt.CompoundTag) new ItemStack(Items.STONE, 2).save(level.registryAccess());
        personal.putByte("Slot", (byte) 5);
        slots.add(personal);
        items.put("Items", slots);
        before.put("items", items);
        blade.readAdditionalSaveData(before.copy());
        blade.setPos(pos.getX() - 4.5, pos.getY(), pos.getZ() - 0.5);
        level.addFreshEntity(blade);
        h.assertTrue(blade.canBuild(actor.getUUID()) && !blade.canBuild(guest.getUUID()), "Authentic guard failed owner eligibility");
        h.assertTrue(!be.selectWorker(guest, blade) && !blade.setWorkEnabled(guest, false),
                "Guest changed the work target or enabled flag");
        h.assertTrue(blade.setWorkEnabled(actor, false) && !be.selectWorker(actor, blade), "Work-disabled guard could be assigned");
        var disabled = new net.minecraft.nbt.CompoundTag();
        blade.addAdditionalSaveData(disabled);
        h.assertTrue(!disabled.getBoolean("work") && disabled.getCompound("items").equals(items), "Saved work flag or private cargo changed");

        var program = before.copy();
        program.putInt("mode", 4); // Original program mode is not yet executable in Fabric.
        blade.readAdditionalSaveData(program);
        var programAfter = new net.minecraft.nbt.CompoundTag();
        blade.addAdditionalSaveData(programAfter);
        h.assertTrue(!be.selectWorker(actor, blade) && programAfter.getInt("mode") == 4, "Unported controller program was overwritten");
        var escrow = before.copy();
        escrow.putUUID("escrow_request", java.util.UUID.randomUUID());
        escrow.putUUID("escrow_owner", actor.getUUID());
        escrow.putString("escrow_dimension", level.dimension().location().toString());
        blade.readAdditionalSaveData(escrow);
        var escrowAfter = new net.minecraft.nbt.CompoundTag();
        blade.addAdditionalSaveData(escrowAfter);
        h.assertTrue(!be.selectWorker(actor, blade) && escrowAfter.getUUID("escrow_request").equals(escrow.getUUID("escrow_request"))
                && escrowAfter.getCompound("items").equals(items), "Escrow guard was reassigned or lost custody");
        blade.readAdditionalSaveData(before);
        h.assertTrue(be.selectWorker(actor, blade) && be.locked(0) && pos.equals(blade.constructionStation()),
                "Real owned guard did not bind to station");
        var bound = new net.minecraft.nbt.CompoundTag();
        blade.addAdditionalSaveData(bound);
        h.assertTrue(bound.getInt("construction_personal") == 1 && bound.getCompound("items").equals(items),
                "Personal carry was not isolated from construction cargo");
        blade.readAdditionalSaveData(bound);
        var target = be.workerApproach(blade);
        h.assertTrue(target != null && pos.equals(blade.constructionStation()), "Saved binding lost its authentic staging approach");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(blade.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(target)) < 2.25,
                "Worker " + blade.position() + " did not reach " + target + "; valid=" + be.hasAuthorizedWorker(blade)
                + ", active=" + blade.active() + ", state=" + blade.state() + ", path=" + blade.getNavigation().getPath())).thenExecute(() -> {
            h.assertTrue(!be.cancelWorker(guest, blade.getUUID()) && be.cancelWorker(actor, blade.getUUID())
                    && blade.constructionStation() == null && !be.locked(0), "Cancellation did not clean up goal and slot lock");
            var after = new net.minecraft.nbt.CompoundTag();
            blade.addAdditionalSaveData(after);
            h.assertTrue(after.getInt("mode") == io.github.genichimaruo.singulo.android.RuinAndroid.MODE_FOLLOW
                    && after.getBoolean("guard") && after.getUUID("owner").equals(actor.getUUID())
                    && after.getCompound("items").equals(items) && !after.contains("construction_station")
                    && level.isEmptyBlock(pos.south(2)), "Goal changed follow/guard custody or placed a block");
            blade.discard();
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void constructionStationPreservesOwnershipStockAndParkedOrigin(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(1, 2, 1);
        h.setBlock(pos, stationBlock);
        var abs = h.absolutePos(pos);
        var actor = h.makeMockServerPlayerInLevel();
        var other = h.makeMockServerPlayerInLevel();
        actor.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 2);
        other.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 2.5);
        ConstructionStationBlockEntity be = h.getBlockEntity(pos);
        stationBlock.setPlacedBy(level, abs, be.getBlockState(), actor, ItemStack.EMPTY);
        be.claim(other);
        var card = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("construction_blueprint")));
        h.assertTrue(actor.getUUID().equals(be.owner()) && be.insert(actor, 0, card) == 0,
                "Placement owner could be stolen or blank card was accepted");
        card.set(ConstructionComponents.KIND, "recorded");
        card.set(ConstructionComponents.RECORD, new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        var materials = new ItemStack(Items.OAK_PLANKS, 8);
        var altered = materials.copy();
        altered.set(DataComponents.CUSTOM_NAME, Component.literal("Keep me"));
        h.assertTrue(be.insert(other, 0, card) == 0 && be.insert(other, 1, materials) == 0
                && be.insert(actor, 1, altered) == 0 && be.insert(actor, 0, card) == 1
                && be.insert(actor, 1, materials) == 8 && be.take(other, 1, 8).isEmpty(),
                "Station crossed card/stock/owner boundaries or accepted a data-bearing item");
        var energy = EnergyStorage.SIDED.find(level, abs, Direction.WEST);
        h.assertTrue(energy != null && energy.getCapacity() == 1_000_000, "Original station receiver missing");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(energy.insert(40000, tx) == 32000 && energy.extract(1, tx) == 0, "Station power limits or direction changed");
        }
        h.assertTrue(energy.getAmount() == 0, "Rolled-back station charging leaked");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(energy.insert(800, tx) == 800, "Could not commit station charge");
            tx.commit();
        }
        actor.addTag("station-denied");
        h.assertTrue(be.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD) == null,
                "Current region denial did not override station ownership");
        actor.removeTag("station-denied");
        var preview = be.preview(actor, 0, ConstructionStationBlockEntity.Mode.BUILD);
        h.assertTrue(preview != null && preview.stock().get(Blocks.OAK_PLANKS) == 8
                && preview.counts().required().get(Blocks.OAK_PLANKS) == 1
                && level.isEmptyBlock(preview.plan().controller) && energy.getAmount() == 800,
                "Preview mutated the world/FE or reported the wrong original supplies");
        var saved = be.saveWithoutMetadata(level.registryAccess());
        // Seed original upstream in-progress save fields, not a Fabric-created live job.
        saved.putBoolean("running", true);
        saved.putBoolean("paused", false);
        saved.putString("workMode", "REPAIR");
        saved.putInt("layer", 2);
        var crew = new ListTag();
        crew.add(NbtUtils.createUUID(other.getUUID()));
        saved.put("crew", crew);
        h.setBlock(pos, Blocks.AIR);
        h.setBlock(pos, stationBlock);
        ConstructionStationBlockEntity restored = h.getBlockEntity(pos);
        restored.loadWithComponents(saved, level.registryAccess());
        var again = restored.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(restored.status() == ConstructionStationBlockEntity.Status.PAUSED
                && restored.mode() == ConstructionStationBlockEntity.Mode.REPAIR && restored.locked(0)
                && restored.take(actor, 0, 1).isEmpty() && restored.item(1).getCount() == 8
                && restored.power().getAmount() == 800 && again.getInt("layer") == 2
                && again.get("crew").equals(crew) && again.getBoolean("running") && again.getBoolean("paused")
                && level.isEmptyBlock(preview.plan().controller), "Same-origin job lost its locked card, stock, crew or progress");
        var elsewhere = pos.west();
        h.setBlock(elsewhere, stationBlock);
        ConstructionStationBlockEntity moved = h.getBlockEntity(elsewhere);
        moved.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(!moved.locked(0) && moved.status() == ConstructionStationBlockEntity.Status.IDLE
                && moved.item(1).getCount() == 8 && moved.power().getAmount() == 800,
                "Moving a saved station recreated the job or lost its physical stock");
        h.succeed();
    }
}
