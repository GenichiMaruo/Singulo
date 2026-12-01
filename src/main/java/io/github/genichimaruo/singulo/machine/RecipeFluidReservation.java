package io.github.genichimaruo.singulo.machine;

import java.util.function.IntFunction;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

/** Allocates recipe ingredients in tank order without mutating any tank. */
final class RecipeFluidReservation {
    private final IntFunction<FluidStack> contents;
    private final int[] reserved;

    RecipeFluidReservation(int tankCount, IntFunction<FluidStack> contents) {
        this.contents = contents;
        this.reserved = new int[tankCount];
    }

    /** Returns the quantity still missing after previous ingredients have been reserved. */
    long reserve(Fluid fluid, long amount) {
        for (int i = 0; i < reserved.length && amount > 0; i++) {
            FluidStack stack = contents.apply(i);
            if (stack.isEmpty() || !stack.getFluid().isSame(fluid)) continue;
            int take = (int) Math.min(amount, stack.getAmount() - reserved[i]);
            reserved[i] += take;
            amount -= take;
        }
        return amount;
    }

    int amountInTank(int i) {
        return reserved[i];
    }
}
