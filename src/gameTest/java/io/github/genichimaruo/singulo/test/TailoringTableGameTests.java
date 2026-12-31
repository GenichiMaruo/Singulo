package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidAccessoryItem;
import io.github.genichimaruo.singulo.recipe.AttireRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import io.github.genichimaruo.singulo.tailor.TailoringTableBlockEntity;
import io.github.genichimaruo.singulo.tailor.TailoringTableMenu;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.AABB;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class TailoringTableGameTests {
    private static final BlockPos AT = new BlockPos(2, 1, 2);

    private static CraftingInput grid(AttireRecipe recipe) {
        List<ItemStack> cells = new ArrayList<>();
        for (int i = 0; i < TailoringTableBlockEntity.SLOTS; i++) {
            var in = recipe.at(i);
            cells.add(in.map(any -> new ItemStack(any.items().findFirst().orElseThrow())).orElse(ItemStack.EMPTY));
        }
        return CraftingInput.of(AttireRecipe.GRID, AttireRecipe.GRID, cells);
    }

    /** ティーカップ（焼いて作る）のほかの装飾は、仕立て台でちょうど1通りだけ作れる。作業台のレシピには1つもない。 */
    @GameTest(template = "empty")
    public static void attireIsMadeOnlyAtTheTailoringTable(GameTestHelper h) {
        var level = h.getLevel();
        var manager = level.recipeAccess();
        var made = new HashSet<Item>();
        for (var holder : AttireRecipe.all(level)) {
            var recipe = holder.value();
            var input = grid(recipe);
            h.assertTrue(recipe.matches(input, level), "Centered layout does not match " + holder.id());
            h.assertTrue(manager.recipeMap().getRecipesFor(SinguloRecipes.ATTIRE.get(), input, level).count() == 1, "Ambiguous layout " + holder.id());
            h.assertTrue(recipe.part() >= 0 && made.add(recipe.result().getItem()), "Not a decoration, or made twice: " + holder.id());
            var table = manager.getRecipeFor(RecipeType.CRAFTING, input, level).map(r -> r.value().assemble(input));
            h.assertFalse(table.isPresent() && table.get().getItem() instanceof AndroidAccessoryItem, "A crafting table still makes " + holder.id());
        }
        for (var holder : manager.recipeMap().byType(RecipeType.CRAFTING)) {
            h.assertFalse(io.github.genichimaruo.singulo.test.harness.TestRecipe.result(holder.value(), level).getItem() instanceof AndroidAccessoryItem,
                    "Crafting recipe for a decoration: " + holder.id());
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof AndroidAccessoryItem a && !a.style().equals("teacup")) h.assertTrue(made.contains(item), "No recipe makes " + item);
        }
        h.succeed();
    }

    private static TailoringTableMenu open(GameTestHelper h, Player player, TailoringTableBlockEntity table) {
        player.setPos(table.getBlockPos().getCenter());
        var menu = new TailoringTableMenu(1, player.getInventory(), table.getBlockPos(), table.items());
        player.containerMenu = menu;
        return menu;
    }

    private static int index(GameTestHelper h, Item item) {
        var all = AttireRecipe.all(h.getLevel());
        for (int i = 0; i < all.size(); i++) if (all.get(i).value().result().is(item)) return i;
        throw new IllegalStateException("No recipe for " + item);
    }

    private static int count(Container container, Item item) {
        return container.countItem(item);
    }

    private static ItemStack result(TailoringTableMenu menu) {
        menu.broadcastChanges();
        return menu.getSlot(TailoringTableMenu.RESULT).getItem();
    }

    /** 一覧で選ぶと材料が並び、取ると1つ分だけ減る。Shift で並べた分は、まとめて取れる。 */
    @GameTest(template = "empty")
    public static void tailoringTablePlacesAndUsesMaterials(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.ANDROID_TAILORING_TABLE.get());
        TailoringTableBlockEntity table = h.getBlockEntity(AT, TailoringTableBlockEntity.class);
        var player = TestScope.player(h);
        var menu = open(h, player, table);
        var bag = player.getInventory();
        int ribbon = index(h, SinguloItems.ANDROID_RIBBON.get());
        bag.add(new ItemStack(Items.RED_WOOL, 1));
        bag.add(new ItemStack(Items.PINK_WOOL, 9));
        menu.clickMenuButton(player, ribbon);
        h.assertTrue(table.items().isEmpty() && count(bag, Items.PINK_WOOL) == 9, "A failed placement moved items");
        bag.add(new ItemStack(Items.STRING, 4));
        h.assertTrue(menu.clickMenuButton(player, ribbon), "Could not place a ribbon");
        h.assertTrue(count(bag, Items.PINK_WOOL) == 7 && count(bag, Items.RED_WOOL) == 1 && count(bag, Items.STRING) == 3, "Wrong materials taken");
        h.assertTrue(result(menu).is(SinguloItems.ANDROID_RIBBON.get()), "No ribbon offered");
        // 足りない物を選ぶと、前の物の材料は持ち物へ戻る（戻す所がなければ、台に残る）
        int glasses = index(h, SinguloItems.ANDROID_GLASSES.get());
        menu.clickMenuButton(player, glasses);
        h.assertTrue(table.items().isEmpty() && count(bag, Items.PINK_WOOL) == 9 && count(bag, Items.STRING) == 4 && result(menu).isEmpty(),
                "Picking something else did not return the materials");
        h.assertTrue(menu.clickMenuButton(player, ribbon), "Could not place the ribbon again");
        var spare = new ItemStack[36];
        for (int i = 0; i < 36; i++) {
            spare[i] = bag.getItem(i);
            bag.setItem(i, new ItemStack(Items.STONE, 64));
        }
        h.assertFalse(menu.clickMenuButton(player, glasses), "Cleared the table into a full inventory");
        h.assertTrue(count(table.items(), Items.PINK_WOOL) == 2 && count(bag, Items.STONE) == 36 * 64, "Materials left a full inventory");
        for (int i = 0; i < 36; i++) bag.setItem(i, spare[i]);
        menu.clicked(TailoringTableMenu.RESULT, 0, ContainerInput.PICKUP, player);
        h.assertTrue(menu.getCarried().is(SinguloItems.ANDROID_RIBBON.get()) && table.items().isEmpty() && result(menu).isEmpty(),
                "Taking the ribbon did not use one set of materials");
        menu.setCarried(ItemStack.EMPTY);
        // 残りの糸3本で3つ分（羊毛は7個のうち6個）
        h.assertTrue(menu.clickMenuButton(player, ribbon | TailoringTableMenu.ALL), "Could not place all");
        h.assertTrue(count(table.items(), Items.PINK_WOOL) == 6 && count(table.items(), Items.STRING) == 3, "Did not place as many as possible");
        menu.clicked(TailoringTableMenu.RESULT, 0, ContainerInput.QUICK_MOVE, player);
        h.assertTrue(count(bag, SinguloItems.ANDROID_RIBBON.get()) == 3 && table.items().isEmpty(), "Shift-click did not craft all three");
        h.assertTrue(count(bag, Items.PINK_WOOL) == 1 && count(bag, Items.RED_WOOL) == 1 && count(bag, Items.STRING) == 0, "Materials lost or duplicated");
        h.succeed();
    }

    /** 2人で開いていても、1つ分の材料から2つは取れない。持ち物がいっぱいなら、Shift でも取らず、落としもしない。 */
    @GameTest(template = "empty")
    public static void tailoringTableNeverDuplicatesForTwoViewers(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.ANDROID_TAILORING_TABLE.get());
        TailoringTableBlockEntity table = h.getBlockEntity(AT, TailoringTableBlockEntity.class);
        var first = TestScope.player(h);
        var second = TestScope.player(h);
        var a = open(h, first, table);
        var b = open(h, second, table);
        first.getInventory().add(new ItemStack(Items.WHITE_WOOL, 2));
        first.getInventory().add(new ItemStack(Items.STRING, 1));
        h.assertTrue(a.clickMenuButton(first, index(h, SinguloItems.ANDROID_RIBBON.get())), "Could not place a ribbon");
        h.assertTrue(!result(a).isEmpty() && !result(b).isEmpty(), "Both screens should offer the ribbon");
        for (int i = 0; i < 36; i++) second.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        b.clicked(TailoringTableMenu.RESULT, 0, ContainerInput.QUICK_MOVE, second);
        h.assertTrue(count(table.items(), Items.WHITE_WOOL) == 2, "A full inventory used the materials");
        a.clicked(TailoringTableMenu.RESULT, 0, ContainerInput.PICKUP, first);
        h.assertTrue(a.getCarried().is(SinguloItems.ANDROID_RIBBON.get()), "First player got nothing");
        second.getInventory().clearContent();
        // b の画面はまだ同期していない（古い完成品が見えている）
        b.clicked(TailoringTableMenu.RESULT, 0, ContainerInput.PICKUP, second);
        h.assertTrue(b.getCarried().isEmpty() && second.getInventory().isEmpty() && table.items().isEmpty(), "One set of materials made two ribbons");
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(table.getBlockPos()).inflate(3)).isEmpty(), "Something was dropped");
        h.succeed();
    }

    /** 並べた材料は再読込しても残り、壊すと落ちる。完成品は落ちない。 */
    @GameTest(template = "empty")
    public static void tailoringTableKeepsMaterialsAcrossReload(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.ANDROID_TAILORING_TABLE.get());
        TailoringTableBlockEntity table = h.getBlockEntity(AT, TailoringTableBlockEntity.class);
        table.items().setItem(0, new ItemStack(Items.WHITE_WOOL, 3));
        table.items().setItem(2, new ItemStack(Items.WHITE_WOOL, 2));
        table.items().setItem(4, new ItemStack(Items.STRING, 5));
        table = TestScope.reload(h, table, TailoringTableBlockEntity.class);
        var player = TestScope.player(h);
        var menu = open(h, player, table);
        h.assertTrue(result(menu).is(SinguloItems.ANDROID_RIBBON.get()), "Saved materials do not make a ribbon");
        var box = new AABB(table.getBlockPos()).inflate(2);
        h.getLevel().destroyBlock(table.getBlockPos(), false);
        h.assertFalse(menu.stillValid(player), "The screen of a broken table still works");
        h.succeedWhen(() -> {
            var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, box);
            h.assertTrue(drops.stream().filter(e -> e.getItem().is(Items.WHITE_WOOL)).mapToInt(e -> e.getItem().getCount()).sum() == 5
                    && drops.stream().filter(e -> e.getItem().is(Items.STRING)).mapToInt(e -> e.getItem().getCount()).sum() == 5, "Materials lost");
            h.assertTrue(drops.stream().noneMatch(e -> e.getItem().getItem() instanceof AndroidAccessoryItem), "The preview result was dropped");
        });
    }
}
