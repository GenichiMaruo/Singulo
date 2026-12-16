package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.data.MassValues;
import io.github.genichimaruo.singulo.machine.MachineRecipeIndex;
import io.github.genichimaruo.singulo.machine.MachineType;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** 質量ペレット変換モジュールの圧縮。要らない物の質量をため、圧縮機と同じ質量ごとに質量ペレットを1個作る。 */
final class PelletPress {
    /** 圧縮機と同じ、端数の誤差の許し幅。 */
    private static final double EPSILON = 1e-6;
    /** ペレット1個に足りない分の質量。モジュールを外しても、ステーションを移しても残す。 */
    private double mass;
    /** 今の作業で変えた物と、できたペレットの数。 */
    private long converted, pellets;

    static Item pellet() {
        return BuiltInRegistries.ITEM.getValue(Singulo.id("mass_pellet"));
    }

    /** ペレット1個の質量。圧縮機のレシピがないパックでは 0 で、何も変えない。 */
    static double pelletMass(Level level) {
        for (var holder : MachineRecipeIndex.mass(level, MachineType.COMPRESSOR)) {
            var recipe = holder.value();
            if (!recipe.result().is(pellet()) || !recipe.ingredients().isEmpty()) continue;
            var need = recipe.mass().orElseThrow();
            if (!need.metalOnly()) return need.amount() / Math.max(1, recipe.result().getCount());
        }
        return 0;
    }

    /** 変えられる質量。質量のない物は 0。 */
    static double massOf(Level level, ItemStack stack) {
        return pelletMass(level) <= 0 ? 0 : itemMass(stack);
    }

    private static double itemMass(ItemStack stack) {
        return stack.isEmpty() ? 0 : Math.max(0, MassValues.INSTANCE.massOf(stack)) * stack.getCount();
    }

    /** これらを変えると、いくつペレットができるか。 */
    int forecast(Level level, List<ItemStack> stacks) {
        double each = pelletMass(level), added = 0;
        if (each <= 0) return 0;
        for (var stack : stacks) added += itemMass(stack);
        return added <= 0 ? 0 : count(mass + added, each);
    }

    private static int count(double mass, double each) {
        return (int) Math.min(Integer.MAX_VALUE, (mass + EPSILON) / each);
    }

    /** 質量に変える。できたペレットは out へ渡す。質量のない物なら何もせず false。 */
    boolean press(Level level, ItemStack stack, Consumer<ItemStack> out) {
        double each = pelletMass(level), added = each <= 0 ? 0 : itemMass(stack);
        if (added <= 0) return false;
        int made = count(mass + added, each);
        mass = Math.max(0, mass + added - made * each);
        converted += stack.getCount();
        pellets += made;
        var pellet = new ItemStack(pellet());
        for (int left = made; left > 0; left -= pellet.getMaxStackSize()) out.accept(pellet.copyWithCount(Math.min(left, pellet.getMaxStackSize())));
        return true;
    }

    double mass() { return mass; }
    long converted() { return converted; }
    long pellets() { return pellets; }

    /** 次の作業を始める。端数は持ち越す。 */
    void restart() { converted = pellets = 0; }

    void saveMass(CompoundTag tag) {
        if (mass > 0) tag.putDouble("pellet_mass", mass);
    }

    void saveCounts(CompoundTag tag) {
        tag.putLong("converted", converted);
        tag.putLong("pellets", pellets);
    }

    void load(CompoundTag tag) {
        double saved = tag.getDoubleOr("pellet_mass", 0d);
        mass = Double.isFinite(saved) ? Math.max(0, saved) : 0;
        converted = tag.getLongOr("converted", 0L);
        pellets = tag.getLongOr("pellets", 0L);
    }
}
