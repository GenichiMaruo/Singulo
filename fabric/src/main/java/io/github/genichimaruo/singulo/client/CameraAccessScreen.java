package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity.Access;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraNetwork;
import io.github.genichimaruo.singulo.camera.CameraTransportWire.AccessRequest;
import io.github.genichimaruo.singulo.camera.CameraTransportWire.Settings;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Single-device owner settings from the original 1.21.1 screen. Saved permit lists are read-only. */
public final class CameraAccessScreen extends Screen {
    private static final List<Integer> RANGES = List.of(8, 16, 32, 64, 128);
    private static final int MARGIN = 8, FIELD = 64, ROW = 20, panelWidth = 176;
    private static final GuiSkin SKIN = GuiSkin.STANDARD;
    private final long token;
    private final CameraBlockEntity device;
    private final boolean hasRange;
    private final int panelHeight;
    private Access view, operate;
    private String name;
    private int range;
    private boolean permissions, sent;

    public CameraAccessScreen(long token, CameraBlockEntity device) {
        super(device.getBlockState().getBlock().getName());
        this.token = token;
        this.device = device;
        hasRange = !(device instanceof CameraControllerBlockEntity);
        panelHeight = hasRange ? 174 : 154;
        name = device.displayName();
        range = device.range();
        view = device.viewing();
        operate = device.operating();
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("gui.singulo.camera." + key, args);
    }

    static Component access(Access value) {
        return label("access." + value.name().toLowerCase(Locale.ROOT));
    }

    private int left() { return (width - panelWidth) / 2; }
    private int top() { return (height - panelHeight) / 2; }
    private int contentWidth() { return panelWidth - 2 * MARGIN; }
    private int columnWidth() { return (contentWidth() - 4) / 2; }
    private int accessY() { return hasRange ? 61 : 41; }
    private int footerY() { return panelHeight - 23; }
    @Override public boolean isPauseScreen() { return false; }

    private boolean valid() {
        var player = minecraft.player;
        return player != null && player.isAlive() && !player.isSpectator() && !device.isRemoved()
                && minecraft.level == device.getLevel() && device.canManage(player) && player.mayBuild()
                && minecraft.level.isLoaded(device.getBlockPos()) && minecraft.level.getBlockEntity(device.getBlockPos()) == device
                && player.canInteractWithBlock(device.getBlockPos(), 1.0);
    }

    @Override public void tick() {
        if (!valid()) super.onClose();
    }

    @Override public void onClose() {
        if (permissions && valid()) {
            permissions = false;
            rebuildWidgets();
        } else super.onClose();
    }

    @Override public void removed() {
        if (!sent && minecraft.getConnection() != null && ClientPlayNetworking.canSend(AccessRequest.TYPE))
            ClientPlayNetworking.send(new AccessRequest(token, null));
        super.removed();
    }

    private Button button(int x, int y, int w, Component text, Button.OnPress press) {
        return button(x, y, w, text, false, press);
    }

