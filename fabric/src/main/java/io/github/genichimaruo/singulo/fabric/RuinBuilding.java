package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.ruin.GradedStructure;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.material.MapColor;

/** Shared ruin building materials. Structure placement is enabled only as each site is fully ported. */
public final class RuinBuilding {
    private static final List<Block> BLOCKS = new ArrayList<>();
    private static final List<Block> GLASS = new ArrayList<>();
    public static final StructureType<GradedStructure> GRADED =
            Registry.register(BuiltInRegistries.STRUCTURE_TYPE, SinguloFabric.id("graded"), () -> GradedStructure.CODEC);

    private RuinBuilding() {}

    static void register(List<Item> tab) {
        for (String id : List.of("ruin_panel", "cracked_ruin_panel", "mossy_ruin_panel", "tiled_ruin_panel")) {
            shapes(id, block(id, new Block(worn())));
        }
        for (String id : List.of("vented_ruin_panel", "striped_ruin_panel", "scorched_ruin_panel")) {
            block(id, new Block(worn()));
        }
        shapes("pristine_ruin_panel", block("pristine_ruin_panel", new Block(pristine())));
        shapes("pristine_ruin_tile", block("pristine_ruin_tiles", new Block(pristine())));
        Block white = block("white_panel", new Block(whitePanel(SoundType.METAL)));
        block("white_light_panel", new Block(whitePanel(SoundType.GLASS).lightLevel(state -> 15)));
        block("white_panel_stairs", new StairBlock(white.defaultBlockState(), BlockBehaviour.Properties.ofLegacyCopy(white)));
        block("white_panel_wall", new WallBlock(BlockBehaviour.Properties.ofLegacyCopy(white).forceSolidOn()));
        glass("white_glass_panel", MapColor.SNOW, 3, 9, SoundType.METAL);
        glass("white_star_glass_panel", MapColor.SNOW, 3, 9, SoundType.METAL);
        Block black = block("black_reinforced_panel", new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                .strength(20.0F, 1200.0F).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK)));
        block("white_panel_slab", new MixedPanelSlab.PairSlab(MixedPanelSlab.Panel.WHITE,
                BlockBehaviour.Properties.ofLegacyCopy(white)));
        block("black_reinforced_panel_slab", new MixedPanelSlab.PairSlab(MixedPanelSlab.Panel.BLACK,
                BlockBehaviour.Properties.ofLegacyCopy(black)));
        // Only the original representative slabs are inventory items.
        MixedPanelSlab.BLOCK = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("mixed_panel_slab"),
                new MixedPanelSlab(BlockBehaviour.Properties.ofLegacyCopy(black).mapColor(state ->
                        state.getValue(MixedPanelSlab.UPPER) == MixedPanelSlab.Panel.WHITE ? MapColor.SNOW : MapColor.COLOR_BLACK)));
        block("pristine_ruin_pillar", new RotatedPillarBlock(pristine()));
        block("pristine_ruin_light", new Block(pristine().lightLevel(s -> 11)));
        for (String id : List.of("ruin_lamp", "ruin_lamp_amber", "ruin_lamp_verdant", "ruin_lamp_violet", "ruin_lamp_crimson")) {
            block(id, new Block(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                    .strength(2.0F).sound(SoundType.GLASS).lightLevel(s -> 12)));
        }
        for (String id : List.of("broken_ruin_glass", "intact_ruin_glass")) {
            glass(id, 4, 9, SoundType.STONE);
        }
        glass("reinforced_ruin_glass", 25, 1200, SoundType.GLASS);
        for (Block block : BLOCKS) {
            tab.add(Registry.register(BuiltInRegistries.ITEM, BuiltInRegistries.BLOCK.getKey(block),
                    new BlockItem(block, new Item.Properties())));
        }
        LabFacilityPalette.register(tab);
        for (String id : List.of("blueprint_ruin_panels", "blueprint_ruin_glass", "blueprint_pristine_ruin", "blueprint_lighting")) {
            tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new Blueprint()));
        }
    }

    public static Block[] translucentBlocks() { return GLASS.toArray(Block[]::new); }

    private static BlockBehaviour.Properties whitePanel(SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(3, 9)
                .requiresCorrectToolForDrops().sound(sound);
    }

    private static BlockBehaviour.Properties worn() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                .strength(4, 9).requiresCorrectToolForDrops().sound(SoundType.STONE);
    }

    private static BlockBehaviour.Properties pristine() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                .strength(8, 30).requiresCorrectToolForDrops().sound(SoundType.METAL);
    }

    private static Block block(String id, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id(id), block);
        BLOCKS.add(block);
        return block;
    }

    private static void shapes(String prefix, Block base) {
        block(prefix + "_stairs", new StairBlock(base.defaultBlockState(), BlockBehaviour.Properties.ofLegacyCopy(base)));
        block(prefix + "_slab", new SlabBlock(BlockBehaviour.Properties.ofLegacyCopy(base)));
        block(prefix + "_wall", new WallBlock(BlockBehaviour.Properties.ofLegacyCopy(base).forceSolidOn()));
    }

    private static void glass(String id, float hardness, float resistance, SoundType sound) {
        glass(id, MapColor.NONE, hardness, resistance, sound);
    }

    private static void glass(String id, MapColor color, float hardness, float resistance, SoundType sound) {
        GLASS.add(block(id, new RuinGlass(BlockBehaviour.Properties.of().mapColor(color)
                .strength(hardness, resistance).requiresCorrectToolForDrops().sound(sound).noOcclusion()
                .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false)
                .isRedstoneConductor((s, l, p) -> false).isValidSpawn((s, l, p, e) -> false))));
    }

    // Join the full faces of the currently ported glass family, even when the materials differ.
    private static final class RuinGlass extends TransparentBlock {
        RuinGlass(Properties properties) { super(properties); }
        @Override protected boolean skipRendering(BlockState self, BlockState neighbor, Direction face) {
            return neighbor.getBlock() instanceof RuinGlass || super.skipRendering(self, neighbor, face);
        }
    }

    private static final class Blueprint extends Item {
        Blueprint() { super(new Properties().stacksTo(1)); }
        @Override public ItemStack getRecipeRemainder(ItemStack stack) { return stack.copyWithCount(1); }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.translatable("item.singulo.blueprint.hint").withStyle(ChatFormatting.GRAY));
        }
    }
}
