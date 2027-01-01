package io.github.genichimaruo.singulo.fabric.probe;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** NeoForge wraps a tooltip that fits on neither side of the pointer. Singulo's long descriptions rely on it. */
final class Rc2TooltipCheck {
    private Rc2TooltipCheck() {}

    /** Measures the background that the game draws for a tooltip. */
    private static final class Measure extends GuiGraphics {
        private int left = Integer.MAX_VALUE, right = Integer.MIN_VALUE;

        private Measure(Minecraft client) {
            super(client, client.renderBuffers().bufferSource());
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int z, int color) {
            left = Math.min(left, Math.min(x1, x2));
            right = Math.max(right, Math.max(x1, x2));
        }
    }

    static int verify(Minecraft client) {
        int screen = client.getWindow().getGuiScaledWidth(), checked = 0;
        var words = Component.literal("tooltip ".repeat(screen / 20));
        if (client.font.width(words) <= screen) throw new IllegalStateException("The sample text already fits");
        var lines = List.<Component>of(Component.literal("Title"), words);
        for (int mouse : new int[] {20, screen / 2, screen - 20}) {
            for (boolean image : new boolean[] {false, true}) {
                var graphics = new Measure(client);
                if (image) graphics.renderTooltip(client.font, lines, Optional.empty(), mouse, 40);
                else graphics.renderComponentTooltip(client.font, lines, mouse, 40);
                if (graphics.left < 0 || graphics.right > screen) {
                    throw new IllegalStateException("Tooltip at " + mouse + " covers " + graphics.left + ".." + graphics.right + " of " + screen);
                }
                checked++;
            }
        }
        return checked;
    }
}
