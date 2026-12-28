package io.github.genichimaruo.singulo.fabric.probe;

import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.ItemStack;

final class Rc2GauntletCheck {
    private Rc2GauntletCheck() {}

    static void verify(Minecraft client) {
        var inventory = client.player.getInventory();
        int slot = inventory.selected;
        int other = (slot + 1) % 9;
        var original = inventory.getItem(slot);
        var adjacent = inventory.getItem(other);
        try {
            var renderer = new ItemInHandRenderer(client, client.getEntityRenderDispatcher(), client.getItemRenderer());
            var mappings = FabricLoader.getInstance().getMappingResolver();
            var height = ItemInHandRenderer.class.getDeclaredField(
                    mappings.mapFieldName("intermediary", "net.minecraft.class_759", "field_4043", "F"));
            height.setAccessible(true);
            var gauntlet = new ItemStack(SinguloItems.INERTIAL_CONTROL_GAUNTLET.get());
            gauntlet.set(SinguloComponents.ENERGY.get(), 600);
            inventory.items.set(slot, gauntlet);
            for (int i = 0; i < 5; i++) renderer.tick();
            float raised = height.getFloat(renderer);
            var changed = gauntlet.copy();
            changed.set(SinguloComponents.ENERGY.get(), 550);
            inventory.items.set(slot, changed);
            renderer.tick();
            if (raised <= 0.4F || height.getFloat(renderer) != raised) {
                throw new AssertionError("Charge update moved the hand, initial height " + raised);
            }
            inventory.items.set(other, changed.copy());
            inventory.selected = other;
            renderer.tick();
            if (height.getFloat(renderer) >= raised) throw new AssertionError("Slot switch did not lower the gauntlet");
            renderer.tick();
            if (height.getFloat(renderer) != raised) throw new AssertionError("Gauntlet did not settle after slot switch");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot read main hand height", e);
        } finally {
            inventory.items.set(slot, original);
            inventory.items.set(other, adjacent);
            inventory.selected = slot;
        }
    }
}
