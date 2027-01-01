package io.github.genichimaruo.singulo.platform.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Additional item overlays are drawn after the vanilla count and durability bar. */
@FunctionalInterface
public interface IItemDecorator {
    Map<Item, IItemDecorator> DECORATORS = new IdentityHashMap<>();

    static void register(Item item, IItemDecorator decorator) {
        DECORATORS.put(item, decorator);
    }

    static void draw(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        if (stack.isEmpty()) return;
        var decorator = DECORATORS.get(stack.getItem());
        if (decorator == null) return;
        var previous = new GlStateBackup();
        previous.capture();
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            decorator.render(graphics, font, stack, x, y);
        } finally {
            previous.restore();
        }
    }

    boolean render(GuiGraphics graphics, Font font, ItemStack stack, int x, int y);
}
