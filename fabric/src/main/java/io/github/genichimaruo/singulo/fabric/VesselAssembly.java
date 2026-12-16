package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

/** Original Stage-5 vessel parts, only available in the isolated recipe profile. */
final class VesselAssembly {
    static Item CONFINEMENT_RING, EMPTY_VESSEL;
    static void registerIsolated() {
        CONFINEMENT_RING = register("confinement_ring");
        EMPTY_VESSEL = register("empty_black_hole_vessel");
    }
    private static Item register(String id) {
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new SinguloItem(new Item.Properties(), 5, false));
    }
    private VesselAssembly() {}
}
