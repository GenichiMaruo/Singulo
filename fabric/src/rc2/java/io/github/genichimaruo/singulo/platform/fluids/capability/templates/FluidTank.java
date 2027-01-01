package io.github.genichimaruo.singulo.platform.fluids.capability.templates;

import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler;
import java.util.function.Predicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

/** A single exact variant. Shrinking capacity never discards already stored fluid. */
public class FluidTank implements IFluidHandler {
    private final Predicate<FluidStack> validator;
    protected FluidStack fluid = FluidStack.EMPTY;
    protected int capacity;

    public FluidTank(int capacity) { this(capacity, f -> true); }
    public FluidTank(int capacity, Predicate<FluidStack> validator) {
        this.capacity = capacity;
        this.validator = validator;
    }

    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = Math.max(0, capacity); }
    public int getSpace() { return Math.max(0, getCapacity() - getFluidAmount()); }
    public FluidStack getFluid() { return fluid; }
    public int getFluidAmount() { return fluid.getAmount(); }
    public boolean isEmpty() { return fluid.isEmpty(); }
    public boolean isFluidValid(FluidStack stack) { return validator.test(stack); }
    @Override public boolean isFluidValid(int tank, FluidStack stack) { return tank == 0 && isFluidValid(stack); }
    @Override public int getTanks() { return 1; }
    @Override public FluidStack getFluidInTank(int tank) { return tank == 0 ? getFluid() : FluidStack.EMPTY; }
    @Override public int getTankCapacity(int tank) { return tank == 0 ? getCapacity() : 0; }

    public void setFluid(FluidStack stack) {
        if (TransferScope.active()) {
            FluidStack old = fluid.copy();
            TransferScope.rollback(() -> fluid = old);
        }
        fluid = stack;
    }

    private void changeFluid(FluidStack stack) {
        setFluid(stack);
        TransferScope.committed(this::onContentsChanged);
    }

    protected void onContentsChanged() {}

    @Override public int fill(FluidStack resource, FluidAction action) {
        if (resource.isEmpty() || !isFluidValid(resource)
                || !isEmpty() && !FluidStack.isSameFluidSameComponents(fluid, resource)) return 0;
        int accepted = Math.min(getSpace(), resource.getAmount());
        if (accepted > 0 && action.execute()) changeFluid(resource.copyWithAmount(getFluidAmount() + accepted));
        return accepted;
    }

    @Override public FluidStack drain(FluidStack resource, FluidAction action) {
        return FluidStack.isSameFluidSameComponents(resource, fluid)
                ? drain(resource.getAmount(), action) : FluidStack.EMPTY;
    }

    @Override public FluidStack drain(int amount, FluidAction action) {
        int taken = Math.min(amount, getFluidAmount());
        if (taken <= 0) return FluidStack.EMPTY;
        FluidStack result = fluid.copyWithAmount(taken);
        if (action.execute()) changeFluid(fluid.copyWithAmount(getFluidAmount() - taken));
        return result;
    }

    public CompoundTag writeToNBT(HolderLookup.Provider registries, CompoundTag tag) {
        if (!isEmpty()) tag.put("Fluid", fluid.save(registries));
        return tag;
    }

    public void readFromNBT(HolderLookup.Provider registries, CompoundTag tag) {
        fluid = FluidStack.parseOptional(registries, tag.contains("Fluid") ? tag.getCompound("Fluid") : tag);
    }
}
