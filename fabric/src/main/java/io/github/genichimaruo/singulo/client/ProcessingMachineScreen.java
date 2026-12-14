package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.fabric.ProcessingMachineMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Uses the standard Singulo frame, slots and progress arrow for the enabled controls. */
public final class ProcessingMachineScreen extends FramedScreen<ProcessingMachineMenu> {
    public ProcessingMachineScreen(ProcessingMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ProcessingMachineMenu.WIDTH, ProcessingMachineMenu.HEIGHT);
    }

    @Override public void render(GuiGraphics graphics, int x, int y, float tick) {
        super.render(graphics, x, y, tick);
        renderTooltip(graphics, x, y);
        if (hoveredSlot == null || !hoveredSlot.hasItem()) {
            if (!renderFrameTooltips(graphics, x, y)) renderStatTooltips(graphics, x, y);
        }
    }

    @Override protected void renderBg(GuiGraphics g, float tick, int x, int y) {
        clearStats();
        drawFrame(g, x, y);
        int energy = menu.value(ProcessingMachineMenu.ENERGY);
        var amount = EnergyText.of(energy) + " / " + EnergyText.of(ProcessingMachineMenu.CAPACITY) + " FE";
        g.drawString(font, amount, leftPos + 8, topPos + 23, skin.text(), false);
        g.drawString(font, Component.translatable(menu.statusKey()), leftPos + 8, topPos + 36, skin.text(), false);
        int output = menu.outputSlot();
        for (int i = 0; i <= output; i++) {
            var slot = menu.getSlot(i);
            Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
        }
        float fraction = (float) menu.value(ProcessingMachineMenu.PROGRESS) / Math.max(1, menu.value(ProcessingMachineMenu.DURATION));
        int inputX = output == 0 ? 61 : menu.getSlot(output - 1).x;
        int rowY = topPos + menu.getSlot(output).y;
        if (menu.hasWaterTank()) {
            int water = menu.value(ProcessingMachineMenu.WATER_MB);
            int capacity = menu.waterCapacityMb();
            Panel.gauge(g, skin, leftPos + inputX, rowY, 16, 16, (double) water / capacity, 0xFF39A0EE);
            g.drawString(font, Component.translatable("gui.singulo.generator_slots.water", water, capacity),
                    leftPos + 8, topPos + 80, skin.text(), false);
        }
        Panel.arrow(g, skin, leftPos + Panel.arrowBetween(inputX, menu.getSlot(output).x), rowY, fraction);
    }
}
