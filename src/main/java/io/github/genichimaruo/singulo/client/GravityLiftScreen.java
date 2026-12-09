package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity;
import io.github.genichimaruo.singulo.gravity.GravityLiftMenu;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 重力リフトの画面（0.26.0）: 左に蓄電のゲージ、まん中に道の長さと運んでいる数、右に流れの向き・斜め・道の高さ・運ぶ速さ・
 * 光の見た目のボタン（押すたびに光の筒 → 環の列 → 六角の導管）。
 * 高さは −／＋ で1ブロック、Shift を押しながらで4ブロックずつ。速さは5段階。灰色のボタンは押しても何もしない（重ねると理由が出る）。
 * 説明は重ねると出る。
 */
public class GravityLiftScreen extends FramedScreen<GravityLiftMenu> {
    private static final int BAR_H = 66;
    private static final int ROWS = 5;
    private static final int STAT_X = 22;
    private static final int BUTTON_X = 100, BUTTON_W = 68, BUTTON_H = 14, SMALL = 14;

    public GravityLiftScreen(GravityLiftMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 110);
    }

    @Override
    protected boolean hasInventory() {
        return false;
    }

    private int v(int index) {
        return menu.value(index);
    }

    private int barY() {
        return centeredY(BAR_H + 2) + 1;
    }

    /** ボタンの行の上端。 */
    private int rowY(int row) {
        return centeredY(ROWS * BUTTON_H + (ROWS - 1) * 3) + row * (BUTTON_H + 3);
    }

    private boolean canLower() {
        return v(GravityLiftBlockEntity.D_LIMIT) > 1;
    }

    private boolean canRaise() {
        return v(GravityLiftBlockEntity.D_LIMIT) < GravityLiftBlockEntity.MAX_LENGTH;
    }

    private boolean canSlow() {
        return v(GravityLiftBlockEntity.D_SPEED) > 0;
    }

    private boolean canSpeed() {
        return v(GravityLiftBlockEntity.D_SPEED) < GravityLiftBlockEntity.SPEEDS.length - 1;
    }

    @Override
    protected Panel.Status status() {
        if (menu.flag(GravityLiftBlockEntity.F_POWERED)) return Panel.Status.OFF;
        if (!menu.flag(GravityLiftBlockEntity.F_LIT)) {
            return Panel.Status.WARN;
        }
        return v(GravityLiftBlockEntity.D_CARRIED) > 0 ? Panel.Status.RUN : Panel.Status.IDLE;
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
        if (menu.flag(GravityLiftBlockEntity.F_POWERED)) return Component.translatable("gui.singulo.status.off");
        if (v(GravityLiftBlockEntity.D_LENGTH) == 0) return Component.translatable("gui.singulo.gravity_lift.blocked");
        if (!menu.flag(GravityLiftBlockEntity.F_LIT)) return Component.translatable("gui.singulo.status.no_power");
        return Component.translatable(status() == Panel.Status.RUN ? "gui.singulo.status.running" : "gui.singulo.status.idle");
    }

    private Panel.Press press(int x, int y, int w, int mouseX, int mouseY, boolean on, boolean enabled) {
        if (!enabled) return Panel.Press.DISABLED;
        if (on) return Panel.Press.ON;
        return Panel.inside(mouseX, mouseY, leftPos + x, topPos + y, w, BUTTON_H) ? Panel.Press.HOVER : Panel.Press.NORMAL;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        clearStats();
        drawFrame(g, mouseX, mouseY);
        int energy = v(GravityLiftBlockEntity.D_ENERGY), capacity = Math.max(1, v(GravityLiftBlockEntity.D_CAPACITY));
        Panel.gauge(g, skin, leftPos + 8, topPos + barY(), 8, BAR_H, (double) energy / capacity, Panel.GLOW);

        int length = v(GravityLiftBlockEntity.D_LENGTH), limit = v(GravityLiftBlockEntity.D_LIMIT);
        int y = statsTop(2);
        stat(g, STAT_X, y, Panel.Icon.RANGE, length == 0 ? GuiSkin.WARN : Panel.GLOW, length + " / " + limit, skin.text(),
                List.of(Component.translatable("gui.singulo.gravity_lift.length", length, limit)));
        stat(g, STAT_X, y + 11, Panel.Icon.PERSON, Panel.GLOW, String.valueOf(v(GravityLiftBlockEntity.D_CARRIED)), skin.text(),
                List.of(Component.translatable("gui.singulo.gravity_lift.carried", v(GravityLiftBlockEntity.D_CARRIED))));

        boolean reverse = menu.flag(GravityLiftBlockEntity.F_REVERSE);
        Panel.labelButton(g, font, skin, leftPos + BUTTON_X, topPos + rowY(0), BUTTON_W, BUTTON_H,
                Component.translatable(reverse ? "gui.singulo.gravity_lift.flow.toward" : "gui.singulo.gravity_lift.flow.away"),
                press(BUTTON_X, rowY(0), BUTTON_W, mouseX, mouseY, false, true));
        boolean sideways = menu.flag(GravityLiftBlockEntity.F_SIDEWAYS);
        Panel.labelButton(g, font, skin, leftPos + BUTTON_X, topPos + rowY(1), BUTTON_W, BUTTON_H,
                Component.translatable("gui.singulo.gravity_lift.angle"),
                press(BUTTON_X, rowY(1), BUTTON_W, mouseX, mouseY, sideways && menu.flag(GravityLiftBlockEntity.F_ANGLED), sideways));
        stepper(g, rowY(2), mouseX, mouseY, canLower(), canRaise(), Component.translatable("gui.singulo.gravity_lift.height", limit));
        stepper(g, rowY(3), mouseX, mouseY, canSlow(), canSpeed(),
                Component.translatable("gui.singulo.gravity_lift.speed", v(GravityLiftBlockEntity.D_SPEED) + 1));
        Panel.labelButton(g, font, skin, leftPos + BUTTON_X, topPos + rowY(4), BUTTON_W, BUTTON_H, styleName(),
                press(BUTTON_X, rowY(4), BUTTON_W, mouseX, mouseY, false, true));
    }

    private Component styleName() {
        int style = Math.clamp(v(GravityLiftBlockEntity.D_STYLE), 0, GravityLiftBlockEntity.STYLES - 1);
        return Component.translatable("gui.singulo.gravity_lift.style." + style);
    }

    /** −・値・＋ の行。 */
    private void stepper(GuiGraphicsExtractor g, int y, int mouseX, int mouseY, boolean down, boolean up, Component value) {
        Panel.labelButton(g, font, skin, leftPos + BUTTON_X, topPos + y, SMALL, BUTTON_H, Component.literal("-"),
                press(BUTTON_X, y, SMALL, mouseX, mouseY, false, down));
        Panel.labelButton(g, font, skin, leftPos + BUTTON_X + BUTTON_W - SMALL, topPos + y, SMALL, BUTTON_H, Component.literal("+"),
                press(BUTTON_X + BUTTON_W - SMALL, y, SMALL, mouseX, mouseY, false, up));
        AndroidStationScreen.fitCentered(g, font, value, leftPos + BUTTON_X + SMALL + 1, topPos + y + 3, BUTTON_W - 2 * SMALL - 2, skin.text());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (renderFrameTooltips(g, mouseX, mouseY) || renderStatTooltips(g, mouseX, mouseY)) {
            return;
        }
        if (Panel.inside(mouseX, mouseY, leftPos + 8, topPos + barY(), 8, BAR_H)) {
            g.setComponentTooltipForNextFrame(font, Panel.energyLines(v(GravityLiftBlockEntity.D_ENERGY), v(GravityLiftBlockEntity.D_CAPACITY)),
                    mouseX, mouseY);
        } else if (over(mouseX, mouseY, BUTTON_X, rowY(0), BUTTON_W)) {
            Panel.tooltip(g, font, List.of(Component.translatable("gui.singulo.gravity_lift.flow.tip")), 200, mouseX, mouseY);
        } else if (over(mouseX, mouseY, BUTTON_X, rowY(1), BUTTON_W)) {
            Panel.tooltip(g, font, List.of(Component.translatable(menu.flag(GravityLiftBlockEntity.F_SIDEWAYS)
                    ? "gui.singulo.gravity_lift.angle.tip" : "gui.singulo.gravity_lift.angle.upright")), 200, mouseX, mouseY);
        } else if (over(mouseX, mouseY, BUTTON_X, rowY(2), BUTTON_W)) {
            Panel.tooltip(g, font, List.of(Component.translatable("gui.singulo.gravity_lift.height.tip")), 200, mouseX, mouseY);
        } else if (over(mouseX, mouseY, BUTTON_X, rowY(3), BUTTON_W)) {
            int speed = v(GravityLiftBlockEntity.D_SPEED);
            double top = GravityLiftBlockEntity.SPEEDS[Math.clamp(speed, 0, GravityLiftBlockEntity.SPEEDS.length - 1)];
            Panel.tooltip(g, font, List.of(Component.translatable("gui.singulo.gravity_lift.speed.tip",
                    String.format(java.util.Locale.ROOT, "%.0f", top * 20))), 200, mouseX, mouseY);
        } else if (over(mouseX, mouseY, BUTTON_X, rowY(4), BUTTON_W)) {
            Panel.tooltip(g, font, List.of(Component.translatable("gui.singulo.gravity_lift.style.tip", styleName())), 200, mouseX, mouseY);
        }
    }

    private boolean over(double mx, double my, int x, int y, int w) {
        return Panel.inside((int) mx, (int) my, leftPos + x, topPos + y, w, BUTTON_H);
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int button = event.button();
        if (button == 0) {
            boolean four = event.hasShiftDown();
            if (over(mx, my, BUTTON_X, rowY(0), BUTTON_W)) {
                click(GravityLiftMenu.BUTTON_FLOW);
                return true;
            }
            if (over(mx, my, BUTTON_X, rowY(1), BUTTON_W) && menu.flag(GravityLiftBlockEntity.F_SIDEWAYS)) {
                click(GravityLiftMenu.BUTTON_ANGLE);
                return true;
            }
            if (over(mx, my, BUTTON_X, rowY(2), SMALL) && canLower()) {
                click(four ? GravityLiftMenu.BUTTON_LOWER_4 : GravityLiftMenu.BUTTON_LOWER);
                return true;
            }
            if (over(mx, my, BUTTON_X + BUTTON_W - SMALL, rowY(2), SMALL) && canRaise()) {
                click(four ? GravityLiftMenu.BUTTON_RAISE_4 : GravityLiftMenu.BUTTON_RAISE);
                return true;
            }
            if (over(mx, my, BUTTON_X, rowY(3), SMALL) && canSlow()) {
                click(GravityLiftMenu.BUTTON_SLOWER);
                return true;
            }
            if (over(mx, my, BUTTON_X + BUTTON_W - SMALL, rowY(3), SMALL) && canSpeed()) {
                click(GravityLiftMenu.BUTTON_FASTER);
                return true;
            }
            if (over(mx, my, BUTTON_X, rowY(4), BUTTON_W)) {
                click(GravityLiftMenu.BUTTON_STYLE);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
