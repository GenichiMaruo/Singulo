package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.item.UsesHelper;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;

/**
 * 精密組立台のレシピカード。盤（21マスと触媒）の見本から記録を作り、作る場所や材料が変わった古いカードを今のレシピへ直す。
 * カードの中身は加工モードと同じ形（材料の数つき）なので、前の版で記録した精密組立台のカードもそのまま同じ物として扱える。
 */
final class AssemblyCards {
    static final int CELLS = MachineRecipe.ASSEMBLY_CELLS, SIZE = CELLS + 1;

    private AssemblyCards() {}

    /**
     * レシピを盤に並べた見本（最後は触媒）。shown は材料の番号ごとの、使いたい物（最後は修復する物。合わなければ最初の候補）。
     * 材料の候補がなければ null。
     */
    @Nullable
    static List<ItemStack> board(MachineRecipe recipe, List<ItemStack> shown) {
        List<ItemStack> parts = new ArrayList<>();
        for (var in : recipe.ingredients()) {
            ItemStack part = pick(in.ingredient(), at(shown, parts.size()));
            if (part.isEmpty()) return null;
            parts.add(part);
        }
        ItemStack restore = ItemStack.EMPTY;
        if (recipe.restore().isPresent()) {
            restore = restorable(recipe, at(shown, parts.size()));
            if (restore.isEmpty()) return null;
        }
        List<ItemStack> board = new ArrayList<>(Collections.nCopies(SIZE, ItemStack.EMPTY));
        for (int cell = 0; cell < CELLS; cell++) {
            int index = recipe.boardIngredientIndex(cell);
            if (index == MachineRecipe.BOARD_RESTORE) board.set(cell, restore.copy());
            else if (index >= 0) board.set(cell, parts.get(index).copy());
        }
        for (int i = 0; i < parts.size(); i++) {
            if (recipe.assemblyCatalyst(recipe.ingredients().get(i))) board.set(CELLS, parts.get(i).copy());
        }
        return board;
    }

    private static ItemStack at(List<ItemStack> stacks, int index) {
        return index < stacks.size() ? stacks.get(index) : ItemStack.EMPTY;
    }

    private static ItemStack pick(Ingredient ingredient, ItemStack shown) {
        ItemStack[] options = ingredient.items().map(ItemStack::new).toArray(ItemStack[]::new);
        for (ItemStack option : options) {
            if (ItemStack.isSameItem(option, shown)) return option.copyWithCount(1);
        }
        return options.length == 0 ? ItemStack.EMPTY : options[0].copyWithCount(1);
    }

    /** 修復する物の見本（使い切った状態）。直せる物がなければ空。 */
    static ItemStack restorable(MachineRecipe recipe, ItemStack shown) {
        Ingredient restore = recipe.restore().orElseThrow();
        ItemStack sample = restore.test(shown) ? shown.copyWithCount(1) : pick(restore, ItemStack.EMPTY);
        if (sample.isEmpty()) return sample;
        if (!UsesHelper.canRestore(sample)) sample = UsesHelper.consume(sample, UsesHelper.remaining(sample));
        return UsesHelper.canRestore(sample) ? sample : ItemStack.EMPTY;
    }

    /** 盤の見本（21マスと触媒、各1個）が精密組立台のレシピに合えば、そのカードの記録。合わなければ null。 */
    @Nullable
    static RecipeData read(Level level, List<ItemStack> board) {
        if (board.stream().allMatch(ItemStack::isEmpty)) return null;
        for (var holder : MachineBlockEntity.stationRecipes(level, MachineType.PRECISION_ASSEMBLER)) {
            RecipeData data = record(holder.value(), board);
            if (data != null) return data;
        }
        return null;
    }

