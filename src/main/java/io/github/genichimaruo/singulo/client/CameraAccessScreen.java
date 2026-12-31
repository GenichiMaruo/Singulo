package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.camera.CameraAccess;
import io.github.genichimaruo.singulo.camera.CameraAccess.Permit;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraNetwork;
import io.github.genichimaruo.singulo.camera.CameraSettingsBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraSettingsBlockEntity.Access;
import io.github.genichimaruo.singulo.camera.SurveillanceServerBlockEntity;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import io.github.genichimaruo.singulo.network.SinguloNetwork;

/** 所有者だけが開く設定画面。監視サーバーでは選択した自分のカメラだけをまとめて変更する。 */
public final class CameraAccessScreen extends Screen {
    private static final int MARGIN = 8, FIELD = 64, ROW = 20, ROWS = 5;
    private static final GuiSkin SKIN = GuiSkin.STANDARD;
    private final CameraSettingsBlockEntity device;
    @Nullable private final Screen parent;
    private final boolean server;
    private final boolean hasRange;
    private final int panelWidth, panelHeight;
    private final Set<BlockPos> targets = new LinkedHashSet<>();
    private Access view, operate;
    private Permit permit = Permit.KEEP;
    private String name;
    private int range, page;
    private boolean picking, permissions;
    private int permitSlot = -1;
    private long fingerprint;
    private Component selected;
    private Component permitName;

    private CameraAccessScreen(CameraSettingsBlockEntity device, @Nullable Screen parent) {
        super(device.getBlockState().getBlock().getName());
        this.device = device;
        this.parent = parent;
        server = device instanceof SurveillanceServerBlockEntity;
        hasRange = server || device instanceof CameraBlockEntity;
        // カメラ本体は176×174。制御盤は距離の行を省き、監視サーバーだけ一括設定の行を追加。
        panelWidth = server ? 212 : 176;
        panelHeight = 174 + (server ? ROW : hasRange ? 0 : -ROW);
        name = device.displayName();
        range = device.range();
        view = device.viewing();
        operate = device.operating();
    }

    public static void open(CameraSettingsBlockEntity device) {
        open(device, null);
    }

    static void open(CameraSettingsBlockEntity device, @Nullable Screen parent) {
        Minecraft.getInstance().setScreen(new CameraAccessScreen(device, parent));
    }

    static Tooltip permissionsTip(CameraSettingsBlockEntity device) {
        return Tooltip.create(device.getBlockState().getBlock().getName().copy().append("\n")
                .append(label("viewing")).append("  ").append(access(device.viewing())).append("\n")
                .append(label("operating")).append("  ").append(access(device.operating())));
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
                && minecraft.level == device.getLevel() && device.canManage(player)
                && player.canReach(device.getBlockPos(), 1.0);
    }

    @Override public void tick() {
        if (!valid()) super.onClose();
    }

    @Override public void onClose() {
        if (!valid()) {
            super.onClose();
        } else if (picking || permissions) {
            picking = permissions = false;
            rebuildWidgets();
        } else {
            minecraft.setScreen(parent);
        }
    }

    private Button button(int x, int y, int w, Component text, Button.OnPress press) {
        return button(x, y, w, text, false, press);
    }

    private Button button(int x, int y, int w, Component text, boolean selected, Button.OnPress press) {
        return addRenderableWidget(new PanelButton(left() + x, top() + y, w, text, press, selected));
    }

    private final class PanelButton extends Button {
        private final boolean selected;

        private PanelButton(int px, int py, int buttonWidth, Component caption, Button.OnPress action, boolean selected) {
            super(px, py, buttonWidth, 17, caption, action, DEFAULT_NARRATION);
            this.selected = selected;
        }

