package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.fabric.FluidPumpMenu;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Original six-face valve panel, backed by the vanilla container-button packet. */
public final class FluidPumpScreen extends DeviceScreen<FluidPumpMenu> {
    private static final Direction[] FACES = {Direction.NORTH, Direction.UP, Direction.SOUTH,
            Direction.WEST, Direction.DOWN, Direction.EAST};
    private static final int CYAN = 0xFF64DCFF;

    public FluidPumpScreen(FluidPumpMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override protected Panel.Status status() { return menu.active() ? Panel.Status.RUN : Panel.Status.IDLE; }
    @Override protected int statusColor() { return menu.active() ? GuiSkin.OK : GuiSkin.IDLE; }
    @Override protected Component statusText() {
        return Component.translatable(menu.active() ? "gui.singulo.status.running" : "gui.singulo.status.idle");
    }

    private static int faceX(int i) { return 7 + i % 3 * 57; }
    private static int faceY(int i) { return 22 + i / 3 * 29; }

    @Override protected void drawDevice(GuiGraphics g, float tick, int mx, int my) {
        for (int i = 0; i < FACES.length; i++) {
            Direction face = FACES[i];
            int x = cx(faceX(i)), y = cy(faceY(i));
            boolean intake = face == menu.intake(), enabled = menu.open(face);
            boolean hover = Panel.inside(mx, my, x, y, 54, 26);
            Component direction = switch (face) {
                case UP -> Component.translatable("gui.singulo.sides.face.top");
                case DOWN -> Component.translatable("gui.singulo.sides.face.bottom");
                default -> Component.translatable("direction.singulo." + face.getName());
            };
            Panel.button(g, skin, x, y, 54, 26, intake ? Panel.Press.DISABLED : hover ? Panel.Press.HOVER : Panel.Press.NORMAL);
            g.fill(x + 2, y + 3, x + 4, y + 23, intake ? 0xFFEA965E : enabled ? CYAN : skin.dim());
            SharedGuiText.fitCentered(g, font, direction, x + 5, y + 4, 46, skin.text());
            SharedGuiText.fitCentered(g, font, Component.translatable("gui.singulo.sides.mode." + (intake ? 1 : enabled ? 2 : 0)),
                    x + 5, y + 15, 46, intake || enabled ? skin.text() : skin.dim());
            hint(faceX(i), faceY(i), 54, 26, tr(intake ? "pump.intake" : "pump.toggle"));
        }
        rate(g, 8, menu.flowMb(), Panel.Icon.DROP, CYAN, " mB/t");
        rate(g, 102, menu.powerFe(), Panel.Icon.BOLT, Panel.GLOW, " FE/t");
    }

    private void rate(GuiGraphics g, int x, long amount, Panel.Icon icon, int color, String unit) {
        value(g, x, 89, icon, color, EnergyText.shortForm(amount) + unit,
                skin.text(), Component.literal(String.format(Locale.ROOT, "%,d", amount) + unit));
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && minecraft != null && minecraft.gameMode != null) {
            for (int i = 0; i < FACES.length; i++) {
                if (FACES[i] != menu.intake() && Panel.inside(x, y, cx(faceX(i)), cy(faceY(i)), 54, 26)) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, FACES[i].get3DDataValue());
                    return true;
                }
            }
        }
        return super.mouseClicked(x, y, button);
    }
}
