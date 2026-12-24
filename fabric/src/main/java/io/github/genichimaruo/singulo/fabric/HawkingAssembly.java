package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

/** Isolated original attachment recipes; this does not register a reactor or produce condensate. */
final class HawkingAssembly {
    static Item RAW, INGOT, PLATE, COLLECTOR, JET;
    static void registerIsolated(){
        RAW=item("nihonium",3); INGOT=item("nihonium_ingot",3);
        PLATE=item("nihonium_plate",3); COLLECTOR=item("hawking_collector",5);
        JET = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("jet_collector"),
                new SinguloItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC), 5, false));
    }
    private static Item item(String name,int stage){
        return Registry.register(BuiltInRegistries.ITEM,SinguloFabric.id(name),new SinguloItem(new Item.Properties(),stage,false));
    }
    private HawkingAssembly(){}
}
