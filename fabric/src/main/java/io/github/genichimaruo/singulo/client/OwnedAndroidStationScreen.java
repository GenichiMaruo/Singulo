package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.OwnedAndroidStation;
import io.github.genichimaruo.singulo.android.OwnedAndroidStationMenu;
import io.github.genichimaruo.singulo.energy.EnergyText;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Framed original station layout for the implemented inputs and progress. Never registered on its own. */
public final class OwnedAndroidStationScreen extends FramedScreen<OwnedAndroidStationMenu> {
    public OwnedAndroidStationScreen(OwnedAndroidStationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, OwnedAndroidStationMenu.WIDTH, OwnedAndroidStationMenu.HEIGHT);
    }

    @Override protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
        clearStats();
        drawFrame(graphics, mouseX, mouseY);
        int x = leftPos + 54, y = topPos + 24, width = 172;
        Panel.well(graphics, skin, x, y, width, 14);
        int fill = (int) Math.round(width * Math.clamp((double) menu.energy() / OwnedAndroidStation.CAPACITY, 0, 1));
        if (fill > 0) graphics.fill(x + 1, y + 1, x + fill, y + 13, Panel.GLOW);
        graphics.drawString(font, EnergyText.of(menu.energy()) + " / " + EnergyText.of(OwnedAndroidStation.CAPACITY) + " FE",
                x, y + 18, skin.text(), false);
        for (int i = 0; i < OwnedAndroidStationMenu.INPUTS; i++) {
            var slot = menu.getSlot(i);
            Panel.slot(graphics, skin, leftPos + slot.x, topPos + slot.y);
        }
        Component status = switch (menu.status()) {
            case 2 -> Component.translatable("gui.singulo.android_station.status.2", EnergyText.of(OwnedAndroidStation.PRINT_FE));
            case 7 -> Component.translatable("gui.singulo.android_station.status.waiting", (menu.delay() + 19) / 20);
            case 13 -> Component.translatable("gui.singulo.android_station.status.13",
                    Component.translatable("item.singulo." + io.github.genichimaruo.singulo.android.AndroidUpgrades
                            .kitFor(io.github.genichimaruo.singulo.android.AndroidUpgrades.of(menu.getSlot(0).getItem()).tier())));
            default -> Component.translatable("gui.singulo.android_station.status." + menu.status());
        };
        graphics.drawWordWrap(font, status, x, y + 36, width, skin.text());
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
