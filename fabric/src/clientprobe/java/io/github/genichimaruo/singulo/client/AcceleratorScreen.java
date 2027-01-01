package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.fabric.AcceleratorMenu;
import io.github.genichimaruo.singulo.fabric.ProcessingMachineMenu;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Shared RC1 multiblock frame, power display and controls. Client probe only. */
public final class AcceleratorScreen extends FramedScreen<AcceleratorMenu> {
    private static final int TANK_MB = 8000;

    public AcceleratorScreen(AcceleratorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 184);
    }

    @Override protected boolean railUsed(int row) {
        return row == GuiFrame.RAIL_UPGRADE || row == GuiFrame.RAIL_AUTOMATION;
    }

    @Override protected boolean railConnected(int row) { return railUsed(row); }

    private int index(int row) {
        return row == GuiFrame.RAIL_UPGRADE ? menu.upgradeIndex() : menu.bufferIndex();
    }

    @Override protected void drawRail(GuiGraphics g, int row, int x, int y, boolean hover) {
        var slot = menu.getSlot(index(row));
        int sx = leftPos + slot.x, sy = topPos + slot.y;
        Panel.slot(g, skin, sx, sy);
        if (slot.hasItem()) return;
        g.pose().pushPose();
        g.renderItem(menu.hint(index(row)), sx, sy);
        g.pose().translate(0, 0, 225);
        g.fill(sx, sy, sx + 16, sy + 16, 0xA0000000 | (skin.fill() & 0xFFFFFF));
        g.pose().popPose();
    }

    @Override protected Component railTooltip(int row) {
        if (menu.getSlot(index(row)).hasItem()) return null;
        // RC1 names Mk2/Mk3 in the general tooltip. Only Mk1 exists in this fixture.
        return row == GuiFrame.RAIL_UPGRADE ? Component.translatable("gui.singulo.slot.upgrade")
                : menu.hint(menu.bufferIndex()).getHoverName();
    }

    @Override protected Boolean powered() { return (menu.value(10) & 1) != 0; }

    @Override protected void togglePower() {
        if (minecraft != null && minecraft.gameMode != null)
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, ProcessingMachineMenu.TOGGLE_POWER);
    }

    private boolean reduced() {
        return menu.value(5) == 1 && menu.value(20) > 0 && menu.value(20) < menu.value(4) && menu.value(23) > 0;
    }

    @Override protected Panel.Status status() {
        return switch (menu.value(5)) {
            case 1 -> reduced() ? Panel.Status.WARN : Panel.Status.RUN;
            case 2 -> Panel.Status.NO_POWER;
            case 3 -> Panel.Status.FULL;
            case 4 -> Panel.Status.BROKEN;
            case 5 -> Panel.Status.OFF;
            default -> Panel.Status.IDLE;
        };
    }

    @Override protected int statusColor() {
        return switch (status()) {
            case RUN -> GuiSkin.OK;
            case IDLE, OFF -> GuiSkin.IDLE;
            case BROKEN -> GuiSkin.BAD;
            default -> GuiSkin.WARN;
        };
    }

    @Override protected Component statusText() {
        if (reduced()) return speed();
        return Component.translatable("gui.singulo.status." + switch (menu.value(5)) {
            case 1 -> "running";
            case 2 -> "no_power";
            case 3 -> "output_full";
            case 4 -> "not_formed";
            case 5 -> "off";
            default -> "idle";
        });
    }

    @Override protected List<Component> statusTooltip() {
        return switch (menu.value(5)) {
            case 1 -> details();
            case 2 -> List.of(Component.translatable("gui.singulo.curve.stopped"));
            case 3 -> menu.compactor() ? List.of() : List.of(Component.translatable("gui.singulo.reason.output_full"));
            case 4 -> menu.compactor() ? List.of(Component.translatable("gui.singulo.structure.degenerate_compactor", 5))
                    : List.of(Component.translatable("gui.singulo.reason.not_formed"));
            case 5 -> List.of(Component.translatable("gui.singulo.reason.off"));
            default -> List.of();
        };
    }

    // PowerCurve.percent in RC1. Rounding here is display-only.
    private static String percent(double n) {
        if (n <= 0) return "0%";
        if (n < .001) return "<0.1%";
        if (n < 1 && n > .999) return ">99.9%";
        return n == 1 ? "100%" : String.format(Locale.ROOT, "%.1f%%", n * 100);
    }

    private Component speed() {
        return Component.translatable("gui.singulo.curve.speed", percent(Float.intBitsToFloat(menu.value(21))));
    }

    private List<Component> details() {
        var lines = new ArrayList<Component>();
        int rated = menu.value(4), paid = menu.value(20), eta = menu.value(23);
        if (rated > 0) {
            lines.add(Component.translatable("gui.singulo.curve.rated", String.format(Locale.ROOT, "%,d FE", rated)));
            lines.add(Component.translatable("gui.singulo.curve.paid", String.format(Locale.ROOT, "%,d FE", paid)));
            lines.add(Component.translatable("gui.singulo.curve.supply", percent(Math.min(1, (double) paid / rated))));
            lines.add(speed());
        }
        if (eta > 0) lines.add(Component.translatable("gui.singulo.curve.eta", eta < 60
                ? Component.translatable("tooltip.singulo.seconds", eta)
                : Component.translatable("tooltip.singulo.min_sec", eta / 60, eta % 60)));
        return lines;
    }

    @Override protected void renderBg(GuiGraphics g, float tick, int mx, int my) {
        drawFrame(g, mx, my);
        int y = topPos + 22;
        Panel.gauge(g, skin, leftPos + 8, y, 8, 60, (double) menu.value(2) / Math.max(1, menu.value(3)), Panel.GLOW);
        tank(g, y);
        int count = menu.compactor() ? 5 : 4;
        for (int i = 0; i < count; i++) {
            var slot = menu.getSlot(i);
            Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
        }
        Panel.arrow(g, skin, leftPos + 100, topPos + 44,
                (menu.value(0) + (double) Float.intBitsToFloat(menu.value(22))) / Math.max(1, menu.value(1)));
    }

    private void tank(GuiGraphics g, int y) {
        int tx = leftPos + 40;
        if (menu.value(16) > 0) {
            double fraction = (double) menu.value(17) / TANK_MB;
            FluidGauge.draw(g, tx, y, 12, 60, fraction, menu.compactor() ? 0xBFEFFF : 0xE6F5FF, !menu.compactor());
            int filled = (int) Math.round(60 * Math.min(1, fraction));
            Panel.glass(g, tx, y + 60 - filled, 12, filled);
        } else Panel.well(g, skin, tx, y, 12, 60);
    }

    private int sizeWidth() { return 10 + font.width(String.valueOf(menu.value(9))); }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {
        drawLabels(g);
        if (menu.value(9) <= 0) return;
        int x = imageWidth - 8 - sizeWidth();
        Panel.structureIcon(g, x, inventoryLabelY, skin.dim());
        g.drawString(font, String.valueOf(menu.value(9)), x + 10, inventoryLabelY, skin.dim(), false);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float tick) {
        super.render(g, mx, my, tick);
        renderTooltip(g, mx, my);
        if (renderFrameTooltips(g, mx, my)) return;
        if (menu.value(9) > 0 && Panel.inside(mx, my, leftPos + imageWidth - 8 - sizeWidth(),
                topPos + inventoryLabelY - 1, sizeWidth(), 10)) {
            var title = Component.translatable(menu.compactor() ? "gui.singulo.structure.degenerate_compactor"
                    : "gui.singulo.structure.particle_accelerator", menu.value(9));
            if (menu.compactor()) {
                var count = Component.translatable("gui.singulo.lining.count", menu.value(15),
                        String.format(Locale.ROOT, "%.2f", menu.liningFactor()));
                Panel.tooltip(g, font, List.of(title, count), 230, mx, my);
            } else g.renderTooltip(font, title, mx, my);
        } else if (Panel.inside(mx, my, leftPos + 8, topPos + 22, 8, 60)) {
            var lines = new ArrayList<>(Panel.energyLines(menu.value(2), menu.value(3)));
            lines.addAll(details());
            Panel.tooltip(g, font, lines, 230, mx, my);
        } else if (Panel.inside(mx, my, leftPos + 40, topPos + 22, 12, 60)) {
            var name = Component.translatable(menu.value(16) == 0 ? "gui.singulo.empty_tank"
                    : menu.compactor() ? "fluid_type.singulo.liquid_nitrogen" : "fluid_type.singulo.hydrogen");
            g.renderTooltip(font, Component.translatable("gui.singulo.fluid", name, menu.value(17), TANK_MB), mx, my);
        }
    }
}
