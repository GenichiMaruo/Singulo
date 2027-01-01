package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** 質量ペレット変換モジュールの圧縮。要らない物の質量をため、圧縮機と同じ質量ごとに質量ペレットを1個作る。 */
public final class PelletPress {
    /** 圧縮機と同じ、端数の誤差の許し幅。 */
    private static final double EPSILON = 1e-6;
    /** ペレット1個に足りない分の質量。モジュールを外しても、ステーションを移しても残す。 */
    private double mass;
    /** 今の作業で変えた物と、できたペレットの数。 */
    private long converted, pellets;

    public static Item pellet() {
        return BuiltInRegistries.ITEM.get(SinguloFabric.id("mass_pellet"));
    }

    /** ペレット1個の質量。圧縮機のレシピがないパックでは 0 で、何も変えない。 */
    public static double pelletMass(Level level) {
        for (var holder : ProcessingMachine.massRecipes(level, ProcessingStation.COMPRESSOR)) {
            var recipe = holder.value();
            if (!recipe.result().is(pellet()) || !recipe.ingredients().isEmpty()) continue;
            var need = recipe.mass().orElseThrow();
            if (!need.metalOnly()) return need.amount() / Math.max(1, recipe.result().getCount());
        }
        return 0;
    }

    /** 変えられる質量。質量のない物は 0。 */
    public static double massOf(Level level, ItemStack stack) {
        return pelletMass(level) <= 0 ? 0 : itemMass(stack);
    }

    private static double itemMass(ItemStack stack) {
        return stack.isEmpty() ? 0 : Math.max(0, MassValues.INSTANCE.massOf(stack)) * stack.getCount();
    }

    /** これらを変えると、いくつペレットができるか。 */
    public int forecast(Level level, List<ItemStack> stacks) {
        double each = pelletMass(level), added = 0;
        if (each <= 0) return 0;
        for (var stack : stacks) added += itemMass(stack);
        return added <= 0 ? 0 : count(mass + added, each);
    }

    private static int count(double mass, double each) {
        return (int) Math.min(Integer.MAX_VALUE, (mass + EPSILON) / each);
    }

    /** 質量に変える。できたペレットは out へ渡す。質量のない物なら何もせず false。 */
    public boolean press(Level level, ItemStack stack, Consumer<ItemStack> out) {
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

    /** An isolated proposal: publish it only after the source operation commits. */
    public PelletPress copy() {
        var copy = new PelletPress();
        copy.mass = mass;
        copy.converted = converted;
        copy.pellets = pellets;
        return copy;
    }

    public double mass() { return mass; }
    public long converted() { return converted; }
    public long pellets() { return pellets; }

    /** 次の作業を始める。端数は持ち越す。 */
    public void restart() { converted = pellets = 0; }

    public void saveMass(CompoundTag tag) {
        if (mass > 0) tag.putDouble("pellet_mass", mass);
    }

    public void saveCounts(CompoundTag tag) {
        tag.putLong("converted", converted);
        tag.putLong("pellets", pellets);
    }

    public void load(CompoundTag tag) {
        double saved = tag.getDouble("pellet_mass");
        mass = Double.isFinite(saved) ? Math.max(0, saved) : 0;
        converted = tag.getLong("converted");
        pellets = tag.getLong("pellets");
    }
}
