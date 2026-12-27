package io.github.genichimaruo.singulo.platform.energy;

import io.github.genichimaruo.singulo.platform.capabilities.TransferScope;

/** Shared storage for the machine-owned whole-FE ledgers. */
public class EnergyStorage implements IEnergyStorage {
    protected int energy, capacity, maxReceive, maxExtract;

    public EnergyStorage(int capacity) {
        this(capacity, capacity, capacity);
    }

    public EnergyStorage(int capacity, int maxReceive, int maxExtract) {
        this(capacity, maxReceive, maxExtract, 0);
    }

    public EnergyStorage(int capacity, int maxReceive, int maxExtract, int energy) {
        this.capacity = capacity;
        this.energy = Math.clamp(energy, 0, capacity);
        this.maxReceive = maxReceive;
        this.maxExtract = maxExtract;
    }

    @Override public int getEnergyStored() { return energy; }
    @Override public int getMaxEnergyStored() { return capacity; }
    @Override public boolean canReceive() { return maxReceive > 0; }
    @Override public boolean canExtract() { return maxExtract > 0; }

    protected final void saveBalance() {
        if (!TransferScope.active()) return;
        int old = energy;
        TransferScope.rollback(() -> energy = old);
    }

    @Override public int receiveEnergy(int amount, boolean simulate) {
        if (amount <= 0 || energy >= capacity || !canReceive()) return 0;
        int received = Math.min(amount, Math.min(maxReceive, capacity - energy));
        if (!simulate) {
            saveBalance();
            energy += received;
        }
        return received;
    }

    @Override public int extractEnergy(int amount, boolean simulate) {
        if (amount <= 0 || energy <= 0 || !canExtract()) return 0;
        int sent = Math.min(amount, Math.min(maxExtract, energy));
        if (!simulate) {
            saveBalance();
            energy -= sent;
        }
        return sent;
    }
}
