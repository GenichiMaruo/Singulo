package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlockEntity;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeMenu;
import io.github.genichimaruo.singulo.reactor.ChargeYield;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * 設置型ブラックホール爆弾の画面。上に質量ペレットの枠と威力、中に秒数の表示器、下に起爆のボタン。
 * 起爆は2回押して決める。秒読みの間は、同じボタンが解除になる。右の2つの小さなボタンは、警告を隠す設定と持ち主専用の設定。
 */
public class BlackHoleChargeScreen extends FramedScreen<BlackHoleChargeMenu> {
    private static final int BLUE = 0xFF2E7DFF, PALE = 0xFF9FD8FF, RED = 0xFFFF4A3C;
    private static final int GAUGE_X = 38, GAUGE_Y = 26, GAUGE_W = 2 * ChargeYield.MAX_PELLETS, GAUGE_H = 7;
    private static final int STAT_Y = 38, STAT_W = 44;
    private static final int CLOCK_W = 50, CLOCK_H = 20, CLOCK_X = (BlackHoleChargeMenu.WIDTH - CLOCK_W) / 2, CLOCK_Y = 52;
    private static final int STEP_W = 22, STEP_H = 14, STEP_Y = CLOCK_Y + (CLOCK_H - STEP_H) / 2;
    private static final int BUTTON_X = 14, BUTTON_Y = 77, BUTTON_W = 112, BUTTON_H = 14;
    private static final int TOGGLE_W = 16, SILENT_X = BUTTON_X + BUTTON_W + 2, GUARD_X = SILENT_X + TOGGLE_W + 2;
    private static final int CONFIRM_TICKS = 60;
    /** 起爆の確かめの残り（tick）。 */
    private int confirm;

