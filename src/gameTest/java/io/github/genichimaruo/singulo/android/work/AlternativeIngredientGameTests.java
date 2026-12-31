package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.Singulo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.common.crafting.CompoundIngredient;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.common.crafting.DifferenceIngredient;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 「同じ種類の別の物も使う」の材料を、注文とレシピカードへ保存して読み直す。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AlternativeIngredientGameTests {
    @GameTest(template = "empty")
    public static void alternativesSurviveOrdersAndCards(GameTestHelper h) {
        var registries = h.getLevel().registryAccess();
        var repaired = new ItemStack(Items.IRON_PICKAXE);
        repaired.set(DataComponents.REPAIR_COST, 3);
        var enchanted = new ItemStack(Items.IRON_PICKAXE);
        enchanted.enchant(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY), 2);
        var planks = Ingredient.of(ItemTags.PLANKS);
        Map<String, Ingredient> all = new LinkedHashMap<>();
        all.put("items", Ingredient.of(Items.IRON_INGOT, Items.GOLD_INGOT));
        all.put("tag", planks);
        all.put("compound", CompoundIngredient.of(planks, Ingredient.of(Items.IRON_INGOT)));
        all.put("difference", DifferenceIngredient.of(planks, Ingredient.of(Items.OAK_PLANKS)));
        all.put("components", DataComponentIngredient.of(false, repaired));
        all.put("enchanted", DataComponentIngredient.of(false, enchanted));
        all.forEach((name, wanted) -> {
            var sample = wanted.getItems()[0];
            var order = ItemCount.load(new ItemCount(sample, 5, wanted).save(registries), registries);
            h.assertTrue(order.count == 5 && order.alt != null, "注文に保存すると代わりの材料が消える: " + name);
            var grid = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
            var alternatives = new ArrayList<>(Collections.nCopies(9, ""));
            grid.set(0, sample);
            alternatives.set(0, ItemCount.key(wanted));
            var card = RecipeData.crafting(grid, new ItemStack(Items.STICK), alternatives).alt(0);
            h.assertTrue(card != null, "レシピカードの代わりの材料が消える: " + name);
            for (var candidate : new ItemStack[]{sample, repaired, enchanted, new ItemStack(Items.IRON_PICKAXE),
                    new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.GOLD_INGOT)}) {
                boolean expected = wanted.test(candidate);
                h.assertTrue(order.alt.test(candidate) == expected && card.test(candidate) == expected,
                        "読み直すと使える物が変わる: " + name + " / " + candidate);
            }
            h.assertTrue(ItemCount.key(order.alt).equals(ItemCount.key(wanted)), "読み直すと別の材料と見なす: " + name);
        });
        // これまでの版で書いたカードと同じ文字にする（変わると、保存済みの注文と合わなくなる）
        h.assertTrue(ItemCount.key(planks).equals("{\"tag\":\"minecraft:planks\"}"), "タグの材料の書き方が変わった: " + ItemCount.key(planks));
        h.succeed();
    }
}
