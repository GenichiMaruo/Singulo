package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.android.AndroidUpgrades;
import io.github.genichimaruo.singulo.android.RuinAndroidKind;
import io.github.genichimaruo.singulo.item.SinguloItem;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Stable IDs for the original reusable design memories; not yet obtainable through worldgen. */
public final class RuinAndroidMemories {
    public static final DataComponentType<AndroidUpgrades> UPGRADES = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            SinguloFabric.id("android_upgrades"), DataComponentType.<AndroidUpgrades>builder()
                    .persistent(AndroidUpgrades.CODEC).networkSynchronized(AndroidUpgrades.STREAM_CODEC).build());

    static void register() {
        for (RuinAndroidKind kind : RuinAndroidKind.values()) {
            Registry.register(BuiltInRegistries.ITEM, kind.memoryId, new SinguloItem(new Item.Properties(), 2, false));
        }
    }

    public static RuinAndroidKind kindOf(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        for (RuinAndroidKind kind : RuinAndroidKind.values()) {
            if (kind.memoryId.equals(id)) return kind;
        }
        return null;
    }

    private RuinAndroidMemories() { }
}
