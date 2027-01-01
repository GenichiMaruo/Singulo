package io.github.genichimaruo.singulo.platform.energy;

import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;

/** Item transfers edit a detached stack. Its owner commits the new item variant. */
public class ComponentEnergyStorage implements IEnergyStorage {
    private final ItemStack stack;
    private final DataComponentType<Integer> component;
    private final int capacity;

    public ComponentEnergyStorage(ItemStack stack, DataComponentType<Integer> component, int capacity) {
        this.stack = stack;
        this.component = component;
        this.capacity = capacity;
    }

    @Override public int getEnergyStored() { return Math.max(0, stack.getOrDefault(component, 0)); }
    @Override public int getMaxEnergyStored() { return capacity; }
    @Override public boolean canReceive() { return capacity > 0 && stack.getCount() == 1; }
    @Override public boolean canExtract() { return capacity > 0 && stack.getCount() == 1; }

    private void update(int charge) {
        if (TransferScope.active()) {
            Integer previous = stack.get(component);
            TransferScope.rollback(() -> {
                if (previous == null) stack.remove(component);
                else stack.set(component, previous);
            });
        }
        stack.set(component, charge);
    }

    @Override public int receiveEnergy(int amount, boolean simulate) {
        if (!canReceive() || amount <= 0) return 0;
        int charge = getEnergyStored();
        int moved = Math.min(amount, Math.max(0, capacity - charge));
        if (!simulate && moved > 0) update(charge + moved);
        return moved;
    }

    @Override public int extractEnergy(int amount, boolean simulate) {
        if (!canExtract() || amount <= 0) return 0;
        int charge = getEnergyStored();
        int moved = Math.min(amount, charge);
        if (!simulate && moved > 0) update(charge - moved);
        return moved;
    }
}
