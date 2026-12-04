package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.raid.LureBeaconMenu;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * 誘引ビーコンの画面（0.25.0）。左に誘引触媒の枠（下に段階）、まんなかに防衛戦のようすをアイコンと短い値で（波・ビーコンの耐久・
 * 次の波の数・次の波まで）、右にボタン（止まっているときは起動、防衛戦の間は撤収。撤収は2回押して決める）。
 * その下に報酬の枠（2段）。波を守り切るたびに報酬が入り、取り出すだけ。入りきらない数はツールチップに出す。
 */
public class LureBeaconScreen extends FramedScreen<LureBeaconMenu> {
    /** ビーコンの灯の色（画面の差し色）。 */
    static final int AMBER = 0xFFFF9A50;
    private static final int RETREAT_CONFIRM_TICKS = 60;
    /** 撤収の確かめの残り（tick。0 なら確かめていない）。 */
    private int retreatArmed;

    public LureBeaconScreen(LureBeaconMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, LureBeaconMenu.WIDTH, LureBeaconMenu.HEIGHT);
        skin = GuiSkin.android(AMBER);
    }

    private int v(int index) {
        return menu.value(index);
    }

    private boolean active() {
        return v(LureBeaconBlockEntity.D_STATE) != LureBeaconBlockEntity.IDLE;
    }

    /** 起動できないわけ（起動できれば null）。無効の設定はサーバーが確かめる。 */
    @Nullable
    private String problem() {
        boolean peaceful = minecraft != null && minecraft.level != null && minecraft.level.getDifficulty() == Difficulty.PEACEFUL;
        return LureBeaconBlockEntity.problem(v(LureBeaconBlockEntity.D_STATE), LureBeaconBlockEntity.stageOf(menu.catalyst()), true, peaceful);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (retreatArmed > 0) {
            retreatArmed--;
        }
        if (!active()) {
            retreatArmed = 0;
        }
    }

    // ------------------------------------------------------------------ ヘッダー

    @Override
    protected Panel.Status status() {
        if (active()) {
            return Panel.Status.RUN;
        }
        return Panel.Status.IDLE;
    }

    @Override
    protected int statusColor() {
        if (active()) {
            return GuiSkin.BAD;
        }
        return GuiSkin.IDLE;
    }

    @Override
    protected Component statusText() {
        int wave = v(LureBeaconBlockEntity.D_WAVE);
        if (active()) {
            return wave == 0 ? Component.translatable("gui.singulo.lure_beacon.state.first", v(LureBeaconBlockEntity.D_TIME_LEFT))
                    : Component.translatable("gui.singulo.lure_beacon.state.wave", wave);
        }
        return Component.translatable("gui.singulo.lure_beacon.state.idle");
    }

    // ------------------------------------------------------------------ ボタン

    private boolean overButton(double mx, double my) {
        return Panel.inside(mx, my, leftPos + LureBeaconMenu.BUTTON_X, topPos + LureBeaconMenu.BUTTON_Y,
                LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H);
    }

    private boolean overPreview(double mx, double my) {
        return Panel.inside(mx, my, leftPos + LureBeaconMenu.BUTTON_X, topPos + LureBeaconMenu.PREVIEW_Y,
                LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H);
    }

    private boolean overAt(double mx, double my, int y) {
        return Panel.inside(mx, my, leftPos + LureBeaconMenu.BUTTON_X, topPos + y, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H);
    }

    /** 指揮官の報酬の枠 i の上か（選べるときだけ）。 */
    private int overChoice(double mx, double my) {
        if (v(LureBeaconBlockEntity.D_CHOICES) <= 0) return -1;
        for (int i = 0; i < LureBeaconBlockEntity.CHOICE_ITEMS.length; i++) {
            if (Panel.inside(mx, my, leftPos + LureBeaconMenu.CHOICE_X + i * 18, topPos + LureBeaconMenu.CHOICE_Y, 18, 18)) return i;
        }
        return -1;
    }

    private static ItemStack choiceItem(int i) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(io.github.genichimaruo.singulo.Singulo.id(LureBeaconBlockEntity.CHOICE_ITEMS[i])));
    }

    private boolean previewOn() {
        return v(LureBeaconBlockEntity.D_PREVIEW) != 0;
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
        if (button == 0 && overButton(mx, my)) {
            if (active()) {
                if (retreatArmed > 0) {
                    retreatArmed = 0;
                    press(LureBeaconBlockEntity.BUTTON_RETREAT);
                } else {
                    retreatArmed = RETREAT_CONFIRM_TICKS;
                }
                return true;
            }
            if (problem() == null) {
                press(LureBeaconBlockEntity.BUTTON_START);
                return true;
            }
        }
        if (button == 0 && overPreview(mx, my)) {
            press(LureBeaconBlockEntity.BUTTON_PREVIEW);
            return true;
        }
        if ((button == 0 || button == 1) && overAt(mx, my, LureBeaconMenu.ZONE_Y) && !active()) {
            press(button == 0 ? LureBeaconBlockEntity.BUTTON_ZONE_UP : LureBeaconBlockEntity.BUTTON_ZONE_DOWN);
            return true;
        }
        if (button == 0 && overAt(mx, my, LureBeaconMenu.MARKS_Y) && v(LureBeaconBlockEntity.D_MARKS) > 0) {
            press(LureBeaconBlockEntity.BUTTON_CLEAR_MARKS);
            return true;
        }
        int choice = overChoice(mx, my);
        if (button == 0 && choice >= 0) {
            press(LureBeaconBlockEntity.BUTTON_CHOOSE + choice);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    // ------------------------------------------------------------------ 描画

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        clearStats();
        drawFrame(g, mouseX, mouseY);
        int x = leftPos, y = topPos;
        // 触媒の枠と、その段階
        var slot = menu.getSlot(0);
        ghostSlot(g, x + slot.x, y + slot.y, slot, catalystItem(2));
        int shownStage = active() ? v(LureBeaconBlockEntity.D_STAGE) : LureBeaconBlockEntity.stageOf(menu.catalyst());
        if (shownStage > 0) {
            g.centeredText(font, Component.translatable("gui.singulo.lure_beacon.stage", shownStage), x + slot.x + 8, y + slot.y + 22, AMBER);
        }
        area(slot.x - 1, slot.y - 1, 18, 32, slot.hasItem() ? List.of() : List.of(
                Component.translatable("gui.singulo.lure_beacon.tip.catalyst"),
                Component.translatable("gui.singulo.lure_beacon.tip.catalyst_stage").withStyle(s -> s.withColor(0xFFC8C8C8))));

        // ようす
        int sx = LureBeaconMenu.STATS_X, sy = LureBeaconMenu.STATS_Y, pitch = STAT_PITCH + 2;
        int wave = v(LureBeaconBlockEntity.D_WAVE);
        String dash = "—";
        stat(g, sx, sy, Panel.Icon.RANGE, AMBER, active() && wave > 0 ? Component.translatable("gui.singulo.lure_beacon.state.wave", wave).getString() : dash,
                skin.text(), List.of(Component.translatable("gui.singulo.lure_beacon.tip.wave")));
        int integrity = active() ? v(LureBeaconBlockEntity.D_INTEGRITY) : LureBeaconBlockEntity.MAX_INTEGRITY;
        double frac = integrity / (double) LureBeaconBlockEntity.MAX_INTEGRITY;
        statBar(g, sx, sy + pitch, Panel.Icon.ORB, AMBER, 50, frac, frac > 0.5 ? GuiSkin.OK : frac > 0.25 ? GuiSkin.WARN : GuiSkin.BAD,
                List.of(Component.translatable("gui.singulo.lure_beacon.tip.integrity", integrity, LureBeaconBlockEntity.MAX_INTEGRITY)));
        int next = v(LureBeaconBlockEntity.D_NEXT_COUNT);
        stat(g, sx, sy + 2 * pitch, Panel.Icon.PERSON, skin.dim(), active() ? String.valueOf(next) : dash, skin.text(),
                List.of(Component.translatable("gui.singulo.lure_beacon.tip.next_count", next)));
        int time = active() ? v(LureBeaconBlockEntity.D_TIME_LEFT) : 0;
        stat(g, sx, sy + 3 * pitch, Panel.Icon.HOURGLASS, skin.dim(), time > 0 ? time + "s" : dash, skin.text(),
                List.of(Component.translatable("gui.singulo.lure_beacon.tip.time")));

        // ボタン（起動か撤収）
        int bx = x + LureBeaconMenu.BUTTON_X, by = y + LureBeaconMenu.BUTTON_Y;
        Component label;
        Panel.Press state;
        if (active()) {
            label = Component.translatable(retreatArmed > 0 ? "gui.singulo.lure_beacon.button.retreat_confirm" : "gui.singulo.lure_beacon.button.retreat");
            state = retreatArmed > 0 ? Panel.Press.ON : overButton(mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL;
        } else {
            label = Component.translatable("gui.singulo.lure_beacon.button.start");
            state = problem() != null ? Panel.Press.DISABLED : overButton(mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL;
        }
        Panel.labelButton(g, font, skin, bx, by, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H, label, state);
        // 降下範囲のホログラム（点いている間は押されたまま）
        Panel.labelButton(g, font, skin, bx, y + LureBeaconMenu.PREVIEW_Y, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H,
                Component.translatable("gui.singulo.lure_beacon.button.preview"),
                previewOn() ? Panel.Press.ON : overPreview(mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        // 壊せる区画の半径（防衛戦の間は変えられない）と、建て直しの印を消す
        Panel.labelButton(g, font, skin, bx, y + LureBeaconMenu.ZONE_Y, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H,
                Component.translatable("gui.singulo.lure_beacon.button.zone", v(LureBeaconBlockEntity.D_ZONE)),
                active() ? Panel.Press.DISABLED : overAt(mouseX, mouseY, LureBeaconMenu.ZONE_Y) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        int marks = v(LureBeaconBlockEntity.D_MARKS);
        Panel.labelButton(g, font, skin, bx, y + LureBeaconMenu.MARKS_Y, LureBeaconMenu.BUTTON_W, LureBeaconMenu.BUTTON_H,
                Component.translatable("gui.singulo.lure_beacon.button.clear_marks"),
                marks == 0 ? Panel.Press.DISABLED : overAt(mouseX, mouseY, LureBeaconMenu.MARKS_Y) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        // 指揮官の報酬: 選べる防衛素材
        if (v(LureBeaconBlockEntity.D_CHOICES) > 0) {
            for (int i = 0; i < LureBeaconBlockEntity.CHOICE_ITEMS.length; i++) {
                int cx = x + LureBeaconMenu.CHOICE_X + i * 18, cy = y + LureBeaconMenu.CHOICE_Y;
                Panel.slot(g, skin, cx + 1, cy + 1);
                if (overChoice(mouseX, mouseY) == i) {
                    g.fill(cx + 1, cy + 1, cx + 17, cy + 17, 0x60FFD060);
                }
                g.item(choiceItem(i), cx + 1, cy + 1);
            }
        }

        // 報酬の枠と、入りきらずに待っている数
        for (int i = 0; i < LureBeaconBlockEntity.REWARD_SLOTS; i++) {
            var s = menu.getSlot(1 + i);
            Panel.slot(g, skin, x + s.x, y + s.y);
        }
        int waiting = v(LureBeaconBlockEntity.D_WAITING);
        int ry = LureBeaconMenu.REWARD_Y - 11;
        stat(g, LureBeaconMenu.REWARD_X, ry, Panel.Icon.STAR, 0xFFFFD060, waiting > 0 ? "+" + waiting : "",
                waiting > 0 ? GuiSkin.WARN : skin.text(), waiting > 0
                        ? List.of(Component.translatable("gui.singulo.lure_beacon.tip.rewards"),
                                Component.translatable("gui.singulo.lure_beacon.tip.waiting", waiting).withStyle(s -> s.withColor(0xFFFF9A50)))
                        : List.of(Component.translatable("gui.singulo.lure_beacon.tip.rewards")));
    }

    private static ItemStack catalystItem(int stage) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(io.github.genichimaruo.singulo.Singulo.id("lure_catalyst_" + stage)));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        extractTooltip(g, mouseX, mouseY);
        if (hoveredSlot != null && hoveredSlot.hasItem() || renderFrameTooltips(g, mouseX, mouseY) || renderStatTooltips(g, mouseX, mouseY)) {
            return;
        }
        if (overButton(mouseX, mouseY)) {
            List<Component> lines = new ArrayList<>();
            if (active()) {
                lines.add(Component.translatable("gui.singulo.lure_beacon.tip.retreat"));
            } else {
                lines.add(Component.translatable("gui.singulo.lure_beacon.tip.start"));
                String p = problem();
                if (p != null && !p.equals("active")) {
                    lines.add(Component.translatable("gui.singulo.lure_beacon.problem." + p)
                            .withStyle(s -> s.withColor(0xFFFF9A50)));
                }
            }
            Panel.tooltip(g, font, lines, 200, mouseX, mouseY);
        } else if (overAt(mouseX, mouseY, LureBeaconMenu.ZONE_Y)) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("gui.singulo.lure_beacon.tip.zone", v(LureBeaconBlockEntity.D_ZONE)));
            if (active()) {
                lines.add(Component.translatable("gui.singulo.lure_beacon.tip.zone_locked").withStyle(s -> s.withColor(0xFFFF9A50)));
            }
            Panel.tooltip(g, font, lines, 200, mouseX, mouseY);
        } else if (overAt(mouseX, mouseY, LureBeaconMenu.MARKS_Y)) {
            Panel.tooltip(g, font, List.of(Component.translatable("gui.singulo.lure_beacon.tip.clear_marks", v(LureBeaconBlockEntity.D_MARKS))),
                    200, mouseX, mouseY);
        } else if (overChoice(mouseX, mouseY) >= 0) {
            ItemStack item = choiceItem(overChoice(mouseX, mouseY));
            Panel.tooltip(g, font, List.of(item.getHoverName(), Component.translatable("gui.singulo.lure_beacon.tip.choices",
                    v(LureBeaconBlockEntity.D_CHOICES), LureBeaconBlockEntity.CHOICE_COUNT).withStyle(s -> s.withColor(0xFFFFD060))),
                    200, mouseX, mouseY);
        } else if (overPreview(mouseX, mouseY)) {
            Panel.tooltip(g, font, List.of(Component.translatable("gui.singulo.lure_beacon.tip.preview",
                    (int) LureBeaconBlockEntity.DROP_MIN, (int) LureBeaconBlockEntity.DROP_MAX,
                    (int) io.github.genichimaruo.singulo.raid.RaidAssaultGoal.REACH)), 200, mouseX, mouseY);
        }
    }
}
