package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.android.AndroidArmorPlateItem;
import io.github.genichimaruo.singulo.android.AndroidFarmingUpgradeItem;
import io.github.genichimaruo.singulo.android.AndroidFellingUpgradeItem;
import io.github.genichimaruo.singulo.android.AndroidFishingUpgradeItem;
import io.github.genichimaruo.singulo.android.AndroidMiningUpgradeItem;
import io.github.genichimaruo.singulo.android.AndroidWeaponModuleItem;
import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

/** Original material and equipment prerequisites, independent from the later Android entity port. */
final class AndroidParts {
    private AndroidParts() {}

    static void register(List<Item> items) {
        for (String id : List.of("android_kit", "android_production_upgrade", "android_battery_upgrade",
                "android_backpack_upgrade", "android_tank_upgrade", "drone_kit")) {
            add(items, id, new SinguloItem(new Item.Properties(), 2, false));
        }
        add(items, "android_armor_plate", new AndroidArmorPlateItem(new Item.Properties()));
        add(items, "android_weapon_module", new AndroidWeaponModuleItem(new Item.Properties(), AndroidWeaponModuleItem.Kind.AMP_1));
        add(items, "android_mining_upgrade", new AndroidMiningUpgradeItem(new Item.Properties()));
        add(items, "android_felling_upgrade", new AndroidFellingUpgradeItem(new Item.Properties()));
        add(items, "android_fishing_upgrade", new AndroidFishingUpgradeItem(new Item.Properties()));
        add(items, "android_farming_upgrade", new AndroidFarmingUpgradeItem(new Item.Properties()));
    }

    private static void add(List<Item> items, String id, Item item) {
        items.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), item));
    }
}
