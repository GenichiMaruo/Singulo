package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

/** Fixed-dose containers with the original empty and filled item IDs. */
final class CoolantCartridges {
    private static final long MB = FluidConstants.BUCKET / 1_000;
    private static final long NITROGEN = 100 * MB, HELIUM = 250 * MB;
    private static Item empty, nitrogen, helium;

    private CoolantCartridges() {}

    static void registerStorage() {
        empty = BuiltInRegistries.ITEM.get(SinguloFabric.id("empty_coolant_cartridge"));
        nitrogen = BuiltInRegistries.ITEM.get(SinguloFabric.id("coolant_cartridge"));
        helium = BuiltInRegistries.ITEM.get(SinguloFabric.id("helium_cartridge"));
        FluidStorage.ITEM.registerForItems((stack, context) -> new Port(context), empty, nitrogen, helium);
    }

    static boolean isCartridge(Item item) {
        return item == empty || item == nitrogen || item == helium;
    }

    private record Port(ContainerItemContext context) implements SingleSlotStorage<FluidVariant> {
        private boolean has(Item item) { return context.getItemVariant().isOf(item); }

        @Override public FluidVariant getResource() {
            if (has(nitrogen)) return FluidVariant.of(SinguloFabric.NITROGEN);
            if (has(helium)) return FluidVariant.of(LaserCooler.LIQUID_HELIUM);
            return FluidVariant.blank();
        }

        @Override public long getAmount() {
            return has(nitrogen) ? NITROGEN : has(helium) ? HELIUM : 0;
        }

        @Override public long getCapacity() { return has(nitrogen) ? NITROGEN : HELIUM; }
        @Override public boolean isResourceBlank() { return getAmount() == 0; }

        @Override public long insert(FluidVariant resource, long max, TransactionContext tx) {
            if (!has(empty)) return 0;
            if (matches(resource, SinguloFabric.NITROGEN) && max >= NITROGEN)
                return exchange(nitrogen, tx) ? NITROGEN : 0;
            if (matches(resource, LaserCooler.LIQUID_HELIUM) && max >= HELIUM)
                return exchange(helium, tx) ? HELIUM : 0;
            return 0;
        }

        @Override public long extract(FluidVariant resource, long max, TransactionContext tx) {
            long amount = getAmount();
            return amount > 0 && amount <= max && getResource().equals(resource) && exchange(empty, tx) ? amount : 0;
        }

        private static boolean matches(FluidVariant variant, Fluid fluid) {
            return variant.equals(FluidVariant.of(fluid));
        }

        private boolean exchange(Item result, TransactionContext tx) {
            try (var exchange = tx.openNested()) {
                if (context.exchange(ItemVariant.of(new ItemStack(result)), 1, exchange) != 1) return false;
                exchange.commit();
                return true;
            }
        }
    }
}
