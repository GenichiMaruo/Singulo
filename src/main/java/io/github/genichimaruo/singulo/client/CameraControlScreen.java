package io.github.genichimaruo.singulo.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraNetwork;
import io.github.genichimaruo.singulo.camera.CameraPreviewPayload;
import io.github.genichimaruo.singulo.camera.CameraSettingsPayload;
import io.github.genichimaruo.singulo.gravity.GravityReceiverBlockEntity;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

/** 角度を手元ですぐ描画し、操作中は各tickの最後の値だけを共有する。「適用」で保存する。 */
public final class CameraControlScreen extends Screen {
    private static final GuiSkin SKIN = GuiSkin.STANDARD;
    private static final int W = 248, ROWS = 3;
    private final CameraControllerBlockEntity controller;
    private final boolean panoramic;
    private final List<BlockPos> cameras = new ArrayList<>();
    private final Control[] rows = new Control[ROWS];
    private final int[] angles = new int[3];
    private final AngleSlider[] sliders;
    private int quality;
    private @Nullable BlockPos selected;
    private boolean available;
    private int scroll, ticks;
    private int lastSent;
    @Nullable private CameraPreviewPayload draft, sent;
    private Control up, down, apply, permissions;
    private Component selection = Component.empty();

    private CameraControlScreen(CameraControllerBlockEntity controller) {
        super(controller.getBlockState().getBlock().getName());
        this.controller = controller;
        panoramic = controller.panoramic();
        selected = controller.cameraPos();
        sliders = new AngleSlider[panoramic ? 3 : 2];
        if (panoramic) {
            angles[0] = controller.yaw();
            angles[1] = controller.pitch();
            angles[2] = controller.roll();
            quality = controller.quality();
        }
    }