    @Nullable
    private static RecipeData record(MachineRecipe recipe, List<ItemStack> board) {
        MachineRecipe.Plan plan = recipe.fitsAssemblyBoard() ? recipe.assemblyPlan(board) : null;
        if (plan == null) return null;
        List<ItemStack> grid = new ArrayList<>();
        for (int cell = 0; cell < SIZE; cell++) {
            ItemStack stack = board.get(cell);
            if (stack.isEmpty()) continue;
            ItemStack same = cell == CELLS ? null : grid.stream().filter(s -> ItemStack.isSameItemSameComponents(s, stack)).findFirst().orElse(null);
            if (same != null) same.grow(1);
            else grid.add(stack.copyWithCount(1));      // 触媒は減り方が違うので、材料とまとめない
        }
        if (grid.size() > WorkConsoleBlockEntity.GRID) return null;      // カードに書ける種類は9つまで
        while (grid.size() < WorkConsoleBlockEntity.GRID) grid.add(ItemStack.EMPTY);
        ItemStack result = recipe.assemble(board, plan);
        if (plan.restoreSlot() >= 0) result = UsesHelper.restore(board.get(plan.restoreSlot()), result);
        List<ItemStack> extras = new ArrayList<>();
        if (!recipe.byproduct().isEmpty()) {
            if (result.isEmpty()) result = recipe.byproduct().copy();
            else extras.add(recipe.byproduct().copy());
        }
        if (result.isEmpty()) return null;
        RecipeData bare = RecipeData.processing(grid, result, extras, ItemStack.EMPTY);
        AndroidAssembly assembly = AndroidAssembly.match(recipe, bare);
        return assembly == null ? null : new RecipeData(bare.mode(), grid, result, extras, List.of(), ItemStack.EMPTY,
                RecipeData.DEFAULT_FACES, List.of(), 0, assembly.tools(), !extras.isEmpty());
    }

    /**
     * 作業台で記録したカードの並びが今のレシピに合わないとき、同じ物を作る今のレシピに直した記録。直せなければ元の記録をそのまま返す。
     * 版を上げて作る場所や材料が変わっても、記録し直さなくてよいように。ほかの mod やデータパックのレシピには触らない。
     */
    static RecipeData refresh(ServerLevel level, RecipeData card) {
        if (!RecipeData.MODE_CRAFTING.equals(card.mode()) || !ours(BuiltInRegistries.ITEM.getKey(card.output().getItem()))) return card;
        var input = CraftingInput.of(3, 3, card.gridList());
        var recipes = level.recipeAccess();
        ItemStack now = recipes.getRecipeFor(RecipeType.CRAFTING, input, level)
                .map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
        if (ItemStack.isSameItem(now, card.output())) return card;
        RecipeData best = null;
        long most = -1;
        for (var holder : MachineBlockEntity.stationRecipes(level, MachineType.PRECISION_ASSEMBLER)) {
            MachineRecipe recipe = holder.value();
            if (!ours(holder.id().identifier()) || !recipe.fitsAssemblyBoard() || !ItemStack.isSameItem(recipe.result(), card.output())) continue;
            List<ItemStack> shown = new ArrayList<>();
            for (var in : recipe.ingredients()) shown.add(sample(card, in.ingredient(), -1));
            long kept = shown.stream().filter(s -> !s.isEmpty()).count();
            List<ItemStack> board = kept > most ? board(recipe, shown) : null;
            RecipeData data = board == null ? null : record(recipe, board);
            if (data != null) {
                best = data;
                most = kept;
            }
        }
        if (best != null) return best;
        for (RecipeHolder<CraftingRecipe> holder : recipes.recipeMap().byType(RecipeType.CRAFTING)) {
            if (ours(holder.id().identifier()) && holder.value() instanceof ShapelessRecipe shapeless) {
                RecipeData data = fewer(level, shapeless, card);
                if (data != null) return data;
            }
        }
        for (RecipeHolder<CraftingRecipe> holder : recipes.recipeMap().byType(RecipeType.CRAFTING)) {
            if (ours(holder.id().identifier()) && holder.value() instanceof ShapedRecipe shaped
                    && ItemStack.isSameItem(shown(shaped, level), card.output())) {
                RecipeData data = table(level, shaped, card);
                if (data != null) return data;
            }
        }
        return card;
    }

    private static ItemStack shown(ShapedRecipe recipe, ServerLevel level) {
        return recipe.display().getFirst().result().resolveForFirstStack(
                net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(level));
    }

