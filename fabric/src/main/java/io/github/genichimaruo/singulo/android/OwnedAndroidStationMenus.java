package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.MenuType;

/** Shared original block and screen-handler IDs for the runtime and tests. */
public final class OwnedAndroidStationMenus {
    private MenuType<OwnedAndroidStationMenu> type;

    private static final class Entries {
        private static final MenuType<OwnedAndroidStationMenu> MENU = register();
        private static final OwnedAndroidStationBlock BLOCK =
                OwnedAndroidStationBlock.register(RuinAndroidRegistration.registered(), MENU);
    }

    public static MenuType<OwnedAndroidStationMenu> menu() { return Entries.MENU; }
    public static OwnedAndroidStationBlock block() { return Entries.BLOCK; }

    private static MenuType<OwnedAndroidStationMenu> register() {
        var holder = new OwnedAndroidStationMenus();
        holder.type = Registry.register(BuiltInRegistries.MENU, SinguloFabric.id("android_station"),
                new ExtendedScreenHandlerType<>((id, inventory, pos) -> OwnedAndroidStationMenu.client(holder.type, id, inventory, pos),
                        BlockPos.STREAM_CODEC));
        return holder.type;
    }

    private OwnedAndroidStationMenus() { }
}
