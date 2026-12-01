package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.AndroidUpgradeBenchBlockEntity;
import io.github.genichimaruo.singulo.android.AndroidUpgradeBenchMenu;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.AndroidUpgrades;
import io.github.genichimaruo.singulo.energy.EnergyText;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * アンドロイドメモリ改良台の画面。左にメモリの枠、その下に改良の段数の6つの印（1〜3段は菫、4〜6段は橙）と印刷に使うキット。
 * まんなかに項目の行（記号・名前・回数の印。押して選ぶ）と「改良」のボタン（下の縁が進み）。右に材料の3つの枠
 * （左の短い線が、足りれば緑・足りなければ赤）と蓄電のゲージ。細かい数はツールチップに出す。
 */
public class AndroidUpgradeBenchScreen extends FramedScreen<AndroidUpgradeBenchMenu> {
    /** 段数の印の色（改良型・コラプサーのキットと同じ）。 */
    static final int IMPROVED = 0xFFB48CFF, COLLAPSAR = 0xFFFF9A4A;
    private static final Panel.Icon[] ICONS = {Panel.Icon.STAR, Panel.Icon.FLAME, Panel.Icon.SPEED, Panel.Icon.RANGE};
    private static final int[] ICON_COLORS = {0xFFD8506C, 0xFFF0A050, 0xFF7FD0FF, 0xFFE0E0E8};
    /**
     * 段数の印: メモリの枠の下に3つずつ2段（上の段が改良型の1〜3段、下の段がコラプサーの4〜6段）。項目の行の回数の印と同じ、
     * 4×5 の暗い印を2画素ずつあけて並べる（3つでメモリの枠と同じ幅）。
     */
    private static final int PIPS_X = 12, PIPS_Y = 46, PIPS_PER_ROW = 3, PIP_W = 4, PIP_H = 5, PIP_STEP_X = 6, PIP_STEP_Y = 7;
    private static final int KIT_X = 12, KIT_Y = 61;