    public static void open(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof CameraControllerBlockEntity controller) {
            if (controller.canOperate(mc.player) && controller.canView(mc.player)) mc.setScreen(new CameraControlScreen(controller));
            else if (mc.player != null) mc.player.sendOverlayMessage(label("denied"));
        }
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("gui.singulo.camera." + key, args);
    }

    /** 圏外と権限不足を区別せず、非公開のカメラがあるかどうかは知らせない。 */
    static void drawNoSignal(GuiGraphicsExtractor g, Font font, int x, int y, boolean linked) {
        int initial = Math.min(CameraControllerBlockEntity.RANGE, CameraNetwork.limit());
        AndroidStationScreen.fitCentered(g, font, label(linked ? "offline" : "empty"), x - 60, y - 25, 120, GuiSkin.IDLE);
        AndroidStationScreen.fitCentered(g, font, label("wireless_default", initial), x - 60, y - 11, 120, GuiSkin.IDLE);
        AndroidStationScreen.fitCentered(g, font, label("check_source"), x - 60, y + 3, 120, GuiSkin.IDLE);
        AndroidStationScreen.fitCentered(g, font, label("check_access"), x - 60, y + 15, 120, GuiSkin.IDLE);
    }

    private int left() { return (width - W) / 2; }
    private int panelHeight() { return panoramic ? 224 : 206; }
    private int top() { return (height - panelHeight()) / 2; }

    @Override
    protected void init() {
        setDragging(false);
        int x = left(), y = top();
        permissions = button(x + 180, y + 3, 60, 14, label("permissions"), b -> CameraAccessScreen.open(controller, this));
        up = button(x + 206, y + 22, 16, 15, Component.literal("▲"), b -> scrollTo(scroll - 1));
        down = button(x + 224, y + 22, 16, 15, Component.literal("▼"), b -> scrollTo(scroll + 1));
        for (int i = 0; i < ROWS; i++) {
            int row = i;
            rows[i] = button(x + 142, y + 41 + i * 19, 98, 17, Component.empty(), b -> {
                select(cameras.get(scroll + row));
                adjusted();
            });
        }
        if (panoramic) {
            button(x + 68, y + 117, 104, 15, label("quality." + quality), b -> {
                quality = (quality + 1) % (CameraControllerBlockEntity.MAX_QUALITY + 1);
                b.setMessage(label("quality." + quality));
            }).setTooltip(Tooltip.create(label("quality.tip")));
        }
        button(x + 176, y + 117, 64, 15, label("reset"), b -> {
            for (AngleSlider slider : sliders) slider.setAngle(0);
            adjusted();
        });
        for (int i = 0; i < sliders.length; i++) {
            sliders[i] = addRenderableWidget(new AngleSlider(x + 52, y + 135 + 18 * i, i));
        }
        int bottom = y + panelHeight() - 26;
        button(x + 8, bottom, 72, 18, label("unlink"), b -> send(null)).active = controller.cameraPos() != null;
        button(x + 92, bottom, 72, 18, Component.translatable("gui.cancel"), b -> onClose());
        apply = button(x + 168, bottom, 72, 18, label("apply"), b -> send(selected));
        apply.highlight = true;
        refresh();
        scrollTo(cameras.indexOf(selected) - 1);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (controller.isRemoved() || minecraft.player == null || controller.getLevel() != minecraft.level
                || !controller.canOperate(minecraft.player) || !controller.canView(minecraft.player)
                || !minecraft.player.isWithinBlockInteractionRange(controller.getBlockPos(), 1.0)) {
            onClose();
            return;
        }
        if (++ticks % 20 == 0) refresh();
        if (draft != null && available) {
            boolean unchanged = draft.equals(sent);
            if (unchanged && ticks - lastSent < 20) return;
            ClientPacketDistributor.sendToServer(unchanged ? draft.heartbeat() : draft);
            sent = draft;
            lastSent = ticks;
        }
    }

    private void adjusted() {
        if (available && selected != null) {
            draft = new CameraPreviewPayload(controller.getBlockPos(), selected, angles[0], angles[1], angles[2]);
        }
    }

    /** サーバーから一つ前の角度が返ってきても、操作中のレンズを巻き戻さない。 */
    @Nullable
    static CameraPreviewPayload steering(CameraBlockEntity camera) {
        if (Minecraft.getInstance().screen instanceof CameraControlScreen screen && !screen.panoramic
                && screen.draft != null && camera.getBlockPos().equals(screen.draft.camera())) return screen.draft;
        return null;
    }

    @Nullable
    static CameraPreviewPayload projection(CameraControllerBlockEntity control) {
        return Minecraft.getInstance().screen instanceof CameraControlScreen screen && screen.controller == control
                ? screen.draft : null;
    }

    private void cancelPreview() {
        if (sent != null && minecraft.getConnection() != null && minecraft.level == controller.getLevel()) {
            ClientPacketDistributor.sendToServer(new CameraPreviewPayload(controller.getBlockPos(), null, 0, 0, 0));
        }
        draft = sent = null;
    }

    @Override
    public void removed() {
        // 権限画面を開く間は他の人へのプレビューを止め、戻ったときは選択先・角度・画質を手元に残す。
        cancelPreview();
        super.removed();
    }

    /** 読み込まれている同種のカメラを近い順に並べる。接続先が圏外でも勝手に別のカメラに切り替えない。 */
    private void refresh() {
        var player = minecraft.player;
        var level = minecraft.level;
        if (player == null || level == null) return;
        permissions.visible = player.mayBuild() && !player.isSpectator() && controller.canManage(player);
        if (permissions.visible) permissions.setTooltip(CameraAccessScreen.permissionsTip(controller));
        BlockPos origin = controller.getBlockPos();
        cameras.clear();
        for (var camera : CameraNetwork.discover(level, origin)) {
            if (camera.panoramic() == panoramic && camera.canView(player) && camera.canOperate(player)) {
                cameras.add(camera.getBlockPos());
            }
        }
        select(selected == null && !cameras.isEmpty() ? cameras.getFirst() : selected);
    }

    private void select(@Nullable BlockPos pos) {
        if (pos != null && minecraft.level != null && cameras.contains(pos) && minecraft.level.isLoaded(pos)
                && minecraft.level.getBlockEntity(pos) instanceof CameraBlockEntity camera) {
            if (!panoramic && (!available || !pos.equals(selected))) {
                sliders[0].setAngle(camera.yaw());
                sliders[1].setAngle(camera.pitch());
            }
            Component name = camera.displayName().isBlank() ? camera.getBlockState().getBlock().getName()
                    : Component.literal(camera.displayName());
            selection = name.copy().append("   XYZ   " + pos.toShortString());
            available = true;
        } else {
            selection = Component.empty();
            available = false;
            cancelPreview();
        }
        selected = pos;
        apply.active = available;
        scrollTo(scroll);
    }

    private void scrollTo(int start) {
        scroll = Mth.clamp(start, 0, Math.max(0, cameras.size() - ROWS));
        up.active = scroll > 0;
        down.active = scroll + ROWS < cameras.size();
        for (int i = 0; i < ROWS; i++) {
            Control row = rows[i];
            row.visible = scroll + i < cameras.size();
            if (!row.visible) continue;
            BlockPos pos = cameras.get(scroll + i);
            BlockPos offset = pos.subtract(controller.getBlockPos());
            long distance = Math.round(Math.sqrt(pos.distSqr(controller.getBlockPos())));
            if (minecraft.level == null || minecraft.player == null || !minecraft.level.isLoaded(pos)
                    || !(minecraft.level.getBlockEntity(pos) instanceof CameraBlockEntity camera)
                    || !camera.canView(minecraft.player) || !camera.canOperate(minecraft.player)) {
                row.visible = false;
                continue;
            }
            String name = camera.displayName().isBlank() ? offset.toShortString() : camera.displayName();
            String suffix = "  " + distance + " m";
            row.setMessage(Component.literal(font.plainSubstrByWidth(name, 72 - font.width(suffix)) + suffix));
            int range = CameraNetwork.effectiveRange(camera);
            row.signal = distance > range ? 0 : Math.max(1, 4 - (int) (4 * distance / range));
            row.setTooltip(Tooltip.create(Component.literal(name + "   " + pos.toShortString() + "\n")
                    .append(label("transmit")).append(" " + range + " m · ").append(CameraAccessScreen.access(camera.operating()))));
            row.highlight = pos.equals(selected);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        if (Panel.inside(mouseX, mouseY, left() + 142, top() + 22, 98, 76)) {
            scrollTo(scroll - (int) Math.signum(dy));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, dx, dy);
    }

    private void send(@Nullable BlockPos camera) {
        ClientPacketDistributor.sendToServer(new CameraSettingsPayload(controller.getBlockPos(), camera, angles[0], angles[1], angles[2], quality));
        draft = sent = null;
        onClose();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Panel.frame(g, SKIN, x, y, W, panelHeight());
        Panel.header(g, SKIN, x, y, W);
        Panel.inset(g, SKIN, x + 7, y + 23, 130, 74, 0xFF000000);
        if (available && selected != null && minecraft.level != null && minecraft.player != null
                && minecraft.level.isLoaded(selected)
                && minecraft.level.getBlockEntity(selected) instanceof CameraBlockEntity source
                && source.canView(minecraft.player) && source.canOperate(minecraft.player)
                && CameraNetwork.inRange(minecraft.level, controller.getBlockPos(), source)) {
            CameraFeeds.preview(g, selected, x + 8, y + 24, 128, 72, angles[0], angles[1], angles[2]);
            var detail = label("transmit").copy().append(" " + CameraNetwork.effectiveRange(source) + " m   ").append(selection);
            AndroidStationScreen.fit(g, font, detail, x + 8, y + 102, W - 16, SKIN.dim());
        } else {
            drawNoSignal(g, font, x + 72, y + 60, selected != null);
            AndroidStationScreen.fit(g, font, label(panoramic ? "check_panorama" : "check_security"),
                    x + 8, y + 102, W - 16, SKIN.dim());
        }
        Panel.groove(g, SKIN, x + 8, y + panelHeight() - 32, W - 16);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Component range = label("wireless_cap", CameraNetwork.limit());
        int rangeX = (permissions.visible ? permissions.getX() - 6 : x + W - 8) - font.width(range);
        AndroidStationScreen.fit(g, font, title, x + 8, y + 6, rangeX - x - 14, SKIN.text());
        g.text(font, range, rangeX, y + 6, SKIN.dim(), false);
        g.text(font, label("sources"), x + 143, y + 26, SKIN.text(), false);
        AndroidStationScreen.fit(g, font, label(panoramic ? "projection" : "direction"), x + 8, y + 121,
                panoramic ? 56 : 164, SKIN.text());
        if (Panel.inside(mouseX, mouseY, rangeX, y + 4, font.width(range), 12)) {
            g.setTooltipForNextFrame(font, label("cap", CameraNetwork.limit()), mouseX, mouseY);
        } else if (Panel.inside(mouseX, mouseY, x + 7, y + 23, 130, 74)) {
            var tip = label(panoramic ? "projection.tip" : "direction.tip").copy();
            if (!available) tip.append("\n").append(label("signal_tip"));
            if (panoramic) tip.append("\n").append(label("sky_power_tip", GravityReceiverBlockEntity.RAYLEIGH_COST));
            g.setTooltipForNextFrame(font, font.split(tip, 180), mouseX, mouseY);
        }
    }

    private Control button(int x, int y, int w, int h, Component text, Button.OnPress press) {
        return addRenderableWidget(new Control(x, y, w, h, text, press));
    }

    private final class Control extends Button {
        private boolean highlight;
        private int signal = -1;

        Control(int x, int y, int w, int h, Component text, OnPress press) {
            super(x, y, w, h, text, press, DEFAULT_NARRATION);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            Panel.Press state = !active ? Panel.Press.DISABLED : highlight ? Panel.Press.ON
                    : isHoveredOrFocused() ? Panel.Press.HOVER : Panel.Press.NORMAL;
            Panel.quietLabelButton(g, font, SKIN, getX(), getY(), width, height, getMessage(), state);
            int ink = highlight ? SKIN.onAccent() : SKIN.accentLo();
            if (signal >= 0 && highlight) {
                g.text(font, "✔", getX() + width - 3 - font.width("✔"), getY() + 4, ink, false);
            }
            if (signal == 0) g.text(font, "+", getX() + 4, getY() + 4, ink, false);
            for (int i = 0; i < signal; i++) {
                int bar = getX() + 3 + 2 * i;
                g.fill(bar, getY() + 11 - 2 * i, bar + 1, getY() + 13, ink);
            }
            if (active && highlight && isHoveredOrFocused()) g.outline(getX(), getY(), width, height, SKIN.dark());
        }
    }

    private final class AngleSlider extends AbstractSliderButton {
        private final int axis, limit;
        private final Component name;

        AngleSlider(int x, int y, int axis) {
            super(x, y, 150, 16, Component.empty(), 0.5);
            this.axis = axis;
            limit = !panoramic || axis == 1 ? 90 : 180;
            name = label(switch (axis) { case 0 -> "yaw"; case 1 -> "pitch"; default -> "roll"; });
            setAngle(angles[axis]);
            setTooltip(Tooltip.create(label("adjust")));
        }

        void setAngle(int angle) {
            angles[axis] = Mth.clamp(angle, -limit, limit);
            value = 0.5 + (double) angles[axis] / (2 * limit);
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(name.copy().append(" " + angles[axis] + "°"));
        }

        @Override
        protected void applyValue() {
            angles[axis] = (int) Math.round((2 * value - 1) * limit);
            adjusted();
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
            setAngle(angles[axis] + (int) Math.signum(dy));
            adjusted();
            return true;
        }

        @Override
        public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY(), center = x + width / 2;
            int handle = x + (int) Math.round((width - 8) * value);
            g.text(font, name, x - 44, y + 4, SKIN.text(), false);
            Panel.inset(g, SKIN, x, y + 5, width, 6, SKIN.fill());
            g.fill(center, y + 6, handle + 4, y + 10, SKIN.glow());
            g.fill(center, y + 3, center + 1, y + 13, SKIN.dim());
            Panel.quietLabelButton(g, font, SKIN, handle, y + 1, 8, 14, Component.empty(),
                    isHoveredOrFocused() ? Panel.Press.ON : Panel.Press.NORMAL);
            String degrees = angles[axis] + "°";
            g.text(font, degrees, x + 188 - font.width(degrees), y + 4, SKIN.accentLo(), false);
        }
    }
}