    private static boolean ours(net.minecraft.resources.Identifier id) {
        return Singulo.MODID.equals(id.getNamespace());
    }

    /** 前のカードに置いてあった、その材料に合う物（欄 cell を先に見る）。なければ空。 */
    private static ItemStack sample(RecipeData card, Ingredient ingredient, int cell) {
        if (cell >= 0 && !card.grid().get(cell).isEmpty() && ingredient.test(card.grid().get(cell))) return card.grid().get(cell);
        return card.grid().stream().filter(s -> !s.isEmpty() && ingredient.test(s)).findFirst().orElse(ItemStack.EMPTY);
    }

    /**
     * 並べ方の決まっていないレシピの材料が減ったとき、カードにある物だけで今のレシピに足りれば、余った欄を空けた記録。
     * できる物か数が違う、または材料が足りなければ null。
     */
    @Nullable
    private static RecipeData fewer(ServerLevel level, ShapelessRecipe recipe, RecipeData card) {
        boolean[] used = new boolean[card.grid().size()];
        if (!assign(recipe.placementInfo().ingredients(), 0, card.grid(), used)) return null;
        List<ItemStack> grid = new ArrayList<>();
        List<String> alts = new ArrayList<>();
        for (int cell = 0; cell < used.length; cell++) {
            grid.add(used[cell] ? card.grid().get(cell) : ItemStack.EMPTY);
            alts.add(used[cell] && cell < card.alts().size() ? card.alts().get(cell) : "");
        }
        var input = CraftingInput.of(3, 3, RecipeData.crafting(grid, card.output(), alts).gridList());
        if (!recipe.matches(input, level)) return null;
        ItemStack result = recipe.assemble(input);
        return ItemStack.isSameItem(result, card.output()) && result.getCount() == card.output().getCount() ? RecipeData.crafting(grid, result, alts) : null;
    }

    /** 材料 index から後ろを、まだ使っていない別々の欄に割り当てる（1つの欄が2つの材料に合うこともあるので、合わなければ戻ってやり直す）。 */
    private static boolean assign(List<Ingredient> parts, int index, List<ItemStack> grid, boolean[] used) {
        if (index == parts.size()) return true;
        for (int cell = 0; cell < used.length; cell++) {
            if (used[cell] || grid.get(cell).isEmpty() || !parts.get(index).test(grid.get(cell))) continue;
            used[cell] = true;
            if (assign(parts, index + 1, grid, used)) return true;
            used[cell] = false;
        }
        return false;
    }

    /** 作業台のまま材料だけが変わったレシピ。変わっていない欄の「同じ種類の別の物も使う」は引き継ぐ。 */
    @Nullable
    private static RecipeData table(ServerLevel level, ShapedRecipe recipe, RecipeData card) {
        List<ItemStack> grid = new ArrayList<>(Collections.nCopies(WorkConsoleBlockEntity.GRID, ItemStack.EMPTY));
        List<String> alts = new ArrayList<>(Collections.nCopies(WorkConsoleBlockEntity.GRID, ""));
        for (int i = 0; i < recipe.getIngredients().size(); i++) {
            Ingredient in = recipe.getIngredients().get(i).orElse(null);
            int cell = i / recipe.getWidth() * 3 + i % recipe.getWidth();
            if (in == null) continue;
            ItemStack old = sample(card, in, cell);
            ItemStack part = old.isEmpty() ? pick(in, ItemStack.EMPTY) : old.copyWithCount(1);
            if (part.isEmpty()) return null;
            grid.set(cell, part);
            if (old == card.grid().get(cell) && cell < card.alts().size()) alts.set(cell, card.alts().get(cell));
        }
        RecipeData bare = RecipeData.crafting(grid, card.output(), alts);
        var input = CraftingInput.of(3, 3, bare.gridList());
        if (!recipe.matches(input, level)) return null;
        ItemStack result = recipe.assemble(input);
        return result.isEmpty() ? null : RecipeData.crafting(grid, result, alts);
    }
}
