package io.github.genichimaruo.singulo.food;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class FoodItems {
    public static final DataComponentType<FoodPaste.Content> PASTE = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, SinguloFabric.id("food_paste"),
            DataComponentType.<FoodPaste.Content>builder().persistent(FoodPaste.Content.CODEC)
                    .networkSynchronized(FoodPaste.Content.STREAM_CODEC).build());

    public static final FoodCartridgeItem CARTRIDGE = Registry.register(BuiltInRegistries.ITEM,
            SinguloFabric.id("food_cartridge"), new FoodCartridgeItem(new Item.Properties(), 1));

    private FoodItems() {}

    public static void register(List<Item> items) {
        items.add(CARTRIDGE);
        for (PrintedFood food : PrintedFood.values()) {
            items.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(food.id()),
                    new PrintedFoodItem(new Item.Properties(), 1, food)));
        }
    }

    public static int tint(ItemStack stack, int layer) {
        if (layer != 1) return 0xFFFFFFFF;
        int kind = FoodPaste.kind(stack);
        return kind < 0 ? 0 : 0xFF000000 | FoodPaste.COLORS[kind];
    }
}
