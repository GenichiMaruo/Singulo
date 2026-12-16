package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.item.UsesData;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Original charged catalyst identity and spend/expiry semantics shared by isolated late machines. */
final class PortCatalystItem extends SinguloItem {
    final Item spent;
    final int stage, lifetime;

    private PortCatalystItem(int stage, int lifetime, Item spent) {
        super(new Item.Properties().stacksTo(16), stage, false);
        this.stage = stage;
        this.lifetime = lifetime;
        this.spent = spent;
    }

    static PortCatalystItem registerIsolated(String name, int stage, int lifetime) {
        var registry = BuiltInRegistries.ITEM;
        var id = SinguloFabric.id(name);
        if (registry.containsKey(id)) {
            if (registry.get(id) instanceof PortCatalystItem known && known.stage == stage && known.lifetime == lifetime) return known;
            throw new IllegalStateException("Conflicting catalyst identity: " + id);
        }
        var spent = Registry.register(registry, SinguloFabric.id("spent_" + name), new SinguloItem(new Item.Properties(), stage, false));
        return Registry.register(registry, id, new PortCatalystItem(stage, lifetime, spent));
    }

    UsesData data(ItemStack stack) {
        var raw = stack.get(SinguloFabric.USES);
        return raw == null ? new UsesData(0, lifetime, 0) : new UsesData(Math.clamp(raw.used(), 0, Math.max(0, raw.max())),
                Math.max(0, raw.max()), Math.max(0, raw.repairs()));
    }

    ItemStack spend(ItemStack stack, int ticks) {
        var old = data(stack);
        if (ticks < 0 || ticks > old.remaining()) throw new IllegalArgumentException("Unpayable catalyst charge");
        if (ticks == old.remaining()) return new ItemStack(spent);
        var paid = stack.copyWithCount(1);
        paid.set(SinguloFabric.USES, new UsesData(old.used() + ticks, old.max(), old.repairs()));
        paid.set(DataComponents.MAX_STACK_SIZE, 1);
        return paid;
    }

    int payment(int requested, int minimum) {
        return stage < minimum ? 0 : Math.max(1, (int) Math.ceil(requested * (1.0 - 0.2 * Math.min(stage - minimum, 2))));
    }
}