    public AndroidUpgradeBenchScreen(AndroidUpgradeBenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, AndroidUpgradeBenchMenu.WIDTH, AndroidUpgradeBenchMenu.HEIGHT);
        skin = GuiSkin.android(AndroidStationScreen.accentOf(kind()));
    }

    @Nullable
    private AndroidKind kind() {
        return AndroidStationBlockEntity.memoryKind(menu.memory());
    }

    private AndroidUpgrades upgrades() {
        return AndroidUpgrades.of(menu.memory());
    }

    private boolean working() {
        return menu.value(AndroidUpgradeBenchBlockEntity.D_WORKING) != 0;
    }

    private int selected() {
        return menu.value(AndroidUpgradeBenchBlockEntity.D_SELECTED);
    }

    @Nullable
    private String problem() {
        return AndroidUpgradeBenchBlockEntity.problem(menu.memory(), selected(), menu.materials());
    }

    /** 画面に出す項目（武器の改造は、その型で改造できるときだけ）。 */
    private boolean shown(int item) {
        AndroidKind kind = kind();
        return item < AndroidUpgrades.WEAPON || kind != null && AndroidUpgrades.cap(item, kind) > 0;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        skin = GuiSkin.android(AndroidStationScreen.accentOf(kind()));   // メモリを入れ替えたら、その型の色に
    }

    // ------------------------------------------------------------------ ヘッダー

    @Override
    protected Panel.Status status() {
        if (working()) {
            return menu.value(AndroidUpgradeBenchBlockEntity.D_ENERGY) <= 0 ? Panel.Status.NO_POWER : Panel.Status.RUN;
        }
        return problem() == null ? Panel.Status.IDLE : Panel.Status.WARN;
    }

    @Override
    protected int statusColor() {
        return switch (status()) {
            case RUN -> GuiSkin.OK;
            case IDLE -> GuiSkin.IDLE;
            default -> GuiSkin.WARN;
        };
    }

    @Override
    protected Component statusText() {
        if (working()) {
            return progressText();
        }
        String p = problem();
        return p == null ? Component.translatable("gui.singulo.android_upgrade_bench.start")
                : Component.translatable("gui.singulo.android_upgrade_bench.problem." + p);
    }

    private Component progressText() {
        return Component.translatable("gui.singulo.android_upgrade_bench.progress",
                100 * menu.value(AndroidUpgradeBenchBlockEntity.D_PROGRESS) / AndroidUpgradeBenchBlockEntity.DURATION);
    }

    // ------------------------------------------------------------------ 入力

    private boolean overRow(int item, double mx, double my) {
        return Panel.inside(mx, my, leftPos + AndroidUpgradeBenchMenu.ROW_X, topPos + AndroidUpgradeBenchMenu.ROW_Y + item * AndroidUpgradeBenchMenu.ROW_H,
                AndroidUpgradeBenchMenu.ROW_W, AndroidUpgradeBenchMenu.ROW_H - 1);
    }

    private boolean overStart(double mx, double my) {
        return Panel.inside(mx, my, leftPos + AndroidUpgradeBenchMenu.START_X, topPos + AndroidUpgradeBenchMenu.START_Y,
                AndroidUpgradeBenchMenu.START_W, AndroidUpgradeBenchMenu.START_H);
    }

    private boolean rowEnabled(int item) {
        AndroidKind kind = kind();
        return kind != null && shown(item) && upgrades().canRaise(item, kind);
    }

    private void press(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int button = event.button();
        if (button == 0) {
            for (int i = 0; i < AndroidUpgrades.ITEMS; i++) {
                if (shown(i) && overRow(i, mx, my) && rowEnabled(i)) {
                    press(AndroidUpgradeBenchBlockEntity.BUTTON_SELECT + i);
                    return true;
                }
            }
            if (overStart(mx, my)) {
                if (working()) {
                    press(AndroidUpgradeBenchBlockEntity.BUTTON_STOP);
                    return true;
                }
                if (problem() == null) {
                    press(AndroidUpgradeBenchBlockEntity.BUTTON_START);
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    // ------------------------------------------------------------------ 描画

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        drawFrame(g, mouseX, mouseY);
        int x = leftPos, y = topPos;
        AndroidKind kind = kind();
        AndroidUpgrades up = upgrades();
        // メモリの枠と、段数の印・印刷に使うキット
        var memory = menu.getSlot(0);
        ghostSlot(g, x + memory.x, y + memory.y, memory, item("android_memory_blade"));
        for (int i = 0; i < AndroidUpgrades.MAX_TIER; i++) {
            int px = x + PIPS_X + i % PIPS_PER_ROW * PIP_STEP_X, py = y + PIPS_Y + i / PIPS_PER_ROW * PIP_STEP_Y;
            int color = i < 3 ? IMPROVED : COLLAPSAR;
            g.fill(px, py, px + PIP_W, py + PIP_H, 0xFF000000 | 0x202028);
            if (i < up.tier()) {
                g.fill(px, py, px + PIP_W, py + PIP_H, color);
                g.fill(px, py, px + PIP_W, py + 1, GuiSkin.mix(color, 0xFFFFFFFF, 0.45F));
            }
        }
        if (kind != null) {
            g.item(item(AndroidUpgrades.kitFor(up.tier())), x + KIT_X, y + KIT_Y);
        }
        // 項目の行
        for (int i = 0; i < AndroidUpgrades.ITEMS; i++) {
            if (!shown(i)) {
                continue;
            }
            int rx = x + AndroidUpgradeBenchMenu.ROW_X, ry = y + AndroidUpgradeBenchMenu.ROW_Y + i * AndroidUpgradeBenchMenu.ROW_H;
            boolean enabled = rowEnabled(i);
            Panel.Press state = selected() == i && kind != null ? Panel.Press.ON : !enabled ? Panel.Press.DISABLED
                    : overRow(i, mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL;
            Panel.button(g, skin, rx, ry, AndroidUpgradeBenchMenu.ROW_W, AndroidUpgradeBenchMenu.ROW_H - 1, state);
            Panel.icon(g, rx + 3, ry + 3, ICONS[i], enabled || state == Panel.Press.ON ? ICON_COLORS[i] : skin.dim());
            int textColor = state == Panel.Press.ON ? skin.onAccent() : enabled ? skin.text() : skin.dim();
            AndroidStationScreen.fit(g, font, Component.translatable("gui.singulo.android_upgrade_bench.item." + i), rx + 13, ry + 3,
                    40, textColor);
            int cap = kind == null ? AndroidUpgrades.STAT_MAX : AndroidUpgrades.cap(i, kind);
            for (int k = 0; k < cap; k++) {                                 // 回数の印（右から詰める）
                int qx = rx + AndroidUpgradeBenchMenu.ROW_W - 6 - (cap - 1 - k) * 6, qy = ry + 4;
                g.fill(qx, qy, qx + 4, qy + 5, 0xFF000000 | 0x202028);
                if (k < up.level(i)) {
                    g.fill(qx, qy, qx + 4, qy + 5, ICON_COLORS[i]);
                    g.fill(qx, qy, qx + 4, qy + 1, GuiSkin.mix(ICON_COLORS[i], 0xFFFFFFFF, 0.45F));
                }
            }
        }
        // 「改良」のボタンと進み
        boolean busy = working();
        boolean ready = problem() == null;
        int sx = x + AndroidUpgradeBenchMenu.START_X, sy = y + AndroidUpgradeBenchMenu.START_Y;
        Panel.labelButton(g, font, skin, sx, sy, AndroidUpgradeBenchMenu.START_W, AndroidUpgradeBenchMenu.START_H,
                Component.translatable(busy ? "gui.singulo.android_upgrade_bench.stop" : "gui.singulo.android_upgrade_bench.start"),
                busy || ready ? overStart(mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL : Panel.Press.DISABLED);
        int progress = menu.value(AndroidUpgradeBenchBlockEntity.D_PROGRESS);
        if (busy && progress > 0) {
            int w = (AndroidUpgradeBenchMenu.START_W - 2) * progress / AndroidUpgradeBenchBlockEntity.DURATION;
            g.fill(sx + 1, sy + AndroidUpgradeBenchMenu.START_H - 2, sx + 1 + w, sy + AndroidUpgradeBenchMenu.START_H - 1, skin.accent());
        }
        // 材料の枠と、足りるかの線
        int[] need = AndroidUpgradeBenchBlockEntity.cost(up.tier() + 1);
        ItemStack[] have = menu.materials();
        for (int i = 0; i < AndroidUpgradeBenchBlockEntity.MATERIALS; i++) {
            var s = menu.getSlot(1 + i);
            ghostSlot(g, x + s.x, y + s.y, s, new ItemStack(AndroidUpgradeBenchBlockEntity.material(i)));
            if (kind != null && up.tier() < AndroidUpgrades.MAX_TIER && need[i] > 0) {
                g.fill(x + s.x - 4, y + s.y + 2, x + s.x - 2, y + s.y + 14, have[i].getCount() >= need[i] ? GuiSkin.OK : GuiSkin.BAD);
            }
        }
        // 蓄電
        int cap = Math.max(1, menu.value(AndroidUpgradeBenchBlockEntity.D_CAPACITY));
        Panel.gauge(g, skin, x + AndroidUpgradeBenchMenu.ENERGY_X, y + AndroidUpgradeBenchMenu.ENERGY_Y, AndroidUpgradeBenchMenu.ENERGY_W,
                AndroidUpgradeBenchMenu.ENERGY_H, (double) menu.value(AndroidUpgradeBenchBlockEntity.D_ENERGY) / cap, Panel.GLOW);
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(io.github.genichimaruo.singulo.Singulo.id(id)));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        extractTooltip(g, mouseX, mouseY);
        if (renderFrameTooltips(g, mouseX, mouseY)) {
            return;
        }
        int x = leftPos, y = topPos;
        AndroidKind kind = kind();
        AndroidUpgrades up = upgrades();
        for (int i = 0; i < AndroidUpgrades.ITEMS; i++) {
            if (shown(i) && overRow(i, mouseX, mouseY)) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable("gui.singulo.android_upgrade_bench.item." + i));
                int cap = kind == null ? AndroidUpgrades.STAT_MAX : AndroidUpgrades.cap(i, kind);
                lines.add(Component.translatable("gui.singulo.android_upgrade_bench.effect." + i, cap).withStyle(st -> st.withColor(0xFFC8C8C8)));
                if (i == AndroidUpgrades.WEAPON && kind != null) {
                    // 型ごとに、改造1回で変わること
                    lines.add(Component.translatable("gui.singulo.android_upgrade_bench.weapon." + kind.id).withStyle(st -> st.withColor(0xFFC8C8C8)));
                }
                lines.add(Component.translatable("gui.singulo.android_upgrade_bench.level", up.level(i), cap).withStyle(st -> st.withColor(0xFFA0A0A8)));
                g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
                return;
            }
        }
        if (overStart(mouseX, mouseY)) {
            g.setComponentTooltipForNextFrame(font, startTooltip(up), mouseX, mouseY);
            return;
        }
        int pipRows = (AndroidUpgrades.MAX_TIER + PIPS_PER_ROW - 1) / PIPS_PER_ROW;
        if (Panel.inside(mouseX, mouseY, x + PIPS_X, y + PIPS_Y, PIP_STEP_X * (PIPS_PER_ROW - 1) + PIP_W, PIP_STEP_Y * (pipRows - 1) + PIP_H)) {
            g.setTooltipForNextFrame(font, Component.translatable("gui.singulo.android_upgrade_bench.tier", up.tier(), AndroidUpgrades.MAX_TIER), mouseX, mouseY);
            return;
        }
        if (kind != null && Panel.inside(mouseX, mouseY, x + KIT_X, y + KIT_Y, 16, 16)) {
            g.setTooltipForNextFrame(font, Component.translatable("gui.singulo.android_upgrade_bench.kit",
                    item(AndroidUpgrades.kitFor(up.tier())).getHoverName()), mouseX, mouseY);
            return;
        }
        if (Panel.inside(mouseX, mouseY, x + AndroidUpgradeBenchMenu.ENERGY_X, y + AndroidUpgradeBenchMenu.ENERGY_Y,
                AndroidUpgradeBenchMenu.ENERGY_W, AndroidUpgradeBenchMenu.ENERGY_H)) {
            g.setComponentTooltipForNextFrame(font, Panel.energyLines(menu.value(AndroidUpgradeBenchBlockEntity.D_ENERGY),
                    menu.value(AndroidUpgradeBenchBlockEntity.D_CAPACITY)), mouseX, mouseY);
        }
    }

    /** ボタンの説明: 次の段に使う材料（足りない物は赤く）と電力、改良できないわけ。 */
    private List<Component> startTooltip(AndroidUpgrades up) {
        List<Component> lines = new ArrayList<>();
        if (working()) {
            lines.add(progressText());
            return lines;
        }
        int next = up.tier() + 1;
        if (kind() != null && next <= AndroidUpgrades.MAX_TIER) {
            lines.add(Component.translatable("gui.singulo.android_upgrade_bench.cost", next));
            int[] need = AndroidUpgradeBenchBlockEntity.cost(next);
            ItemStack[] have = menu.materials();
            for (int i = 0; i < need.length; i++) {
                if (need[i] <= 0) {
                    continue;
                }
                Component name = new ItemStack(AndroidUpgradeBenchBlockEntity.material(i)).getHoverName();
                int short_ = need[i] - have[i].getCount();
                lines.add(short_ > 0
                        ? Component.translatable("gui.singulo.android_upgrade_bench.need", name, need[i], short_).withStyle(st -> st.withColor(0xFFFF6060))
                        : Component.translatable("gui.singulo.android_upgrade_bench.have", name, need[i]).withStyle(st -> st.withColor(0xFFC8C8C8)));
            }
            lines.add(Component.translatable("gui.singulo.android_upgrade_bench.fe", EnergyText.of(AndroidUpgradeBenchBlockEntity.fe(next)))
                    .withStyle(st -> st.withColor(0xFFC8C8C8)));
        }
        String p = problem();
        if (p != null) {
            lines.add(Component.translatable("gui.singulo.android_upgrade_bench.problem." + p).withStyle(st -> st.withColor(0xFFFF9A50)));
        }
        return lines;
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        AndroidStationScreen.fit(g, font, title, titleLabelX, titleLabelY, titleWidth(), skin.text());
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, skin.text(), false);
    }
}
