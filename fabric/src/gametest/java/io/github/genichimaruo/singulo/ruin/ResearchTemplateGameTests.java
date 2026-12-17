package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.io.IOException;
import java.util.ArrayList;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.StructureUtils;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.StructureBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class ResearchTemplateGameTests implements FabricGameTest {
    private static final String NAME = "ruins/research_building";
    private static final BlockPos VAULT = new BlockPos(48, 3, 11);

    @GameTest(template = "singulo:" + NAME)
    public void originalResearchTemplatePlacesFullPaletteAndKeepsBootState(GameTestHelper h) throws IOException {
        var level = h.getLevel();
        var fixture = level.getBlockEntity(h.absolutePos(BlockPos.ZERO));
        h.assertTrue(fixture instanceof StructureBlockEntity structure && structure.getRotation() == Rotation.NONE,
                "Expected the unrotated vanilla GameTest placement");
        // Helper coordinates are relative to the structure block, not the stored template origin.
        var origin = StructureUtils.getStructureOrigin((StructureBlockEntity) fixture);
        var source = level.getServer().getResourceManager().getResourceOrThrow(
                SinguloFabric.id("structure/" + NAME + ".nbt"));
        var template = level.getStructureManager().get(SinguloFabric.id(NAME)).orElseThrow();
        h.assertTrue(template.getSize().equals(new BlockPos(51, 15, 23)), "Wrong authored Research Building bounds");

        try (var input = source.open()) {
            var raw = NbtIo.readCompressed(input, NbtAccounter.create(8L << 20));
            var paletteTags = raw.getList("palette", Tag.TAG_COMPOUND);
            var authored = raw.getList("blocks", Tag.TAG_COMPOUND);
            h.assertTrue(paletteTags.size() == 41 && authored.size() == 14_602,
                    "Expected the complete authored palette and block list, not a substitute fixture");

            var palette = new ArrayList<BlockState>(paletteTags.size());
            for (int i = 0; i < paletteTags.size(); i++) {
                var original = paletteTags.getCompound(i);
                var id = ResourceLocation.parse(original.getString("Name"));
                h.assertTrue(BuiltInRegistries.BLOCK.containsKey(id), "Missing authored palette block " + id);
                var decoded = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), original);
                var props = original.getCompound("Properties");
                var actual = NbtUtils.writeBlockState(decoded).getCompound("Properties");
                for (var property : props.getAllKeys()) {
                    h.assertTrue(props.getString(property).equals(actual.getString(property)),
                            "Unsupported authored property " + id + "." + property);
                }
                palette.add(decoded);
            }

            int fabricators = 0;
            for (int i = 0; i < authored.size(); i++) {
                var point = authored.getCompound(i);
                var pos = point.getList("pos", Tag.TAG_INT);
                var relative = new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2));
                var expected = palette.get(point.getInt("state"));
                var placed = level.getBlockState(origin.offset(relative));
                h.assertTrue(placed.is(expected.getBlock()), "Authored block mismatch at " + relative + ": expected " + expected + ", placed " + placed);
                if (BuiltInRegistries.BLOCK.getKey(expected.getBlock()).equals(SinguloFabric.id("ruin_android_fabricator"))) {
                    h.assertTrue(level.getBlockEntity(origin.offset(relative)) instanceof AndroidFabricatorBlockEntity,
                            "Original fabricator did not create its real block entity at " + relative);
                    fabricators++;
                }
            }
            h.assertTrue(fabricators == 2, "Expected both original Research fabricators");
        }

        var seal = level.getBlockEntity(origin.offset(4, 8, 16));
        h.assertTrue(seal instanceof SealedContainerBlockEntity container && container.tier() == 2
                        && seal.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"),
                "The authored Quantum seal lost its tier or loot state");
        for (var relative : new BlockPos[] { new BlockPos(13, 1, 4), new BlockPos(22, 8, 14) }) {
            var dock = level.getBlockEntity(origin.offset(relative));
            h.assertTrue(dock instanceof GuardDockBlockEntity guardDock && guardDock.tier() == 2,
                    "The authored Research dock lost its tier at " + relative);
        }
        var cache = level.getBlockEntity(origin.offset(VAULT));
        h.assertTrue(cache instanceof RuinCacheBlockEntity vault && vault.isSealed()
                        && vault.ruin().equals("research_building")
                        && vault.saveWithoutMetadata(level.registryAccess()).getInt("reconstruction_revision") == 1,
                "The authored Research vault lost its seal, identity, or reconstruction revision");
        h.succeed();
    }
}
