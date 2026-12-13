package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.construction.ConstructionRemoval.Result;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionRemovalGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    private record Site(ServerLevel level, UUID owner, BlockPos pos, ItemStackHandler inventory) {
        Result remove() {
            return ConstructionRemoval.remove(level, owner, pos, level.getBlockState(pos), inventory, () -> true);
        }

        void noOutput(GameTestHelper h) {
            for (int i = 1; i < inventory.getSlots(); i++) {
                h.assertTrue(inventory.getStackInSlot(i).isEmpty(), "Unexpected output in slot " + i);
            }
            noDrops(h);
        }

        void noDrops(GameTestHelper h) {
            h.assertTrue(inventory.getStackInSlot(0).is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()), "Overwrote blueprint");
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty(), "Dropped items on the ground");
        }
    }

    private static Site site(GameTestHelper h) {
        var station = new BlockPos(1, 1, 1);
        var owner = new UUID(0xC1EA, h.absolutePos(station).asLong());
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = h.getBlockEntity(station);
        be.setOwner(owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        var kind = Blueprints.Kind.COOLING_TOWER;
        ConstructionBlueprintItem.design(card, kind, kind.defaultSize());
        be.inventory().setStackInSlot(0, card);
        h.setBlock(AT.below(), Blocks.DIRT);
        return new Site(h.getLevel(), owner, h.absolutePos(AT), be.inventory());
    }

    @GameTest(template = "empty")
    public static void clearingReturnsOneOriginalBlockAndNoPlantDrops(GameTestHelper h) {
        var s = site(h);
        for (var block : List.of(Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.STONE, Blocks.OAK_LOG, Blocks.OAK_PLANKS,
                Blocks.SAND, Blocks.GLASS, Blocks.OAK_LEAVES, Blocks.STONE_SLAB, Blocks.STONE_STAIRS,
                Blocks.OAK_FENCE, Blocks.COBBLESTONE_WALL, Blocks.GLASS_PANE)) {
            h.setBlock(AT, block);
            h.assertTrue(s.remove() == Result.REMOVED && s.level.isEmptyBlock(s.pos), "Failed to clear " + block);
            var recovered = s.inventory.extractItem(1, 64, false);
            h.assertTrue(recovered.is(block.asItem()) && recovered.getCount() == 1, "Wrong return for " + block);
            s.noOutput(h);
        }
        h.setBlock(AT, Blocks.SHORT_GRASS);
        h.assertTrue(s.remove() == Result.REMOVED && s.level.isEmptyBlock(s.pos), "Did not clear vegetation");
        s.noOutput(h);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void clearingChecksCapacityBeforeRemovalAndAfterEvents(GameTestHelper h) {
        var s = site(h);
        h.setBlock(AT, Blocks.GLASS);
        for (int i = 1; i < 19; i++) s.inventory.setStackInSlot(i, new ItemStack(Blocks.STONE, 64));
        h.assertTrue(s.remove() == Result.FULL && s.level.getBlockState(s.pos).is(Blocks.GLASS), "Broke without room");
        s.inventory.setStackInSlot(18, new ItemStack(Blocks.GLASS, 63));
        Consumer<BlockEvent.BreakEvent> fill = event -> {
            if (event.getLevel() == s.level && event.getPos().equals(s.pos)) {
                s.inventory.insertItem(18, new ItemStack(Blocks.GLASS), false);
            }
        };
        NeoForge.EVENT_BUS.addListener(fill);
        try {
            h.assertTrue(s.remove() == Result.FULL && s.level.getBlockState(s.pos).is(Blocks.GLASS)
                    && s.inventory.getStackInSlot(18).getCount() == 64, "Used stale output reservation");
        } finally {
            NeoForge.EVENT_BUS.unregister(fill);
        }
        s.inventory.extractItem(1, 64, false);
        s.inventory.extractItem(18, 1, false);
        h.assertTrue(s.remove() == Result.REMOVED && s.level.isEmptyBlock(s.pos)
                && s.inventory.getStackInSlot(1).isEmpty() && s.inventory.getStackInSlot(18).getCount() == 64,
                "Did not reuse last matching stack");
        s.noDrops(h);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void clearingHonorsOwnerCancellationAndReplacement(GameTestHelper h) {
        var s = site(h);
        h.setBlock(AT, Blocks.STONE);
        int[] calls = {0};
        boolean[] valid = {true};
        Consumer<BlockEvent.BreakEvent> listener = event -> {
            if (event.getLevel() != s.level || !event.getPos().equals(s.pos)) return;
            h.assertTrue(event.getPlayer() instanceof FakePlayer && event.getPlayer().getUUID().equals(s.owner),
                    "Event used wrong owner");
            switch (++calls[0]) {
                case 1 -> event.setCanceled(true);
                case 2 -> h.setBlock(AT, Blocks.GOLD_BLOCK);
                case 3 -> valid[0] = false;
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            h.assertTrue(s.remove() == Result.PROTECTED && s.level.getBlockState(s.pos).is(Blocks.STONE), "Ignored cancellation");
            h.assertTrue(s.remove() == Result.BLOCKED && s.level.getBlockState(s.pos).is(Blocks.GOLD_BLOCK), "Removed replacement");
            var result = ConstructionRemoval.remove(s.level, s.owner, s.pos, s.level.getBlockState(s.pos), s.inventory, () -> valid[0]);
            h.assertTrue(result == Result.BLOCKED && calls[0] == 3 && s.level.getBlockState(s.pos).is(Blocks.GOLD_BLOCK),
                    "Continued after station lost its order");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        s.noOutput(h);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void clearingRechecksSnapshotAndSupportAfterPermission(GameTestHelper h) {
        var s = site(h);
        h.setBlock(AT, Blocks.STONE);
        int[] calls = {0};
        Consumer<BlockEvent.BreakEvent> change = event -> {
            if (event.getLevel() != s.level || !event.getPos().equals(s.pos)) return;
            if (++calls[0] == 1) s.level.restoringBlockSnapshots = true;
            else h.setBlock(AT.east(), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST));
        };
        boolean restoring = s.level.restoringBlockSnapshots;
        NeoForge.EVENT_BUS.addListener(change);
        try {
            var first = s.remove();
            s.level.restoringBlockSnapshots = restoring;
            h.assertTrue(first == Result.BLOCKED && s.level.getBlockState(s.pos).is(Blocks.STONE),
                    "Recovered an item during snapshot restoration");
            h.assertTrue(s.remove() == Result.BLOCKED && calls[0] == 2 && s.level.getBlockState(s.pos).is(Blocks.STONE)
                    && s.level.getBlockState(s.pos.east()).is(Blocks.WALL_TORCH), "Ignored newly attached torch");
        } finally {
            s.level.restoringBlockSnapshots = restoring;
            NeoForge.EVENT_BUS.unregister(change);
        }
        s.noOutput(h);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void clearingBesideScaffoldKeepsDependentBlocksAndFloor(GameTestHelper h) {
        var s = site(h);
        h.setBlock(AT, Blocks.END_STONE);
        h.setBlock(AT.above(), Blocks.CHORUS_FLOWER);
        h.setBlock(AT.east(), SinguloBlocks.CONSTRUCTION_SCAFFOLD.get());
        var anchor = s.level.getBlockEntity(s.pos.east());
        h.assertTrue(s.remove() == Result.BLOCKED && s.level.getBlockState(s.pos).is(Blocks.END_STONE)
                && s.level.getBlockState(s.pos.above()).is(Blocks.CHORUS_FLOWER), "Undermined a chorus flower");
        s.noOutput(h);
        h.setBlock(AT.above(), Blocks.AIR);
        h.assertTrue(s.remove() == Result.REMOVED && s.level.isEmptyBlock(s.pos)
                && anchor instanceof ConstructionScaffoldBlock.Anchor && s.level.getBlockEntity(s.pos.east()) == anchor,
                "Scaffold blocked clearance or lost its anchor");
        var recovered = s.inventory.extractItem(1, 64, false);
        h.assertTrue(recovered.is(Blocks.END_STONE.asItem()) && recovered.getCount() == 1, "Wrong recovered block");
        s.noOutput(h);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void clearingLeavesContainersSpecialBlocksAndSupportsIntact(GameTestHelper h) {
        var s = site(h);
        for (BlockState state : List.of(Blocks.CHEST.defaultBlockState(), Blocks.BEDROCK.defaultBlockState(),
                Blocks.BARRIER.defaultBlockState(), Blocks.WATER.defaultBlockState(), Blocks.DIAMOND_ORE.defaultBlockState(),
                Blocks.ANCIENT_DEBRIS.defaultBlockState(), Blocks.PETRIFIED_OAK_SLAB.defaultBlockState(),
                Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE),
                Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true))) {
            s.level.setBlock(s.pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            h.assertTrue(s.remove() == Result.BLOCKED && s.level.getBlockState(s.pos) == state, "Removed unsafe " + state);
        }
        h.setBlock(AT, Blocks.STONE);
        h.setBlock(AT.above(), Blocks.SAND);
        h.assertTrue(s.remove() == Result.BLOCKED && s.level.getBlockState(s.pos.above()).is(Blocks.SAND),
                "Undermined a falling block");
        h.setBlock(AT.above(), Blocks.AIR);
        h.setBlock(AT.east(), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST));
        h.assertTrue(s.remove() == Result.BLOCKED && s.level.getBlockState(s.pos).is(Blocks.STONE)
                && s.level.getBlockState(s.pos.east()).is(Blocks.WALL_TORCH), "Detached a wall torch");
        s.noOutput(h);
        h.succeed();
    }
}
