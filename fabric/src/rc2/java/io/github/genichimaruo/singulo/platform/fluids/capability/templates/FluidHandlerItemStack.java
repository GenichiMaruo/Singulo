package io.github.genichimaruo.singulo.platform.fluids.capability.templates;

import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.platform.fluids.SimpleFluidContent;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandlerItem;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;

/** A detachable component-backed canister. Stacks are split by the Fabric item context. */
public final class FluidHandlerItemStack implements IFluidHandlerItem {
    private final DataComponentType<SimpleFluidContent> component;
    private final ItemStack container;
    private final int capacity;

    public FluidHandlerItemStack(Supplier<DataComponentType<SimpleFluidContent>> component, ItemStack stack, int capacity) {
        this.component = component.get();
        this.container = stack;
        this.capacity = capacity;
    }

    public SimpleFluidContent content() { return container.getOrDefault(component, SimpleFluidContent.EMPTY); }

    public void setContent(SimpleFluidContent content) {
        if (TransferScope.active()) {
            var previous = container.get(component);
            TransferScope.rollback(() -> {
                if (previous == null) container.remove(component);
                else container.set(component, previous);
            });
        }
        if (content.isEmpty()) container.remove(component);
        else container.set(component, content);
    }

    @Override public ItemStack getContainer() { return container; }
    @Override public int getTanks() { return 1; }
    @Override public FluidStack getFluidInTank(int tank) { return tank == 0 ? content().copy() : FluidStack.EMPTY; }
    @Override public int getTankCapacity(int tank) { return tank == 0 ? capacity : 0; }
    @Override public boolean isFluidValid(int tank, FluidStack stack) { return tank == 0 && !stack.isEmpty(); }

    @Override public int fill(FluidStack stack, FluidAction action) {
        var old = content();
        if (container.getCount() != 1 || stack.isEmpty()
                || !old.isEmpty() && !old.fluid().equals(stack.variant())) return 0;
        long room = capacity * FluidStack.MB - old.droplets();
        int added = Math.min(stack.getAmount(), (int) Math.max(0, room / FluidStack.MB));
        if (added > 0 && action.execute()) {
            setContent(new SimpleFluidContent(stack.variant(), old.droplets() + added * FluidStack.MB));
        }
        return added;
    }

    @Override public FluidStack drain(FluidStack resource, FluidAction action) {
        return resource.variant().equals(content().fluid()) ? drain(resource.getAmount(), action) : FluidStack.EMPTY;
    }

    @Override public FluidStack drain(int amount, FluidAction action) {
        var old = content();
        int taken = Math.min(amount, old.getAmount());
        if (container.getCount() != 1 || taken <= 0) return FluidStack.EMPTY;
        if (action.execute()) setContent(new SimpleFluidContent(old.fluid(), old.droplets() - taken * FluidStack.MB));
        return new FluidStack(old.fluid(), taken);
    }
}
