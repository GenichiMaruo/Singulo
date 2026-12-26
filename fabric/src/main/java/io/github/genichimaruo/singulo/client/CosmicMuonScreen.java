package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.fabric.CosmicMuonMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class CosmicMuonScreen extends DeviceScreen<CosmicMuonMenu> {
    public CosmicMuonScreen(CosmicMuonMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override protected Panel.Status status() { return menu.sky() ? Panel.Status.RUN : Panel.Status.WARN; }
    @Override protected int statusColor() { return menu.sky() ? GuiSkin.OK : GuiSkin.WARN; }
    @Override protected Component statusText() {
        return menu.sky() ? tr("muon.rate", menu.rate()) : tr("muon.no_sky");
    }

    private double time(float partialTick) {
        return (minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0) + (double) partialTick;
    }

    @Override protected void drawDevice(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        drawMuon(g, time(partialTick));
    }

    private void drawMuon(GuiGraphics g, double t) {
        // 高さの目盛り（Y=100 で0、Y=200 で最大）と、今の高さの印
        int bx = cx(24);
        int by = cy(20);
        int bh = 84;
        Panel.well(g, skin, bx, by, 8, bh);
        g.fillGradient(bx, by, bx + 8, by + bh, 0xFF78D2F0, skin.fill());
        int yy = menu.altitude();
        float k = Mth.clamp((yy - 100) / 100F, 0, 1);
        int my = by + bh - Math.round(bh * k);
        g.fill(bx - 4, my, bx + 12, my + 1, Panel.AMBER);
        hint(20, 18, 16, bh + 4, tr("muon.altitude", yy), tr("muon.hint").copy().withStyle(st -> st.withColor(0xFF8A949E)));
        // 降ってくる宇宙線
        boolean sky = menu.sky();
        if (sky) {
            for (int i = 0; i < 12; i++) {
                int px = cx(60 + (i * 37) % 50);
                int py = cy(18 + (int) ((t * (1.5F + i % 3) + i * 13) % 80));
                g.fill(px, py, px + 1, py + 3, 0x9978D2F0);
            }
        }
        int y = statsTop(sky ? 2 : 1);
        value(g, 44, y, Panel.Icon.OUT, Panel.AMBER, "Y" + yy, skin.text(), tr("muon.altitude", yy),
                tr("muon.hint").copy().withStyle(st -> st.withColor(0xFF8A949E)));
        if (sky) {
            value(g, 44, y + STAT_PITCH, Panel.Icon.SPEED, Panel.GLOW, String.valueOf(menu.rate()), skin.text(),
                    tr("muon.rate", menu.rate()));
        }
        Panel.arrow(g, skin, cx(120), cy(60), menu.progress() / 100.0);
        var s = menu.getSlot(0);
        Panel.slot(g, skin, leftPos + s.x, topPos + s.y);
    }
}
