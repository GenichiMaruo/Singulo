package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.android.StationTransfer;
import java.util.ArrayList;
import java.util.Iterator;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(targets = "io.github.genichimaruo.singulo.android.StationSupplyPort", remap = false)
abstract class StationTransferPortMixin {
    @Shadow @Final private InventoryStorage slots;
    @Shadow private boolean attached() { throw new AssertionError(); }
    @Shadow private StorageView<ItemVariant> readOnly(int index, int limit) { throw new AssertionError(); }

    @Inject(method = "insert(Lnet/fabricmc/fabric/api/transfer/v1/item/ItemVariant;JLnet/fabricmc/fabric/api/transfer/v1/transaction/TransactionContext;)J",
            at = @At("HEAD"), cancellable = true)
    private void singulo$acceptOne(ItemVariant resource, long amount, TransactionContext tx, CallbackInfoReturnable<Long> info) {
        if (resource.isBlank() || amount <= 0 || !attached() || !StationTransfer.accepts(resource.toStack())) return;
        var upgrade = slots.getSlot(StationTransfer.SLOT);
        info.setReturnValue(upgrade.isResourceBlank() ? upgrade.insert(resource,1,tx) : 0L);
    }

    @Inject(method = "iterator", at = @At("RETURN"), cancellable = true)
    private void singulo$readUpgrade(CallbackInfoReturnable<Iterator<StorageView<ItemVariant>>> info) {
        // Empty docks retain the two ordinary supply views. Expose only an installed upgrade.
        if (!attached() || slots.getSlot(StationTransfer.SLOT).isResourceBlank()) return;
        var views = new ArrayList<StorageView<ItemVariant>>();
        info.getReturnValue().forEachRemaining(views::add);
        views.add(readOnly(StationTransfer.SLOT,1));
        info.setReturnValue(java.util.List.copyOf(views).iterator());
    }
}
