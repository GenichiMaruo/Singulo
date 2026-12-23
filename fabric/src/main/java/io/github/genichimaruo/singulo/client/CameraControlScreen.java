package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.camera.CameraControlSession;
import io.github.genichimaruo.singulo.fabric.client.CameraTransportClient;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Original directional controller layout, driven by per-viewer server metadata. */
public final class CameraControlScreen extends Screen {
    private static final GuiSkin SKIN = GuiSkin.STANDARD;
    private static final int W = 248, ROWS = 3;
    private final long token;
    private final BlockPos device;
    private List<CameraControlSession.Source> cameras = List.of();
    private final Control[] rows = new Control[ROWS];
    private final int[] angles = new int[2];
    private final AngleSlider[] sliders = new AngleSlider[2];
    @Nullable private BlockPos selected;
    private boolean available, linked, pending;
    private int scroll, ticks;
    private Control up, down, apply, unlink;
    private Component selection = Component.empty();
    @Nullable private CameraControlSession.Snapshot previous;

    public CameraControlScreen(long token, BlockPos device, Component title) {
        super(title);
        this.token = token;
        this.device = device;
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("gui.singulo.camera." + key, args);
    }

    private int left() { return (width - W) / 2; }
    private int panelHeight() { return 206; }
    private int top() { return (height - panelHeight()) / 2; }

    @Override
    protected void init() {
        setDragging(false);
        int x = left(), y = top();
        up = button(x + 206, y + 22, 16, 15, Component.literal("▲"), b -> scrollTo(scroll - 1));
        down = button(x + 224, y + 22, 16, 15, Component.literal("▼"), b -> scrollTo(scroll + 1));
        for (int i = 0; i < ROWS; i++) {
            int row = i;
            rows[i] = button(x + 142, y + 41 + i * 19, 98, 17, Component.empty(),
                    b -> select(cameras.get(scroll + row).position(), true));
        }
        button(x + 176, y + 117, 64, 15, label("reset"), b -> {
            for (AngleSlider slider : sliders) slider.setAngle(0);
        });
        for (int i = 0; i < sliders.length; i++) {
            sliders[i] = addRenderableWidget(new AngleSlider(x + 52, y + 135 + 18 * i, i));
        }
        int bottom = y + panelHeight() - 26;
        unlink = button(x + 8, bottom, 72, 18, label("unlink"), b -> send(null));
        button(x + 92, bottom, 72, 18, Component.translatable("gui.cancel"), b -> onClose());
        apply = button(x + 168, bottom, 72, 18, label("apply"), b -> send(selected));
        apply.highlight = true;
        previous = null; // Vanilla can re-initialize the screen after a resize.
        refresh(CameraTransportClient.controller());
        int selectedRow = 0;
        for (int i = 0; i < cameras.size(); i++) {
            if (cameras.get(i).position().equals(selected)) selectedRow = i;
        }
        scrollTo(selectedRow - 1);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (!CameraTransportClient.activeController(token) || minecraft.player == null
                || !minecraft.player.canInteractWithBlock(device, 1.0)) {
            onClose();
            return;
        }
        if (++ticks % (CameraControlSession.MIN_QUERY_TICKS + 1) == 0) CameraTransportClient.query();
        refresh(CameraTransportClient.controller());
    }

    @Override
    public void removed() {
        CameraTransportClient.closeController(token);
        super.removed();
    }

    private void refresh(@Nullable CameraTransportClient.Controller session) {
        CameraControlSession.Snapshot state = session == null ? null : session.snapshot();
        if (session != null && session.rejected() && pending) {
            pending = false;
            if (minecraft.player != null) minecraft.player.displayClientMessage(label("rejected"), true);
        }
        if (state == null) {
            cameras = List.of();
            linked = false;
            select(selected, false);
        } else {
            cameras = state.sources();
            linked = state.linked();
            if (selected == null && previous == null && state.selection() != null) {
                select(state.selection().source(), true);
                sliders[0].setAngle(state.selection().yaw());
                sliders[1].setAngle(state.selection().pitch());
            } else if (selected == null && !linked && !cameras.isEmpty()) {
                select(cameras.getFirst().position(), true);
            } else {
                select(selected, false);
            }
            previous = state;
        }
    }

    private void select(@Nullable BlockPos pos, boolean setAngles) {
        var source = cameras.stream().filter(candidate -> candidate.position().equals(pos)).findFirst().orElse(null);
        if (source != null) {
            if (setAngles) {
                sliders[0].setAngle(source.yaw());
                sliders[1].setAngle(source.pitch());
            }
            Component name = source.name().isBlank() ? Component.translatable("block.singulo.security_camera")
                    : Component.literal(source.name());
            selection = name.copy().append("   XYZ   " + pos.toShortString());
        } else {
            selection = label(pos == null && !linked ? "empty" : "offline");
        }
        available = source != null;
        selected = pos;
        apply.active = available && !pending;
        unlink.active = linked && !pending;
        scrollTo(scroll);
    }

