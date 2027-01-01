package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class MixedPanelSlabGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void originalWhiteAndBlackPanelsStackBothWays(GameTestHelper h) {
        var level = h.getLevel();
        var white = block("white_panel");
        var black = block("black_reinforced_panel");
        var whiteSlab = block("white_panel_slab");
        var blackSlab = block("black_reinforced_panel_slab");
        var steel = item("steel_plate");
        var carbon = item("carbon_dust");
        var blackGrid = CraftingInput.of(3, 3, List.of(steel, carbon, steel, carbon, new ItemStack(Blocks.OBSIDIAN),
                carbon, steel, carbon, steel));
        var blackRecipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, blackGrid, level).orElseThrow();
        var blackPanels = blackRecipe.value().assemble(blackGrid, level.registryAccess());
        h.assertTrue(blackRecipe.id().equals(SinguloFabric.id("crafting/black_reinforced_panel"))
                && blackPanels.is(black.asItem()) && blackPanels.getCount() == 8,
                "Original steel, carbon and obsidian grid did not make black panels");
        for (Block[] family : List.of(new Block[]{white, whiteSlab}, new Block[]{black, blackSlab})) {
            var name = BuiltInRegistries.BLOCK.getKey(family[1]).getPath();
            var panel = new ItemStack(family[0]);
            var craftGrid = CraftingInput.of(3, 1, List.of(panel, panel, panel));
            var craft = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, craftGrid, level).orElseThrow();
            var base = new SingleRecipeInput(panel);
            var cutting = level.getRecipeManager().getAllRecipesFor(RecipeType.STONECUTTING).stream()
                    .filter(r -> r.id().equals(SinguloFabric.id("stonecutting/" + name))).findFirst().orElseThrow();
            var crafted = craft.value().assemble(craftGrid, level.registryAccess());
            var cut = cutting.value().assemble(base, level.registryAccess());
            h.assertTrue(craft.id().equals(SinguloFabric.id("crafting/" + name))
                    && crafted.is(family[1].asItem()) && crafted.getCount() == 6
                    && cutting.value().matches(base, level) && cut.is(family[1].asItem()) && cut.getCount() == 2,
                    "Stock slab crafting or stonecutting changed: " + name);
        }

        var actor = h.makeMockServerPlayerInLevel();
        actor.setGameMode(GameType.SURVIVAL);
        var rel = new BlockPos(2, 2, 2);
        var at = h.absolutePos(rel);
        actor.setPos(at.getX() + 2.5, at.getY(), at.getZ() + 2.5);
        for (boolean blackAbove : new boolean[]{false, true}) {
            var expected = blackAbove ? MixedPanelSlab.of(MixedPanelSlab.Panel.WHITE, MixedPanelSlab.Panel.BLACK)
                                      : MixedPanelSlab.of(MixedPanelSlab.Panel.BLACK, MixedPanelSlab.Panel.WHITE);
            for (boolean topFirst : new boolean[]{false, true}) {
                var start = MixedPanelSlab.half(expected, topFirst);
                var held = MixedPanelSlab.half(expected, !topFirst).getBlock();
                h.setBlock(rel, start);
                place(h, actor, held, hit(at, topFirst ? Direction.DOWN : Direction.UP, 0.5));
                var placed = level.getBlockState(at);
                h.assertTrue(placed == expected && Block.isShapeFullBlock(placed.getCollisionShape(level, at))
                        && placed.getBlock().asItem() == Items.AIR, "Stack did not make an itemless full mixed block");
                var data = net.minecraft.nbt.NbtUtils.writeBlockState(placed);
                h.assertTrue(net.minecraft.nbt.NbtUtils.readBlockState(
                        level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), data) == placed,
                        "The original mixed block ID and layer order must survive serialization");
                for (boolean top : new boolean[]{false, true}) {
                    var selected = MixedPanelSlab.half(placed, top);
                    h.assertTrue(MixedPanelSlab.pick(placed, hit(at, Direction.NORTH, top ? 0.75 : 0.25))
                            .is(selected.getBlock().asItem()), "Pick should return the aimed half only");
                    var blast = new Explosion(level, null, at.getX() + 0.5, at.getY() + (top ? 0.75 : 0.25),
                            at.getZ() + 0.5, 1, false, Explosion.BlockInteraction.KEEP, List.of());
                    var resist = new ExplosionDamageCalculator().getBlockExplosionResistance(blast, level, at, placed,
                            placed.getFluidState()).orElseThrow();
                    h.assertTrue(resist == selected.getBlock().getExplosionResistance(),
                            "Blast resistance must be that of the half at the source height");
                }
                var drops = Block.getDrops(placed, level, at, null);
                h.assertTrue(drops.size() == 2 && drops.stream().allMatch(s -> s.getCount() == 1)
                        && drops.stream().anyMatch(s -> s.is(whiteSlab.asItem()))
                        && drops.stream().anyMatch(s -> s.is(blackSlab.asItem())),
                        "Breaking a mixed stack did not retain both original slabs");
            }
        }
        actor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        actor.setYRot(0);
        actor.setXRot(0);
        var mixed = MixedPanelSlab.of(MixedPanelSlab.Panel.WHITE, MixedPanelSlab.Panel.BLACK);
        h.setBlock(rel, mixed);
        for (boolean top : new boolean[]{false, true}) {
            actor.setPos(at.getX() + 0.5, at.getY() + (top ? 0.75 : 0.25) - actor.getEyeHeight(), at.getZ() - 0.75);
            var selected = MixedPanelSlab.half(mixed, top);
            h.assertTrue(mixed.getDestroyProgress(actor, level, at) == selected.getDestroyProgress(actor, level, at),
                    "Mining speed must use the half the player hits");
        }
        h.assertTrue(actor.hasCorrectToolForDrops(mixed), "An iron pickaxe cannot harvest both layers");

        actor.setPos(at.getX() + 2.5, at.getY(), at.getZ() + 2.5);
        var low = whiteSlab.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        h.setBlock(rel, low);
        h.setBlock(rel.east(), Blocks.AIR);
        place(h, actor, blackSlab, hit(at, Direction.EAST, 0.25));
        h.assertTrue(level.getBlockState(at) == low && level.getBlockState(at.east()).is(blackSlab),
                "Clicking the filled half must place on the adjacent block");
        place(h, actor, whiteSlab, hit(at, Direction.UP, 0.5));
        h.assertTrue(level.getBlockState(at) == low.setValue(SlabBlock.TYPE, SlabType.DOUBLE),
                "Same-material vanilla double slabs changed");
        h.succeed();
    }

    private static BlockHitResult hit(BlockPos at, Direction side, double y) {
        return new BlockHitResult(Vec3.atBottomCenterOf(at).add(side.getStepX() * 0.5, y, side.getStepZ() * 0.5),
                side, at, false);
    }

    private static void place(GameTestHelper h, Player player, Block held, BlockHitResult hit) {
        var two = new ItemStack(held, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, two);
        h.assertTrue(((BlockItem) two.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND,
                two, hit)).consumesAction() && two.getCount() == 1, "Placement did not consume one slab");
    }

    private static ItemStack item(String id) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id))); }
    private static Block block(String id) { return BuiltInRegistries.BLOCK.get(SinguloFabric.id(id)); }
}
