package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;

/** Genuine original Sunken mid-boss; not registered by ordinary client or server initialization. */
final class HullRepairerEncounter {
    static EntityType<HullRepairer> TYPE;

    private HullRepairerEncounter() {}

    static void registerIsolated() {
        var id = SinguloFabric.id("hull_repairer");
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, id, EntityType.Builder.of(HullRepairer::new, MobCategory.MONSTER)
                .sized(1.6F, 1.4F).clientTrackingRange(10).fireImmune().build(id.toString()));
        FabricDefaultAttributeRegistry.register(TYPE, HullRepairer.createAttributes());
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("exotic_matter"),
                new SinguloItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.RARE), 4, false));
    }
}
