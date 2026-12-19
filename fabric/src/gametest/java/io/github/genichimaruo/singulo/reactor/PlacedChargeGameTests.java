package io.github.genichimaruo.singulo.reactor;

import java.util.HashSet;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;

public final class PlacedChargeGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void placedChargeRisingEdgeAndSavedFuse(GameTestHelper helper) {
        var level = helper.getLevel();
        var rel = new BlockPos(3, 2, 3);
        var pos = helper.absolutePos(rel);
        var power = rel.west();
        var block = PlacedChargeGameTestRegistration.BLOCK;
        var placer = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.setBlock(power, Blocks.REDSTONE_BLOCK);
        helper.setBlock(rel, block);
        block.setPlacedBy(level, pos, level.getBlockState(pos), placer, ItemStack.EMPTY);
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
        var candidates = PlacedChargeTerrain.collect(level, near.getCenter(), 0, phase);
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
