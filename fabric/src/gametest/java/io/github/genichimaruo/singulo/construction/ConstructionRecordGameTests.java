package io.github.genichimaruo.singulo.construction;

import io.netty.buffer.Unpooled;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;

public final class ConstructionRecordGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void constructionRecordPreservesOriginalCardAndWorldGeometry(GameTestHelper h) {
        var level = h.getLevel();
        var start = h.absolutePos(new BlockPos(1, 2, 1));
        var end = start.offset(1, 1, 1);
        var beam = Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        level.setBlockAndUpdate(start, beam);
        level.setBlockAndUpdate(start.above(), Blocks.CHEST.defaultBlockState());
        var card = new ItemStack(Items.PAPER); // Private fixture; no replacement blueprint item is registered.
        var old = new RecordedStructure(1, 1, 1, Direction.EAST, Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        card.set(ConstructionComponents.RECORD, old);
        card.set(ConstructionComponents.TRANSFORM, 3);
        card.set(ConstructionComponents.HOLO_SIZE, 2);
        card.set(ConstructionComponents.CORNER, GlobalPos.of(Level.NETHER, start));
        h.assertTrue(!BlueprintSelection.mark(level, card, end, Direction.WEST) && !card.has(ConstructionComponents.END),
                "Cross-dimension selection must not change the saved endpoint");
        BlueprintSelection.clear(card);
        h.assertTrue(BlueprintSelection.mark(level, card, start, Direction.WEST)
                && BlueprintSelection.mark(level, card, end, Direction.EAST), "Selection did not store the original endpoints");
        try {
            BlueprintSelection.mark(level, card, start.offset(32, 0, 0), Direction.WEST);
            throw new AssertionError("Oversized blueprint accepted");
        } catch (RecordedStructure.Invalid invalid) {
            h.assertTrue("large".equals(invalid.reason()) && card.get(ConstructionComponents.END).pos().equals(end),
                    "Rejected selection overwrote the original endpoint");
        }

        var scan = new RecordedStructure.Scan(card.get(ConstructionComponents.CORNER).pos(),
                card.get(ConstructionComponents.END).pos(), card.get(ConstructionComponents.BACK));
        h.assertTrue(scan.readLayer(level) == null && old.equals(card.get(ConstructionComponents.RECORD)),
                "First layer overwrote the card before the whole scan completed");
        var record = BlueprintSelection.finish(card, scan.readLayer(level));
        h.assertTrue(record.width() == 2 && record.height() == 2 && record.depth() == 2 && record.back() == Direction.WEST
                && record.blocks().size() == 2 && record.blocks().get(BlockPos.ZERO) == beam
                && record.blocks().get(BlockPos.ZERO.above()).is(Blocks.CHEST)
                && !card.has(ConstructionComponents.CORNER) && !card.has(ConstructionComponents.END)
                && !card.has(ConstructionComponents.BACK) && !card.has(ConstructionComponents.TRANSFORM)
                && card.get(ConstructionComponents.HOLO_SIZE) == 0,
                "Completed blueprint did not preserve block states, skip air and reset the selection");
        var encoded = card.save(level.registryAccess());
        var persisted = ItemStack.parse(level.registryAccess(), encoded).orElseThrow();
        h.assertTrue(ItemStack.matches(card, persisted), "Original component did not survive ItemStack save/load");

        var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            ItemStack.STREAM_CODEC.encode(wire, card);
            h.assertTrue(ItemStack.matches(card, ItemStack.STREAM_CODEC.decode(wire)) && wire.readableBytes() == 0,
                    "Blueprint components diverged on registry-aware wire encoding");
        } finally {
            wire.release();
        }
        var packed = (net.minecraft.nbt.CompoundTag) RecordedStructure.CODEC.encodeStart(NbtOps.INSTANCE, record).getOrThrow();
        var cells = packed.getByteArray("cells");
        cells[0] = (byte) 255;
        packed.putByteArray("cells", cells);
        h.assertTrue(RecordedStructure.CODEC.parse(NbtOps.INSTANCE, packed).error().isPresent(),
                "Corrupt palette index should fail rather than silently substitute air");
        h.succeed();
    }
}