    private Button button(int x, int y, int w, Component text, boolean selected, Button.OnPress press) {
        return addRenderableWidget(new Button(left() + x, top() + y, w, 17, text, press, label -> label.get()) {
            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                Panel.Press state = !active ? Panel.Press.DISABLED : selected ? Panel.Press.ON
                        : isHoveredOrFocused() ? Panel.Press.HOVER : Panel.Press.NORMAL;
                Panel.quietLabelButton(g, font, SKIN, getX(), getY(), width, height, getMessage(), state);
            }
        });
    }

    @Override protected void init() {
        if (permissions) {
            accessList();
            return;
        }
        int fieldWidth = panelWidth - MARGIN - FIELD;
        var input = addRenderableWidget(new EditBox(font, left() + FIELD, top() + 22, fieldWidth, 16, label("name")));
        input.setMaxLength(24);
        input.setValue(name);
        input.setResponder(value -> name = value);
        if (hasRange) {
            button(FIELD, 41, fieldWidth, distance(), b -> {
                var ranges = RANGES;
                range = ranges.get((ranges.indexOf(range) + 1) % ranges.size());
                b.setMessage(distance());
            }).setTooltip(Tooltip.create(label("cap", CameraNetwork.limit())));
        }
        Button.OnPress choose = b -> { permissions = true; rebuildWidgets(); };
        int y = accessY();
        button(FIELD, y, fieldWidth, access(view).copy().append("  ▶"), choose);
        button(FIELD, y + ROW, fieldWidth, access(operate).copy().append("  ▶"), choose);
        int col = columnWidth();
        button(MARGIN, footerY(), col, Component.translatable("gui.cancel"), b -> onClose());
        button(MARGIN + col + 4, footerY(), col, label("apply"), b -> {
            if (valid() && !sent && ClientPlayNetworking.canSend(AccessRequest.TYPE)) {
                sent = true;
                ClientPlayNetworking.send(new AccessRequest(token, new Settings(name, range, view, operate)));
            }
            onClose();
        });
    }

    private Component distance() {
        return Component.literal(range + " m" + (range > CameraNetwork.limit() ? " → " + CameraNetwork.limit() + " m" : ""));
    }

    private Component roster() {
        return label("permit.keep", device.memberCount());
    }

    private void accessList() {
        int col = columnWidth();
        for (var mode : Access.values()) {
            if (mode == Access.PERMIT) continue;
            int y = 35 + ROW * mode.ordinal();
            button(MARGIN, y, col, access(mode), view == mode, b -> { view = mode; rebuildWidgets(); });
            button(MARGIN + col + 4, y, col, access(mode), operate == mode, b -> { operate = mode; rebuildWidgets(); });
        }
        button(MARGIN, footerY(), contentWidth(), Component.translatable("gui.done"), b -> onClose());
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        super.renderBackground(g, mx, my, partial);
        int x = left(), y = top();
        Panel.frame(g, SKIN, x, y, panelWidth, panelHeight);
        Panel.header(g, SKIN, x, y, panelWidth);
        Panel.groove(g, SKIN, x + MARGIN, y + footerY() - 5, contentWidth());
        SharedGuiText.fit(g, font, title, x + MARGIN, y + 6, contentWidth(), SKIN.text());
        if (permissions) {
            int col = columnWidth();
            SharedGuiText.fitCentered(g, font, label("viewing"), x + MARGIN, y + 23, col, SKIN.text());
            SharedGuiText.fitCentered(g, font, label("operating"), x + MARGIN + col + 4, y + 23, col, SKIN.text());
            SharedGuiText.fitCentered(g, font, roster(), x + MARGIN, y + 116, contentWidth(), SKIN.dim());
            if (hasRange) owner(g, x, y);
            return;
        }
        caption(g, "name", x, y + 26);
        if (hasRange) caption(g, "transmit", x, y + 45);
        int start = y + accessY();
        caption(g, "viewing", x, start + 4);
        caption(g, "operating", x, start + ROW + 4);
        if (device.memberCount() > 0) caption(g, "permit", x, start + 2 * ROW + 4);
        if (device.memberCount() > 0) SharedGuiText.fit(g, font, roster(),
                x + FIELD, start + 2 * ROW + 4, panelWidth - FIELD - MARGIN, SKIN.text());
        owner(g, x, y);
    }

    private void caption(GuiGraphics g, String key, int x, int y) {
        SharedGuiText.fit(g, font, label(key), x + MARGIN, y, FIELD - MARGIN - 3, SKIN.text());
    }

    private void owner(GuiGraphics g, int x, int y) {
        SharedGuiText.fit(g, font, device.ownerName().isEmpty() ? label("unclaimed") : label("owner", device.ownerName()),
                x + MARGIN, y + panelHeight - 40, contentWidth(), SKIN.dim());
    }
}
