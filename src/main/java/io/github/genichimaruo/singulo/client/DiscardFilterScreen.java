package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.construction.DiscardFilter;
import io.github.genichimaruo.singulo.construction.DiscardFilterMenu;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** 廃棄フィルターと質量ペレット変換のモジュールの設定。上でモードを選び、下の一覧にアイテムの見本を並べる。 */
public class DiscardFilterScreen extends FramedScreen<DiscardFilterMenu> {
    private static final int ROW_Y = 22, ROW_H = 13, MODE_W = 64, SMALL_W = 31, RESET_X = 140, CLEAR_X = 173;
    private static final int GRID_W = DiscardFilterMenu.COLUMNS * 18, GRID_H = DiscardFilter.LIMIT / DiscardFilterMenu.COLUMNS * 18;
    /** 一覧を消すボタンは、この時間のうちにもう一度押すと効く。 */
    private static final long CONFIRM_MS = 3000;
    private int armed = -1;
    private long armedUntil;
    private boolean closing;

    public DiscardFilterScreen(DiscardFilterMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, DiscardFilterMenu.WIDTH, DiscardFilterMenu.HEIGHT);
        skin = GuiSkin.android(0xE8A33A);
    }

    private static Component label(String key) { return Component.translatable("gui.singulo.discard_filter." + key); }
    /** 捨てるか、質量ペレットに変えるかで変わる説明。 */
    private Component effect(String key) { return label(menu.converts() ? "convert." + key : key); }
    private String mode() { return menu.whitelist() ? "whitelist" : "blacklist"; }
    private Component count() { return Component.literal(menu.listed() + "/" + DiscardFilter.LIMIT); }

    /** JEI から見本を置ける範囲（画面の座標）。 */
    public Rect2i listArea() {
        return new Rect2i(leftPos + DiscardFilterMenu.GRID_X - 1, topPos + DiscardFilterMenu.GRID_Y - 1, GRID_W, GRID_H);
    }

    /** 見本を一覧に足す。 */
    public void add(ItemStack stack) {
        if (!stack.isEmpty()) press(DiscardFilterMenu.ADD + BuiltInRegistries.ITEM.getId(stack.getItem()));
    }

    private boolean press(int button) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        return true;
    }

    // ------------------------------------------------------------------ ステーションの画面との行き来

    @Override
    protected boolean railUsed(int row) { return row == GuiFrame.RAIL_SETTINGS && menu.fromStation(); }

    @Override
    protected boolean railConnected(int row) { return railUsed(row); }

    @Override
    protected void drawRail(GuiGraphicsExtractor g, int row, int x, int y, boolean hover) {
        g.item(new ItemStack(menu.converts() ? io.github.genichimaruo.singulo.registry.SinguloItems.MASS_PELLET_MODULE.get()
                : io.github.genichimaruo.singulo.registry.SinguloItems.DISCARD_FILTER_MODULE.get()), x, y);
    }

    @Override
    protected Component railTooltip(int row) { return label("back"); }

    @Override
    protected boolean clickRail(int row, int button) { return button == 0 && press(DiscardFilterMenu.BACK); }

    @Override
    public void onClose() {
        if (menu.fromStation() && !closing) {
            closing = true;
            press(DiscardFilterMenu.BACK);
        } else super.onClose();
    }

    // ------------------------------------------------------------------ 描画

    @Override
    protected int headerReserved() { return font.width(count()) + 4; }

    private boolean armed(int button) { return armed == button && net.minecraft.util.Util.getMillis() < armedUntil; }
    private boolean canPress(int button) {
        return button == DiscardFilterMenu.RESET ? !menu.whitelist() && menu.changed() : menu.listed() > 0;
    }

    private void modeButton(GuiGraphicsExtractor g, int mx, int my, int x, boolean whitelist) {
        String key = whitelist ? "whitelist" : "blacklist";
        Panel.labelButton(g, font, skin, leftPos + x, topPos + ROW_Y, MODE_W, ROW_H, label(key), menu.whitelist() == whitelist ? Panel.Press.ON
                : isHovering(x, ROW_Y, MODE_W, ROW_H, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        area(x, ROW_Y, MODE_W, ROW_H, List.of(label(key), effect(key + "_hint").copy().withStyle(ChatFormatting.GRAY)));
    }

    private void listButton(GuiGraphicsExtractor g, int mx, int my, int x, int button, String key) {
        boolean active = canPress(button), confirm = active && armed(button);
        Panel.labelButton(g, font, skin, leftPos + x, topPos + ROW_Y, SMALL_W, ROW_H, confirm ? label(key).copy().withStyle(ChatFormatting.RED) : label(key),
                !active ? Panel.Press.DISABLED : isHovering(x, ROW_Y, SMALL_W, ROW_H, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        area(x, ROW_Y, SMALL_W, ROW_H, List.of(label(confirm ? "confirm" : key + "_hint")));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
        clearStats();
        drawFrame(g, mx, my);
        modeButton(g, mx, my, 8, false);
        modeButton(g, mx, my, 8 + MODE_W, true);
        listButton(g, mx, my, RESET_X, DiscardFilterMenu.RESET, "reset");
        listButton(g, mx, my, CLEAR_X, DiscardFilterMenu.CLEAR, "clear");
        for (int i = 0; i < DiscardFilter.LIMIT; i++) {
            var slot = menu.getSlot(i);
            Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
            if (!slot.hasItem() && menu.getCarried().isEmpty()) area(slot.x - 1, slot.y - 1, 18, 18, List.of(label("add_hint"), label("shift_hint")));
        }
        if (menu.listed() == 0) {
            int y = topPos + DiscardFilterMenu.GRID_Y + 2 * 18 - 1;
            Panel.well(g, skin, leftPos + DiscardFilterMenu.GRID_X + 17, y, GRID_W - 36, 17);
            AndroidStationScreen.fitCentered(g, font, effect(mode() + "_empty"), leftPos + DiscardFilterMenu.GRID_X + 20, y + 5, GRID_W - 42, 0xFFDBF2F4);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractLabels(g, mouseX, mouseY);
        g.text(font, count(), imageWidth - 6 - font.width(count()), titleLabelY, skin.dim(), false);
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = super.getTooltipFromContainerItem(stack);
        if (hoveredSlot == null || hoveredSlot.index >= DiscardFilter.LIMIT) return lines;
        var all = new ArrayList<>(lines);
        all.add(label("remove_hint").copy().withStyle(ChatFormatting.GRAY));
        return all;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float dt) {
        super.extractRenderState(g, mouseX, mouseY, dt);
        if (!renderFrameTooltips(g, mouseX, mouseY) && !renderStatTooltips(g, mouseX, mouseY)) extractTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y(); int button = event.button();
        if (button == 0) {
            for (boolean whitelist : new boolean[]{false, true}) {
                if (menu.whitelist() != whitelist && isHovering(whitelist ? 8 + MODE_W : 8, ROW_Y, MODE_W, ROW_H, mx, my)) {
                    armed = -1;
                    return press(whitelist ? DiscardFilterMenu.WHITELIST : DiscardFilterMenu.BLACKLIST);
                }
            }
            for (int action : new int[]{DiscardFilterMenu.RESET, DiscardFilterMenu.CLEAR}) {
                if (!isHovering(action == DiscardFilterMenu.RESET ? RESET_X : CLEAR_X, ROW_Y, SMALL_W, ROW_H, mx, my) || !canPress(action)) continue;
                if (armed(action)) {
                    armed = -1;
                    return press(action);
                }
                armed = action;
                armedUntil = net.minecraft.util.Util.getMillis() + CONFIRM_MS;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
