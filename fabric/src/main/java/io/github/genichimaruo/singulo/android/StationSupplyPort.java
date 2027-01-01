package io.github.genichimaruo.singulo.android;

import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.server.level.ServerLevel;

/** RC1 station automation accepts supplies on every face. Never expose mutable slots or the permit. */
final class StationSupplyPort implements Storage<ItemVariant> {
    private final OwnedAndroidStation station;
    private final InventoryStorage slots;

    StationSupplyPort(OwnedAndroidStation station) {
        this.station = station;
        slots = InventoryStorage.of(station.slots(), null);
    }

    private boolean attached() {
        return !station.isRemoved() && station.getLevel() instanceof ServerLevel level
                && level.hasChunkAt(station.getBlockPos()) && level.getBlockEntity(station.getBlockPos()) == station;
    }

    @Override public long insert(ItemVariant resource, long amount, TransactionContext tx) {
        if (resource.isBlank() || amount < 0) throw new IllegalArgumentException("Invalid station insert");
        if (amount == 0 || !attached()) return 0;
        var stack = resource.toStack();
        if (OwnedAndroidStation.accepts(OwnedAndroidStation.MEMORY, stack)) {
            var memory = slots.getSlot(OwnedAndroidStation.MEMORY);
            return memory.isResourceBlank() ? memory.insert(resource, 1, tx) : 0;
        }
        if (!OwnedAndroidStation.accepts(OwnedAndroidStation.KIT, stack)) return 0;
        return slots.getSlot(OwnedAndroidStation.KIT).insert(resource, amount, tx);
    }

    @Override public boolean supportsExtraction() { return false; }
    @Override public long extract(ItemVariant resource, long amount, TransactionContext tx) { return 0; }

    private StorageView<ItemVariant> readOnly(int index, int limit) {
        var slot = slots.getSlot(index);
        return new StorageView<>() {
            @Override public boolean isResourceBlank() { return !attached() || slot.isResourceBlank(); }
            @Override public ItemVariant getResource() { return attached() ? slot.getResource() : ItemVariant.blank(); }
            @Override public long getAmount() { return attached() ? slot.getAmount() : 0; }
            @Override public long getCapacity() { return Math.min(limit, slot.getCapacity()); }
            @Override public long extract(ItemVariant resource, long amount, TransactionContext tx) { return 0; }
        };
    }

    @Override public Iterator<StorageView<ItemVariant>> iterator() {
        return List.of(readOnly(OwnedAndroidStation.MEMORY, 1), readOnly(OwnedAndroidStation.KIT, 64)).iterator();
    }
}
