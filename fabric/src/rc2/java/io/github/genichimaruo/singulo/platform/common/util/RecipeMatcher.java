package io.github.genichimaruo.singulo.platform.common.util;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import org.jetbrains.annotations.Nullable;

/** Match the occupied slots of a shapeless card one-to-one to its ingredients. */
public final class RecipeMatcher {
    private RecipeMatcher() {}

    @Nullable
    public static <T> int[] findMatches(List<T> inputs, List<? extends Predicate<T>> ingredients) {
        int size = inputs.size();
        if (size != ingredients.size()) return null;
        int[] assignment = new int[size];
        Arrays.fill(assignment, -1);
        for (int ingredient = 0; ingredient < size; ingredient++) {
            if (!assign(ingredient, inputs, ingredients, assignment, new boolean[size])) return null;
        }
        return assignment;
    }

    // Prefer an empty slot. If all fitting slots were claimed by a broader tag, follow
    // an augmenting path to reassign one of them without reusing that physical item.
    private static <T> boolean assign(int ingredient, List<T> inputs, List<? extends Predicate<T>> ingredients,
                                      int[] assignment, boolean[] seen) {
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < inputs.size(); slot++) {
                int previous = assignment[slot];
                if (seen[slot] || (previous < 0) != (pass == 0) || !ingredients.get(ingredient).test(inputs.get(slot))) continue;
                seen[slot] = true;
                if (previous < 0 || assign(previous, inputs, ingredients, assignment, seen)) {
                    assignment[slot] = ingredient;
                    return true;
                }
            }
        }
        return false;
    }
}
