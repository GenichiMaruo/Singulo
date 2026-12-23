package io.github.genichimaruo.singulo.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

final class LiftText {
    private LiftText() {}

    static void fit(GuiGraphics g, Font font, Component text, int x, int y, int maxWidth, int color) {
        int w = font.width(text);
        if (w <= maxWidth) {
            g.drawString(font, text, x, y, color, false);
            return;
        }
        float k = (float) maxWidth / w;
        g.pose().pushPose();
        g.pose().translate(x, y + (1 - k) * font.lineHeight / 2, 0);
        g.pose().scale(k, k, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    /** 幅 width の中央に、収まらなければ縮めて描く。 */
    static void fitCentered(GuiGraphics g, Font font, Component text, int x, int y, int width, int color) {
        int w = Math.min(font.width(text), width);
        fit(g, font, text, x + (width - w) / 2, y, width, color);
    }

}
