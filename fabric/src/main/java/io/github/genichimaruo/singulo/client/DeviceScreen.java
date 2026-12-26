package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.fabric.DeviceMenu;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Standard RC2 device frame, local 200-pixel content area and tooltip ordering. */
abstract class DeviceScreen<M extends DeviceMenu> extends FramedScreen<M> {
    private static final int OX = DeviceMenu.CONTENT_X;

    DeviceScreen(M menu, Inventory inventory, Component title) {
        super(menu, inventory, title, DeviceMenu.WIDTH, DeviceMenu.HEIGHT);
    }

    protected static Component tr(String key, Object... args) {
        return Component.translatable("gui.singulo.device." + key, args);
    }

    protected int cx(int x) {
        return leftPos + OX + x;
    }

    protected int cy(int y) {
        return topPos + y;
    }

    protected void hint(int x, int y, int w, int h, Component... lines) {
        area(OX + x, y, w, h, List.of(lines));
    }

    /** アイコンと値（中身の座標）。 */
    protected void value(GuiGraphics g, int x, int y, Panel.Icon icon, int iconColor, String text, int color, Component... tooltip) {
        stat(g, OX + x, y, icon, iconColor, text, color, List.of(tooltip));
    }

    @Override public final void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (!renderFrameTooltips(g, mouseX, mouseY)) renderStatTooltips(g, mouseX, mouseY);
    }

    @Override protected final void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        clearStats();
        drawFrame(g, mouseX, mouseY);
        drawDevice(g, partialTick, mouseX, mouseY);
    }

    protected abstract void drawDevice(GuiGraphics g, float partialTick, int mouseX, int mouseY);
}
