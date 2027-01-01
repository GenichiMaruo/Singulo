package io.github.genichimaruo.singulo.platform.fluids.capability.templates;

import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler;

/** Closed by default. A pipe inlet or an extraction-only world source opens one direction. */
public class EmptyFluidHandler implements IFluidHandler {
    @Override public int getTanks() { return 1; }
    @Override public int getTankCapacity(int tank) { return 0; }
    @Override public FluidStack getFluidInTank(int tank) { return FluidStack.EMPTY; }
    @Override public boolean isFluidValid(int tank, FluidStack stack) { return tank == 0; }
    @Override public int fill(FluidStack resource, FluidAction action) { return 0; }
    @Override public FluidStack drain(FluidStack resource, FluidAction action) { return FluidStack.EMPTY; }
    @Override public FluidStack drain(int amount, FluidAction action) { return FluidStack.EMPTY; }
}