            @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                Panel.Press state = !active ? Panel.Press.DISABLED : selected ? Panel.Press.ON
                        : isHoveredOrFocused() ? Panel.Press.HOVER : Panel.Press.NORMAL;
                Panel.quietLabelButton(g, font, SKIN, getX(), getY(), width, height, getMessage(), state);
            }
    }

    @Override protected void init() {
        if (permissions) {
            accessList();
            return;
        }
        if (picking) {
            cameraList();
            return;
        }
        int fieldWidth = panelWidth - MARGIN - FIELD;
        var input = addRenderableWidget(new EditBox(font, left() + FIELD, top() + 22, fieldWidth, 16, label("name")));
        input.setMaxLength(CameraAccess.MAX_NAME);
        input.setValue(name);
        input.setResponder(value -> name = value);
        if (hasRange) {
            button(FIELD, 41, fieldWidth, distance(), b -> {
                var ranges = CameraAccess.RANGES;
                range = ranges.get((ranges.indexOf(range) + 1) % ranges.size());
                b.setMessage(distance());
            }).setTooltip(Tooltip.create(label("cap", CameraNetwork.limit())));
        }
        Button.OnPress choose = b -> { permissions = true; rebuildWidgets(); };
        int y = accessY();
        button(FIELD, y, fieldWidth, access(view).copy().append("  ▶"), choose);
        button(FIELD, y + ROW, fieldWidth, access(operate).copy().append("  ▶"), choose);
        int permitY = y + 2 * ROW;
        var picker = button(FIELD, permitY, fieldWidth - PermitActionButton.WIDTH - 3,
                Component.translatable("gui.singulo.permit.choose"), b -> PermitPickerScreen.open(this, false, -1, this::selectPermit));
        picker.setTooltip(Tooltip.create(permit == Permit.READ ? permitName.copy().append("\n").append(label("permit.tip"))
                : label("permit.tip")));
        boolean undo = permit != Permit.KEEP;
        var action = undo ? label("permit.keep", device.memberCount()) : label("permit.clear");
        var reset = addRenderableWidget(new PermitActionButton(left() + panelWidth - MARGIN - PermitActionButton.WIDTH,
                top() + permitY, action, undo, b -> {
                    permit = undo ? Permit.KEEP : Permit.CLEAR;
                    permitSlot = -1;
                    fingerprint = 0;
                    rebuildWidgets();
                }));
        reset.active = undo || device.memberCount() > 0;
        if (server) button(MARGIN, permitY + 31, contentWidth(), label("targets", targets.size()), b -> {
            picking = true;
            rebuildWidgets();
        }).setTooltip(Tooltip.create(label("batch.tip")));
        int col = columnWidth();
        button(MARGIN, footerY(), col, Component.translatable("gui.cancel"), b -> onClose());
        var apply = button(MARGIN + col + 4, footerY(), col, label("apply"), b -> {
            SinguloNetwork.sendToServer(new CameraAccess(device.getBlockPos(), name, range, view, operate,
                    permit, permitSlot, fingerprint, List.copyOf(targets)));
            onClose();
        });
        if (!targets.isEmpty()) apply.setTooltip(Tooltip.create(label("batch.tip")));
    }

    private Component distance() {
        return Component.literal(range + " m" + (range > CameraNetwork.limit() ? " → " + CameraNetwork.limit() + " m" : ""));
    }

    private Component roster() {
        return switch (permit) {
            case KEEP -> label("permit.keep", device.memberCount());
            case CLEAR -> label("permit.clear");
            case READ -> selected;
        };
    }

    private void selectPermit(int index) {
        var stack = ShieldPermitItem.slot(minecraft.player, index);
        if (stack.isEmpty()) return;
        permit = Permit.READ;
        permitSlot = index;
        fingerprint = ShieldPermitItem.fingerprint(stack);
        permitName = stack.getHoverName();
        selected = PermitPickerScreen.slotName(index).copy()
                .append("  ").append(label("permit.read", ShieldPermitItem.members(stack).size()));
        rebuildWidgets();
    }

    private void accessList() {
        int col = columnWidth();
        for (var mode : Access.values()) {
            int y = 35 + ROW * mode.ordinal();
            var viewing = button(MARGIN, y, col, access(mode), view == mode, b -> { view = mode; rebuildWidgets(); });
            var operating = button(MARGIN + col + 4, y, col, access(mode), operate == mode, b -> { operate = mode; rebuildWidgets(); });
            if (mode == Access.PERMIT) {
                viewing.setTooltip(Tooltip.create(label("permit.tip")));
                operating.setTooltip(Tooltip.create(label("permit.tip")));
            }
        }
        button(MARGIN, footerY(), contentWidth(), Component.translatable("gui.done"), b -> onClose());
    }

    private void cameraList() {
        var cameras = CameraNetwork.discover(minecraft.level, device.getBlockPos()).stream()
                .filter(camera -> camera.owns(minecraft.player)).toList();
        int last = Math.max(0, (cameras.size() - 1) / ROWS);
        page = Math.min(page, last);
        button(MARGIN, 22, 24, Component.literal("◀"), b -> { page--; rebuildWidgets(); }).active = page > 0;
        button(panelWidth - MARGIN - 24, 22, 24, Component.literal("▶"), b -> { page++; rebuildWidgets(); }).active = page < last;
        for (int row = 0; row < ROWS && row + ROWS * page < cameras.size(); row++) {
            var camera = cameras.get(row + ROWS * page);
            BlockPos pos = camera.getBlockPos();
            String id = camera.displayName().isBlank() ? camera.getBlockState().getBlock().getName().getString() : camera.displayName();
            String prefix = targets.contains(pos) ? "[+] " : "[  ] ";
            String offset = "   " + pos.subtract(device.getBlockPos()).toShortString();
            int nameWidth = Math.max(0, contentWidth() - font.width(prefix + offset) - 8);
            Component text = Component.literal(prefix + font.plainSubstrByWidth(id, nameWidth) + offset);
            button(MARGIN, 42 + row * ROW, contentWidth(), text, targets.contains(pos), b -> {
                if (!targets.remove(pos) && targets.size() < CameraAccess.MAX_TARGETS) targets.add(pos);
                rebuildWidgets();
            }).setTooltip(Tooltip.create(Component.literal(id + "   " + pos.toShortString())));
        }
        int col = columnWidth();
        button(MARGIN, 143, col, label("all"), b -> {
            cameras.stream().limit(CameraAccess.MAX_TARGETS).map(CameraBlockEntity::getBlockPos)
                    .takeWhile(pos -> targets.size() < CameraAccess.MAX_TARGETS).forEach(targets::add);
            rebuildWidgets();
        });
        button(MARGIN + col + 4, 143, col, label("none"), b -> { targets.clear(); rebuildWidgets(); });
        button(MARGIN, footerY(), contentWidth(), Component.translatable("gui.done"), b -> onClose());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override public void renderBackground(GuiGraphics g) {
        super.renderBackground(g);
        int x = left(), y = top();
        Panel.frame(g, SKIN, x, y, panelWidth, panelHeight);
        Panel.header(g, SKIN, x, y, panelWidth);
        Panel.groove(g, SKIN, x + MARGIN, y + footerY() - 5, contentWidth());
        AndroidStationScreen.fit(g, font, title, x + MARGIN, y + 6, contentWidth(), SKIN.text());
        if (permissions) {
            int col = columnWidth();
            AndroidStationScreen.fitCentered(g, font, label("viewing"), x + MARGIN, y + 23, col, SKIN.text());
            AndroidStationScreen.fitCentered(g, font, label("operating"), x + MARGIN + col + 4, y + 23, col, SKIN.text());
            AndroidStationScreen.fitCentered(g, font, roster(), x + MARGIN, y + 116, contentWidth(), SKIN.dim());
            if (hasRange) owner(g, x, y);
            return;
        }
        if (picking) {
            AndroidStationScreen.fitCentered(g, font, label("targets", targets.size()), x + 35, y + 26, panelWidth - 70, SKIN.text());
            return;
        }
        caption(g, "name", x, y + 26);
        if (hasRange) caption(g, "transmit", x, y + 45);
        int start = y + accessY();
        caption(g, "viewing", x, start + 4);
        caption(g, "operating", x, start + ROW + 4);
        caption(g, "permit", x, start + 2 * ROW + 4);
        AndroidStationScreen.fitCentered(g, font, roster(), x + MARGIN, start + 3 * ROW, contentWidth(), SKIN.text());
        owner(g, x, y);
    }

    private void caption(GuiGraphics g, String key, int x, int y) {
        AndroidStationScreen.fit(g, font, label(key), x + MARGIN, y, FIELD - MARGIN - 3, SKIN.text());
    }

    private void owner(GuiGraphics g, int x, int y) {
        AndroidStationScreen.fit(g, font, device.ownerName().isEmpty() ? label("unclaimed") : label("owner", device.ownerName()),
                x + MARGIN, y + panelHeight - 40, contentWidth(), SKIN.dim());
    }
}
