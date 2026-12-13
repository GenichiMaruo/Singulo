package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Mode;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionModeGameTests {
    private static final int POWER = 10000;

    private record Site(ConstructionStationBlockEntity station, BlockPos start, ConstructionMenu menu,
                        net.minecraft.server.level.ServerPlayer owner) {}

    private static Site setUp(GameTestHelper h, Map<BlockPos, BlockState> layout) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var id = new UUID(0xAE0A, h.absolutePos(STATION).asLong());
        var owner = TestScope.loggedInPlayer(h, id, "repair_owner");
        owner.moveTo(Vec3.atBottomCenterOf(h.absolutePos(STATION.east(3))), 0, 0);
        guard(h, id);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity station = h.getBlockEntity(STATION);
        station.setOwner(id);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(7, 3, 1, Direction.SOUTH, layout));
        station.inventory().setStackInSlot(0, card);
        station.energy().setEnergy(POWER);
        var menu = (ConstructionMenu) station.createMenu(1, owner.getInventory(), owner);
        return new Site(station, new ConstructionPlan(station.getBlockPos(), Direction.SOUTH, card).controller, menu, owner);
    }

    @GameTest(template = "huge", batch = "construction_modes", timeoutTicks = 500)
    public static void repairFillsOnlyMissingPartsAndPreservesUnrelatedBlocks(GameTestHelper h) {
        var stone = Blocks.STONE.defaultBlockState();
        var s = setUp(h, Map.of(BlockPos.ZERO, stone, BlockPos.ZERO.east(), stone, BlockPos.ZERO.east(2), stone));
        var level = h.getLevel();
        var be = s.station();
        level.setBlockAndUpdate(s.start(), stone);
        level.setBlockAndUpdate(s.start().east(2), Blocks.BRICKS.defaultBlockState());
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.STONE, 2));
        h.assertTrue(s.menu().clickMenuButton(s.owner(), ConstructionMenu.REPAIR) && !be.toggleClearance()
                && !be.toggleExcavation(), "Repair permitted clearing");
        var row = s.menu().snapshot(be).materials().getFirst();
        h.assertTrue(row.required() == 3 && row.available() == 2 && row.installed() == 1 && row.missing() == 0,
                "Repair report counted the obstruction as stock or a missing material");
        h.assertTrue(s.menu().clickMenuButton(s.owner(), ConstructionMenu.START) && !be.selectMode(Mode.SALVAGE),
                "Work mode was mutable after start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!be.active(), "Repair stuck: " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(level.getBlockState(s.start()) == stone && level.getBlockState(s.start().east()) == stone
                            && level.getBlockState(s.start().east(2)).is(Blocks.BRICKS), "Repair replaced unrelated blocks");
                    h.assertTrue(be.energy().getEnergyStored() == POWER - ConstructionStationBlockEntity.COST
                            && be.inventory().getStackInSlot(1).getCount() == 1, "Incorrect repair cost");
                }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_modes", timeoutTicks = 800)
    public static void salvageOnlyRecoversApprovedPartsTopDownAcrossReload(GameTestHelper h) {
        var stone = Blocks.STONE.defaultBlockState();
        var s = setUp(h, Map.of(BlockPos.ZERO, stone, BlockPos.ZERO.above(), stone,
                BlockPos.ZERO.east(2), stone, BlockPos.ZERO.east(3), stone,
                BlockPos.ZERO.east(4), Blocks.CHEST.defaultBlockState()));
        var level = h.getLevel();
        var p = s.start();
        var be = s.station();
        level.setBlockAndUpdate(p, stone);
        level.setBlockAndUpdate(p.above(), stone);
        level.setBlockAndUpdate(p.east(2), Blocks.BRICKS.defaultBlockState());
        level.setBlockAndUpdate(p.east(4), Blocks.CHEST.defaultBlockState());
        h.setBlock(STATION.west(), Blocks.BARREL);
        BarrelBlockEntity barrel = h.getBlockEntity(STATION.west());
        barrel.setItem(0, new ItemStack(Blocks.STONE, 63));
        for (int i = 1; i < barrel.getContainerSize(); i++) barrel.setItem(i, new ItemStack(Blocks.DIRT, 64));
        h.assertTrue(s.menu().clickMenuButton(s.owner(), ConstructionMenu.SALVAGE)
                && !s.menu().clickMenuButton(s.owner(), ConstructionMenu.START)
                && be.clearingTargets().size() == 2 && !be.active(), "Selection did not require a separate dismantle action");
        level.setBlockAndUpdate(p.east(3), stone);
        h.assertTrue(s.menu().clickMenuButton(s.owner(), ConstructionMenu.START_SALVAGE), "Could not dismantle");
        var saved = be.saveWithoutMetadata(level.registryAccess());
        be.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(be.mode() == Mode.SALVAGE && be.clearingTargets().size() == 2, "Lost approval list on reload");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.isEmptyBlock(p.above()), "Upper part not removed: " + be.status()))
                .thenExecute(() -> h.assertTrue(level.getBlockState(p) == stone, "Removed bottom before top"))
                .thenWaitUntil(() -> h.assertTrue(!be.active(), "Dismantling stalled: " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(p) && level.getBlockState(p.east(2)).is(Blocks.BRICKS)
                            && level.getBlockState(p.east(3)) == stone && level.getBlockState(p.east(4)).is(Blocks.CHEST),
                            "Rebuilt the design or removed an unapproved block");
                    h.assertTrue(barrel.countItem(Blocks.STONE.asItem()) == 64 && be.inventory().getStackInSlot(1).getCount() == 1
                            && be.inventory().getStackInSlot(1).is(Blocks.STONE.asItem())
                            && be.energy().getEnergyStored() == POWER - 2 * ConstructionStationBlockEntity.COST,
                            "Recovered the wrong amount");
                }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_modes")
    public static void reportPagesCoverAllMaterialTypes(GameTestHelper h) {
        var blocks = new HashMap<BlockPos, BlockState>();
        var palette = java.util.List.of(Blocks.DIRT, Blocks.COBBLESTONE, Blocks.OAK_PLANKS,
                Blocks.STONE, Blocks.BRICKS, Blocks.GLASS, Blocks.SPRUCE_PLANKS);
        for (int i = 0; i < palette.size(); i++) blocks.put(BlockPos.ZERO.east(i), palette.get(i).defaultBlockState());
        var s = setUp(h, blocks);
        var be = s.station();
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.BRICKS));
        h.assertTrue(be.selectMode(Mode.BUILD), "Preview failed");
        var first = s.menu().snapshot(be);
        s.menu().receive(first);
        h.assertTrue(first.pages() == 2 && first.materials().size() == 6 && first.materials().stream().allMatch(m -> m.missing() == 1)
                && s.menu().clickMenuButton(s.owner(), ConstructionMenu.NEXT), "Missing components were not prioritized");
        var last = s.menu().snapshot(be);
        h.assertTrue(last.materials().size() == 1 && last.materials().getFirst().available() == 1
                && last.materials().getFirst().missing() == 0, "Last material row is incorrect");
        h.succeed();
    }
}
