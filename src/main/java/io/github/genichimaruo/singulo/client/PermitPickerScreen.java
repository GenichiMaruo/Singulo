package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.item.ShieldPermitItem.Member;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;

/** 持ち物を動かさずに、コピー先または機器へ読み込む許可証を選ぶ。 */
final class PermitPickerScreen extends Screen {
    private static final int W = 176, H = 166, PER_PAGE = 6;
    private static final int SLOT = 18, MARGIN = (W - 9 * SLOT) / 2;
    private static final int FOOTER = H - 23, HOTBAR = FOOTER - SLOT - 3, GRID = HOTBAR - 3 * SLOT - 3;
    private static final GuiSkin SKIN = GuiSkin.STANDARD;
    private final Screen parent;
    private final Player player;
    private final boolean blank;
    private final int excluded;
    private final IntConsumer select;
    private final ItemStack[] cards = new ItemStack[Inventory.SLOT_OFFHAND + 1];
    private int slot = -1, page;
    private List<Member> members = List.of();

    private PermitPickerScreen(Screen parent, Player player, boolean blank, int excluded, IntConsumer select) {
        super(label(blank ? "copy" : "choose"));
        this.parent = parent;
        this.player = player;
        this.blank = blank;
        this.excluded = excluded;
        this.select = select;
    }

