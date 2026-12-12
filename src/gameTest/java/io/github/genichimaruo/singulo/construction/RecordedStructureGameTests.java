package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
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
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), record);
        card.set(SinguloComponents.CONSTRUCTION_CORNER.get(), GlobalPos.of(level.dimension(), h.absolutePos(low)));
        card.set(SinguloComponents.CONSTRUCTION_BACK.get(), Direction.NORTH);
        var registries = level.registryAccess();
        var restored = ItemStack.parse(registries, card.save(registries)).orElseThrow();
        h.assertTrue(ItemStack.matches(card, restored), "Item save changed the record or pending selection");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            ItemStack.STREAM_CODEC.encode(buffer, restored);
            h.assertTrue(ItemStack.matches(card, ItemStack.STREAM_CODEC.decode(buffer)) && !buffer.isReadable(),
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

    @GameTest(template = "empty")
    public static void recordingRejectsUnsafeMaterialsWithoutChangingTheSource(GameTestHelper h) {
        var local = new BlockPos(2, 1, 2);
        var pos = h.absolutePos(local);
        var level = h.getLevel();
        expectInvalid(h, "empty", null, () -> RecordedStructure.capture(level, pos, pos, Direction.NORTH));
        h.setBlock(local, Blocks.CHEST);
        ChestBlockEntity chest = h.getBlockEntity(local);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 7));
        expectInvalid(h, "unsupported", pos, () -> RecordedStructure.capture(level, pos.west(), pos, Direction.EAST));
        h.assertTrue(chest.countItem(Items.DIAMOND) == 7, "Changed the inventory during capture");
        var stone = Blocks.STONE.defaultBlockState();
        expectInvalid(h, "large", null, () -> new RecordedStructure(17, 1, 1, Direction.NORTH, Map.of(BlockPos.ZERO, stone)));
        expectInvalid(h, "unsupported", null, () -> new RecordedStructure(1, 1, 1, Direction.NORTH, Map.of(BlockPos.ZERO.east(), stone)));
        for (var state : List.of(Blocks.WATER.defaultBlockState(), Blocks.LAVA.defaultBlockState(),
                Blocks.OAK_DOOR.defaultBlockState(), Blocks.RED_BED.defaultBlockState(), Blocks.CANDLE.defaultBlockState(),
                Blocks.SNOW.defaultBlockState(), Blocks.SEA_PICKLE.defaultBlockState(), Blocks.SAND.defaultBlockState(),
                Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.WATERLOGGED, true),
                Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE))) {
            h.assertFalse(RecordedStructure.supported(state), "Unsafe material accepted " + state);
            expectInvalid(h, "unsupported", BlockPos.ZERO,
                    () -> new RecordedStructure(1, 1, 1, Direction.NORTH, Map.of(BlockPos.ZERO, state)));
        }
        h.succeed();
    }

    private static void corrupt(GameTestHelper h, CompoundTag tag) {
        h.assertTrue(RecordedStructure.CODEC.parse(NbtOps.INSTANCE, tag).error().isPresent(), "Read corrupted save " + tag);
        var buf = Unpooled.buffer();
        try {
            ByteBufCodecs.TAG.encode(buf, tag);
            RecordedStructure.STREAM_CODEC.decode(buf);
            h.fail("Read corrupted network record " + tag);
        } catch (DecoderException expected) {
            // Persistence and the wire format must reject the same invalid records.
        } finally {
            buf.release();
        }
    }

    @GameTest(template = "empty")
    public static void recordingCodecRejectsCorruptPaletteBoundsAndIndices(GameTestHelper h) {
        var record = new RecordedStructure(1, 1, 1, Direction.NORTH, Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        var base = (CompoundTag) RecordedStructure.CODEC.encodeStart(NbtOps.INSTANCE, record).getOrThrow();
        for (String key : List.of("singulo:missing_construction_material", "minecraft:chest", "minecraft:air",
                "minecraft:stone[unknown=true]", "minecraft:oak_log[axis=bad]", "minecraft:stone{}")) {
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
        var tooLarge = base.copy();
        tooLarge.putInt("depth", 17);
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
        for (var pos : BlockPos.betweenClosed(0, 0, 0, 15, 15, 15)) {
            blocks.put(pos.immutable(), palette.get(blocks.size() % palette.size()));
        }
        var record = new RecordedStructure(16, 16, 16, Direction.EAST, blocks);
        blocks.clear();
        var tag = (CompoundTag) RecordedStructure.CODEC.encodeStart(NbtOps.INSTANCE, record).getOrThrow();
        h.assertTrue(record.blocks().size() == 4096 && tag.getByteArray("cells").length == 8192
                && RecordedStructure.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().equals(record),
                "Truncated a large palette, shared mutable blocks or changed a cell");
        h.succeed();
    }
}
