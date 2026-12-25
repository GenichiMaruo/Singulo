package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.fabric.ProcessingMachineMenu;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;

/** Uses the standard Singulo frame, slots and progress arrow for the enabled controls. */
public final class ProcessingMachineScreen extends FramedScreen<ProcessingMachineMenu> {
    // Compressor layout in MachineLayout: arrow (72, 44), mode (+3, +22).
    private static final int MODE_X = 75, MODE_Y = 66, MODE_SIZE = 16;

    public ProcessingMachineScreen(ProcessingMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ProcessingMachineMenu.WIDTH, menu.screenHeight());
    }

    // MachineLayout(KILN): fluid in (40,22), inputs (60,44) and (78,44), output (128,44).
    private static final int BAR_Y = 22, BAR_HEIGHT = 60, ENERGY_X = 8, OXYGEN_X = 40, HELIUM_X = 122, TANK_WIDTH = 12;

    @Override protected boolean railUsed(int row) {
        return menu.hasVerticalGauges() && row == GuiFrame.RAIL_UPGRADE
                || menu.hasCapacityRail() && row == GuiFrame.RAIL_AUTOMATION;
    }

    @Override protected boolean railConnected(int row) { return railUsed(row); }

    private Slot railSlot(int row) {
        return row == GuiFrame.RAIL_AUTOMATION ? menu.capacitySlot() : menu.upgradeSlot();
    }

    private Item railItem(int row) {
        return row == GuiFrame.RAIL_AUTOMATION ? SinguloFabric.CAPACITY_UPGRADE_1 : SinguloFabric.OVERCLOCK_CHIP;
    }

    @Override protected void drawRail(GuiGraphics g, int row, int x, int y, boolean hover) {
        var slot = railSlot(row);
        int sx = leftPos + slot.x, sy = topPos + slot.y;
        Panel.slot(g, skin, sx, sy);
        if (!slot.hasItem()) {
            g.pose().pushPose();
            g.renderItem(railItem(row).getDefaultInstance(), sx, sy);
            g.pose().translate(0, 0, 225);
            g.fill(sx, sy, sx + 16, sy + 16, 0xA0000000 | (skin.fill() & 0xFFFFFF));
            g.pose().popPose();
        }
    }

    @Override protected Component railTooltip(int row) {
        return railSlot(row).hasItem() ? null : railItem(row).getDescription();
    }

    @Override protected Boolean powered() {
        return menu.supportsPowerSwitch() ? menu.powered() : null;
    }

    @Override protected void togglePower() {
        if (minecraft != null && minecraft.gameMode != null)
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, ProcessingMachineMenu.TOGGLE_POWER);
    }

    // RC1 MachineScreen.freePos: preserve the gap for the separate power button.
    private int freeX() { return GuiFrame.powerX(imageWidth) - 13; }

    @Override protected int headerRight() {
        return menu.showsFreeSwitch() ? freeX() - 4 : super.headerRight();
    }

    private boolean freeUnder(double x, double y) {
        return menu.showsFreeSwitch() && Panel.inside(x, y, leftPos + freeX(), topPos + GuiFrame.POWER_Y, 11, 11);
    }

    private void drawFreeSwitch(GuiGraphics g, int mouseX, int mouseY) {
        if (!menu.showsFreeSwitch()) return;
        boolean free = menu.makesFree();
        int x = leftPos + freeX(), y = topPos + GuiFrame.POWER_Y;
        int d = Panel.button(g, skin, x, y, 11, 11, free ? Panel.Press.ON
                : freeUnder(mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        Panel.boltIcon(g, x + 2, y + 2 + d, free ? skin.onAccent() : skin.text());
        if (!free) {
            for (int i = 0; i < 7; i++) {
                g.fill(x + 2 + i, y + 8 - i + d, x + 3 + i, y + 9 - i + d, 0xFFD85050);
            }
        }
    }

    @Override protected Panel.Status status() {
        if (!menu.hasVerticalGauges()) return null;
        return switch (menu.statusKey()) {
            case "gui.singulo.status.running" -> Panel.Status.RUN;
            case "gui.singulo.status.off" -> Panel.Status.OFF;
            case "gui.singulo.status.no_power" -> Panel.Status.NO_POWER;
            case "gui.singulo.status.output_full" -> Panel.Status.FULL;
            default -> Panel.Status.IDLE;
        };
    }

    @Override protected Component statusText() { return Component.translatable(menu.statusKey()); }

    @Override protected int statusColor() {
        if (!menu.hasVerticalGauges()) return super.statusColor();
        return switch (status()) {
            case RUN -> GuiSkin.OK;
            case IDLE, OFF -> GuiSkin.IDLE;
            default -> GuiSkin.WARN;
        };
    }

    @Override protected List<Component> statusTooltip() {
        if (!menu.hasVerticalGauges()) return List.of();
        return switch (status()) {
            case OFF -> List.of(Component.translatable("gui.singulo.reason.off"));
            case NO_POWER -> List.of(Component.translatable("gui.singulo.reason.no_power",
                    EnergyText.of(menu.value(ProcessingMachineMenu.POWER_USAGE)), EnergyText.of(menu.value(ProcessingMachineMenu.ENERGY))));
            default -> List.of();
        };
    }

    private int tankX() { return leftPos + (menu.isLaserCooler() ? 32 : menu.supportsMassMode() ? HELIUM_X : OXYGEN_X); }

    private void verticalGauges(GuiGraphics g, int energy) {
        int y = topPos + BAR_Y, x = tankX();
        Panel.gauge(g, skin, leftPos + ENERGY_X, y, 8, BAR_HEIGHT, (double) energy / menu.capacity(), Panel.GLOW);
        if (menu.isLaserCooler()) {
            tank(g, x, y, menu.value(ProcessingMachineMenu.NITROGEN_MB), 0xBFEFFF, false, 0xFF3F8FE6);
            tank(g, x + 16, y, menu.value(ProcessingMachineMenu.HELIUM_MB), 0xE6D2FF, false, 0xFFE8962E);
        } else {
            tank(g, x, y, menu.gasAmountMb(), menu.supportsMassMode() ? 0xF5F0C8 : 0xF5E1E1, true, 0xFF3F8FE6);
        }
    }

    private void tank(GuiGraphics g, int x, int y, int amount, int color, boolean gas, int outline) {
        g.renderOutline(x - 2, y - 2, TANK_WIDTH + 4, BAR_HEIGHT + 4, outline);
        if (amount > 0) {
            double fraction = (double) amount / menu.waterCapacityMb();
            FluidGauge.draw(g, x, y, TANK_WIDTH, BAR_HEIGHT, fraction, color, gas);
            int filled = (int) Math.round(BAR_HEIGHT * Math.min(1, fraction));
            Panel.glass(g, x, y + BAR_HEIGHT - filled, TANK_WIDTH, filled);
        } else {
            Panel.well(g, skin, x, y, TANK_WIDTH, BAR_HEIGHT);
        }
    }

    private boolean gaugeTooltip(GuiGraphics g, int mx, int my) {
        if (Panel.inside(mx, my, leftPos + ENERGY_X, topPos + BAR_Y, 8, BAR_HEIGHT)) {
            var lines = new ArrayList<>(Panel.energyLines(menu.value(ProcessingMachineMenu.ENERGY), menu.capacity()));
            int usage = menu.value(ProcessingMachineMenu.POWER_USAGE);
            if (usage > 0) lines.add(1, Component.translatable("gui.singulo.energy_rate", EnergyText.of(usage)));
            g.renderComponentTooltip(font, lines, mx, my);
            return true;
        }
        boolean helium = menu.isLaserCooler() && Panel.inside(mx, my, tankX() + 16, topPos + BAR_Y, TANK_WIDTH, BAR_HEIGHT);
        if (helium || Panel.inside(mx, my, tankX(), topPos + BAR_Y, TANK_WIDTH, BAR_HEIGHT)) {
            int amount = helium ? menu.value(ProcessingMachineMenu.HELIUM_MB) : menu.gasAmountMb();
            String fluid = helium ? "liquid_helium" : menu.isLaserCooler() ? "liquid_nitrogen"
                    : menu.supportsMassMode() ? "helium" : "oxygen";
            var name = Component.translatable(amount == 0 ? "gui.singulo.empty_tank" : "fluid_type.singulo." + fluid);
            g.renderTooltip(font, Component.translatable("gui.singulo.fluid", name, amount, menu.waterCapacityMb()), mx, my);
            return true;
        }
        return false;
    }

    private void drawCatalyst(GuiGraphics g) {
        Slot slot = menu.catalystSlot();
        int x = leftPos + slot.x, y = topPos + slot.y;
        g.renderOutline(x - 2, y - 2, 20, 20, Panel.AMBER);
        Panel.slot(g, skin, x, y);
        drawLoadedCatalyst(g, x, y, menu.value(ProcessingMachineMenu.LOADED_ITEM),
                menu.value(ProcessingMachineMenu.LOADED_FILL), !slot.hasItem());
    }

    private boolean catalystUnder(double x, double y, int height) {
        if (!menu.isLaserCooler() && !menu.hasAssemblyBoard()) return false;
        Slot slot = menu.catalystSlot();
        return Panel.inside(x, y, leftPos + slot.x, topPos + slot.y, 16, height);
    }

    private Component lifetime(int ticks) {
        if (ticks > 0 && ticks < 20) return Component.translatable("tooltip.singulo.ticks", ticks);
        int seconds = Math.max(0, ticks) / 20;
        if (seconds < 60) return Component.translatable("tooltip.singulo.seconds", seconds);
        return seconds % 60 == 0 ? Component.translatable("tooltip.singulo.minutes", seconds / 60)
                : Component.translatable("tooltip.singulo.min_sec", seconds / 60, seconds % 60);
    }

    private void catalystTooltip(GuiGraphics g, int x, int y) {
        var item = loadedCatalyst(menu.value(ProcessingMachineMenu.LOADED_ITEM));
        if (item.isEmpty()) {
            g.renderTooltip(font, Component.translatable("gui.singulo.slot.catalyst"), x, y);
            return;
        }
        if (menu.hasAssemblyBoard()) {
            var lines = loadedCatalystLines(menu.value(ProcessingMachineMenu.LOADED_ITEM),
                    menu.value(ProcessingMachineMenu.LOADED_FILL), !menu.catalystSlot().hasItem());
            if (lines != null) {
                lines.add(1, Component.translatable("gui.singulo.catalyst.remaining",
                        lifetime(menu.value(ProcessingMachineMenu.LOADED_USES))));
                g.renderComponentTooltip(font, lines, x, y);
            }
            return;
        }
        // The cooler consumes a whole catalyst. Do not promise reserve pooling.
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable("gui.singulo.catalyst.loaded", item.getHoverName(),
                Math.round(menu.value(ProcessingMachineMenu.LOADED_FILL) / 10F)));
        lines.add(Component.translatable("gui.singulo.catalyst.remaining", lifetime(menu.value(ProcessingMachineMenu.LOADED_USES))));
        if (!menu.catalystSlot().hasItem()) lines.add(Component.translatable("gui.singulo.catalyst.eject_hint")
                .withStyle(st -> st.withColor(0xFF8A949E)));
        g.renderComponentTooltip(font, lines, x, y);
    }

    @Override public void render(GuiGraphics graphics, int x, int y, float tick) {
        super.render(graphics, x, y, tick);
        renderTooltip(graphics, x, y);
        if (hoveredSlot == null || !hoveredSlot.hasItem()) {
            if (menu.hasVerticalGauges() && gaugeTooltip(graphics, x, y)) return;
            if (catalystUnder(x, y, 22)) {
                catalystTooltip(graphics, x, y);
            } else if (freeUnder(x, y)) {
                graphics.renderTooltip(font, Component.translatable(menu.makesFree()
                        ? "gui.singulo.make_free.on" : "gui.singulo.make_free.off"), x, y);
            } else if (modeUnder(x, y)) {
                var lines = new ArrayList<Component>();
                lines.add(menu.modeLabel());
                int target = menu.value(ProcessingMachineMenu.MASS_TARGET);
                if (target > 0) {
                    lines.add(Component.translatable("gui.singulo.mass_buffer",
                            EnergyText.of(menu.value(ProcessingMachineMenu.MASS) / 100.0), EnergyText.of(target / 100.0)));
                }
                lines.add(Component.translatable("gui.singulo.mode.hint").withStyle(s -> s.withColor(0xFF8A949E)));
                graphics.renderComponentTooltip(font, lines, x, y);
            } else if (!renderFrameTooltips(graphics, x, y)) renderStatTooltips(graphics, x, y);
        }
    }

    private boolean modeUnder(double x, double y) {
        return menu.supportsMassMode() && Panel.inside(x, y, leftPos + MODE_X, topPos + MODE_Y, MODE_SIZE, MODE_SIZE);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (catalystUnder(x, y, 16) && !menu.catalystSlot().hasItem() && menu.getCarried().isEmpty()
                && menu.value(ProcessingMachineMenu.LOADED_ITEM) >= 0 && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, ProcessingMachineMenu.EJECT_CATALYST);
            return true;
        }
        if (freeUnder(x, y) && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, ProcessingMachineMenu.TOGGLE_MAKE_FREE);
            return true;
        }
        if (modeUnder(x, y) && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, ProcessingMachineMenu.CYCLE_MASS);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override protected void renderBg(GuiGraphics g, float tick, int x, int y) {
        clearStats();
        drawFrame(g, x, y);
        drawFreeSwitch(g, x, y);
        int energy = menu.value(ProcessingMachineMenu.ENERGY);
        if (menu.hasOxygenInput() || menu.isLaserCooler()) {
            verticalGauges(g, energy);
            for (int i = 0; i <= menu.outputSlot(); i++) {
                var slot = menu.getSlot(i);
                Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
            }
            if (menu.isLaserCooler()) drawCatalyst(g);
            Panel.arrow(g, skin, leftPos + (menu.isLaserCooler() ? 108 : 100), topPos + 44,
                    (double) menu.value(ProcessingMachineMenu.PROGRESS) / Math.max(1, menu.value(ProcessingMachineMenu.DURATION)));
            return;
        }
        if (menu.supportsMassMode()) {
            verticalGauges(g, energy);
        } else {
            var amount = EnergyText.of(energy) + " / " + EnergyText.of(menu.capacity()) + " FE";
            g.drawString(font, amount, leftPos + 8, topPos + 23, skin.text(), false);
            g.drawString(font, Component.translatable(menu.statusKey()), leftPos + 8, topPos + 36, skin.text(), false);
            var upgrade = menu.upgradeSlot();
            Panel.slot(g, skin, leftPos + upgrade.x, topPos + upgrade.y);
        }
        if (menu.hasAssemblyBoard()) {
            for (int i = menu.assemblyCatalystSlot() - 1; i <= menu.assemblySpentSlot(); i++) {
                var slot = menu.getSlot(i);
                if (slot == menu.catalystSlot()) drawCatalyst(g);
                else Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
            }
        }
        int tankY = GuiFrame.contentBottom(imageHeight) - font.lineHeight;
        if (menu.isElectrolyzer()) {
            var water = Component.translatable("gui.singulo.generator_slots.water",
                    menu.value(ProcessingMachineMenu.WATER_MB), menu.waterCapacityMb());
            g.drawString(font, water, leftPos + 8, topPos + 49, skin.text(), false);
            tankLine(g, "hydrogen", menu.value(ProcessingMachineMenu.HYDROGEN_MB), 63);
            tankLine(g, "oxygen", menu.value(ProcessingMachineMenu.OXYGEN_MB), tankY);
            float progress = (float) menu.value(ProcessingMachineMenu.PROGRESS) / Math.max(1, menu.value(ProcessingMachineMenu.DURATION));
            Panel.arrow(g, skin, leftPos + 138, topPos + 47, progress);
            return;
        }
        if (menu.isCoolingTower()) tankLine(g, "liquid_nitrogen", menu.value(ProcessingMachineMenu.HYDROGEN_MB), tankY);
        if (menu.isCatalyticReactor()) tankLine(g, "liquid_nitrogen", menu.value(ProcessingMachineMenu.HYDROGEN_MB), 45);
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
            SharedGuiText.fit(g, font, Component.translatable("gui.singulo.generator_slots.water", water, capacity),
                    leftPos + 8, topPos + tankY, imageWidth - 16, skin.text());
        }
        Panel.arrow(g, skin, leftPos + Panel.arrowBetween(inputX, menu.getSlot(output).x), rowY, fraction);
        if (menu.supportsMassMode()) {
            int bx = leftPos + MODE_X, by = topPos + MODE_Y;
            Panel.button(g, skin, bx - 1, by - 1, MODE_SIZE + 2, MODE_SIZE + 2,
                    modeUnder(x, y) ? Panel.Press.HOVER : Panel.Press.NORMAL);
            g.renderItem(menu.modeIcon(), bx, by);
            int target = menu.value(ProcessingMachineMenu.MASS_TARGET);
            if (target > 0) {
                int barX = bx + 20, width = leftPos + menu.getSlot(output).x + 16 - barX;
                int filled = (int) Math.round(width * Math.min(1, (double) menu.value(ProcessingMachineMenu.MASS) / target));
                Panel.well(g, skin, barX, by + 5, width, 6);
                g.fill(barX, by + 5, barX + filled, by + 11, Panel.GLOW);
                Panel.glass(g, barX, by + 5, filled, 6);
            }
        }
    }

    private void tankLine(GuiGraphics g, String fluid, int amount, int y) {
        var label = Component.translatable("fluid_type.singulo." + fluid)
                .append(Component.literal(": " + amount + " / " + menu.waterCapacityMb() + " mB"));
        SharedGuiText.fit(g, font, label, leftPos + 8, topPos + y, imageWidth - 16, skin.text());
    }
}
