package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorBlockEntity;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorMenu;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 熱電発電機の画面: 蓄電のゲージと、高温側・低温側の温度、出力、冷媒（アイコンと値。説明は重ねると出る）。 */
public class ThermoelectricGeneratorScreen extends FramedScreen<ThermoelectricGeneratorMenu> {
    private static final int BAR_H = 52;
    private static final int STAT_X = 22;

    public ThermoelectricGeneratorScreen(ThermoelectricGeneratorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 78);
    }

    @Override
    protected boolean hasInventory() {
        return false;
    }

    /** 蓄電のゲージ（縁を含めて上下中央）。 */
    private int barY() {
        return centeredY(BAR_H + 2) + 1;
    }

    private int value(int index) {
        return menu.value(index);
    }

    private boolean noSource() {
        return value(ThermoelectricGeneratorBlockEntity.D_HOT) <= 0 || value(ThermoelectricGeneratorBlockEntity.D_COLD) <= 0;
    }

    private boolean melting() {
        return value(ThermoelectricGeneratorBlockEntity.D_MELTING) == 1;
    }

    private boolean kilnRisk() {
        return value(ThermoelectricGeneratorBlockEntity.D_KILN_RISK) == 1;
    }

    private List<Component> coldTooltip(int hot, int cold) {
        if (noSource()) {
            return List.of(Component.translatable("gui.singulo.thermo.none"));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("gui.singulo.thermo.cold", cold));
        lines.add(Component.translatable("gui.singulo.thermo.delta", Math.max(0, hot - cold)));
        lines.addAll(ThermoelectricGeneratorBlockEntity.coldDetails(
                value(ThermoelectricGeneratorBlockEntity.D_REGULATED) == 1,
                value(ThermoelectricGeneratorBlockEntity.D_TOLERANCE),
                value(ThermoelectricGeneratorBlockEntity.D_MELT_SECONDS), kilnRisk()));
        return lines;
    }

    @Override
    protected Panel.Status status() {
        if (noSource() || melting() || kilnRisk()) {
            return Panel.Status.WARN;
        }
        return menu.rate() > 0 ? Panel.Status.RUN : Panel.Status.IDLE;
    }

    @Override
    protected int statusColor() {
        return switch (status()) {
            case RUN -> GuiSkin.OK;
            case WARN -> GuiSkin.WARN;
            default -> GuiSkin.IDLE;
        };
    }

    @Override
    protected Component statusText() {
        if (kilnRisk()) {
            return Component.translatable("gui.singulo.thermo.kiln_tip");
        }
        if (noSource()) {
            return Component.translatable("gui.singulo.thermo.none");
        }
        if (melting()) {
            return Component.translatable("gui.singulo.thermo.melting", value(ThermoelectricGeneratorBlockEntity.D_TOLERANCE));
        }
        return Component.translatable(status() == Panel.Status.RUN ? "gui.singulo.status.running" : "gui.singulo.status.idle");
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (renderFrameTooltips(g, mouseX, mouseY) || renderStatTooltips(g, mouseX, mouseY)) {
            return;
        }
        if (Panel.inside(mouseX, mouseY, leftPos + 8, topPos + barY(), 8, BAR_H)) {
            g.setComponentTooltipForNextFrame(font, Panel.energyLines(value(ThermoelectricGeneratorBlockEntity.D_ENERGY),
                    value(ThermoelectricGeneratorBlockEntity.D_CAPACITY)), mouseX, mouseY);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        clearStats();
        drawFrame(g, mouseX, mouseY);
        int capacity = Math.max(1, value(ThermoelectricGeneratorBlockEntity.D_CAPACITY));
        Panel.gauge(g, skin, leftPos + 8, topPos + barY(), 8, BAR_H, (double) value(ThermoelectricGeneratorBlockEntity.D_ENERGY) / capacity,
                Panel.GLOW);
        int hot = value(ThermoelectricGeneratorBlockEntity.D_HOT);
        int cold = value(ThermoelectricGeneratorBlockEntity.D_COLD);
        int coolant = value(ThermoelectricGeneratorBlockEntity.D_FLUID);
        boolean layout = coolant < 0 && (noSource() || kilnRisk() || value(ThermoelectricGeneratorBlockEntity.D_REGULATED) == 1);
        int y = statsTop(coolant >= 0 || layout ? 4 : 3);
        stat(g, STAT_X, y, Panel.Icon.FLAME, hot <= 0 ? GuiSkin.WARN : 0xFFE07040, hot <= 0 ? "-" : hot + "K", skin.text(),
                List.of(hot <= 0 ? Component.translatable("gui.singulo.thermo.none") : Component.translatable("gui.singulo.thermo.hot", hot)));
        stat(g, STAT_X, y + 11, Panel.Icon.SNOW, cold <= 0 ? GuiSkin.WARN : 0xFF5AA9E6, cold <= 0 ? "-" : cold + "K", skin.text(),
                coldTooltip(hot, cold));
        double rate = menu.rate();
        stat(g, STAT_X, y + 22, Panel.Icon.BOLT, Panel.GLOW, EnergyText.shortForm(rate) + " FE/t", skin.text(),
                List.of(Component.translatable("gui.singulo.energy_rate", EnergyText.of(rate))));
        if (coolant >= 0) {
            stat(g, STAT_X, y + 33, Panel.Icon.DROP, 0xFF5AA9E6, coolant + " mB", skin.text(),
                    List.of(Component.translatable("gui.singulo.thermo.coolant", coolant)));
        } else if (layout) {
            drawLayout(g, y + 33);
        }
    }

    /** 上から見た初期配線。銅導線を1マス挟んで焼成炉の熱を避ける。 */
    private void drawLayout(GuiGraphicsExtractor g, int labelY) {
        int x = leftPos + 130;
        int y = topPos + centeredY(52);
        int color = kilnRisk() ? GuiSkin.WARN : GuiSkin.OK;
        g.fill(x - 4, y + 7, x + 20, y + 9, skin.dim());
        g.fill(x + 7, y + 14, x + 9, y + 38, color);
        g.item(new ItemStack(Items.CAMPFIRE), x - 20, y);
        g.item(new ItemStack(SinguloBlocks.THERMOELECTRIC_GENERATOR.get()), x, y);
        g.item(new ItemStack(Items.WATER_BUCKET), x + 20, y);
        g.outline(x - 1, y + 17, 18, 18, color);
        g.item(new ItemStack(SinguloBlocks.COPPER_WIRE.get()), x, y + 18);
        g.item(new ItemStack(SinguloBlocks.MACHINES.get(MachineType.KILN).get()), x, y + 36);
        Component layout = Component.translatable("gui.singulo.thermo.layout_tip");
        Component warning = Component.translatable("gui.singulo.thermo.kiln_tip");
        List<Component> tip = kilnRisk() ? List.of(warning, layout) : List.of(layout, warning);
        String label = Component.translatable(kilnRisk() ? "gui.singulo.thermo.kiln_risk" : "gui.singulo.thermo.layout").getString();
        stat(g, STAT_X, labelY, Panel.Icon.INFO, color, label, kilnRisk() ? color : skin.text(), tip);
        area(110, centeredY(52), 56, 52, tip);
    }
}
