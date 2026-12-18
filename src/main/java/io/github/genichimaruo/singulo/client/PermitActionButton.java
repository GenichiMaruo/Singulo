package io.github.genichimaruo.singulo.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** 許可証の操作。フォントごとの記号の大きさに依存せず、2ドットの線で描く。 */
final class PermitActionButton extends Button {
    static final int WIDTH = 19;
    private final boolean undo;

    PermitActionButton(int x, int y, Component action, boolean undo, OnPress press) {
        super(x, y, WIDTH, 17, action, press, DEFAULT_NARRATION);
        this.undo = undo;
        setTooltip(Tooltip.create(action));
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float partial) {
        GuiSkin skin = GuiSkin.STANDARD;
        Panel.Press state = !active ? Panel.Press.DISABLED : isHoveredOrFocused() ? Panel.Press.HOVER : Panel.Press.NORMAL;
        Panel.quietButton(g, skin, getX(), getY(), width, height, state);
        int x = getX() + width / 2, y = getY() + height / 2;
        int ink = active ? skin.text() : skin.dim();
        if (undo) {
            // 左を指す矢じり、折り返し、下側の尾。
            for (int i = 0; i < 4; i++) {
                g.fill(x - 5 + i, y - 2 - i, x - 2 + i, y - i, ink);
                g.fill(x - 5 + i, y - 2 + i, x - 2 + i, y + i, ink);
            }
            g.fill(x - 3, y - 2, x + 4, y, ink);
            g.fill(x + 3, y - 1, x + 5, y + 1, ink);
            g.fill(x + 4, y, x + 6, y + 4, ink);
            g.fill(x + 3, y + 3, x + 5, y + 5, ink);
            g.fill(x, y + 4, x + 4, y + 6, ink);
        } else {
            for (int i = -4; i < 4; i++) {
                g.fill(x + i, y + i, x + i + 2, y + i + 2, ink);
                g.fill(x - i - 1, y + i, x - i + 1, y + i + 2, ink);
            }
        }
    }
}
