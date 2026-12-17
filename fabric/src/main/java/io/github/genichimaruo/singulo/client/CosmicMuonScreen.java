package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.fabric.CosmicMuonMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class CosmicMuonScreen extends FramedScreen<CosmicMuonMenu> {
    public CosmicMuonScreen(CosmicMuonMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, CosmicMuonMenu.WIDTH, CosmicMuonMenu.HEIGHT);
    }
    @Override protected Panel.Status status() { return menu.rate() > 0 ? Panel.Status.RUN : Panel.Status.IDLE; }
    @Override protected int statusColor() { return menu.rate() > 0 ? GuiSkin.OK : GuiSkin.IDLE; }
    @Override protected Component statusText() {
        return Component.translatable(menu.rate() > 0 ? "gui.singulo.status.running" : "gui.singulo.status.idle");
    }
    @Override protected void renderBg(GuiGraphics g, float tick, int mx, int my) {
        drawFrame(g, mx, my);
        g.drawString(font, Component.translatable("gui.singulo.muon_collector.rate", menu.rate()), leftPos + 12, topPos + 24, skin.text(), false);
        g.drawString(font, Component.translatable("gui.singulo.device.muon.altitude", menu.altitude()), leftPos + 12, topPos + 38, skin.text(), false);
        g.drawString(font, Component.translatable(menu.sky() ? "gui.singulo.device.muon.hint" : "gui.singulo.device.muon.no_sky"), leftPos + 12, topPos + 49, skin.text(), false);
        g.fill(leftPos + 12, topPos + 60, leftPos + 164, topPos + 64, skin.dim());
        g.fill(leftPos + 12, topPos + 60, leftPos + 12 + Math.clamp(menu.progress(), 0, 100) * 152 / 100, topPos + 64, GuiSkin.OK);
    }
}
