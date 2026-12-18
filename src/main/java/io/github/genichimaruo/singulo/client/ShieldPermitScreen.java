package io.github.genichimaruo.singulo.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import io.github.genichimaruo.singulo.item.ShieldPermitEdit;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.item.ShieldPermitItem.Member;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** 許可証の名簿とコピー先を下書きし、保存時だけサーバーにまとめて送る。 */
public final class ShieldPermitScreen extends Screen {
    private static final int W = 176, H = 190, MARGIN = 7, INNER = W - 2 * MARGIN;
    private static final int COLUMN = (INNER - 4) / 2, ROWS = 5, ROW = 17;
    private static final int LIST_Y = 58, LIST_H = ROWS * ROW + 2, ACTION_W = 54;
    private static final int COPY_Y = LIST_Y + LIST_H + 2, FOOTER = H - 22;
    private static final GuiSkin SKIN = GuiSkin.STANDARD;
    private final LocalPlayer player;
    private final int slot;
    private final long fingerprint;
    private final Map<UUID, Member> members = new LinkedHashMap<>();
    private final Control[] actions = new Control[ROWS];
    private Control registered, onlineTab, prev, next, copy, save;
    private PermitActionButton clear;
    private List<Member> online = List.of(), filtered = List.of();
    private String query = "";
    private boolean showOnline;
    private int page, ticks, copySlot = -1;
    private long copyFingerprint;

    private ShieldPermitScreen(LocalPlayer player, int slot, ItemStack stack, @Nullable Player target) {
        super(stack.getHoverName());
        this.player = player;
        this.slot = slot;
        fingerprint = ShieldPermitItem.fingerprint(stack);
        for (Member member : ShieldPermitItem.members(stack)) members.put(member.id(), member);
        showOnline = members.isEmpty() && target == null;
        include(player);
        if (target != null) {
            include(target);
            page = Math.max(0, List.copyOf(members.keySet()).indexOf(target.getUUID())) / ROWS;
        }
    }

    private void include(Player person) {
        members.put(person.getUUID(), new Member(person.getUUID(), person.getGameProfile().name()));
    }

