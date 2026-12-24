package io.github.genichimaruo.singulo.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraNetwork;
import io.github.genichimaruo.singulo.camera.PortableMonitorItem;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlockEntity;
import io.github.genichimaruo.singulo.camera.SplitMonitorPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** 分割画面と手持ちの受信機で同じ選局画面を使う。角度は変えず、確定した割り当てだけ送る。 */
public final class MonitorScreen extends Screen {
    private static final GuiSkin SKIN = GuiSkin.STANDARD;
    private static final int W = 248, H = 198, ROWS = 6;
    private final Level world;
    @Nullable private final SplitMonitorBlockEntity monitor;
    @Nullable private final InteractionHand hand;
    private final BlockPos[] slots = new BlockPos[SplitMonitorBlockEntity.SLOTS];
    private List<Source> cameras = List.of();
    private int grid, slot, scroll, ticks;
    private boolean picking, canManage;

    private record Source(BlockPos pos, Component name, int distance) {
        Component label() { return name.copy().append("   " + distance + " m"); }
    }

    private MonitorScreen(Level world, Component title, @Nullable SplitMonitorBlockEntity monitor, @Nullable InteractionHand hand) {
        super(title);
        this.world = world;
        this.monitor = monitor;
        this.hand = hand;
        grid = monitor == null ? 1 : monitor.grid();
        if (monitor != null) {
            for (int i = 0; i < slots.length; i++) slots[i] = monitor.source(i);
        }
    }

