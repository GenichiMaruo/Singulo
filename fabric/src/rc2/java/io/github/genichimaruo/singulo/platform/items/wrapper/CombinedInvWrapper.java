package io.github.genichimaruo.singulo.platform.items.wrapper;

import io.github.genichimaruo.singulo.platform.items.IItemHandlerModifiable;
import java.util.ArrayList;
import net.minecraft.world.item.ItemStack;

public final class CombinedInvWrapper implements IItemHandlerModifiable {
    private record Address(IItemHandlerModifiable inventory, int index) {}
    private final ArrayList<Address> slots = new ArrayList<>();

    public CombinedInvWrapper(IItemHandlerModifiable... inventories) {
        for (var inventory : inventories) {
            for (int i = 0; i < inventory.getSlots(); i++) slots.add(new Address(inventory, i));
        }
    }

    @Override public int getSlots() { return slots.size(); }
    @Override public ItemStack getStackInSlot(int i) {
        Address address = slots.get(i);
        return address.inventory.getStackInSlot(address.index);
    }
    @Override public void setStackInSlot(int i, ItemStack stack) {
        Address address = slots.get(i);
        address.inventory.setStackInSlot(address.index, stack);
    }
    @Override public ItemStack insertItem(int i, ItemStack stack, boolean simulate) {
        Address address = slots.get(i);
        return address.inventory.insertItem(address.index, stack, simulate);
    }
    @Override public ItemStack extractItem(int i, int amount, boolean simulate) {
        Address address = slots.get(i);
        return address.inventory.extractItem(address.index, amount, simulate);
    }
    @Override public int getSlotLimit(int i) {
        Address address = slots.get(i);
        return address.inventory.getSlotLimit(address.index);
    }
    @Override public boolean isItemValid(int i, ItemStack stack) {
        Address address = slots.get(i);
        return address.inventory.isItemValid(address.index, stack);
    }
}
