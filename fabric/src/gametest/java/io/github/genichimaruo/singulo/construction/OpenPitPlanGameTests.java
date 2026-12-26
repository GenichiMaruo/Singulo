package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.construction.OpenPitPlan.Settings;
import io.github.genichimaruo.singulo.android.OwnedAndroidStationMenus;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import java.util.HashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

/** 露天採掘場の形。ワールドには触れない。 */
public final class OpenPitPlanGameTests implements FabricGameTest, net.fabricmc.api.ModInitializer {
    private static OpenPitStationBlock stationBlock;

    @Override public void onInitialize() {
        stationBlock = OpenPitStationBlock.registerIsolated();
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
            if (!player.getTags().contains("pit-ore-denied")) return true;
            player.addTag("pit-ore-attempted");
            return false;
        });
    }

    @GameTest(template = "singulo:open_pit_survey")
    public void replacingPitRecoversOnlyOwnedContentsOnce(GameTestHelper h) {
        var level = h.getLevel();
        var registries = level.registryAccess();
        var rel = new BlockPos(6, 2, 1);
        var pos = h.absolutePos(rel);
        h.setBlock(rel, stationBlock.defaultBlockState().setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        OpenPitStationBlockEntity station = h.getBlockEntity(rel);
        var owner = h.makeMockServerPlayerInLevel();
        owner.setPos(h.absoluteVec(rel.east().getCenter()));
        station.claim(owner);
        var module = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                io.github.genichimaruo.singulo.fabric.SinguloFabric.id("ore_extraction_module"));
        h.assertTrue(station.install(owner, new net.minecraft.world.item.ItemStack(module)), "Module did not install");
        var rawOre = net.minecraft.world.item.Items.RAW_IRON;
        var tag = station.saveWithoutMetadata(registries);
        var entries = new net.minecraft.nbt.ListTag();
        var ore = (net.minecraft.nbt.CompoundTag) new net.minecraft.world.item.ItemStack(rawOre, 7).save(registries);
        ore.putInt("Slot", 0);
        entries.add(ore);
        tag.getCompound("items").put("Items", entries);
        station.loadWithComponents(tag, registries);
        var cargo = io.github.genichimaruo.singulo.android.PendingConstructionCargo.get(level.getServer());
        h.setBlock(rel, stationBlock.defaultBlockState().setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        h.assertTrue(level.getBlockEntity(pos) == station && station.output(0).getCount() == 7,
                "A block-state change dismantled the pit");
        h.setBlock(rel, Blocks.AIR);
        station.recoverContents(level); // Re-entry must not recover the same stacks twice.
        var saved = cargo.save(new net.minecraft.nbt.CompoundTag(), registries);
        int oreCount = 0;
        int moduleCount = 0;
        for (var raw : saved.getList("pending", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            var entry = (net.minecraft.nbt.CompoundTag) raw;
            if (!entry.getUUID("owner").equals(owner.getUUID())) continue;
            var stack = net.minecraft.world.item.ItemStack.parseOptional(registries, entry.getCompound("stack"));
            if (stack.is(rawOre)) oreCount += stack.getCount();
            if (stack.is(module)) moduleCount += stack.getCount();
        }
        h.assertTrue(level.getBlockEntity(pos) == null && oreCount == 7 && moduleCount == 1,
                "Removed pit lost or duplicated the recovered owner cargo");
        owner.discard();
        h.succeed();
    }

    @GameTest(template = "singulo:open_pit_survey")
    public void pitOutletKeepsRemaindersAndRejectsUnauthorizedTargets(GameTestHelper h) {
        var level = h.getLevel();
        var rel = new BlockPos(6, 2, 1);
        var outlet = rel.below();
        h.setBlock(rel, stationBlock.defaultBlockState());
        OpenPitStationBlockEntity station = h.getBlockEntity(rel);
        var owner = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        owner.setPos(h.absoluteVec(rel.east().getCenter()));
        guest.setPos(h.absoluteVec(rel.west().getCenter()));
        station.claim(owner);
        var iron = net.minecraft.world.item.Items.RAW_IRON;
        var registry = level.registryAccess();
        var tag = station.saveWithoutMetadata(registry);
        var entries = new net.minecraft.nbt.ListTag();
        var ore = (net.minecraft.nbt.CompoundTag) new net.minecraft.world.item.ItemStack(iron, 7).save(registry);
        ore.putInt("Slot", 0);
        entries.add(ore);
        tag.getCompound("items").put("Items", entries);
        station.loadWithComponents(tag, registry);
        h.setBlock(outlet, Blocks.CHEST);
        h.assertTrue(!station.routeOutput(level, owner) && station.output(0).getCount() == 7,
                "Unsupported chest was used");
        h.setBlock(outlet, Blocks.BARREL);
        net.minecraft.world.level.block.entity.BarrelBlockEntity barrel = h.getBlockEntity(outlet);
        for (int i = 0; i < barrel.getContainerSize(); i++)
            barrel.setItem(i, new net.minecraft.world.item.ItemStack(iron, i == 0 ? 62 : 64));
        h.assertTrue(!station.routeOutput(level, guest) && barrel.getItem(0).getCount() == 62,
                "Non-owner routed output");
        h.assertTrue(station.routeOutput(level, owner) && barrel.getItem(0).getCount() == 64
                && station.output(0).getCount() == 5, "Partial transfer lost or duplicated ore");
        h.assertTrue(!station.routeOutput(level, owner) && station.output(0).getCount() == 5,
                "Full target consumed the remainder");
        barrel.removeItemNoUpdate(1);
        h.assertTrue(station.routeOutput(level, owner) && barrel.getItem(1).getCount() == 5
                && station.output(0).isEmpty(), "Second transfer did not forward exactly the remainder");
        owner.discard();
        guest.discard();
        h.succeed();
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 100)
    public void placedPitSurveysWithoutDiggingAndWaitsForOwnerAfterLoad(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(6, 2, 1);
        var p = h.absolutePos(relative);
        var state = stationBlock.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        h.setBlock(relative, state);
        OpenPitStationBlockEntity station = h.getBlockEntity(relative);
        var owner = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        owner.setPos(p.getX() + 1.5, p.getY(), p.getZ() + .5);
        guest.setPos(p.getX() + 1.5, p.getY(), p.getZ() + .5);
        stationBlock.setPlacedBy(level, p, state, owner, net.minecraft.world.item.ItemStack.EMPTY);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(p), Direction.NORTH, p, false);
        h.assertTrue(!stationBlock.useWithoutItem(state, level, p, guest, hit).consumesAction() && station.job() == null,
                "Guest started the station");
        // Keep the entire 8x8 footprint inside the 12x12 fixture.
        var config = station.saveWithoutMetadata(level.registryAccess());
        config.putInt("width", 8);
        config.putInt("length", 8);
        station.loadWithComponents(config, level.registryAccess());
        var plan = new OpenPitPlan(p, Direction.SOUTH, new Settings(8, 8, 16, 1, 0), level.getMinBuildHeight());
        for (long chunk : plan.chunks()) level.getChunk(net.minecraft.world.level.ChunkPos.getX(chunk), net.minecraft.world.level.ChunkPos.getZ(chunk));
        for (int y = 0; y <= 6; y++) level.setBlockAndUpdate(plan.gate.above(y), Blocks.AIR.defaultBlockState());
        var hill = p.offset(0, 1, 3);
        level.setBlockAndUpdate(hill, Blocks.STONE.defaultBlockState());
        h.assertTrue(stationBlock.useWithoutItem(state, level, p, owner, hit).consumesAction(), "Owner did not start the survey");
        h.succeedWhen(() -> {
            var result = station.job();
            h.assertTrue(result != null && result.top() == hill.getY() && level.getBlockState(hill).is(Blocks.STONE),
                    "Read-only survey did not reach the hill: " + result);
            var tag = station.saveWithoutMetadata(level.registryAccess());
            station.loadWithComponents(tag, level.registryAccess());
            h.assertTrue(station.job() != null && station.job().owner().equals(owner.getUUID()) && station.job().paused() && station.job().top() >= hill.getY(), "Reload lost paused survey");
            h.assertTrue(stationBlock.useWithoutItem(state, level, p, owner, hit).consumesAction() && !station.job().paused(),
                    "Owner could not resume after load");
        });
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 120)
    public void ownedPitRunsInstalledOreSurveyAndRestoresModuleAfterLoad(GameTestHelper h) {
        var level = h.getLevel();
        var rel = new BlockPos(6, 2, 1);
        var pos = h.absolutePos(rel);
        var state = stationBlock.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        h.setBlock(rel, state);
        OpenPitStationBlockEntity station = h.getBlockEntity(rel);
        var owner = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        owner.setPos(pos.getX() + 1.5, pos.getY(), pos.getZ() + .5);
        guest.setPos(pos.getX() + 1.5, pos.getY(), pos.getZ() + .5);
        stationBlock.setPlacedBy(level, pos, state, owner, net.minecraft.world.item.ItemStack.EMPTY);
        var config = station.saveWithoutMetadata(level.registryAccess());
        config.putInt("width", 8);
        config.putInt("length", 8);
        station.loadWithComponents(config, level.registryAccess());
        var plan = new OpenPitPlan(pos, Direction.SOUTH, new Settings(8, 8, 16, 1, 0), level.getMinBuildHeight());
        for (long chunk : plan.chunks()) level.getChunk(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
        var ore = pos.offset(0, -1, 3);
        level.setBlockAndUpdate(ore, Blocks.IRON_ORE.defaultBlockState());
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id("ore_extraction_module"));
        var module = new net.minecraft.world.item.ItemStack(item, 2);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        h.assertTrue(!stationBlock.useItemOn(module, state, level, pos, guest, hand, hit).consumesAction() && module.getCount() == 2,
                "Guest changed the installed modules");
        h.assertTrue(stationBlock.useItemOn(module, state, level, pos, owner, hand, hit).consumesAction() && module.getCount() == 1,
                "Owner could not install one module");
        h.assertTrue(!stationBlock.useItemOn(module, state, level, pos, owner, hand, hit).consumesAction() && module.getCount() == 1,
                "Duplicate ore module consumed");
        h.assertTrue(station.toggle(owner), "Could not start ore job");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(station.oreSurveyComplete() && station.surveyedOres() == 1
                && level.getBlockState(ore).is(Blocks.IRON_ORE), "Ore was not surveyed read-only"))
                .thenExecute(() -> {
                    var saved = station.saveWithoutMetadata(level.registryAccess());
                    station.loadWithComponents(saved, level.registryAccess());
                    h.assertTrue(station.job() != null && station.job().paused() && !station.oreSurveyComplete(),
                            "Reload failed to pause or improperly kept transient survey data");
                    h.assertTrue(station.toggle(owner), "Saved ore job could not be resumed");
                }).thenWaitUntil(() -> h.assertTrue(station.oreSurveyComplete() && station.surveyedOres() == 1,
                        "Installed module did not survive reload")).thenExecute(() -> {
                    h.assertTrue(!station.extractOre(owner, ore) && level.getBlockState(ore).is(Blocks.IRON_ORE),
                            "Unfunded work changed an ore block");
                    try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
                        h.assertTrue(station.power().insert(2000, tx) == 2000, "Could not fund work");
                        tx.commit();
                    }
                    var saved = station.saveWithoutMetadata(level.registryAccess());
                    var full = saved.copy();
                    var inventory = full.getCompound("items");
                    var entries = new net.minecraft.nbt.ListTag();
                    for (int i = 0; i < 18; i++) {
                        var stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64);
                        var entry = (net.minecraft.nbt.CompoundTag) stack.save(level.registryAccess());
                        entry.putInt("Slot", i);
                        entries.add(entry);
                    }
                    inventory.put("Items", entries);
                    station.loadWithComponents(full, level.registryAccess());
                    h.assertTrue(station.toggle(owner), "Could not resume full station");
                    station.survey(level);
                    h.assertTrue(station.oreSurveyComplete() && !station.extractOre(owner, ore) && station.power().getAmount() == 2000
                            && station.output(17).getCount() == 64 && level.getBlockState(ore).is(Blocks.IRON_ORE),
                            "Full output accepted ore or spent power");
                    owner.setShiftKeyDown(true);
                    stationBlock.useWithoutItem(state, level, pos, owner, hit);
                    h.assertTrue(owner.containerMenu instanceof OpenPitOutputMenu, "Full output did not open");
                    var overflow = owner.containerMenu.quickMoveStack(owner, 0);
                    h.assertTrue(overflow.is(net.minecraft.world.item.Items.COBBLESTONE) && overflow.getCount() == 64
                            && station.output(0).isEmpty() && station.output(1).getCount() == 64,
                            "Owner did not free exactly one full output slot");
                    owner.closeContainer();
                    owner.addTag("pit-ore-denied");
                    h.assertTrue(!station.extractOre(owner, ore) && station.power().getAmount() == 2000
                            && station.output(0).isEmpty() && level.getBlockState(ore).is(Blocks.IRON_ORE),
                            "Protection rejection modified work state");
                    owner.removeTag("pit-ore-denied");
                    h.assertTrue(station.extractOre(owner, ore), "Funded and permitted ore extraction was rejected");
                    h.assertTrue(station.output(0).is(net.minecraft.world.item.Items.RAW_IRON) && station.output(0).getCount() == 1
                            && station.power().getAmount() == 1000 && station.mined() == 1
                            && station.surveyedOres() == 0 && level.getBlockState(ore).is(Blocks.STONE)
                            && !station.extractOre(owner, ore), "Extraction did not conserve ore, power or progress");
                    for (var side : Direction.values()) h.assertTrue(net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED
                            .find(level, pos, side) == null, "Isolated output leaked to external automation");
                    var receipt = station.saveWithoutMetadata(level.registryAccess());
                    station.loadWithComponents(receipt, level.registryAccess());
                    h.assertTrue(station.output(0).getCount() == 1 && station.power().getAmount() == 1000
                            && station.job().paused() && station.mined() == 1, "Reload lost work receipts");
                    guest.setShiftKeyDown(true);
                    stationBlock.useWithoutItem(state, level, pos, guest, hit);
                    h.assertTrue(!(guest.containerMenu instanceof OpenPitOutputMenu), "Guest opened the pit output");
                    owner.setShiftKeyDown(true);
                    stationBlock.useWithoutItem(state, level, pos, owner, hit);
                    h.assertTrue(owner.containerMenu instanceof OpenPitOutputMenu && station.job().paused(), "Owner could not open paused output");
                    var menu = (OpenPitOutputMenu) owner.containerMenu;
                    var carried = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE, 2);
                    menu.setCarried(carried);
                    menu.clicked(1, 0, net.minecraft.world.inventory.ClickType.PICKUP, owner);
                    h.assertTrue(menu.getCarried().is(net.minecraft.world.item.Items.STONE) && menu.getCarried().getCount() == 2
                            && station.output(1).is(net.minecraft.world.item.Items.COBBLESTONE) && station.output(1).getCount() == 64,
                            "Output accepted an injected cursor stack or changed its original contents");
                    menu.setCarried(net.minecraft.world.item.ItemStack.EMPTY);
                    var start = owner.position();
                    owner.setPos(start.add(20, 0, 0));
                    h.assertTrue(menu.quickMoveStack(owner, 0).isEmpty() && station.output(0).getCount() == 1, "Stale menu took an ore");
                    owner.setPos(start);
                    var taken = menu.quickMoveStack(owner, 0);
                    h.assertTrue(taken.is(net.minecraft.world.item.Items.RAW_IRON) && taken.getCount() == 1
                            && station.output(0).isEmpty() && menu.quickMoveStack(owner, 0).isEmpty()
                            && owner.getInventory().countItem(net.minecraft.world.item.Items.RAW_IRON) == 1, "Ore retrieval duplicated or lost the result");
                    station.loadWithComponents(station.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
                    h.assertTrue(station.output(0).isEmpty(), "Taken output returned after reload");
                    owner.closeContainer();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 120)
    public void openPitRecruitsOwnedAndroidToExtractOre(GameTestHelper h) {
        androidOreCycle(h, false, false);
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 120)
    public void openPitAndroidDiscardsConfiguredOreAndPersistsCount(GameTestHelper h) {
        androidOreCycle(h, true, false);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void openPitPelletPlanPreservesRemainderAndBackpressure(GameTestHelper h) {
        var level = h.getLevel();
        var initial = new io.github.genichimaruo.singulo.fabric.PelletPress();
        var tuff = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TUFF, 15);
        var output = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
        output.add(net.minecraft.world.item.ItemStack.EMPTY);
        h.assertTrue(OpenPitStationBlockEntity.planConversion(level, initial, output, tuff) == 1
                && initial.mass() == 15 && initial.pellets() == 0 && output.getFirst().isEmpty(),
                "Mass below the original 16-unit recipe did not accumulate");
        var blocked = initial.copy();
        output.set(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64));
        var last = tuff.copyWithCount(1);
        h.assertTrue(OpenPitStationBlockEntity.planConversion(level, blocked, output, last) == -1
                && blocked.mass() == 15 && blocked.converted() == 15 && blocked.pellets() == 0
                && output.getFirst().getCount() == 64, "A full output consumed material");
        var tag = new net.minecraft.nbt.CompoundTag();
        initial.saveMass(tag);
        initial.saveCounts(tag);
        var reopened = new io.github.genichimaruo.singulo.fabric.PelletPress();
        reopened.load(tag);
        output.set(0, net.minecraft.world.item.ItemStack.EMPTY);
        h.assertTrue(OpenPitStationBlockEntity.planConversion(level, reopened, output, last) == 1
                && reopened.mass() == 0 && reopened.pellets() == 1 && reopened.converted() == 16
                && output.getFirst().is(io.github.genichimaruo.singulo.fabric.PelletPress.pellet())
                && output.getFirst().getCount() == 1, "Restored remainder did not produce exactly one pellet");
        h.succeed();
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 800)
    public void minedTripReturnsViaGateAfterRestart(GameTestHelper h) {
        androidOreCycle(h, false, true);
    }

    private static void androidOreCycle(GameTestHelper h, boolean discardIron, boolean cave) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        boolean persistent = cave && !phase.equals("standard");
        // Keep the entire mine, passage and linked dock inside one fresh GameTest chunk.
        var pos = persistent ? new BlockPos(32_776, 96, 32_770)
                : h.absolutePos(new BlockPos(6, cave ? 9 : 2, 1));
        var key = new ChunkPos(pos);
        var dock = pos.west(4);
        if (persistent) {
            level.setChunkForced(key.x, key.z, true);
            level.getChunkAt(pos);
            if (phase.equals("reopen")) {
                var link = level.getBlockEntity(dock).saveWithoutMetadata(level.registryAccess());
                var id = link.getUUID("android0");
                var station = (OpenPitStationBlockEntity) level.getBlockEntity(pos);
                RuinAndroid[] loaded = new RuinAndroid[1];
                var sequence = h.startSequence().thenWaitUntil(() -> h.assertTrue(
                        level.getEntity(id) instanceof RuinAndroid, "Saved miner was not loaded"));
                sequence.thenExecute(() -> {
                    var miner = (RuinAndroid) level.getEntity(id);
                    loaded[0] = miner;
                    System.out.println("SINGULO_MINED_TRIP loaded " + id + " at " + miner.position()
                            + " health=" + miner.getHealth() + " charge=" + miner.charge());
                    var saved = snapshot(miner);
                    h.assertTrue(miner.getY() < pos.getY() - 3 && saved.getBoolean("mining_return")
                            && NbtUtils.readBlockPos(saved, "fabric_return_pit").filter(pos::equals).isPresent()
                            && !miner.hasPitAssignment(station) && station.job().paused(),
                            "Lost departure or silently resumed the mine");
                });
                checkReturn(h, sequence, station, () -> loaded[0], dock, phase);
                sequence.thenExecute(() -> level.setChunkForced(key.x, key.z, false)).thenSucceed();
                return;
            }
        }
        if (cave) {
            for (var p : BlockPos.betweenClosed(pos.offset(-5, -6, 0), pos.offset(4, -1, 6)))
                level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        }
        var state = stationBlock.defaultBlockState().setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        level.setBlockAndUpdate(pos, state);
        var station = (OpenPitStationBlockEntity) level.getBlockEntity(pos);
        var owner = h.makeMockServerPlayerInLevel();
        owner.setPos(pos.getX() + 1.5, pos.getY(), pos.getZ() + .5);
        stationBlock.setPlacedBy(level, pos, state, owner, net.minecraft.world.item.ItemStack.EMPTY);
        var guest = h.makeMockServerPlayerInLevel();
        guest.setPos(pos.getX() + 1.5, pos.getY(), pos.getZ() + .5);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        h.assertTrue(!stationBlock.useWithoutItem(state, level, pos, guest, hit).consumesAction(), "Guest started the pit");
        var config = station.saveWithoutMetadata(level.registryAccess());
        config.putInt("width", 8);
        config.putInt("length", 8);
        station.loadWithComponents(config, level.registryAccess());
        var plan = new OpenPitPlan(pos, Direction.SOUTH, new Settings(8, 8, 16, 1, 0), level.getMinBuildHeight());
        for (long chunk : plan.chunks()) level.getChunk(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
        var ore = pos.offset(0, cave ? -6 : -1, 3);
        level.setBlockAndUpdate(ore, Blocks.IRON_ORE.defaultBlockState());
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id("ore_extraction_module"));
        var module = new net.minecraft.world.item.ItemStack(item);
        h.assertTrue(stationBlock.useItemOn(module, state, level, pos, owner,
                net.minecraft.world.InteractionHand.MAIN_HAND, hit).consumesAction() && module.isEmpty()
                && stationBlock.useWithoutItem(state, level, pos, owner, hit).consumesAction(),
                "Normal station commands did not install and start the ore module");
        if (discardIron) {
            var filter = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                    io.github.genichimaruo.singulo.fabric.SinguloFabric.id("discard_filter_module")).getDefaultInstance();
            DiscardFilter.DEFAULT.clear().add(net.minecraft.world.item.Items.RAW_IRON).save(filter);
            h.assertTrue(stationBlock.useItemOn(filter, state, level, pos, owner,
                    net.minecraft.world.InteractionHand.MAIN_HAND, hit).consumesAction(), "Could not install the filter");
        }
        var sink = team.reborn.energy.api.EnergyStorage.SIDED.find(level, pos, Direction.NORTH);
        h.assertTrue(sink != null && sink.supportsInsertion() && !sink.supportsExtraction(), "Receive-only pit capability missing");
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            h.assertTrue(sink.insert(2000, tx) == 2000, "Could not simulate ore funding");
        }
        h.assertTrue(sink.getAmount() == 0, "Aborted ore power transfer was retained");
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            h.assertTrue(sink.insert(2000, tx) == 2000, "Could not fund ore work");
            tx.commit();
        }
        var bladeType = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                io.github.genichimaruo.singulo.fabric.SinguloFabric.id("blade_android"));
        var blade = (io.github.genichimaruo.singulo.android.RuinAndroid) bladeType.create(level);
        // An empty tag clears Mob's PersistenceRequired flag even though real station units set it.
        var data = snapshot(blade);
        data.putBoolean("guard", true);
        data.putUUID("owner", owner.getUUID());
        data.putInt("charge", 1000);
        blade.readAdditionalSaveData(data);
        h.assertTrue(!blade.canStartPitWork(owner.getUUID()), "Low-charge Android volunteered for a new pit assignment");
        if (cave) {
            level.setBlockAndUpdate(dock, OwnedAndroidStationMenus.block().defaultBlockState());
            var base = level.getBlockEntity(dock);
            var link = base.saveWithoutMetadata(level.registryAccess());
            link.putUUID("owner", owner.getUUID());
            link.putUUID("android0", blade.getUUID());
            base.loadWithComponents(link, level.registryAccess());
            data.put("home", NbtUtils.writeBlockPos(dock));
            data.putString("home_dimension", level.dimension().location().toString());
        }
        data.putInt("charge", 1600);
        blade.readAdditionalSaveData(data);
        level.setBlockAndUpdate(ore.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(ore.above(2), Blocks.AIR.defaultBlockState());
        blade.setPos(ore.getX() + .5, ore.getY() + 1, ore.getZ() + .5);
        owner.addTag("pit-ore-denied");
        h.assertTrue(blade.isPersistenceRequired() && level.addFreshEntity(blade), "Miner was not persistent");
        h.assertTrue(!blade.setWorkEnabled(guest, false) && blade.setWorkEnabled(owner, false)
                && !blade.canStartPitWork(owner.getUUID()) && blade.setWorkEnabled(owner, true)
                && blade.canStartPitWork(owner.getUUID()), "Owned work opt-in or guest authority was not preserved");
        var cycle = h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(owner.getTags().contains("pit-ore-attempted"), "Worker never reached protection check"))
                .thenExecute(() -> {
                    h.assertTrue(station.mined() == 0 && station.power().getAmount() == 2000 && station.output(0).isEmpty()
                            && station.discarded() == 0 && blade.charge() == 1600 && level.getBlockState(ore).is(Blocks.IRON_ORE),
                            "Denied Android operation did not conserve ore, power, charge and output");
                    owner.removeTag("pit-ore-denied");
                })
                .thenWaitUntil(() -> h.assertTrue(station.mined() == 1 && station.power().getAmount() == 1000
                && (discardIron ? station.output(0).isEmpty() : station.output(0).is(net.minecraft.world.item.Items.RAW_IRON)
                && station.output(0).getCount() == 1) && station.discarded() == (discardIron ? 1 : 0)
                && blade.charge() == 1597 && level.getBlockState(ore).is(Blocks.STONE),
                "Owned Android did not complete a conserved mining cycle: " + station.mined() + "/" + blade.charge()))
                .thenExecute(() -> {
                    h.assertTrue(snapshot(blade).getBoolean("mining_return"), "Accepted pit job did not record departure");
                    if (!discardIron) return;
                    var saved = station.saveWithoutMetadata(level.registryAccess());
                    station.loadWithComponents(saved, level.registryAccess());
                    h.assertTrue(station.discarded() == 1 && station.mined() == 1 && station.output(0).isEmpty()
                            && station.job().paused(), "Filtered ore count or paused state was not restored");
                });
        if (cave) {
            cycle.thenIdle(40).thenExecute(() -> h.assertTrue(!blade.hasPitAssignment(station)
                    && snapshot(blade).getBoolean("mining_return") && blade.getY() < pos.getY() - 3,
                    "Empty pit failed to release a trapped miner"));
            if (persistent) {
                cycle.thenExecute(() -> {
                    // Unload before the rescue timer can expire. No injected departure flag or manual NBT replay.
                    owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(BlockPos.ZERO)));
                    guest.setPos(Vec3.atBottomCenterOf(h.absolutePos(BlockPos.ZERO)));
                    level.setChunkForced(key.x, key.z, false);
                    System.out.println("SINGULO_MINED_TRIP seed pending " + blade.getUUID());
                });
            } else checkReturn(h, cycle, station, () -> blade, dock, phase);
        }
        cycle.thenSucceed();
    }

    private static void checkReturn(GameTestHelper h, net.minecraft.gametest.framework.GameTestSequence sequence,
                                    OpenPitStationBlockEntity station, java.util.function.Supplier<RuinAndroid> worker,
                                    BlockPos dock, String phase) {
        var gate = station.getBlockPos().south();
        sequence.thenIdle(200).thenExecute(() -> {
                    var unit = worker.get();
                    h.assertTrue(unit != null && unit.isAlive() && h.getLevel().getEntity(unit.getUUID()) == unit,
                            unit == null ? "Missing miner" : "Miner lost at " + unit.position()
                            + " reason=" + unit.getRemovalReason() + " health=" + unit.getHealth()
                            + " ticks=" + unit.tickCount + " damage=" + unit.getLastDamageSource());
                    h.assertTrue(unit.getY() < gate.getY() - 3, "Rescued before the 300-tick stall window");
                })
                .thenWaitUntil(() -> h.assertTrue(worker.get().blockPosition().equals(gate)
                        && !snapshot(worker.get()).contains("fabric_return_pit"),
                        "Mined worker did not leave via the gate, state=" + worker.get().state()))
                .thenWaitUntil(() -> h.assertTrue(worker.get().position().distanceTo(Vec3.atBottomCenterOf(dock)) < 2
                        && !snapshot(worker.get()).getBoolean("mining_return"), "Did not complete the walk home"))
                .thenExecute(() -> {
                    h.assertTrue(station.mined() == 1 && station.power().getAmount() == 1000
                            && station.output(0).is(net.minecraft.world.item.Items.RAW_IRON)
                            && station.output(0).getCount() == 1 && worker.get().charge() == 1597,
                            "Returning repeated the mining transaction");
                    System.out.println("SINGULO_MINED_TRIP " + phase + " gate and dock " + worker.get().getUUID());
                    worker.get().discard();
                });
    }

    private static CompoundTag snapshot(RuinAndroid unit) {
        var tag = new CompoundTag();
        unit.addAdditionalSaveData(tag);
        return tag;
    }

    private static final BlockPos DOCK = new BlockPos(2, 9, 5);

    private static RuinAndroid returnWorker(GameTestHelper h, boolean cave) {
        var level = h.getLevel();
        for (var pos : BlockPos.betweenClosed(1, 0, 1, 10, 8, 10)) h.setBlock(pos, Blocks.STONE);
        for (var pos : BlockPos.betweenClosed(5, 1, 5, 9, 3, 5)) h.setBlock(pos, Blocks.AIR);
        h.setBlock(DOCK, OwnedAndroidStationMenus.block());
        var station = level.getBlockEntity(h.absolutePos(DOCK));
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                io.github.genichimaruo.singulo.fabric.SinguloFabric.id("blade_android"));
        var unit = (RuinAndroid) type.create(level);
        var owner = java.util.UUID.randomUUID();
        var link = station.saveWithoutMetadata(level.registryAccess());
        link.putUUID("owner", owner);
        link.putUUID("android0", unit.getUUID());
        station.loadWithComponents(link, level.registryAccess());
        var tag = snapshot(unit);
        tag.putBoolean("guard", true);
        tag.putUUID("owner", owner);
        tag.put("home", NbtUtils.writeBlockPos(station.getBlockPos()));
        tag.putString("home_dimension", level.dimension().location().toString());
        unit.readAdditionalSaveData(tag);
        unit.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, cave ? 1 : 9, 5))));
        h.assertTrue(level.addFreshEntity(unit), "Worker missing");
        return unit;
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 1200)
    public void onlyMinersReturnFromCaveAcrossReload(GameTestHelper h) {
        var unit = returnWorker(h, true);
        var dock = Vec3.atBottomCenterOf(h.absolutePos(DOCK));
        h.startSequence().thenIdle(400).thenExecute(() -> {
            h.assertTrue(unit.getY() < dock.y - 4 && unit.home() != null && !snapshot(unit).getBoolean("mining_return"),
                    "Rescued a guard that never departed");
            var trip = snapshot(unit);
            trip.putBoolean("mining_return", true);
            unit.readAdditionalSaveData(trip);
            var saved = snapshot(unit);
            var assigned = saved.copy();
            assigned.put("work_console", NbtUtils.writeBlockPos(h.absolutePos(DOCK.offset(4, 0, 0))));
            unit.readAdditionalSaveData(assigned);
        }).thenIdle(360).thenExecute(() -> {
            var saved = snapshot(unit);
            h.assertTrue(unit.getY() < dock.y - 4 && saved.getBoolean("mining_return") && saved.contains("work_console"),
                    "Lost pending trip or overrode unresolved console custody");
            saved.remove("work_console");
            unit.readAdditionalSaveData(saved);
        }).thenIdle(240).thenExecute(() -> h.assertTrue(unit.getY() < dock.y - 4, "Rescued before progress window"))
                .thenWaitUntil(() -> h.assertTrue(unit.onGround() && unit.position().distanceTo(dock) < 3.5
                        && !snapshot(unit).getBoolean("mining_return"), "Did not finish pending trip at the linked dock"))
                .thenExecute(() -> {
                    unit.readAdditionalSaveData(snapshot(unit));
                    h.assertTrue(!snapshot(unit).getBoolean("mining_return"), "Rearmed completed trip");
                    unit.discard();
                }).thenSucceed();
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 300)
    public void returningMinerWalksOnOpenGround(GameTestHelper h) {
        var unit = returnWorker(h, false);
        var dock = Vec3.atBottomCenterOf(h.absolutePos(DOCK));
        var tag = snapshot(unit);
        tag.putBoolean("mining_return", true);
        unit.readAdditionalSaveData(tag);
        h.startSequence().thenWaitUntil(() -> {
            double distance = unit.position().distanceTo(dock);
            h.assertTrue(distance > 2 && distance < 6 && !unit.getNavigation().isDone(), "No intermediate walking position");
        }).thenWaitUntil(() -> h.assertTrue(unit.position().distanceTo(dock) < 2 && !snapshot(unit).getBoolean("mining_return"),
                "Failed to arrive on foot")).thenExecute(unit::discard).thenSucceed();
    }

    @GameTest(template = "singulo:open_pit_survey", timeoutTicks = 500)
    public void minerExitsAtOwnedPitBeforeDock(GameTestHelper h) {
        var unit = returnWorker(h, true);
        var pit = new BlockPos(9, 9, 4);
        h.setBlock(pit, stationBlock.defaultBlockState().setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        OpenPitStationBlockEntity site = h.getBlockEntity(pit);
        var data = site.saveWithoutMetadata(h.getLevel().registryAccess());
        data.putUUID("owner", java.util.UUID.randomUUID());
        site.loadWithComponents(data, h.getLevel().registryAccess());
        h.assertTrue(site.returnGate(unit) == null, "Foreign pit authorized a destination");
        data.putUUID("owner", unit.owner());
        site.loadWithComponents(data, h.getLevel().registryAccess());
        var gate = h.absolutePos(pit.south());
        h.assertTrue(gate.equals(site.returnGate(unit)), "Wrong entrance");
        var tag = snapshot(unit);
        tag.putBoolean("mining_return", true);
        tag.put("fabric_return_pit", NbtUtils.writeBlockPos(site.getBlockPos()));
        tag.putString("fabric_return_dimension", h.getLevel().dimension().location().toString());
        unit.readAdditionalSaveData(tag);
        unit.readAdditionalSaveData(snapshot(unit));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(unit.blockPosition().equals(gate)
                && !snapshot(unit).contains("fabric_return_pit"), "Bypassed the saved pit entrance"))
                .thenExecute(unit::discard).thenSucceed();
    }

    private static final BlockPos STATION = new BlockPos(103, 64, -57);

    private static OpenPitPlan plan(Direction back, int width, int length, int depth, int step, int offset) {
        return new OpenPitPlan(STATION, back, new Settings(width, length, depth, step, offset), -64);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pitJobReloadPreservesPausedProgressOnlyAtOriginalStation(GameTestHelper h) {
        var station = h.absolutePos(BlockPos.ZERO);
        var owner = java.util.UUID.randomUUID();
        var done = java.util.BitSet.valueOf(new long[] {5});
        var left = java.util.BitSet.valueOf(new long[] {10});
        var job = new OpenPitJob(station, owner, true, -2, 3, station.getY() + 6, 6, done, left);
        var data = new net.minecraft.nbt.CompoundTag();
        job.write(data);
        done.clear();
        job.left().clear();
        h.assertTrue(job.equals(OpenPitJob.read(data, station)), "Paused job lost progress, owner, or survey");
        h.assertTrue(OpenPitJob.read(data, station.east()) == null, "Relocation resumed an old job");
        data.remove("owner");
        h.assertTrue(OpenPitJob.read(data, station) == null, "An unowned station resumed excavation");
        h.succeed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 80)
    public void pitOreSurveyKeepsSteppedBoundsAndShallowFirstOrder(GameTestHelper h) {
        var level = h.getLevel();
        var plan = new OpenPitPlan(h.absolutePos(new BlockPos(5, 9, 1)), Direction.SOUTH,
                new Settings(8, 8, 8, 1, 0), level.getMinBuildHeight());
        int x = plan.rim.x0() + 2, z = plan.rim.z0() + 2;
        var shallow = new BlockPos(x, plan.datum, z);
        var deep = new BlockPos(x, plan.datum - 5, z);
        var insetWall = new BlockPos(plan.rim.x0(), deep.getY(), z);
        var empty = new BlockPos(x + 1, plan.datum, z);
        var ancient = new BlockPos(x, plan.datum - 1, z + 1);
        level.setBlockAndUpdate(shallow, Blocks.IRON_ORE.defaultBlockState());
        level.setBlockAndUpdate(deep, Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState());
        level.setBlockAndUpdate(insetWall, Blocks.GOLD_ORE.defaultBlockState());
        level.setBlockAndUpdate(empty, Blocks.DIAMOND_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(ancient, Blocks.ANCIENT_DEBRIS.defaultBlockState());
        var ores = new PitOres();
        h.onEachTick(() -> {
            if (!ores.scan(level, plan)) return;
            int tile = plan.tileAt(0, x, z);
            var found = ores.tile(tile);
            h.assertTrue(found.size() == 3 && found.getLong(0) == deep.asLong()
                            && found.getLong(1) == ancient.asLong() && found.getLong(2) == shallow.asLong(),
                    "Ore survey must include only in-bounds ore and prioritize shallow blocks");
            h.assertTrue(PitOres.host(level, shallow, level.getBlockState(shallow)).is(Blocks.STONE)
                            && PitOres.host(level, deep, level.getBlockState(deep)).is(Blocks.DEEPSLATE),
                    "Common stone and deepslate tags should preserve the host material");
            h.assertTrue(level.getBlockState(insetWall).is(Blocks.GOLD_ORE) && level.getBlockState(empty).is(Blocks.DIAMOND_BLOCK),
                    "Survey must not mutate world blocks");
            ores.reset();
            h.assertTrue(ores.left() == 0, "Restart must discard cached survey results");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pitStartsTwoBlocksBehindTheStationInEveryDirection(GameTestHelper h) {
        for (var back : Direction.Plane.HORIZONTAL) {
            var plan = plan(back, 16, 24, 12, 1, 3);
            var first = STATION.relative(back, 2);
            h.assertTrue(plan.gate.equals(STATION.relative(back)) && plan.datum == 63 && plan.bottom == 52
                    && plan.rim.cells() == 16 * 24 && plan.rim.contains(first.getX(), first.getZ())
                    && !plan.rim.contains(plan.gate.getX(), plan.gate.getZ()) && !plan.rim.contains(STATION.getX(), STATION.getZ()),
                    "Wrong rim facing " + back);
            var last = STATION.relative(back, 25);
            h.assertTrue(plan.rim.contains(last.getX(), last.getZ())
                    && !plan.rim.contains(last.relative(back).getX(), last.relative(back).getZ()), "Wrong length facing " + back);
            // 正面から見て右は、背面を向いたときの時計回りの側。幅16を右へ3ずらすと、左5・右10。
            var right = back.getClockWise();
            var edge = first.relative(right, 10);
            h.assertTrue(plan.rim.contains(edge.getX(), edge.getZ())
                    && !plan.rim.contains(edge.relative(right).getX(), edge.relative(right).getZ()), "Wrong shift facing " + back);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tilesCoverEveryBenchExactlyOnceAndStepsCloseThePit(GameTestHelper h) {
        var plan = plan(Direction.EAST, 23, 17, 40, 2, 0);
        h.assertTrue(plan.lastLift() == 3 && plan.reachedDepth() == 16, "Stepped walls should close at 16, got " + plan.reachedDepth());
        long volume = 0;
        for (int lift = plan.firstLift(plan.datum + 6); lift <= plan.lastLift(); lift++) {
            var area = plan.area(lift);
            var seen = new HashSet<Long>();
            for (int i = 0; i < plan.tiles(lift); i++) {
                var tile = plan.tile(lift, i);
                for (int x = tile.x0(); x <= tile.x1(); x++) for (int z = tile.z0(); z <= tile.z1(); z++) {
                    h.assertTrue(area.contains(x, z) && seen.add(ChunkPos.asLong(x, z)), "Tile left the bench or overlapped");
                }
            }
            h.assertTrue(seen.size() == area.cells(), "Tiles missed part of bench " + lift);
            h.assertTrue(lift <= 0 ? area.equals(plan.rim) : area.width() == plan.rim.width() - 4 * lift, "Wrong bench width " + lift);
            volume += (long) area.cells() * (plan.high(lift) - plan.low(lift) + 1);
        }
        h.assertTrue(plan.firstLift(plan.datum + 6) == -2 && plan.firstLift(plan.datum) == 0 && plan.firstLift(plan.datum - 9) == 0
                && plan.low(-1) == plan.datum + 1 && volume == plan.volumeFrom(-2), "Wrong hill benches or volume");
        var vertical = plan(Direction.EAST, 8, 8, 10, 0, 0);
        h.assertTrue(vertical.lastLift() == 2 && vertical.low(2) == vertical.bottom && vertical.reachedDepth() == 10, "Vertical walls lost depth");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void settingsStayInsideTheFiveChunkLimitAndChunksCoverTheWorkArea(GameTestHelper h) {
        var wide = new Settings(500, 1, 9999, 9, 500).clamp(80, 127);
        h.assertTrue(wide.equals(new Settings(80, 8, 127, 2, 40)), "Wrong limits " + wide);
        h.assertTrue(new Settings(16, 16, 0, -1, -99).clamp(80, 127).equals(new Settings(16, 16, 1, 0, -7)), "Wrong lower limits");
        // 未同期の 0 上限や、ワールド最下層（minBuildHeight + 1 以下）でも例外を出さない。
        h.assertTrue(new Settings(16, 16, 16, 1, 0).clamp(0, 0).equals(new Settings(8, 8, 1, 1, 0)), "Zero limit should clamp safely");
        var floor = new OpenPitPlan(new BlockPos(0, -63, 0), Direction.SOUTH, new Settings(16, 16, 16, 1, 0), -64);
        h.assertTrue(floor.datum < floor.bottom && floor.reachedDepth() == 0 && floor.volumeFrom(0) == 0, "Bedrock floor should have zero depth");
        for (int shift : new int[]{0, 5, 11}) {
            var plan = new OpenPitPlan(STATION.offset(shift, 0, shift * 2), Direction.SOUTH, new Settings(80, 80, 64, 1, 0), -64);
            var chunks = plan.chunks();
            var ring = plan.rim.inflate(1);
            for (int x = ring.x0(); x <= ring.x1(); x++) for (int z = ring.z0(); z <= ring.z1(); z++) {
                h.assertTrue(chunks.contains(ChunkPos.asLong(x >> 4, z >> 4)), "Work chunk is not held");
            }
            h.assertTrue(chunks.contains(new ChunkPos(plan.station).toLong()) && chunks.size() <= 58, "Holds too many chunks: " + chunks.size());
        }
        h.succeed();
    }
}
