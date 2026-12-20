package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

public final class PlacedChargeGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void placedChargePlayerControlsRespectOwnerAndRange(GameTestHelper helper) {
        var level = helper.getLevel();
        var rel = new BlockPos(3, 2, 3);
        var pos = helper.absolutePos(rel);
        var block = PlacedChargeGameTestRegistration.BLOCK;
        helper.setBlock(rel, block);
        var owner = helper.makeMockServerPlayerInLevel();
        var guest = helper.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        guest.setGameMode(GameType.SURVIVAL);
        owner.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5);
        guest.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5);
        block.setPlacedBy(level, pos, level.getBlockState(pos), owner, ItemStack.EMPTY);
        var charge = (PlacedChargeFixtureEntity) level.getBlockEntity(pos);
        var hand = InteractionHand.MAIN_HAND;
        var item = BuiltInRegistries.ITEM.get(SinguloFabric.id("mass_pellet"));
        var held = new ItemStack(item, 32);
        held.set(DataComponents.CUSTOM_NAME, Component.literal("Charge test supply"));
        owner.setItemInHand(hand, held);
        helper.assertTrue(!charge.applyControl(guest, 7) && charge.applyControl(owner, 7)
                && charge.applyControl(owner, 6) && !charge.applyControl(guest, 0),
                "Player controls did not honor owner settings");
        helper.assertTrue(charge.loadFromHand(owner, hand) == 32 && owner.getItemInHand(hand).isEmpty()
                && charge.unloadToEmptyHand(guest, hand) == 0, "Player transfer bypassed ownership or lost pellets");
        helper.assertTrue(charge.applyControl(owner, 4) && !charge.applyControl(owner, 99)
                && charge.applyControl(owner, 0) && charge.fuse() == 220, "Manual arming or timer adjustment failed");
        helper.assertTrue(!charge.applyControl(owner, 2) && charge.unloadToEmptyHand(owner, hand) == 0,
                "Armed charge permitted timer or inventory editing");
        owner.setPos(pos.getX() + 20.5, pos.getY(), pos.getZ() + 0.5);
        helper.assertTrue(!charge.applyControl(owner, 1) && charge.fuse() == 220,
                "Distant owner was allowed to disarm");
        owner.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5);
        helper.assertTrue(charge.applyControl(owner, 1) && charge.fuse() == -1
                && charge.unloadToEmptyHand(owner, hand) == 32
                && owner.getItemInHand(hand).getCount() == 32
                && Component.literal("Charge test supply").equals(owner.getItemInHand(hand).get(DataComponents.CUSTOM_NAME))
                && charge.pellets().getAmount() == 0, "Owner could not recover the original stack after disarming");
        helper.setBlock(rel, Blocks.STONE);
        helper.assertTrue(!charge.applyControl(owner, 0), "Stale block entity retained player control");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void placedChargeReservesPelletsAndOwnerSettings(GameTestHelper helper) {
        var level = helper.getLevel();
        var rel = new BlockPos(3, 2, 3);
        var pos = helper.absolutePos(rel);
        var block = PlacedChargeGameTestRegistration.BLOCK;
        helper.setBlock(rel, block);
        var owner = helper.makeMockServerPlayerInLevel();
        var guest = helper.makeMockServerPlayerInLevel();
        helper.assertTrue(!owner.getUUID().equals(guest.getUUID()), "Owner and guest must be distinct");
        block.setPlacedBy(level, pos, level.getBlockState(pos), owner, ItemStack.EMPTY);
        var charge = (PlacedChargeFixtureEntity) level.getBlockEntity(pos);
        var storage = ItemStorage.SIDED.find(level, pos, Direction.DOWN);
        helper.assertTrue(storage != null, "Fixture did not expose its sided storage");
        var item = BuiltInRegistries.ITEM.get(SinguloFabric.id("mass_pellet"));
        var named = new ItemStack(item);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Fixture pellet"));
        var variant = ItemVariant.of(named);
        try (var tx = Transaction.openOuter()) {
            helper.assertTrue(storage.insert(ItemVariant.of(Items.DIRT), 1, tx) == 0
                    && storage.insert(variant, 30, tx) == 30, "Invalid input accepted or pellet denied");
        }
        helper.assertTrue(charge.pellets().getAmount() == 0, "Aborted transfer left stored pellets");
        try (var tx = Transaction.openOuter()) {
            helper.assertTrue(storage.insert(variant, 70, tx) == 64, "Original pellet stack limit was not enforced");
            tx.commit();
        }
        helper.assertTrue(!charge.toggleGuarded(guest) && charge.toggleGuarded(owner) && charge.mayUse(owner)
                && !charge.mayUse(guest) && !charge.toggleSilent(guest) && charge.toggleSilent(owner),
                "Owner-only mode or settings bypassed");
        try (var tx = Transaction.openOuter()) {
            helper.assertTrue(storage.extract(variant, 1, tx) == 0, "Automation extracted guarded pellets");
        }
        var receipt = charge.saveWithoutMetadata(level.registryAccess());
        var restored = new PlacedChargeFixtureEntity(pos, level.getBlockState(pos));
        restored.loadWithComponents(receipt, level.registryAccess());
        helper.assertTrue(restored.guarded() && restored.mayUse(owner) && !restored.mayUse(guest)
                && receipt.getBoolean("silent") && restored.pellets().getAmount() == 64
                && restored.pellets().getResource().equals(variant), "Save lost a setting, count or component");
        helper.assertTrue(charge.toggleGuarded(owner), "Owner cannot restore automation");
        try (var tx = Transaction.openOuter()) {
            helper.assertTrue(storage.extract(variant, 5, tx) == 5, "Owner and unarmed state did not re-enable extraction");
            tx.commit();
        }
        charge.onSignal(true);
        try (var tx = Transaction.openOuter()) {
            helper.assertTrue(storage.insert(variant, 1, tx) == 0 && storage.extract(variant, 1, tx) == 0
                    && !charge.toggleGuarded(owner) && charge.pellets().getAmount() == 59,
                    "An armed charge accepted a transfer or setting change");
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void placedChargeRisingEdgeAndSavedFuse(GameTestHelper helper) {
        var level = helper.getLevel();
        var rel = new BlockPos(3, 2, 3);
        var pos = helper.absolutePos(rel);
        var power = rel.west();
        var block = PlacedChargeGameTestRegistration.BLOCK;
        helper.setBlock(power, Blocks.REDSTONE_BLOCK);
        var placer = placeCharge(helper, power, Direction.EAST);
        var placed = level.getBlockState(pos);
        helper.assertTrue(placed.is(block) && placed.getValue(PlacedChargeFixtureBlock.FACE) == AttachFace.WALL
                && placed.getValue(PlacedChargeFixtureBlock.FACING) == Direction.EAST,
                "The actual item did not place the charge on the east wall face");
        var charge = (PlacedChargeFixtureEntity) level.getBlockEntity(pos);
        var initial = charge.saveWithoutMetadata(level.registryAccess());
        helper.assertTrue(initial.getBoolean("powered") && initial.getInt("seconds") == 10
                && initial.getUUID("owner").equals(placer.getUUID())
                && charge.fuse() == -1 && !level.getBlockState(pos).getValue(PlacedChargeFixtureBlock.LIT),
                "Placement next to power did not save the owner and remain idle");

        charge.setSeconds(1);
        helper.setBlock(power, Blocks.AIR);
        helper.setBlock(power, Blocks.REDSTONE_BLOCK);
        helper.assertTrue(charge.fuse() == 20 && level.getBlockState(pos).getValue(PlacedChargeFixtureBlock.LIT),
                "A fresh power edge did not begin the one-second countdown");
        charge.setSeconds(300);
        helper.runAfterDelay(4, () -> {
            var saved = charge.saveWithoutMetadata(level.registryAccess());
            int remaining = saved.getInt("fuse");
            helper.assertTrue(remaining > 0 && remaining < 20 && saved.getInt("seconds") == 1,
                    "The actual ticker did not advance or an armed setting changed");
            var restored = new PlacedChargeFixtureEntity(pos, level.getBlockState(pos));
            restored.loadWithComponents(saved, level.registryAccess());
            level.removeBlockEntity(pos);
            level.setBlockEntity(restored);
            helper.assertTrue(restored.fuse() == remaining, "Reload reset the fuse");
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(restored.fuse() > 0 && restored.fuse() < remaining,
                        "Reloaded block entity did not keep ticking");
                restored.disarm();
                level.updateNeighborsAt(helper.absolutePos(power), Blocks.REDSTONE_BLOCK);
                helper.assertTrue(restored.fuse() == -1 && !level.getBlockState(pos).getValue(PlacedChargeFixtureBlock.LIT),
                        "Disarming while powered caused an immediate rearm");

                restored.setSeconds(0);
                helper.setBlock(power, Blocks.AIR);
                helper.setBlock(power, Blocks.REDSTONE_BLOCK);
                helper.runAfterDelay(3, () -> {
                    helper.assertTrue(restored.fuse() == 0 && level.getBlockState(pos).is(block)
                            && level.getBlockState(helper.absolutePos(power)).is(Blocks.REDSTONE_BLOCK),
                            "The isolated fuse must stop at zero without any terrain effect");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 160)
    public void placedChargeTickerRunsScopedTerrainPhases(GameTestHelper helper) {
        var level = helper.getLevel();
        var source = new BlockPos(0, 2, 2);
        var near = new BlockPos(2, 2, 2);
        var far = new BlockPos(5, 2, 2);
        var outside = new BlockPos(3, 2, 3);
        var protectedCell = new BlockPos(3, 2, 2);
        var origin = helper.absolutePos(source);
        helper.setBlock(source.below(), Blocks.STONE);
        placeCharge(helper, source.below(), Direction.UP);
        helper.assertTrue(level.getBlockState(origin).getValue(PlacedChargeFixtureBlock.FACE) == AttachFace.FLOOR,
                "The actual item did not place the charge on the floor");
        helper.setBlock(near, Blocks.STONE);
        helper.setBlock(far, Blocks.STONE);
        helper.setBlock(outside, Blocks.STONE);
        helper.setBlock(protectedCell, Blocks.BEDROCK);
        var charge = (PlacedChargeFixtureEntity) level.getBlockEntity(origin);
        charge.confineTerrainTo(Set.of(helper.absolutePos(near), helper.absolutePos(far), helper.absolutePos(protectedCell)));
        charge.setSeconds(0);
        charge.onSignal(true);
        helper.assertTrue(level.getBlockState(helper.absolutePos(near)).is(Blocks.STONE),
                "Arming synchronously erased terrain");
        var driverBounds = new AABB(origin);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(level.isEmptyBlock(origin), "Expired block did not turn terrain work over");
            helper.assertTrue(level.getEntitiesOfClass(PlacedChargeTerrainDriver.class, driverBounds).size() == 1,
                    "Exactly one terrain driver must be created when the block expires");
            helper.assertTrue(level.getBlockState(helper.absolutePos(near)).is(Blocks.STONE)
                    && level.getBlockState(helper.absolutePos(far)).is(Blocks.STONE),
                    "Handoff must not erase either wave's terrain immediately");
        }).thenWaitUntil(() -> {
            helper.assertTrue(level.isEmptyBlock(helper.absolutePos(near)), "Swallow phase did not reach nearby terrain");
            helper.assertTrue(level.getBlockState(helper.absolutePos(far)).is(Blocks.STONE),
                    "Final wave ran before the swallow phase completed");
        }).thenWaitUntil(() -> {
            helper.assertTrue(level.isEmptyBlock(helper.absolutePos(far)), "The final wave did not clear far terrain");
            helper.assertTrue(level.getEntitiesOfClass(PlacedChargeTerrainDriver.class, driverBounds).isEmpty(),
                    "The terrain driver survived completion");
            helper.assertTrue(level.getBlockState(helper.absolutePos(outside)).is(Blocks.STONE)
                    && level.getBlockState(helper.absolutePos(protectedCell)).is(Blocks.BEDROCK),
                    "The ticking path escaped the fixture scope or removed bedrock");
        }).thenSucceed();
    }

    private static net.minecraft.server.level.ServerPlayer placeCharge(GameTestHelper helper, BlockPos support,
                                                                      Direction face) {
        var clicked = helper.absolutePos(support);
        var owner = helper.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        owner.getAbilities().instabuild = false;
        var at = clicked.relative(face);
        owner.setPos(at.getX() + .5, at.getY() + 2.0, at.getZ() + .5);
        var stack = new ItemStack(PlacedChargeGameTestRegistration.ITEM);
        owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var faceCenter = clicked.getCenter().add(face.getStepX() * .5, face.getStepY() * .5, face.getStepZ() * .5);
        var hit = new BlockHitResult(faceCenter, face, clicked, false);
        var result = stack.useOn(new UseOnContext(owner, InteractionHand.MAIN_HAND, hit));
        helper.assertTrue(result.consumesAction() && stack.isEmpty(), "Charge placement did not consume exactly one item");
        return owner;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void placedChargeErasesFilledStorageWithoutDroppingContents(GameTestHelper helper) {
        var level = helper.getLevel();
        var chest = helper.absolutePos(new BlockPos(3, 2, 3));
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.CHEST);
        ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 17));
        var marker = new ItemEntity(level, chest.getX() + .5, chest.getY() + .5, chest.getZ() + .5,
                new ItemStack(Items.STICK));
        helper.assertTrue(level.addFreshEntity(marker), "normal item spawn failed");
        helper.assertTrue(PlacedChargeTerrain.erase(level, chest, pos -> true), "placed charge did not remove chest");
        helper.assertTrue(level.getBlockState(chest).isAir() && level.getBlockEntity(chest) == null,
                "removed storage still exists");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(1));
        helper.assertTrue(drops.size() == 1 && drops.getFirst() == marker, "storage contents escaped or existing item was removed");
        var after = new ItemEntity(level, chest.getX() + .5, chest.getY() + .5, chest.getZ() + .5,
                new ItemStack(Items.DIAMOND));
        helper.assertTrue(level.addFreshEntity(after), "drop suppression escaped the removal scope");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void placedChargeWaveResumesAndRechecksPermission(GameTestHelper helper) {
        var level = helper.getLevel();
        var nearRel = new BlockPos(2, 2, 2);
        var farRel = new BlockPos(4, 2, 2);
        var near = helper.absolutePos(nearRel);
        var far = helper.absolutePos(farRel);
        helper.setBlock(nearRel, Blocks.STONE);
        helper.setBlock(farRel, Blocks.STONE);
        var phase = PlacedChargeTerrain.Phase.FINAL_WAVE;
        var scan = new PlacedChargeTerrain.TerrainScan(level, near.getCenter(), 0, phase);
        helper.assertTrue(!scan.advance(32, System.nanoTime()) && !scan.advance(1, Long.MAX_VALUE),
                "An expired deadline or one operation finished the terrain scan");
        int slices = 0;
        while (!scan.advance(31, Long.MAX_VALUE)) {
            helper.assertTrue(++slices < 100, "Terrain scan stopped advancing");
        }
        var candidates = scan.result();
        helper.assertTrue(slices > 1 && candidates.equals(PlacedChargeTerrain.collect(level, near.getCenter(), 0, phase)),
                "Sliced scan changed the set or order of candidates");
        helper.assertTrue(scan.advance(1, Long.MAX_VALUE) && scan.result().equals(candidates),
                "Resuming a finished scan changed its result");
        // Bound writes to this GameTest's two fixture cells, even when the scan sees terrain outside it.
        var planned = candidates.stream().filter(pos -> pos.equals(near) || pos.equals(far)).toList();
        helper.assertTrue(planned.equals(java.util.List.of(near, far)),
                "Terrain scan did not find the two fixture cells in order: " + planned);
        org.slf4j.LoggerFactory.getLogger(PlacedChargeGameTests.class).info(
                "Placed-charge wave fixture: {} loaded candidates, {} selected", candidates.size(), planned.size());
        var wave = new PlacedChargeTerrain.Wave(level, planned, 0, phase);
        var visited = new java.util.ArrayList<BlockPos>();
        helper.assertTrue(!wave.advance(pos -> visited.add(pos), System.nanoTime()) && visited.isEmpty(),
                "Expired budget visited a cell");
        helper.assertTrue(!wave.advance(pos -> { visited.add(pos); return true; }, Long.MAX_VALUE)
                && visited.equals(java.util.List.of(near)) && level.getBlockState(near).isAir()
                && level.getBlockState(far).is(Blocks.STONE),
                "Wave did not yield after the nearest cell; visited=" + visited + ", near=" + level.getBlockState(near)
                        + ", far=" + level.getBlockState(far));
        // A permission change between batches must leave that cell intact.
        helper.assertTrue(wave.advance(pos -> { visited.add(pos); return !pos.equals(far); }, Long.MAX_VALUE)
                && visited.equals(java.util.List.of(near, far)) && level.getBlockState(far).is(Blocks.STONE),
                "Resumed wave repeated work or used stale permission");
        helper.assertTrue(wave.advance(pos -> { visited.add(pos); return true; }, Long.MAX_VALUE) && visited.size() == 2,
                "Finished wave visited another cell");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void placedChargeSeparatesPhasesAndRechecksTerrainBeforeErasing(GameTestHelper helper) {
        var level = helper.getLevel();
        var near = helper.absolutePos(new BlockPos(2, 2, 2));
        var far = helper.absolutePos(new BlockPos(5, 2, 2));
        var center = near.west(2).getCenter();
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.STONE);
        helper.setBlock(new BlockPos(5, 2, 2), Blocks.STONE);
        var swallowed = new HashSet<>(PlacedChargeTerrain.collect(level, center, 0, PlacedChargeTerrain.Phase.SWALLOW));
        var blast = PlacedChargeTerrain.collect(level, center, 0, PlacedChargeTerrain.Phase.FINAL_WAVE);
        helper.assertTrue(swallowed.contains(near) && !swallowed.contains(far)
                && blast.contains(far) && blast.indexOf(near) < blast.indexOf(far), "phase radius or shell order changed");
        helper.assertTrue(!PlacedChargeTerrain.erase(level, near, pos -> !pos.equals(near))
                && level.getBlockState(near).is(Blocks.STONE), "a subsequent protection denial was ignored");
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.BEDROCK);
        helper.assertTrue(!PlacedChargeTerrain.erase(level, near, pos -> true)
                && level.getBlockState(near).is(Blocks.BEDROCK), "a later unbreakable replacement was erased");
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 3, 2), Blocks.TORCH);
        helper.assertTrue(!PlacedChargeTerrain.erase(level, near, pos -> true)
                && level.getBlockState(near.above()).is(Blocks.TORCH), "an attached block lost its support");
        helper.succeed();
    }
}