    public BlackHoleChargeScreen(BlackHoleChargeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, BlackHoleChargeMenu.WIDTH, BlackHoleChargeMenu.HEIGHT);
        skin = GuiSkin.COSMIC;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("gui.singulo.black_hole_charge." + key, args);
    }

    private static Component gray(Component line) {
        return line.copy().withStyle(s -> s.withColor(0xFF8A949E));
    }

    private static String blocks(double radius) {
        return radius == Math.rint(radius) ? Integer.toString((int) radius) : String.format(Locale.ROOT, "%.1f", radius);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        confirm = menu.armed() ? 0 : Math.max(0, confirm - 1);
    }

    @Override
    protected Panel.Status status() {
        return menu.armed() ? Panel.Status.WARN : Panel.Status.IDLE;
    }

    @Override
    protected int statusColor() {
        return menu.armed() ? GuiSkin.BAD : GuiSkin.IDLE;
    }

    @Override
    protected Component statusText() {
        return text(menu.armed() ? "status.armed" : "status.idle");
    }

    // ------------------------------------------------------------------ 操作

    private static int stepX(int i) {
        return i < 2 ? CLOCK_X - 4 - (2 - i) * (STEP_W + 1) : CLOCK_X + CLOCK_W + 5 + (i - 2) * (STEP_W + 1);
    }

    private boolean canStep(int i) {
        return !menu.armed() && (BlackHoleChargeMenu.STEPS[i] < 0 ? menu.seconds() > 0 : menu.seconds() < BlackHoleChargeBlockEntity.MAX_SECONDS);
    }

    private boolean canGuard() {
        return !menu.armed() && menu.flag(BlackHoleChargeMenu.GUARD_MINE);
    }

    private boolean press(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y(); int button = event.button();
        if (button == 0) {
            for (int i = 0; i < BlackHoleChargeMenu.STEPS.length; i++) {
                if (isHovering(stepX(i), STEP_Y, STEP_W, STEP_H, mx, my) && canStep(i)) return press(BlackHoleChargeMenu.STEP + i);
            }
            if (isHovering(SILENT_X, BUTTON_Y, TOGGLE_W, BUTTON_H, mx, my) && !menu.armed()) return press(BlackHoleChargeMenu.SILENT);
            if (isHovering(GUARD_X, BUTTON_Y, TOGGLE_W, BUTTON_H, mx, my) && canGuard()) return press(BlackHoleChargeMenu.GUARD);
            if (isHovering(BUTTON_X, BUTTON_Y, BUTTON_W, BUTTON_H, mx, my)) {
                if (menu.armed()) return press(BlackHoleChargeMenu.DISARM);
                if (confirm > 0) {
                    confirm = 0;
                    return press(BlackHoleChargeMenu.ARM);
                }
                confirm = CONFIRM_TICKS;
                if (minecraft != null && minecraft.player != null) {
                    minecraft.player.sendOverlayMessage(text("loss").copy().withStyle(net.minecraft.ChatFormatting.RED));
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    /** 表示器の上のホイールで1秒ずつ、Shift で10秒ずつ。 */
    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (dy != 0 && isHovering(CLOCK_X, CLOCK_Y, CLOCK_W, CLOCK_H, mx, my)) {
            int i = dy > 0 ? (net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? 3 : 2) : net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? 0 : 1;
            return !canStep(i) || press(BlackHoleChargeMenu.STEP + i);
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    // ------------------------------------------------------------------ 描画

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
        clearStats();
        drawFrame(g, mx, my);
        int pellets = menu.pellets();
        var slot = menu.getSlot(0);
        ghostSlot(g, leftPos + slot.x, topPos + slot.y, slot, new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("mass_pellet"))));
        List<Component> fuel = List.of(text("pellets", pellets, ChargeYield.MAX_PELLETS), gray(text(menu.armed() ? "locked_hint" : "pellets_hint")));
        if (!slot.hasItem()) area(slot.x, slot.y, 16, 16, fuel);

        // 威力: 8個ごとに区切ったゲージと、3つの半径
        Panel.well(g, skin, leftPos + GAUGE_X, topPos + GAUGE_Y, GAUGE_W, GAUGE_H);
        for (int i = 0; i < pellets; i++) {
            int x = leftPos + GAUGE_X + 2 * i, y = topPos + GAUGE_Y;
            g.fill(x, y, x + (i % 8 == 7 ? 1 : 2), y + GAUGE_H, GuiSkin.mix(BLUE, PALE, i / 63F));
        }
        area(GAUGE_X, GAUGE_Y, GAUGE_W, GAUGE_H, fuel);
        stat(g, GAUGE_X, STAT_Y, Panel.Icon.ORB, PALE, blocks(ChargeYield.swallowRadius(pellets)), skin.text(),
                List.of(text("swallow", blocks(ChargeYield.swallowRadius(pellets)))));
        stat(g, GAUGE_X + STAT_W, STAT_Y, Panel.Icon.FLAME, 0xFFFFA060, blocks(ChargeYield.blastRadius(pellets)), skin.text(),
                List.of(text("blast", blocks(ChargeYield.blastRadius(pellets))), text("harm", blocks(ChargeYield.harmRadius(pellets)))));
        stat(g, GAUGE_X + 2 * STAT_W, STAT_Y, Panel.Icon.RANGE, RED, blocks(ChargeYield.eraseRadius(pellets)), skin.text(),
                List.of(text("erase", blocks(ChargeYield.eraseRadius(pellets))), gray(text("erase_hint"))));

        // 秒数
        Panel.well(g, skin, leftPos + CLOCK_X, topPos + CLOCK_Y, CLOCK_W, CLOCK_H);
        g.fill(leftPos + CLOCK_X, topPos + CLOCK_Y, leftPos + CLOCK_X + CLOCK_W, topPos + CLOCK_Y + CLOCK_H, 0xFF04060C);
        String clock = SevenSegment.clock(menu.armed() ? menu.fuse() : menu.seconds() * 20, menu.armed());
        int lit = menu.armed() ? RED : PALE, dim = GuiSkin.mix(0xFF04060C, lit, 0.10F);
        int cx = leftPos + CLOCK_X + Math.round((CLOCK_W - 2 * SevenSegment.width(clock)) / 2), cy = topPos + CLOCK_Y + 3;
        SevenSegment.draw(clock, (x0, y0, x1, y1, on) -> g.fill(cx + (int) (2 * x0), cy + (int) (2 * y0), cx + (int) (2 * x1), cy + (int) (2 * y1), on ? lit : dim));
        area(CLOCK_X, CLOCK_Y, CLOCK_W, CLOCK_H, List.of(text("timer"), gray(text(menu.armed() ? "locked_hint" : "timer_hint"))));
        for (int i = 0; i < BlackHoleChargeMenu.STEPS.length; i++) {
            int step = BlackHoleChargeMenu.STEPS[i];
            var state = !canStep(i) ? Panel.Press.DISABLED : isHovering(stepX(i), STEP_Y, STEP_W, STEP_H, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL;
            Panel.labelButton(g, font, skin, leftPos + stepX(i), topPos + STEP_Y, STEP_W, STEP_H, Component.literal((step > 0 ? "+" : "") + step), state);
        }

        // 起爆・解除
        boolean over = isHovering(BUTTON_X, BUTTON_Y, BUTTON_W, BUTTON_H, mx, my);
        Panel.labelButton(g, font, skin, leftPos + BUTTON_X, topPos + BUTTON_Y, BUTTON_W, BUTTON_H,
                text(menu.armed() ? "disarm" : confirm > 0 ? "confirm" : "detonate"),
                confirm > 0 ? Panel.Press.ON : over ? Panel.Press.HOVER : Panel.Press.NORMAL);
        if (menu.armed() || confirm > 0) {
            int alpha = 0x60 + (int) (0x50 * (0.5 + 0.5 * Math.sin(net.minecraft.util.Util.getMillis() / 120.0)));
            g.outline(leftPos + BUTTON_X - 1, topPos + BUTTON_Y - 1, BUTTON_W + 2, BUTTON_H + 2, alpha << 24 | RED & 0xFFFFFF);
        }
        area(BUTTON_X, BUTTON_Y, BUTTON_W, BUTTON_H, menu.armed()
                ? List.of(text("disarm_hint"))
                : List.of(text("loss").copy().withStyle(net.minecraft.ChatFormatting.RED),
                        text("erase", blocks(ChargeYield.eraseRadius(pellets))),
                        text("harm", blocks(ChargeYield.harmRadius(pellets))),
                        text("detonate_hint")));

        toggle(g, SILENT_X, Panel.Icon.MUTE, "silent", menu.flag(BlackHoleChargeMenu.SILENT_ON), !menu.armed(), mx, my);
        toggle(g, GUARD_X, Panel.Icon.LOCK, "guarded", menu.flag(BlackHoleChargeMenu.GUARD_ON), canGuard(), mx, my);
    }

    /** 入と切のボタン。入の間は光る。変えられないときは、その理由もツールチップに出す。 */
    private void toggle(GuiGraphicsExtractor g, int x, Panel.Icon icon, String key, boolean on, boolean usable, int mx, int my) {
        var state = on ? Panel.Press.ON : !usable ? Panel.Press.DISABLED
                : isHovering(x, BUTTON_Y, TOGGLE_W, BUTTON_H, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL;
        int d = Panel.button(g, skin, leftPos + x, topPos + BUTTON_Y, TOGGLE_W, BUTTON_H, state);
        Panel.icon(g, leftPos + x + 4, topPos + BUTTON_Y + 3 + d, icon, on ? skin.onAccent() : usable ? skin.text() : skin.dim());
        var lines = new java.util.ArrayList<Component>(List.of(CommonComponents.optionStatus(text(key), on), gray(text(key + "_hint"))));
        if (!usable) lines.add(gray(text(menu.armed() ? "locked_hint" : "guarded_owner")));
        area(x, BUTTON_Y, TOGGLE_W, BUTTON_H, lines);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
        super.extractRenderState(g, mx, my, partialTick);
        extractTooltip(g, mx, my);
        if (hoveredSlot == null || !hoveredSlot.hasItem()) {
            if (!renderFrameTooltips(g, mx, my)) renderStatTooltips(g, mx, my);
        }
    }
}
