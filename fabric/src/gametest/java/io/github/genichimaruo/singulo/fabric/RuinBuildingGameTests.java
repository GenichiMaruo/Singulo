package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class RuinBuildingGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void ruinRecipesKeepBlueprintAndOriginalOutput(GameTestHelper h) {
        var level = h.getLevel();
        var manager = level.getRecipeManager();
        var blueprint = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("blueprint_ruin_panels")));
        blueprint.set(DataComponents.CUSTOM_NAME, Component.literal("Salvaged plans"));
        var ceramic = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("white_ceramic_composite")));
        var stone = new ItemStack(Items.COBBLESTONE);
        var input = CraftingInput.of(3, 3, List.of(stone, ceramic, stone, ceramic, blueprint, ceramic, stone, ceramic, stone));
        var recipe = manager.getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        var output = recipe.value().assemble(input, level.registryAccess());
        h.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/ruin_panel")) && output.is(block("ruin_panel").asItem())
                && output.getCount() == 8, "Original blueprint recipe did not make eight panels");
        var rest = recipe.value().getRemainingItems(input);
        h.assertTrue(ItemStack.matches(blueprint, rest.get(4)), "Recipe must return the original named blueprint");
        for (int i = 0; i < rest.size(); i++) if (i != 4) h.assertTrue(rest.get(i).isEmpty(), "Recipe returned extra materials");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ruinPaletteKeepsShapesLightingAndGrading(GameTestHelper h) {
        var slate = block("mossy_ruin_panel_slab");
        var stairs = block("ruin_panel_stairs");
        var wall = block("ruin_panel_wall");
        var pristine = block("pristine_ruin_tile_slab");
        var glass = block("intact_ruin_glass").defaultBlockState();
        h.assertTrue(slate instanceof SlabBlock && slate.defaultBlockState().hasProperty(BlockStateProperties.WATERLOGGED)
                && slate.defaultBlockState().is(BlockTags.SLABS) && stairs instanceof StairBlock
                && wall instanceof WallBlock && wall.defaultBlockState().is(BlockTags.WALLS),
                "Ruin palette lost its original shapes, waterlogging, or tags");
        h.assertTrue(pristine.defaultBlockState().is(BlockTags.NEEDS_IRON_TOOL)
                && block("ruin_lamp").defaultBlockState().getLightEmission() == 12
                && block("pristine_ruin_light").defaultBlockState().getLightEmission() == 11,
                "Ruin palette lost the iron requirement or light levels");
        h.assertTrue(glass.skipRendering(block("broken_ruin_glass").defaultBlockState(), Direction.EAST),
                "Joining two types of ruin glass should hide their shared face");
        h.assertTrue(BuiltInRegistries.STRUCTURE_TYPE.get(SinguloFabric.id("graded")) == RuinBuilding.GRADED,
                "Original graded structure codec did not register");
        h.succeed();
    }

    private static Block block(String path) { return BuiltInRegistries.BLOCK.get(SinguloFabric.id(path)); }
}
