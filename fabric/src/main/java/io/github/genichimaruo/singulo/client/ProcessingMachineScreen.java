package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.fabric.ProcessingMachineMenu;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Uses the standard Singulo frame, slots and progress arrow for the enabled controls. */
public final class ProcessingMachineScreen extends FramedScreen<ProcessingMachineMenu> {
    public ProcessingMachineScreen(ProcessingMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ProcessingMachineMenu.WIDTH, menu.screenHeight());
    }

    @Override public void render(GuiGraphics graphics, int x, int y, float tick) {
        super.render(graphics, x, y, tick);
        renderTooltip(graphics, x, y);
        if (hoveredSlot == null || !hoveredSlot.hasItem()) {
            if (modeUnder(x, y)) {
                graphics.renderTooltip(font, Component.translatable("gui.singulo.mode.hint"), x, y);
            } else if (!renderFrameTooltips(graphics, x, y)) renderStatTooltips(graphics, x, y);
        }
    }

    private boolean modeUnder(double x, double y) {
        return menu.supportsMassMode() && Panel.inside(x, y, leftPos + 8, topPos + 75, 160, 15);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && modeUnder(x, y) && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, ProcessingMachineMenu.CYCLE_MASS);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override protected void renderBg(GuiGraphics g, float tick, int x, int y) {
        clearStats();
        drawFrame(g, x, y);
        int energy = menu.value(ProcessingMachineMenu.ENERGY);
        var amount = EnergyText.of(energy) + " / " + EnergyText.of(menu.capacity()) + " FE";
        g.drawString(font, amount, leftPos + 8, topPos + 23, skin.text(), false);
        g.drawString(font, Component.translatable(menu.statusKey()), leftPos + 8, topPos + 36, skin.text(), false);
        var upgrade = menu.upgradeSlot();
        Panel.slot(g, skin, leftPos + upgrade.x, topPos + upgrade.y);
        if (menu.hasAssemblyBoard()) {
            for (int i = menu.assemblyCatalystSlot() - 1; i <= menu.assemblySpentSlot(); i++) {
                var slot = menu.getSlot(i);
                Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
            }
        }
        if (menu.isElectrolyzer()) {
            var water = Component.translatable("gui.singulo.generator_slots.water",
                    menu.value(ProcessingMachineMenu.WATER_MB), menu.waterCapacityMb());
            g.drawString(font, water, leftPos + 8, topPos + 49, skin.text(), false);
            tankLine(g, "hydrogen", menu.value(ProcessingMachineMenu.HYDROGEN_MB), 63);
            tankLine(g, "oxygen", menu.value(ProcessingMachineMenu.OXYGEN_MB), 77);
            float progress = (float) menu.value(ProcessingMachineMenu.PROGRESS) / Math.max(1, menu.value(ProcessingMachineMenu.DURATION));
            Panel.arrow(g, skin, leftPos + 138, topPos + 47, progress);
            return;
        }
        if (menu.isCoolingTower()) tankLine(g, "liquid_nitrogen", menu.value(ProcessingMachineMenu.HYDROGEN_MB), 79);
        if (menu.isCatalyticReactor()) tankLine(g, "liquid_nitrogen", menu.value(ProcessingMachineMenu.HYDROGEN_MB), 45);
        if (menu.hasOxygenInput()) tankLine(g, "oxygen", menu.value(ProcessingMachineMenu.WATER_MB), 79);
        int output = menu.outputSlot();
        for (int i = 0; i < output + menu.outputCount(); i++) {
            var slot = menu.getSlot(i);
            Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
        }
        float fraction = (float) menu.value(ProcessingMachineMenu.PROGRESS) / Math.max(1, menu.value(ProcessingMachineMenu.DURATION));
        int inputX = menu.hasAssemblyBoard() ? 85 : output == 0 ? 61 : menu.getSlot(output - 1).x;
        int rowY = topPos + menu.getSlot(output).y;
        if (menu.hasWaterTank()) {
            int water = menu.value(ProcessingMachineMenu.WATER_MB);
            int capacity = menu.waterCapacityMb();
            if (!menu.isCatalyticReactor()) Panel.gauge(g, skin, leftPos + inputX, rowY, 16, 16, (double) water / capacity, 0xFF39A0EE);
            g.drawString(font, Component.translatable("gui.singulo.generator_slots.water", water, capacity),
                    leftPos + 8, topPos + 80, skin.text(), false);
        }
        if (menu.supportsMassMode()) {
            int target = menu.value(ProcessingMachineMenu.MASS_TARGET);
            if (target > 0) {
                g.drawString(font, Component.translatable("gui.singulo.mass_buffer",
                        String.format(Locale.ROOT, "%.2f", menu.value(ProcessingMachineMenu.MASS) / 100.0),
                        String.format(Locale.ROOT, "%.2f", target / 100.0)), leftPos + 89, topPos + 36, skin.text(), false);
            }
            Panel.button(g, skin, leftPos + 8, topPos + 75, 160, 15,
                    modeUnder(x, y) ? Panel.Press.HOVER : Panel.Press.NORMAL);
            g.drawCenteredString(font, menu.modeLabel(), leftPos + 88, topPos + 79, skin.text());
        }
        Panel.arrow(g, skin, leftPos + Panel.arrowBetween(inputX, menu.getSlot(output).x), rowY, fraction);
    }
    private void tankLine(GuiGraphics g, String fluid, int amount, int y) {
        var label = Component.translatable("fluid_type.singulo." + fluid)
                .append(Component.literal(": " + amount + " / " + menu.waterCapacityMb() + " mB"));
        g.drawString(font, label, leftPos + 8, topPos + y, skin.text(), false);
    }
}
