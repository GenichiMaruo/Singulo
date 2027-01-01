package io.github.genichimaruo.singulo.android;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

/** Reuses upstream work keys. Unsupported backpack/escrow contents remain opaque and are never reassigned. */
final class AndroidWorkState {
    private static final String[] CUSTODY = {"items", "work_console", "work_order", "work_state",
            "escrow_request", "escrow_owner", "escrow_dimension", "work_personal", "mining_station", "mining_dimension"};
    private static final int CARRY_START = 5, BASE_CARRY_SLOTS = 5;
    private CompoundTag legacy = new CompoundTag();
    boolean enabled = true;
    int personalMask;
    private boolean legacyProgram;
    private ItemStack constructionCargo = ItemStack.EMPTY;
    private int constructionSourceSlot;
    private java.util.UUID constructionCargoOwner;

    boolean hasOtherWork() {
        return legacyProgram || legacy.contains("escrow_request") || legacy.contains("escrow_owner")
                || legacy.contains("escrow_dimension") || legacy.contains("work_console")
                || legacy.contains("mining_station");
    }

    // A procedure owns only its reserved base slot. Keep every other entry opaque.
    CompoundTag assignment() { return legacy; }

    int occupiedBaseMask() {
        int mask = 0;
        for (Tag raw : legacy.getCompound("items").getList("Items", Tag.TAG_COMPOUND)) {
            if (raw instanceof CompoundTag entry) {
                int slot = Byte.toUnsignedInt(entry.getByte("Slot")) - CARRY_START;
                if (slot >= 0 && slot < BASE_CARRY_SLOTS) mask |= 1 << slot;
            }
        }
        return mask;
    }

    boolean hasConstructionCargo() { return !constructionCargo.isEmpty(); }
    ItemStack constructionCargo() { return constructionCargo.copy(); }
    java.util.UUID constructionCargoOwner() { return constructionCargoOwner; }
    int constructionSourceSlot() { return constructionSourceSlot; }
    void acceptConstructionCargo(ItemStack cargo, int sourceSlot, java.util.UUID owner) {
        constructionCargo = cargo.copy();
        constructionSourceSlot = sourceSlot;
        constructionCargoOwner = owner;
    }
    private final class CargoDebit extends net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant<ItemStack> {
        @Override protected ItemStack createSnapshot() { return constructionCargo.copy(); }
        @Override protected void readSnapshot(ItemStack saved) { constructionCargo = saved; }
        @Override protected void onFinalCommit() {
            if (constructionCargo.isEmpty()) clearConstructionCargo();
        }
        void reserve(net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext tx, boolean water) {
            updateSnapshots(tx);
            if (water) constructionCargo = new ItemStack(net.minecraft.world.item.Items.BUCKET);
            else constructionCargo.shrink(1);
        }
    }
    private final CargoDebit cargoDebit = new CargoDebit();

    void debitConstructionCargo(net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext tx, boolean water) {
        cargoDebit.reserve(tx, water);
    }

    void clearConstructionCargo() {
        constructionCargo = ItemStack.EMPTY;
        constructionSourceSlot = 0;
        constructionCargoOwner = null;
    }

    boolean freeBaseSlot() { return Integer.bitCount(occupiedBaseMask()) < BASE_CARRY_SLOTS; }

    void load(CompoundTag tag, HolderLookup.Provider registries) {
        clearConstructionCargo();
        var custody = tag.getCompound("fabric_construction_custody");
        if (custody.contains("item", Tag.TAG_COMPOUND)) {
            constructionCargo = ItemStack.parse(registries, custody.getCompound("item")).orElse(ItemStack.EMPTY);
            constructionSourceSlot = custody.getInt("slot");
            constructionCargoOwner = custody.hasUUID("owner") ? custody.getUUID("owner") : null;
        }
        enabled = !tag.contains("work") || tag.getBoolean("work");
        legacyProgram = tag.getInt("mode") == 4;
        legacy = new CompoundTag();
        for (String key : CUSTODY) {
            Tag entry = tag.get(key);
            if (entry != null) legacy.put(key, entry.copy());
        }
        personalMask = tag.contains("construction_personal", Tag.TAG_INT)
                ? Math.max(0, tag.getInt("construction_personal")) : occupiedBaseMask();
    }

    void save(CompoundTag tag, boolean assigned, HolderLookup.Provider registries) {
        if (hasConstructionCargo()) {
            var custody = new CompoundTag();
            custody.put("item", constructionCargo.save(registries));
            custody.putInt("slot", constructionSourceSlot);
            if (constructionCargoOwner != null) custody.putUUID("owner", constructionCargoOwner);
            tag.put("fabric_construction_custody", custody);
        }
        tag.putBoolean("work", enabled);
        if (legacyProgram) tag.putInt("mode", 4);
        for (String key : CUSTODY) {
            Tag entry = legacy.get(key);
            if (entry != null) tag.put(key, entry.copy());
        }
        if (assigned) tag.putInt("construction_personal", personalMask);
    }
}