    public static void open(InteractionHand hand, @Nullable Player target) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || player.isSpectator()) return;
        int slot = hand == InteractionHand.MAIN_HAND ? player.getInventory().getSelectedSlot() : Inventory.SLOT_OFFHAND;
        var stack = ShieldPermitItem.slot(player, slot);
        if (!stack.isEmpty()) mc.setScreen(new ShieldPermitScreen(player, slot, stack, target));
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("gui.singulo.permit." + key, args);
    }

    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        registered = button(MARGIN, 20, COLUMN, Component.empty(), b -> tab(false));
        onlineTab = button(W - MARGIN - COLUMN, 20, COLUMN, Component.empty(), b -> tab(true));
        var search = addRenderableWidget(new EditBox(font, left() + MARGIN, top() + 39, 86, ROW, label("search")));
        search.setHint(label("search"));
        search.setMaxLength(32);
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            page = 0;
            refresh();
        });
        prev = button(96, 39, 17, Component.literal("◀"), b -> changePage(-1));
        next = button(W - MARGIN - 17, 39, 17, Component.literal("▶"), b -> changePage(1));
        for (int i = 0; i < ROWS; i++) {
            int row = i;
            actions[i] = button(W - MARGIN - 2 - ACTION_W, LIST_Y + 1 + i * ROW, ACTION_W,
                    Component.empty(), b -> toggle(row));
        }
        copy = button(MARGIN, COPY_Y, INNER, Component.empty(), b ->
                PermitPickerScreen.open(this, true, slot, this::selectCopy));
        clear = addRenderableWidget(new PermitActionButton(left() + W - MARGIN - PermitActionButton.WIDTH,
                top() + COPY_Y, label("uncopy"), false, b -> selectCopy(-1)));
        button(MARGIN, FOOTER, COLUMN, Component.translatable("gui.cancel"), b -> onClose());
        save = button(W - MARGIN - COLUMN, FOOTER, COLUMN, Component.empty(), b -> submit());
        save.highlight = true;
        online = onlinePlayers();
        refresh();
    }

    private List<Member> onlinePlayers() {
        return player.connection.getListedOnlinePlayers().stream()
                .map(info -> new Member(info.getProfile().id(), info.getProfile().name()))
                .sorted(Comparator.comparing(Member::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private void tab(boolean online) {
        showOnline = online;
        page = 0;
        refresh();
    }

    private void changePage(int delta) {
        page += delta;
        refresh();
    }

    private void toggle(int row) {
        Member member = filtered.get(page * ROWS + row);
        if (members.remove(member.id()) == null) members.put(member.id(), member);
        refresh();
    }

    private void selectCopy(int index) {
        copySlot = index;
        copyFingerprint = index < 0 ? 0 : ShieldPermitItem.fingerprint(ShieldPermitItem.slot(player, index));
        refresh();
    }

    private boolean current(int index, long expected) {
        var stack = ShieldPermitItem.slot(player, index);
        return !stack.isEmpty() && ShieldPermitItem.fingerprint(stack) == expected;
    }

    private void submit() {
        if (!current(slot, fingerprint) || copySlot >= 0 && !current(copySlot, copyFingerprint)) return;
        ClientPacketDistributor.sendToServer(new ShieldPermitEdit(slot, fingerprint,
                List.copyOf(members.keySet()), copySlot, copyFingerprint));
        onClose();
    }

    private int pages() { return Math.max(1, (filtered.size() + ROWS - 1) / ROWS); }

    private void refresh() {
        String needle = query.strip().toLowerCase(Locale.ROOT);
        filtered = (showOnline ? online : members.values()).stream()
                .filter(member -> member.name().toLowerCase(Locale.ROOT).contains(needle)).toList();
        page = Math.clamp(page, 0, pages() - 1);
        prev.active = page > 0;
        next.active = page + 1 < pages();
        registered.highlight = !showOnline;
        registered.setMessage(label("members", members.size()));
        onlineTab.highlight = showOnline;
        onlineTab.setMessage(label("online", online.size()));
        for (int i = 0; i < ROWS; i++) {
            var button = actions[i];
            int index = page * ROWS + i;
            button.visible = index < filtered.size();
            if (!button.visible) continue;
            UUID id = filtered.get(index).id();
            boolean self = id.equals(player.getUUID());
            boolean added = members.containsKey(id);
            button.setMessage(label(self ? "self" : added ? "remove" : "add"));
            button.active = !self && (added || members.size() < ShieldPermitEdit.MAX_MEMBERS);
            button.highlight = !added;
        }
        clear.visible = copySlot >= 0;
        copy.setWidth(clear.visible ? INNER - PermitActionButton.WIDTH - 3 : INNER);
        copy.setMessage(clear.visible ? label("target", PermitPickerScreen.slotName(copySlot)) : label("copy"));
        save.setMessage(label(clear.visible ? "save_copy" : "save"));
        save.active = members.size() <= ShieldPermitEdit.MAX_MEMBERS && (!clear.visible || current(copySlot, copyFingerprint));
    }

    @Override
    public void tick() {
        if (minecraft.player != player || !player.isAlive() || player.isSpectator()
                || slot != Inventory.SLOT_OFFHAND && player.getInventory().getSelectedSlot() != slot
                || ShieldPermitItem.slot(player, slot).isEmpty()) {
            onClose();
            return;
        }
        // 大きな名簿を毎 tick 読み直さない。確定時には毎回照合する。
        if (++ticks % 20 == 0) {
            if (!current(slot, fingerprint)) {
                onClose();
                return;
            }
            online = onlinePlayers();
            refresh();
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (!Panel.inside(mx, my, left() + MARGIN, top() + LIST_Y, INNER, LIST_H))
            return super.mouseScrolled(mx, my, dx, dy);
        changePage(-(int) Math.signum(dy));
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partial) {
        super.extractBackground(g, mx, my, partial);
        int x = left(), y = top();
        Panel.frame(g, SKIN, x, y, W, H);
        Panel.header(g, SKIN, x, y, W);
        var source = PermitPickerScreen.slotName(slot);
        int sourceWidth = Math.min(70, font.width(source));
        AndroidStationScreen.fit(g, font, title, x + 8, y + 6, W - 20 - sourceWidth, SKIN.text());
        AndroidStationScreen.fit(g, font, source, x + W - 8 - sourceWidth, y + 6, sourceWidth, SKIN.dim());
        int pageX = prev.getX() + prev.getWidth() + 1;
        AndroidStationScreen.fitCentered(g, font, Component.literal((page + 1) + "/" + pages()),
                pageX, prev.getY() + 4, next.getX() - pageX - 1, SKIN.text());
        Panel.sheet(g, SKIN, x + MARGIN, y + LIST_Y, INNER, LIST_H);
        if (filtered.isEmpty()) AndroidStationScreen.fitCentered(g, font, label("none"),
                x + MARGIN + 4, y + LIST_Y + (LIST_H - font.lineHeight) / 2, INNER - 8, SKIN.dim());
        for (int i = 0; i < ROWS && i + page * ROWS < filtered.size(); i++) {
            Member person = filtered.get(i + page * ROWS);
            int rowY = actions[i].getY();
            if (i % 2 == 0) g.fill(x + MARGIN + 1, rowY, x + W - MARGIN - 1, rowY + ROW, SKIN.plate());
            var info = player.connection.getPlayerInfo(person.id());
            var skin = info == null ? DefaultPlayerSkin.get(person.id()) : info.getSkin();
            var texture = skin.body().texturePath();
            int faceX = x + MARGIN + 3, faceY = rowY + 2;
            g.blit(texture, faceX, faceY, faceX + 13, faceY + 13, 8F / 64, 16F / 64, 8F / 64, 16F / 64);
            g.blit(texture, faceX, faceY, faceX + 13, faceY + 13, 40F / 64, 48F / 64, 8F / 64, 16F / 64);
            int nameX = x + MARGIN + 19;
            AndroidStationScreen.fit(g, font, Component.literal(person.name()), nameX, rowY + 4, actions[i].getX() - nameX - 3,
                    info == null ? SKIN.dim() : SKIN.text());
        }
        Panel.groove(g, SKIN, x + MARGIN, y + FOOTER - 3, INNER);
    }

    private Control button(int x, int y, int width, Component text, Button.OnPress press) {
        return addRenderableWidget(new Control(left() + x, top() + y, width, text, press));
    }

    private final class Control extends Button {
        private boolean highlight;

        Control(int x, int y, int width, Component text, OnPress press) {
            super(x, y, width, ROW, text, press, DEFAULT_NARRATION);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float partial) {
            var state = !active ? Panel.Press.DISABLED : isHoveredOrFocused() ? Panel.Press.HOVER
                    : highlight ? Panel.Press.ON : Panel.Press.NORMAL;
            Panel.quietLabelButton(g, font, SKIN, getX(), getY(), width, height, getMessage(), state);
        }
    }
}
