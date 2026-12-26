package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.FieldMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Mining subset, using the original procedure controls. */
public final class FieldScreen extends FramedScreen<FieldMenu> {
    private Component workerLabel;
    private Button choose, start, cancel;
    public FieldScreen(FieldMenu menu, Inventory inv, Component name) {
        super(menu, inv, name, menu.width(), menu.height());
    }

    private Button button(int x, int y, int w, String label, int action) {
        var text = label.startsWith("gui.") ? Component.translatable(label) : Component.literal(label);
        return addRenderableWidget(Button.builder(text, b -> {
            if (minecraft.gameMode != null && minecraft.player != null && minecraft.player.containerMenu == menu
                    && (action != 5 || menu.canStart()))
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
        }).bounds(leftPos + x, topPos + y, w, 18).build());
    }

    @Override protected void init() {
        super.init();
        if (menu.kind != FieldMenu.Kind.CONSOLE) return;
        button(190, 45, 50, "gui.singulo.recipe_encoder.encode", 0);
        button(90, 96, 16, "-", 2);
        button(128, 96, 16, "+", 3);
        workerLabel = null;
        choose = button(8, 96, 80, "—", 4);
        start = button(148, 96, 42, "gui.singulo.work_console.start", 5);
        cancel = button(192, 96, 49, "gui.singulo.work_console.cancel", 1);
        containerTick();
    }

    @Override protected void containerTick() {
        if (menu.kind != FieldMenu.Kind.CONSOLE || choose == null) return;
        var entity = menu.chosenId() == 0 ? null : minecraft.level.getEntity(menu.chosenId());
        var name = entity == null ? Component.translatable("gui.singulo.recipe_encoder.kind.mine")
                : Component.literal("#" + entity.getId() + " ").append(entity.getDisplayName());
        if (!name.equals(workerLabel)) {
            workerLabel = name;
            boolean clipped = font.width(name) > 74;
            choose.setMessage(clipped ? Component.literal(font.plainSubstrByWidth(name.getString(), 74 - font.width("…")) + "…") : name);
            choose.setTooltip(clipped ? net.minecraft.client.gui.components.Tooltip.create(name) : null);
        }
        choose.active = !menu.active();
        start.active = entity != null && menu.canStart();
        cancel.active = menu.active();
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        drawFrame(g, mouseX, mouseY);
        for (int i = 0; i < menu.slots.size() - 36; i++) {
            var slot = menu.getSlot(i);
            // The rack's location column is reserved for other procedures.
            if (menu.kind == FieldMenu.Kind.RACK && i % 9 == 0 && !slot.hasItem()) continue;
            Panel.slot(g, skin, x + slot.x, y + slot.y);
        }
        if (menu.kind == FieldMenu.Kind.CONSOLE) {
            g.drawString(font, Component.translatable("item.singulo.work_location_card"), x + 10, y + 28, skin.text(), false);
            g.drawString(font, Component.translatable("item.singulo.procedure_card"), x + 10, y + 50, skin.text(), false);
            Panel.arrow(g, skin, x + 143, y + 46, menu.getSlot(3).hasItem() ? 1 : 0);
            g.drawString(font, Component.translatable("block.minecraft.cobblestone"), x + 10, y + 72, skin.text(), false);
            if (menu.getSlot(4).hasItem()) g.fill(x + 123, y + 85, x + 141, y + 87, Panel.GLOW);
            var amount = Integer.toString(menu.amount());
            g.drawString(font, amount, x + 117 - font.width(amount) / 2, y + 101, skin.text(), false);
        } else if (menu.kind == FieldMenu.Kind.GEAR) {
            g.drawString(font, Component.translatable("item.singulo.android_mining_upgrade"), x + 10, y + 27, skin.text(), false);
        }
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        renderFrameTooltips(g, mx, my);
    }
}
