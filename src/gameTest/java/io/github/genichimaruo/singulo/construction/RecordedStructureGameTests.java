package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RecordedStructureGameTests {
    @GameTest(template = "empty")
    public static void recordedMaterialsSurviveItemSaveAndNetwork(GameTestHelper h) {
        var low = new BlockPos(1, 1, 1);
        var high = low.offset(2, 1, 2);
        var log = Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        var stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST)
                .setValue(StairBlock.HALF, Half.TOP);
        var top = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
        h.setBlock(low, log);
        h.setBlock(low.east(), stairs);
        h.setBlock(low.east(2), top);
        h.setBlock(low.south(), Blocks.STONE_SLAB);
        h.setBlock(low.south().east(), Blocks.OAK_FENCE);
        h.setBlock(low.south().east(2), Blocks.COBBLESTONE_WALL);
        h.setBlock(low.south(2), Blocks.GLASS_PANE);
        h.setBlock(low.south(2).east(), Blocks.GLASS);
        h.setBlock(high, Blocks.OAK_LEAVES);
        var level = h.getLevel();
        var record = RecordedStructure.capture(level, h.absolutePos(high), h.absolutePos(low), Direction.WEST);
        var origin = BlockPos.ZERO;
        h.assertTrue(record.width() == 3 && record.height() == 2 && record.depth() == 3 && record.back() == Direction.WEST
                && record.blocks().size() == 9 && !record.blocks().containsKey(origin.above()), "Wrong bounds or air included");
        h.assertTrue(record.blocks().get(origin) == log && record.blocks().get(origin.east()) == stairs
                && record.blocks().get(origin.east(2)) == top && record.blocks().get(origin.south()) == Blocks.STONE_SLAB.defaultBlockState(),
                "Changed log axis, stairs or slab half");
        h.assertTrue(record.blocks().get(new BlockPos(2, 1, 2)).getValue(LeavesBlock.PERSISTENT), "Recorded leaves can decay");
        h.assertTrue(RecordedStructure.matches(stairs, stairs.setValue(StairBlock.SHAPE, StairsShape.INNER_LEFT))
                && !RecordedStructure.matches(stairs, stairs.setValue(StairBlock.FACING, Direction.WEST))
                && !RecordedStructure.matches(top, Blocks.STONE_SLAB.defaultBlockState())
                && !RecordedStructure.matches(log, Blocks.OAK_LOG.defaultBlockState()), "Lost a fixed property or compared stair shape");
        var fence = Blocks.OAK_FENCE.defaultBlockState();
        h.assertTrue(RecordedStructure.matches(fence, fence.setValue(FenceBlock.NORTH, true)), "Compared a fence connection");

        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), record);
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_CORNER.get(), GlobalPos.of(level.dimension(), h.absolutePos(low)));
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_BACK.get(), Direction.NORTH);
        var registries = level.registryAccess();
        var restored = ItemStack.of(card.save(new CompoundTag()));
        h.assertTrue(ItemStack.matches(card, restored), "Item save changed the record or pending selection");
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeItem(restored);
            h.assertTrue(ItemStack.matches(card, buffer.readItem()) && !buffer.isReadable(),
                    "Item synchronization changed the record or pending selection");
        } finally {
            buffer.release();
        }
        h.succeed();
    }

    private static void expectInvalid(GameTestHelper h, String reason, BlockPos at, Runnable action) {
        try {
            action.run();
            h.fail("Accepted invalid record " + reason);
        } catch (RecordedStructure.Invalid invalid) {
            h.assertTrue(reason.equals(invalid.reason()) && (at == null || at.equals(invalid.pos())),
                    "Unexpected rejection " + invalid.reason() + " at " + invalid.pos());
        }
    }

    private static CompoundTag roundTrip(GameTestHelper h, RecordedStructure record) {
        var tag = (CompoundTag) RecordedStructure.CODEC.encodeStart(NbtOps.INSTANCE, record).getOrThrow(false, h::fail);
        var restored = RecordedStructure.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow(false, h::fail);
        h.assertTrue(restored.equals(record), "Block states changed on disk");
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
            SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
            SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), restored);
            buf.writeItem(card);
            h.assertTrue(record.equals(ConstructionBlueprintItem.recording(buf.readItem())) && !buf.isReadable(),
                    "Block states changed on the wire");
        } finally {
            buf.release();
        }
        return tag;
    }

    @GameTest(template = "empty")
    public static void recordingKeepsBlockStatesWithoutCopyingInventories(GameTestHelper h) {
        var local = new BlockPos(1, 1, 1);
        var start = h.absolutePos(local);
        var end = h.absolutePos(local.east());
        var level = h.getLevel();
        h.setBlock(local, Blocks.CHEST);
        var lit = Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, true);
        h.setBlock(local.east(), lit);
        var empty = RecordedStructure.capture(level, start, end, Direction.EAST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, local);
        FurnaceBlockEntity furnace = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, local.east());
        chest.setItem(0, new ItemStack(Items.DIAMOND, 7));
        furnace.setItem(0, new ItemStack(Items.RAW_IRON, 3));
        var full = RecordedStructure.capture(level, end, start, Direction.EAST);
        h.assertTrue(full.blocks().equals(Map.of(BlockPos.ZERO, level.getBlockState(start), BlockPos.ZERO.east(), lit)),
                "Skipped the chest or lost the furnace's lit state");
        h.assertTrue(roundTrip(h, full).equals(roundTrip(h, empty)), "Inventory data leaked into the blueprint");
        h.assertTrue(chest.countItem(Items.DIAMOND) == 7 && furnace.countItem(Items.RAW_IRON) == 3
                && level.getBlockState(end) == lit, "Changed a source inventory or the furnace during capture");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void recordingRetainsSpecialStatesAndRejectsAirAndBadBounds(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 1, 2));
        expectInvalid(h, "empty", null, () -> RecordedStructure.capture(h.getLevel(), pos, pos, Direction.NORTH));
        var stone = Blocks.STONE.defaultBlockState();
        expectInvalid(h, "large", null, () -> new RecordedStructure(33, 1, 1, Direction.NORTH, Map.of(BlockPos.ZERO, stone)));
        expectInvalid(h, "large", null, () -> RecordedStructure.validateBounds(pos, pos.above(32)));
        expectInvalid(h, "large", null, () -> RecordedStructure.validateBounds(pos.north(32), pos));
        expectInvalid(h, "unsupported", null, () -> new RecordedStructure(1, 1, 1, Direction.NORTH, Map.of(BlockPos.ZERO.east(), stone)));
        for (var air : List.of(Blocks.AIR, Blocks.CAVE_AIR, Blocks.VOID_AIR)) {
            h.assertFalse(RecordedStructure.supported(air.defaultBlockState()), "Accepted air " + air);
            expectInvalid(h, "unsupported", BlockPos.ZERO,
                    () -> new RecordedStructure(1, 1, 1, Direction.NORTH, Map.of(BlockPos.ZERO, air.defaultBlockState())));
        }
        var blocks = new HashMap<BlockPos, BlockState>();
        for (var state : List.of(Blocks.WATER.defaultBlockState().setValue(BlockStateProperties.LEVEL, 6),
                Blocks.LAVA.defaultBlockState(), Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, true),
                Blocks.RED_BED.defaultBlockState(), Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 4),
                Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, 7),
                Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 3), Blocks.SAND.defaultBlockState(),
                Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.WATERLOGGED, true)
                        .setValue(StairBlock.SHAPE, StairsShape.INNER_LEFT),
                Blocks.OAK_FENCE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true).setValue(FenceBlock.NORTH, true),
                Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE))) {
            h.assertTrue(RecordedStructure.supported(state), "Cannot record " + state);
            blocks.put(BlockPos.ZERO.east(blocks.size()), state);
        }
        var record = new RecordedStructure(blocks.size(), 1, 1, Direction.NORTH, blocks);
        h.assertTrue(record.blocks().equals(blocks), "Changed a special state during capture");
        roundTrip(h, record);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void everyRegisteredNonAirDefaultStateRoundTrips(GameTestHelper h) {
        // 上限より多く登録されていても、ワールドには配置せず複数の設計図に分ける。
        int side = RecordedStructure.MAX_SIDE;
        var blocks = new HashMap<BlockPos, BlockState>();
        for (var block : BuiltInRegistries.BLOCK) {
            var state = block.defaultBlockState();
            if (RecordedStructure.supported(state) == state.isAir()) h.fail("Unexpected scan support for " + state);
            if (state.isAir()) continue;
            int i = blocks.size();
            blocks.put(new BlockPos(i % side, i / side % side, i / (side * side)), state);
            if (blocks.size() == RecordedStructure.MAX_CELLS) {
                roundTrip(h, new RecordedStructure(side, side, side, Direction.SOUTH, blocks));
                blocks.clear();
            }
        }
        if (!blocks.isEmpty()) roundTrip(h, new RecordedStructure(side, side, side, Direction.SOUTH, blocks));
        h.succeed();
    }

    private static void corrupt(GameTestHelper h, CompoundTag tag) {
        h.assertTrue(RecordedStructure.CODEC.parse(NbtOps.INSTANCE, tag).error().isPresent(), "Read corrupted save " + tag);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
            SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
            card.getOrCreateTag().put(SinguloComponents.CONSTRUCTION_RECORD.get().name(), tag);
            buf.writeItem(card);
            h.assertTrue(ConstructionBlueprintItem.recording(buf.readItem()) == null && !buf.isReadable(),
                    "Read corrupted network record " + tag);
        } finally {
            buf.release();
        }
    }

    @GameTest(template = "empty")
    public static void recordingCodecRejectsCorruptPaletteBoundsAndIndices(GameTestHelper h) {
        var record = new RecordedStructure(1, 1, 1, Direction.NORTH, Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        var base = (CompoundTag) RecordedStructure.CODEC.encodeStart(NbtOps.INSTANCE, record).getOrThrow(false, h::fail);
        // チェスト自体は記録できても、プロパティの省略や末尾に付けた中身のNBTは許可しない。
        for (String key : List.of("singulo:missing_construction_material", "minecraft:chest", "minecraft:air",
                "minecraft:cave_air", "minecraft:void_air", "minecraft:stone[unknown=true]", "minecraft:oak_log[axis=bad]",
                "minecraft:stone{}", "minecraft:chest[facing=north,type=single,waterlogged=false]{Items:[]}")) {
            var tag = base.copy();
            var palette = new ListTag();
            palette.add(StringTag.valueOf(key));
            tag.put("palette", palette);
            corrupt(h, tag);
        }
        for (var cells : List.of(new byte[0], new byte[]{0}, new byte[]{2}, new byte[]{1, 1})) {
            var tag = base.copy();
            tag.putByteArray("cells", cells);
            corrupt(h, tag);
        }
        for (boolean duplicate : List.of(true, false)) {
            var tag = base.copy();
            tag.putInt("width", 2);
            var palette = new ListTag();
            palette.add(StringTag.valueOf("minecraft:stone"));
            palette.add(StringTag.valueOf(duplicate ? "minecraft:stone" : "minecraft:dirt"));
            tag.put("palette", palette);
            tag.putByteArray("cells", duplicate ? new byte[]{1, 2} : new byte[]{1, 1});
            corrupt(h, tag);
        }
        var tooLarge = base.copy();
        tooLarge.putInt("depth", 33);
        tooLarge.putByteArray("cells", new byte[33]);
        corrupt(h, tooLarge);
        var vertical = base.copy();
        vertical.putString("back", "up");
        corrupt(h, vertical);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void maximumRecordHandlesMoreThan255DistinctStates(GameTestHelper h) {
        var palette = BuiltInRegistries.BLOCK.stream().map(Block::defaultBlockState)
                .filter(RecordedStructure::supported).limit(256).toList();
        h.assertTrue(palette.size() == 256, "Insufficient palette coverage");
        var blocks = new HashMap<BlockPos, BlockState>();
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 31, 31, 31)) {
            blocks.put(pos.immutable(), palette.get(blocks.size() % palette.size()));
        }
        var record = new RecordedStructure(32, 32, 32, Direction.EAST, blocks);
        blocks.clear();
        var tag = roundTrip(h, record);
        h.assertTrue(record.blocks().size() == 32768 && tag.getByteArray("cells").length == 65536,
                "Truncated a large palette, shared mutable blocks or changed a cell");
        h.succeed();
    }
}