    private void scrollTo(int start) {
        scroll = Mth.clamp(start, 0, Math.max(0, cameras.size() - ROWS));
        up.active = scroll > 0 && !pending;
        down.active = scroll + ROWS < cameras.size() && !pending;
        for (int i = 0; i < ROWS; i++) {
            Control row = rows[i];
            row.visible = scroll + i < cameras.size();
            row.active = row.visible && !pending;
            if (!row.visible) continue;
            var source = cameras.get(scroll + i);
            BlockPos pos = source.position();
            BlockPos offset = pos.subtract(device);
            long distance = Math.round(Math.sqrt(pos.distSqr(device)));
            String name = source.name().isBlank() ? offset.toShortString() : source.name();
            String suffix = "  " + distance + " m";
            row.setMessage(Component.literal(font.plainSubstrByWidth(name, 72 - font.width(suffix)) + suffix));
            int range = source.range();
            row.signal = distance > range ? 0 : Math.max(1, 4 - (int) (4 * distance / range));
            row.setTooltip(Tooltip.create(Component.literal(name + "   " + pos.toShortString() + "\n")
                    .append(label("transmit")).append(" " + range + " m")));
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
        if (pending || !CameraTransportClient.activeController(token)) return;
        var choice = camera == null ? null : new CameraControlSession.Selection(camera, angles[0], angles[1], 0, 0);
        pending = CameraTransportClient.apply(choice);
        select(selected, false);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Panel.frame(g, SKIN, x, y, W, panelHeight());
        Panel.header(g, SKIN, x, y, W);
        Panel.inset(g, SKIN, x + 7, y + 23, 130, 74, 0xFF000000);
        if (available) {
            SharedGuiText.fitCentered(g, font, label("fabric_no_preview"), x + 8, y + 56, 128, GuiSkin.IDLE);
        } else {
            g.drawCenteredString(font, selection, x + 72, y + 56, GuiSkin.IDLE);
        }
        Panel.groove(g, SKIN, x + 8, y + panelHeight() - 32, W - 16);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        String range = io.github.genichimaruo.singulo.camera.CameraNetwork.limit() + " m";
        int rangeX = x + W - 8 - font.width(range);
        SharedGuiText.fit(g, font, title, x + 8, y + 6, rangeX - x - 14, SKIN.text());
        g.drawString(font, range, rangeX, y + 6, SKIN.dim(), false);
        g.drawString(font, label("sources"), x + 143, y + 26, SKIN.text(), false);
        SharedGuiText.fit(g, font, selection, x + 8, y + 102, W - 16, SKIN.dim());
        SharedGuiText.fit(g, font, label("direction"), x + 8, y + 121, 164, SKIN.text());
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
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            Panel.Press state = !active ? Panel.Press.DISABLED : highlight ? Panel.Press.ON
                    : isHoveredOrFocused() ? Panel.Press.HOVER : Panel.Press.NORMAL;
            Panel.quietLabelButton(g, font, SKIN, getX(), getY(), width, height, getMessage(), state);
            int ink = highlight ? SKIN.onAccent() : SKIN.accentLo();
            if (signal >= 0 && highlight) {
                g.drawString(font, "✔", getX() + width - 3 - font.width("✔"), getY() + 4, ink, false);
            }
            if (signal == 0) g.drawString(font, "+", getX() + 4, getY() + 4, ink, false);
            for (int i = 0; i < signal; i++) {
                int bar = getX() + 3 + 2 * i;
                g.fill(bar, getY() + 11 - 2 * i, bar + 1, getY() + 13, ink);
            }
            if (active && highlight && isHoveredOrFocused()) g.renderOutline(getX(), getY(), width, height, SKIN.dark());
        }
    }

    private final class AngleSlider extends AbstractSliderButton {
        private static final int LIMIT = 90;
        private final int axis;
        private final Component name;

        AngleSlider(int x, int y, int axis) {
            super(x, y, 150, 16, Component.empty(), 0.5);
            this.axis = axis;
                name = label(axis == 0 ? "yaw" : "pitch");
            setAngle(angles[axis]);
            setTooltip(Tooltip.create(label("adjust")));
        }

        void setAngle(int angle) {
            angles[axis] = Mth.clamp(angle, -LIMIT, LIMIT);
            value = 0.5 + (double) angles[axis] / (2 * LIMIT);
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(name.copy().append(" " + angles[axis] + "°"));
        }

        @Override
        protected void applyValue() {
            angles[axis] = (int) Math.round((2 * value - 1) * LIMIT);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
            setAngle(angles[axis] + (int) Math.signum(dy));
            return true;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY(), center = x + width / 2;
            int handle = x + (int) Math.round((width - 8) * value);
            g.drawString(font, name, x - 44, y + 4, SKIN.text(), false);
            Panel.inset(g, SKIN, x, y + 5, width, 6, SKIN.fill());
            g.fill(center, y + 6, handle + 4, y + 10, SKIN.glow());
            g.fill(center, y + 3, center + 1, y + 13, SKIN.dim());
            Panel.quietLabelButton(g, font, SKIN, handle, y + 1, 8, 14, Component.empty(),
                    isHoveredOrFocused() ? Panel.Press.ON : Panel.Press.NORMAL);
            String degrees = angles[axis] + "°";
            g.drawString(font, degrees, x + 188 - font.width(degrees), y + 4, SKIN.accentLo(), false);
        }
    }
}
