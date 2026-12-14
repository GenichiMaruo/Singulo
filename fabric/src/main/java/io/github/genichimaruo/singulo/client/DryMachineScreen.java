package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.fabric.DryMachineMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Uses the standard Singulo frame, slots and progress arrow for the enabled dry controls. */
public final class DryMachineScreen extends FramedScreen<DryMachineMenu> {
    public DryMachineScreen(DryMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, DryMachineMenu.WIDTH, DryMachineMenu.HEIGHT);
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
        int energy = menu.value(DryMachineMenu.ENERGY);
        var amount = EnergyText.of(energy) + " / " + EnergyText.of(DryMachineMenu.CAPACITY) + " FE";
        g.drawString(font, amount, leftPos + 8, topPos + 23, skin.text(), false);
        g.drawString(font, Component.translatable(menu.statusKey()), leftPos + 8, topPos + 36, skin.text(), false);
        int output = menu.outputSlot();
        for (int i = 0; i <= output; i++) {
            var slot = menu.getSlot(i);
            Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
        }
        float fraction = (float) menu.value(DryMachineMenu.PROGRESS) / Math.max(1, menu.value(DryMachineMenu.DURATION));
        Panel.arrow(g, skin, leftPos + Panel.arrowBetween(menu.getSlot(output - 1).x, menu.getSlot(output).x),
                topPos + menu.getSlot(output - 1).y, fraction);
    }
}
