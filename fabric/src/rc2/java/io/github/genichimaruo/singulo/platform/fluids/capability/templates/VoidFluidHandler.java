package io.github.genichimaruo.singulo.platform.fluids.capability.templates;

import io.github.genichimaruo.singulo.platform.fluids.FluidStack;

/** Deliberate creative-mode fluid disposal. */
public class VoidFluidHandler extends EmptyFluidHandler {
    public static final VoidFluidHandler INSTANCE = new VoidFluidHandler();
    @Override public int getTankCapacity(int tank) { return tank == 0 ? Integer.MAX_VALUE : 0; }
    @Override public boolean isFluidValid(int tank, FluidStack stack) { return tank == 0 && !stack.isEmpty(); }
    @Override public int fill(FluidStack resource, FluidAction action) { return resource.getAmount(); }
}