    static void open(Screen parent, boolean blank, int excludedSlot, IntConsumer select) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.setScreen(new PermitPickerScreen(parent, mc.player, blank, excludedSlot, select));
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("gui.singulo.permit." + key, args);
    }

    static Component slotName(int slot) {
        if (slot == Inventory.SLOT_OFFHAND) return label("offhand");
        return slot < 9 ? label("hotbar", slot + 1) : label("inventory", slot - 8);
    }

    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }

    @Override
    protected void init() {
        int first = -1;
        for (int i = 0; i < cards.length; i++) {
            if (i >= Inventory.INVENTORY_SIZE && i != Inventory.SLOT_OFFHAND) continue;
            var stack = ShieldPermitItem.slot(player, i);
            cards[i] = stack.copy();
            boolean offhand = i == Inventory.SLOT_OFFHAND;
            int x = MARGIN + (offhand ? 0 : SLOT * (i % 9));
            int y = offhand ? FOOTER : i < 9 ? HOTBAR : GRID + SLOT * (i / 9 - 1);
            boolean available = i != excluded && !stack.isEmpty() && ShieldPermitItem.members(stack).isEmpty() == blank;
            if (available && first < 0) first = i;
            if (!available && slot == i) slot = -1;
            addRenderableWidget(new Card(i, x, y, available));
        }
        if (slot == -1) slot = first;
        members = slot < 0 ? List.of() : ShieldPermitItem.members(cards[slot]);
        page = net.minecraft.util.Mth.clamp(page, 0, Math.max(0, members.size() - 1) / PER_PAGE);
        if (members.size() > PER_PAGE) {
            button(91, 3, 17, 14, Component.literal("◀"), b -> { page--; rebuildWidgets(); }).active = page > 0;
            button(152, 3, 17, 14, Component.literal("▶"), b -> { page++; rebuildWidgets(); }).active = (page + 1) * PER_PAGE < members.size();
        }
        button(29, FOOTER, 58, 18, Component.translatable("gui.cancel"), b -> onClose());
        button(91, FOOTER, 78, 18, label("select"), b -> {
            if (slot < 0 || !ItemStack.matches(cards[slot], ShieldPermitItem.slot(player, slot))) {
                slot = -1;
                rebuildWidgets();
                return;
            }
            minecraft.setScreen(parent);
            select.accept(slot);
        }).active = slot >= 0;
    }

    @Override public void tick() {
        if (minecraft.player != player || player.isSpectator() || !player.isAlive()) {
            minecraft.setScreen(null);
            return;
        }
        for (int i = 0; i < cards.length; i++) {
            if (cards[i] != null && !ItemStack.matches(cards[i], ShieldPermitItem.slot(player, i))) {
                rebuildWidgets();
                break;
            }
        }
    }

    private final class Card extends Button {
        private final int index;

        Card(int index, int x, int y, boolean available) {
            super(PermitPickerScreen.this.left() + x, PermitPickerScreen.this.top() + y, SLOT, SLOT, slotName(index),
                    b -> { slot = index; page = 0; rebuildWidgets(); }, text -> text.get());
            this.index = index;
            active = available;
            if (!cards[index].isEmpty()) setTooltip(Tooltip.create(cards[index].getHoverName().copy()
                    .append("\n").append(slotName(index)).append("  ").append(label("members", ShieldPermitItem.members(cards[index]).size()))));
            else if (index == Inventory.SLOT_OFFHAND) setTooltip(Tooltip.create(slotName(index)));
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            int x = getX(), y = getY();
            Panel.slot(g, SKIN, x + 1, y + 1);
            ItemStack stack = player.getInventory().getItem(index);
            if (!stack.isEmpty()) {
                g.renderItem(stack, x + 1, y + 1);
            } else if (index == Inventory.SLOT_OFFHAND) {
                var sprite = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD);
                g.blit(x + 1, y + 1, 0, 16, 16, sprite);
            }
            if (!active && !stack.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.fill(x + 1, y + 1, x + 17, y + 17, 0xAB353B42);
                g.pose().popPose();
            }
            if (active) g.renderOutline(x, y, SLOT, SLOT, slot == index ? Panel.AMBER : isHoveredOrFocused() ? 0xFFFFFFFF : Panel.GLOW);
        }
    }

    private Button button(int x, int y, int w, int h, Component text, Button.OnPress press) {
        return addRenderableWidget(new PanelButton(left() + x, top() + y, w, h, text, press));
    }

    private final class PanelButton extends Button {
        private PanelButton(int px, int py, int buttonWidth, int height, Component caption, Button.OnPress action) {
            super(px, py, buttonWidth, height, caption, action, DEFAULT_NARRATION);
        }

            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                var state = !active ? Panel.Press.DISABLED : isHoveredOrFocused() ? Panel.Press.HOVER : Panel.Press.NORMAL;
                Panel.quietLabelButton(g, font, SKIN, getX(), getY(), width, height, getMessage(), state);
            }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override public void renderBackground(GuiGraphics g) {
        super.renderBackground(g);
        int x = left(), y = top();
        Panel.frame(g, SKIN, x, y, W, H);
        Panel.header(g, SKIN, x, y, W);
        AndroidStationScreen.fit(g, font, title, x + 8, y + 6, 81, SKIN.text());
        Panel.groove(g, SKIN, x + MARGIN, y + GRID - 4, W - 2 * MARGIN);
        if (slot < 0) {
            hint(g, label(blank ? "no_blank" : "no_source"), x, y + 20, 40);
            return;
        }
        if (members.size() > PER_PAGE) {
            var pages = Component.literal((page + 1) + "/" + ((members.size() + PER_PAGE - 1) / PER_PAGE));
            AndroidStationScreen.fitCentered(g, font, pages, x + 109, y + 6, 42, SKIN.text());
        } else {
            AndroidStationScreen.fitCentered(g, font, slotName(slot), x + 91, y + 6, 78, SKIN.dim());
        }
        var caption = cards[slot].getHoverName();
        if (blank) {
            AndroidStationScreen.fitCentered(g, font, caption, x + 8, y + 21, W - 16, SKIN.text());
            hint(g, label("blank_hint"), x, y + 31, 29);
            return;
        }
        var count = label("members", members.size());
        int countWidth = Math.min(79, font.width(count));
        AndroidStationScreen.fit(g, font, caption, x + 8, y + 21, W - 20 - countWidth, SKIN.text());
        AndroidStationScreen.fit(g, font, count, x + W - 8 - countWidth, y + 21, countWidth, SKIN.dim());
        Panel.sheet(g, SKIN, x + MARGIN, y + 30, W - 2 * MARGIN, 29);
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < members.size(); i++) {
            var name = members.get(page * PER_PAGE + i).name();
            AndroidStationScreen.fitCentered(g, font, Component.literal(name), x + 9 + (i % 2) * 80,
                    y + 32 + (i / 2) * 9, 78, SKIN.text());
        }
    }

    /** 長い翻訳でも案内文が持ち物欄にかからないようにする。 */
    private void hint(GuiGraphics g, Component text, int x, int y, int height) {
        var lines = font.split(text, W - 18);
        int lineHeight = lines.size() * font.lineHeight;
        float scale = Math.min(1, (float) height / Math.max(1, lineHeight));
        g.pose().pushPose();
        g.pose().translate(x + W / 2, y + (height - lineHeight * scale) / 2, 0);
        g.pose().scale(scale, scale, 1);
        for (int i = 0; i < lines.size(); i++) {
            var line = lines.get(i);
            g.drawString(font, line, -font.width(line) / 2, i * font.lineHeight, SKIN.dim(), false);
        }
        g.pose().popPose();
    }
}
