package io.github.genichimaruo.singulo.platform.energy;

/** Integer FE exchange used by the machine logic; true means simulation. */
public interface IEnergyStorage {
    int receiveEnergy(int amount, boolean simulate);
    int extractEnergy(int amount, boolean simulate);
    int getEnergyStored();
    int getMaxEnergyStored();
    // Team Reborn exposes the full quantities, including late-game buffers above 2^31 FE.
    default long getStoredLong() { return getEnergyStored(); }
    default long getCapacityLong() { return getMaxEnergyStored(); }

    boolean canExtract();
    boolean canReceive();
}
