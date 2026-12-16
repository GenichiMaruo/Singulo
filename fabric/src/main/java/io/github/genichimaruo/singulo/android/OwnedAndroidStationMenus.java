package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.MenuType;

/** Original screen-handler ID. Call only upon gated station integration. */
public final class OwnedAndroidStationMenus {
    private MenuType<OwnedAndroidStationMenu> type;

    public static MenuType<OwnedAndroidStationMenu> register() {
        var holder = new OwnedAndroidStationMenus();
        holder.type = Registry.register(BuiltInRegistries.MENU, SinguloFabric.id("android_station"),
                new ExtendedScreenHandlerType<>((id, inventory, pos) -> OwnedAndroidStationMenu.client(holder.type, id, inventory, pos),
                        BlockPos.STREAM_CODEC));
        return holder.type;
    }

    private OwnedAndroidStationMenus() { }
}