    public static void open(SplitMonitorBlockEntity monitor) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && monitor.getLevel() == mc.level && !monitor.isRemoved()) {
            mc.setScreen(new MonitorScreen(mc.level, monitor.getBlockState().getBlock().getName(), monitor, null));
        }
    }

    public static void open(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) {
            mc.setScreen(new MonitorScreen(mc.level, mc.player.getItemInHand(hand).getHoverName(), null, hand));
        }
    }

    private static Component text(String key) { return Component.translatable("gui.singulo.monitor." + key); }
    private static Component cameraText(String key) { return Component.translatable("gui.singulo.camera." + key); }
    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }
    @Nullable private BlockPos receiver() {
        return monitor != null ? monitor.getBlockPos() : minecraft.player == null ? null : minecraft.player.blockPosition();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        setDragging(false);
        refresh(true);
    }

    @Override
    public void tick() {
        var player = minecraft.player;
        if (player == null || !player.isAlive() || minecraft.level != world
                || (hand != null && !(player.getItemInHand(hand).getItem() instanceof PortableMonitorItem))
                || (monitor != null && (monitor.isRemoved() || !player.isWithinBlockInteractionRange(monitor.getBlockPos(), 1.0)
                || !monitor.canOperate(player) || !monitor.canView(player)))) {
            onClose();
            return;
        }
        if (++ticks % 20 == 0) refresh(false);
    }

    private void refresh(boolean force) {
        var player = minecraft.player;
        BlockPos origin = receiver();
        if (player == null || origin == null) return;
        var sources = new ArrayList<Source>();
        for (CameraBlockEntity camera : CameraNetwork.discover(world, origin)) {
            if (!camera.canView(player) || (monitor != null && !camera.canOperate(player))) continue;
            String name = camera.displayName();
            Component label = name.isBlank() ? camera.getBlockState().getBlock().getName() : Component.literal(name);
            int distance = (int) Math.round(Math.sqrt(camera.getBlockPos().distSqr(origin)));
            sources.add(new Source(camera.getBlockPos(), label, distance));
        }
        boolean manage = monitor != null && player.mayBuild() && !player.isSpectator() && monitor.canManage(player);
        if (!force && sources.equals(cameras) && canManage == manage) return;
        canManage = manage;
        cameras = sources;
        if (monitor == null && slots[0] == null && !cameras.isEmpty()) slots[0] = cameras.getFirst().pos();
        layout();
    }

    private int index() {
        for (int i = 0; i < cameras.size(); i++) {
            if (cameras.get(i).pos().equals(slots[slot])) return i;
        }
        return -1;
    }

    private void pick(int tile) {
        slot = tile;
        scroll = index() - ROWS / 2;
        picking = true;
        refresh(true);
    }

    private void select(@Nullable BlockPos target) {
        slots[slot] = target;
        picking = false;
        layout();
    }

    private void cycle(int delta) {
        if (cameras.isEmpty()) return;
        int i = index();
        if (i < 0 && delta < 0) i = 0;
        select(cameras.get(Math.floorMod(i + delta, cameras.size())).pos());
    }

    private void layout() {
        clearWidgets();
        int x = left() + 8, y = top() + 24, bottom = top() + H - 26;
        if (picking) {
            scroll = Mth.clamp(scroll, 0, Math.max(0, cameras.size() - ROWS));
            for (int i = 0; i < ROWS && scroll + i < cameras.size(); i++) {
                Source camera = cameras.get(scroll + i);
                boolean selected = camera.pos().equals(slots[slot]);
                Component label = selected ? Component.literal("✔  ").append(camera.label()) : camera.label();
                var row = button(x, y + i * 22, 210, 20, label, b -> select(camera.pos()));
                row.highlight = selected;
                row.setTooltip(Tooltip.create(Component.literal("XYZ   " + camera.pos().toShortString())));
            }
            button(x + 214, y, 18, 18, Component.literal("▲"), b -> scroll(-1)).active = scroll > 0;
            button(x + 214, y + 112, 18, 18, Component.literal("▼"), b -> scroll(1)).active = scroll + ROWS < cameras.size();
            if (monitor != null) {
                button(x, bottom, 108, 18, cameraText("unlink"), b -> select(null)).active = slots[slot] != null;
            }
            button(x + 124, bottom, 108, 18, Component.translatable("gui.back"), b -> select(slots[slot]));
            return;
        }
        for (int i = 0; i < grid * grid; i++) {
            int col = i % grid, row = i / grid;
            int u = col * 232 / grid, v = row * 130 / grid;
            addRenderableWidget(new Tile(i, x + u, y + v, (col + 1) * 232 / grid - u, (row + 1) * 130 / grid - v));
        }
        if (monitor == null) {
            int i = index();
            Component name = i >= 0 ? cameras.get(i).label() : text("choose");
            boolean canCycle = cameras.size() > 1 || i < 0 && !cameras.isEmpty();
            button(x, bottom, 22, 18, Component.literal("◀"), b -> cycle(-1)).active = canCycle;
            button(x + 26, bottom, 180, 18, name, b -> pick(0));
            button(x + 210, bottom, 22, 18, Component.literal("▶"), b -> cycle(1)).active = canCycle;
        } else {
            if (canManage) {
                button(x + 172, top() + 3, 60, 14, cameraText("permissions"), b -> CameraAccessScreen.open(monitor, this))
                        .setTooltip(CameraAccessScreen.permissionsTip(monitor));
            }
            button(x + (canManage ? 124 : 188), top() + 3, 44, 14, Component.literal(grid + " × " + grid), b -> {
                grid = grid == 2 ? 3 : 2;
                layout();
            }).setTooltip(Tooltip.create(text("grid")));
            button(x, bottom, 108, 18, Component.translatable("gui.cancel"), b -> onClose());
            button(x + 124, bottom, 108, 18, cameraText("apply"), b -> save()).highlight = true;
        }
    }

    private void save() {
        List<Optional<BlockPos>> assignments = new ArrayList<>();
        for (int i = 0; i < grid * grid; i++) assignments.add(Optional.ofNullable(slots[i]));
        ClientPacketDistributor.sendToServer(new SplitMonitorPayload(monitor.getBlockPos(), grid, assignments));
        onClose();
    }

    private void scroll(int delta) {
        scroll += delta;
        layout();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        if (Panel.inside(mouseX, mouseY, left(), top(), W, H)) {
            if (picking) scroll(-(int) Math.signum(dy));
            else if (monitor == null) cycle(-(int) Math.signum(dy));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, dx, dy);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (picking && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            select(slots[slot]);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Panel.frame(g, SKIN, x, y, W, H);
        Panel.header(g, SKIN, x, y, W);
        Panel.groove(g, SKIN, x + 8, y + H - 32, W - 16);
        AndroidStationScreen.fit(g, font, picking ? text("choose") : title, x + 8, y + 6,
                !picking && canManage ? 120 : 170, SKIN.text());
        if (picking) {
            if (cameras.isEmpty()) CameraControlScreen.drawNoSignal(g, font, x + W / 2, y + 88, false);
            if (monitor != null) g.text(font, "#" + (slot + 1), x + W - 32, y + 6, SKIN.dim(), false);
        } else {
            Panel.inset(g, SKIN, x + 7, y + 23, 234, 132, 0xFF000000);
            if (monitor != null) AndroidStationScreen.fitCentered(g, font, text("assign"), x + 8, y + 156, W - 16, SKIN.dim());
        }
    }

    private Control button(int x, int y, int w, int h, Component label, Button.OnPress press) {
        return addRenderableWidget(new Control(x, y, w, h, label, press));
    }

    private final class Control extends Button {
        private boolean highlight;

        Control(int x, int y, int w, int h, Component label, OnPress press) {
            super(x, y, w, h, label, press, DEFAULT_NARRATION);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            var state = !active ? Panel.Press.DISABLED : highlight ? Panel.Press.ON
                    : isHoveredOrFocused() ? Panel.Press.HOVER : Panel.Press.NORMAL;
            Panel.quietLabelButton(g, font, SKIN, getX(), getY(), width, height, getMessage(), state);
        }
    }

    private final class Tile extends Button {
        private final int index;

        Tile(int index, int x, int y, int w, int h) {
            super(x, y, w, h, text("choose"), b -> pick(index), DEFAULT_NARRATION);
            this.index = index;
            for (Source source : cameras) {
                if (source.pos().equals(slots[index])) {
                    setTooltip(Tooltip.create(source.label().copy().append("\nXYZ   " + source.pos().toShortString())));
                    break;
                }
            }
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY();
            BlockPos target = slots[index], origin = receiver();
            var image = target == null || origin == null ? CameraFeeds.black() : CameraFeeds.remote(origin, target);
            if (image.equals(CameraFeeds.black())) {
                if (monitor == null) {
                    CameraControlScreen.drawNoSignal(g, font, x + width / 2, y + height / 2, target != null);
                } else {
                    Component missing = target == null ? Component.literal("+") : cameraText("offline");
                    AndroidStationScreen.fitCentered(g, font, missing, x + 2, y + (height - 8) / 2, width - 4, GuiSkin.IDLE);
                }
            } else {
                int h = Math.min(height, Math.round(width / SplitMonitorRenderer.aspect(world, target)));
                int top = y + (height - h) / 2;
                g.blit(image, x, top, x + width, top + h, 0F, 1F, 0F, 1F);
            }
            if (monitor != null) g.text(font, Integer.toString(index + 1), x + 3, y + 3, GuiSkin.IDLE);
            g.outline(x, y, width, height, isHoveredOrFocused() ? SKIN.glow() : SKIN.dark());
        }
    }
}
