package io.github.genichimaruo.singulo.platform.fluids.capability;

import io.github.genichimaruo.singulo.platform.fluids.FluidStack;

/** Machine tank contract. All amounts in this interface are whole millibuckets. */
public interface IFluidHandler {
    enum FluidAction {
        SIMULATE, EXECUTE;
        public boolean simulate() { return this == SIMULATE; }
        public boolean execute() { return this == EXECUTE; }
    }

    int getTanks();
    FluidStack getFluidInTank(int tank);
    int getTankCapacity(int tank);
    boolean isFluidValid(int tank, FluidStack stack);
    int fill(FluidStack resource, FluidAction action);
    FluidStack drain(FluidStack resource, FluidAction action);
    FluidStack drain(int amount, FluidAction action);

    /** A Fabric StorageView may drain only the tank it represents, even if another holds the same fluid. */
    default FluidStack drainFrom(int tank, FluidStack resource, FluidAction action) {
        return tank == 0 && getTanks() == 1 ? drain(resource, action) : FluidStack.EMPTY;
    }
}
