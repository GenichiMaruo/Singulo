package io.github.genichimaruo.singulo.fabric.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.genichimaruo.singulo.client.HandbookScreen;
import io.github.genichimaruo.singulo.fabric.mixin.HandbookSlotAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.lwjgl.glfw.GLFW;

final class HandbookKeys {
    private HandbookKeys() {}

    static void register() {
        var lookup = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.singulo.handbook_lookup",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, "key.categories.singulo"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (lookup.consumeClick()) {
                if (client.player != null && client.screen == null) HandbookScreen.lookup(client.player.getMainHandItem());
            }
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof AbstractContainerScreen<?>)) return;
            ScreenKeyboardEvents.allowKeyPress(screen).register((current, key, scan, mods) -> {
                if (!lookup.matches(key, scan) || current.getFocused() instanceof EditBox) return true;
                var slot = ((HandbookSlotAccessor) current).singulo$hoveredSlot();
                return slot == null || !HandbookScreen.lookup(slot.getItem());
            });
        });
    }
}
