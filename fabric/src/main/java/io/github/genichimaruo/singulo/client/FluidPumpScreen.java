package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.fabric.FluidPumpMenu;
import java.util.Locale;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Original six-face valve panel, backed by the vanilla container-button packet. */
public final class FluidPumpScreen extends FramedScreen<FluidPumpMenu> {
    private static final Direction[] FACES = {Direction.NORTH, Direction.UP, Direction.SOUTH,
            Direction.WEST, Direction.DOWN, Direction.EAST};
    private static final int CYAN = 0xFF64DCFF;

    public FluidPumpScreen(FluidPumpMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, FluidPumpMenu.WIDTH, FluidPumpMenu.HEIGHT);
    }

    @Override protected Panel.Status status() { return menu.active() ? Panel.Status.RUN : Panel.Status.IDLE; }
    @Override protected int statusColor() { return menu.active() ? GuiSkin.OK : GuiSkin.IDLE; }
    @Override protected Component statusText() {
        return Component.translatable(menu.active() ? "gui.singulo.status.running" : "gui.singulo.status.idle");
    }

    private int faceX(int i) { return leftPos + FluidPumpMenu.CONTENT_X + 7 + i % 3 * 57; }
    private int faceY(int i) { return topPos + 22 + i / 3 * 29; }

    @Override protected void renderBg(GuiGraphics g, float tick, int mx, int my) {
        clearStats();
        drawFrame(g, mx, my);
        for (int i = 0; i < FACES.length; i++) {
            Direction face = FACES[i];
            int x = faceX(i), y = faceY(i);
            boolean intake = face == menu.intake(), enabled = menu.open(face);
            boolean hover = Panel.inside(mx, my, x, y, 54, 26);
            Component direction = switch (face) {
                case UP -> Component.translatable("gui.singulo.sides.face.top");
                case DOWN -> Component.translatable("gui.singulo.sides.face.bottom");
                default -> Component.translatable("direction.singulo." + face.getName());
            };
            Panel.button(g, skin, x, y, 54, 26, intake ? Panel.Press.DISABLED : hover ? Panel.Press.HOVER : Panel.Press.NORMAL);
            g.fill(x + 2, y + 3, x + 4, y + 23, intake ? 0xFFEA965E : enabled ? CYAN : skin.dim());
            fit(g, direction, x + 5, y + 4, 46, skin.text());
            fit(g, Component.translatable("gui.singulo.sides.mode." + (intake ? 1 : enabled ? 2 : 0)),
                    x + 5, y + 15, 46, intake || enabled ? skin.text() : skin.dim());
        }
        rate(g, 8, menu.flowMb(), Panel.Icon.DROP, CYAN, " mB/t");
        rate(g, 102, menu.powerFe(), Panel.Icon.BOLT, Panel.GLOW, " FE/t");
    }

    private void rate(GuiGraphics g, int x, long amount, Panel.Icon icon, int color, String unit) {
        stat(g, FluidPumpMenu.CONTENT_X + x, 89, icon, color, EnergyText.shortForm(amount) + unit,
                skin.text(), List.of(Component.literal(String.format(Locale.ROOT, "%,d", amount) + unit)));
    }

    private void fit(GuiGraphics g, Component text, int x, int y, int width, int color) {
        float scale = Math.min(1F, (float) width / Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(x + (width - font.width(text) * scale) / 2, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float tick) {
        super.render(g, mx, my, tick);
        renderTooltip(g, mx, my);
        if (hoveredSlot != null && hoveredSlot.hasItem()) return;
        for (int i = 0; i < FACES.length; i++) {
            if (Panel.inside(mx, my, faceX(i), faceY(i), 54, 26)) {
                g.renderTooltip(font, Component.translatable(FACES[i] == menu.intake()
                        ? "gui.singulo.device.pump.intake" : "gui.singulo.device.pump.toggle"), mx, my);
                return;
            }
        }
        if (!renderFrameTooltips(g, mx, my)) renderStatTooltips(g, mx, my);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && minecraft != null && minecraft.gameMode != null) {
            for (int i = 0; i < FACES.length; i++) {
                if (Panel.inside(x, y, faceX(i), faceY(i), 54, 26)) {
                    if (FACES[i] != menu.intake())
                        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, FACES[i].get3DDataValue());
                    return true;
                }
            }
        }
        return super.mouseClicked(x, y, button);
    }
}
