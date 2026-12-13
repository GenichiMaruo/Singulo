package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import io.github.genichimaruo.singulo.test.harness.TestNbt;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionAccessGameTests {
    private static final BlockPos STATION = new BlockPos(7, 1, 10);
    private static final int ENERGY = 32_000;

    private static ConstructionStationBlockEntity site(GameTestHelper h, RecordedStructure record) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.LIGHT_GRAY_CONCRETE);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.SOUTH));
        ConstructionStationBlockEntity be = TestBlocks.get(h, STATION);
        var owner = new UUID(0xA11, be.getBlockPos().asLong());
        be.setOwner(owner);
        be.energy().setEnergy(ENERGY);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), record);
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        be.inventory().setStackInSlot(0, card);
        for (int z = -3; z <= 3; z += 3) {
            var dock = STATION.east(5).south(z);
            guard(h, owner, dock).snapTo(Vec3.atBottomCenterOf(h.absolutePos(dock.above())), 0, 0);
        }
        return be;
    }

    /** 北の展示。掘削を選ばずに開始したセーブを読み直し、対象を確認してから掘る。 */
    @GameTest(template = "huge", batch = "construction_access", timeoutTicks = 1800)
    public static void sealedShowcaseCanSelectDigAfterLoadingBlockedStart(GameTestHelper h) {
        var parts = new HashMap<BlockPos, BlockState>();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var pos = STATION.offset(x, 0, z - 3);
            for (int y = 0; y < 4; y++) h.setBlock(pos.above(y), Blocks.STONE);
            h.setBlock(pos.above(4), Blocks.GLASS);
            if (Math.abs(x) == 2 || Math.abs(z) == 2) continue;
            var local = new BlockPos(x + 1, 0, z + 1);
            boolean center = x == 0 && z == 0;
            if (!center) h.setBlock(pos, Blocks.STONE_BRICKS);
            parts.put(local, (center ? Blocks.OAK_PLANKS : Blocks.STONE_BRICKS).defaultBlockState());
            if (x != 0 && z != 0) parts.put(local.above(), Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState());
        }
        var be = site(h, new RecordedStructure(3, 2, 3, Direction.NORTH, parts));
        h.setBlock(STATION.west(), Blocks.CHEST);
        ChestBlockEntity chest = TestBlocks.get(h, STATION.west());
        chest.setItem(0, new ItemStack(Blocks.OAK_PLANKS));
        chest.setItem(1, new ItemStack(Blocks.LIGHT_BLUE_STAINED_GLASS, 4));
        var registries = h.getLevel().registryAccess();
        var saved = be.saveWithoutMetadata(registries);
        saved.putBoolean("running", true);
        saved.putBoolean("stopped", false);
        TestNbt.load(be, saved, registries);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!be.active() && be.status() == Status.NEEDS_DIG,
                        "Could not change excavation mode after reload " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(!be.start() && be.toggleClearance() && !be.start() && be.status() == Status.NEEDS_DIG
                            && !be.excavating() && !be.locked(0) && be.value(4) == 0, "Locked or expanded the site");
                    h.assertTrue(be.toggleExcavation() && be.clearingTargets().size() == 92
                            && !be.active() && be.energy().getEnergyStored() == ENERGY && chest.getItem(1).getCount() == 4
                            && be.start(), "Failed to confirm excavation without spending in preview");
                }).thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED, "Failed at " + be.status()
                        + " remaining=" + be.clearingTargets().size() + " jobs=" + be.placements()))
                .thenExecute(() -> {
                    for (int slot = 1; slot < be.inventory().getSlots(); slot++) {
                        h.assertTrue(be.inventory().getStackInSlot(slot).isEmpty(), "Excavated into station instead of chest");
                    }
                    for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                        var stack = chest.getItem(slot);
                        h.assertTrue(stack.isEmpty() || stack.is(Blocks.STONE.asItem()), "Left unused materials in chest");
                    }
                    h.assertTrue(chest.countItem(Blocks.STONE.asItem()) == 92 && be.energy().getEnergyStored()
                            == ENERGY - 97 * ConstructionStationBlockEntity.COST, "Incorrect recovery or consumption");
                    for (var pos : BlockPos.betweenClosed(STATION.offset(-2, 4, -5), STATION.offset(2, 4, -1))) {
                        h.assertBlockPresent(Blocks.GLASS, pos);
                    }
                    h.assertBlockPresent(Blocks.OAK_PLANKS, STATION.north(3));
                }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_access", timeoutTicks = 900)
    public static void footLevelGapInBuriedAisleStillNeedsDig(GameTestHelper h) {
        var be = site(h, new RecordedStructure(1, 1, 1, Direction.NORTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        var entry = STATION.east().north();
        for (var pos : BlockPos.betweenClosed(STATION.offset(-1, 0, -3), STATION.offset(1, 2, -1))) {
            if (!pos.equals(entry)) h.setBlock(pos, Blocks.STONE);
        }
        h.assertTrue(!be.start() && be.status() == Status.NEEDS_DIG && !be.active(),
                "One block of air was mistaken for a walkable aisle");
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.OAK_PLANKS));
        h.assertTrue(be.toggleExcavation() && be.clearingTargets().size() == 26 && be.start() && be.demolishing(),
                "The approved aisle could not be opened");
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == Status.FINISHED && be.energy().getEnergyStored()
                    == ENERGY - 27 * ConstructionStationBlockEntity.COST, "Could not finish the buried aisle " + be.status());
            h.assertBlockPresent(Blocks.OAK_PLANKS, STATION.north(2));
            h.assertBlockPresent(Blocks.AIR, entry.above());
        });
    }

    @GameTest(template = "huge", batch = "construction_access")
    public static void openingApprovalIsMinimalAndCannotFollowReplacements(GameTestHelper h) {
        var be = site(h, new RecordedStructure(1, 1, 1, Direction.NORTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        var shaft = STATION.east();
        var front = shaft.south();
        for (int y = 0; y < 2; y++) {
            h.setBlock(shaft.above(y), Blocks.STONE);
            h.setBlock(shaft.north().above(y), Blocks.STONE);
            h.setBlock(front.above(y), Blocks.STONE);
        }
        h.assertTrue(be.toggleExcavation() && be.clearingTargets().size() == 4 && !be.openingApproach(),
                "Would dig through the front wall despite open side access");
        h.setBlock(shaft.east(), Blocks.STONE);
        h.assertTrue(!be.start() && !be.active() && !be.openingApproach(), "Expanded the old approval after closing the side");
        h.assertTrue(be.toggleExcavation() && be.toggleExcavation() && be.clearingTargets().size() == 6
                && be.value(ConstructionMenu.OPENING_APPROACH) == 1
                && be.getUpdateTag(h.getLevel().registryAccess()).getBooleanOr("openingApproach", false),
                "Missing two-block approach in the new preview");
        h.setBlock(front, Blocks.DIRT);
        h.assertTrue(!be.start() && !be.active() && !be.clearingTargets().contains(h.absolutePos(front)),
                "Approved a replacement without a new preview");
        h.setBlock(front, Blocks.CHEST);
        h.assertTrue(be.toggleExcavation() && be.toggleExcavation() && be.value(ConstructionMenu.EXCLUDED) == 1
                && !be.start() && be.status() == Status.BLOCKED && be.energy().getEnergyStored() == ENERGY,
                "Started despite protected storage blocking the only entrance");
        h.assertBlockPresent(Blocks.CHEST, front);
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_access")
    public static void sealedFirstPartDoesNotSilentlyAuthorizeRemoval(GameTestHelper h) {
        var be = site(h, new RecordedStructure(1, 1, 1, Direction.NORTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        var pos = STATION.north(2);
        h.setBlock(pos, Blocks.STONE);
        h.assertTrue(be.preview() && be.clearanceEnabled() && !be.excavating() && !be.active()
                && be.clearingTargets().equals(Set.of(h.absolutePos(pos)))
                && be.energy().getEnergyStored() == ENERGY, "Default preview did not identify the obstacle");
        h.assertBlockPresent(Blocks.STONE, pos);
        h.assertTrue(be.toggleClearance() && !be.clearanceEnabled(), "Could not opt out of ordinary clearance");
        h.assertTrue(!be.start() && !be.active() && be.status() == Status.NEEDS_CLEAR
                && be.clearingTargets().isEmpty(), "Started without clearance approval");
        h.assertBlockPresent(Blocks.STONE, pos);
        h.assertTrue(be.toggleClearance() && be.clearingTargets().size() == 1 && be.start()
                && be.demolishing() && !be.excavating(), "Could not select ordinary clearance");
        h.succeed();
    }
}
