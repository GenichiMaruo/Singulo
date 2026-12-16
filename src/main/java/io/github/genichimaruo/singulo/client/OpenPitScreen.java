package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.construction.OpenPitMenu;
import io.github.genichimaruo.singulo.construction.OpenPitPlan;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlock;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity.Status;
import io.github.genichimaruo.singulo.construction.StationModuleItem;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 露天採掘ステーション。左で形を決め、右の断面図で確かめて着工する。 */
public class OpenPitScreen extends FramedScreen<OpenPitMenu> {
    private static final String[] ROWS = {"width", "length", "depth", "step", "offset"};
    private static final int ROW_Y = 22, ROW_PITCH = 12, MINUS_X = 56, PLUS_X = 94, SMALL = 11;
    private static final int ACTION_Y = 84, ACTION_H = 16;
    private static final int VIEW_X = 112, VIEW_Y = 22, VIEW_W = 127, VIEW_H = 44;
    private static final int CREW_MINUS = 169, CREW_PLUS = 226, CREW_Y = 87, CREW_BUTTON = 13;
    private static final int OUTLINE_X = 112, OUTLINE_W = 53;
    private static final int DIRT = 0xFF7A5C42, ROCK = 0xFF5D6670, GRASS = 0xFF6FA75A, HOLE = 0xFF1C2329, NOW = 0xFF4FD8E4;

    public OpenPitScreen(OpenPitMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, OpenPitMenu.WIDTH, OpenPitMenu.HEIGHT);
        skin = GuiSkin.android(0xE8A33A);
    }

    private Component label(String key, Object... args) { return Component.translatable("gui.singulo.open_pit." + key, args); }
    private Status phase() { return Status.values()[Math.clamp(menu.value(OpenPitMenu.STATUS), 0, Status.values().length - 1)]; }
    private boolean running() { return menu.value(OpenPitMenu.RUNNING) != 0; }

    @Override
    protected Panel.Status status() {
        return switch (phase()) {
            case LOADING, SURVEY, PREPARING, SCAFFOLDING, MINING -> Panel.Status.RUN;
            case IDLE, FINISHED -> Panel.Status.IDLE;
            case PAUSED -> Panel.Status.OFF;
            case POWER -> Panel.Status.NO_POWER;
            case FULL -> Panel.Status.FULL;
            default -> Panel.Status.WARN;
        };
    }

    @Override
    protected Component statusText() { return phase().text(); }

    @Override
    protected int statusColor() {
        return switch (status()) {
            case RUN -> GuiSkin.OK;
            case IDLE, OFF -> phase() == Status.FINISHED ? GuiSkin.OK : GuiSkin.IDLE;
            case NO_POWER -> GuiSkin.BAD;
            default -> GuiSkin.WARN;
        };
    }

    /** 要らない物を選ぶモジュールを積んでいる間だけ、設定画面へのタブを出す。 */
    private ItemStack filter() {
        for (var slot : menu.slots.subList(menu.firstModule(), menu.slots.size())) if (isFilter(slot)) return slot.getItem();
        return ItemStack.EMPTY;
    }

    private static boolean isFilter(Slot slot) {
        return slot.getItem().getItem() instanceof StationModuleItem module && module.kind.filters();
    }

    @Override
    protected boolean railUsed(int row) { return row == GuiFrame.RAIL_SETTINGS && !filter().isEmpty(); }

    @Override
    protected void drawRail(GuiGraphicsExtractor g, int row, int x, int y, boolean hover) { g.item(filter(), x, y); }

    @Override
    protected Component railTooltip(int row) { return Component.translatable("gui.singulo.discard_filter." + (converts() ? "convert.open" : "open")); }

    private boolean converts() {
        return filter().getItem() instanceof StationModuleItem module && module.kind == StationModuleItem.Kind.MASS_PELLET;
    }

    @Override
    protected boolean clickRail(int row, int button) { return button == 0 && press(OpenPitMenu.EDIT_FILTER); }

    private int primary() {
        return !running() ? OpenPitMenu.START : phase() == Status.PAUSED ? OpenPitMenu.RESUME : OpenPitMenu.PAUSE;
    }

    /** 設置した向きと今の設定から、着工後と同じ計算で形を求める。 */
    @Nullable
    private OpenPitPlan plan() {
        var level = minecraft == null ? null : minecraft.level;
        var settings = menu.settings();
        if (level == null || menu.value(OpenPitMenu.MAX_SIDE) < OpenPitPlan.MIN_SIDE
                || settings.width() < OpenPitPlan.MIN_SIDE || settings.length() < OpenPitPlan.MIN_SIDE
                || settings.depth() < OpenPitPlan.MIN_DEPTH) return null;
        var state = level.getBlockState(menu.station());
        return state.getBlock() instanceof OpenPitStationBlock
                ? new OpenPitPlan(menu.station(), state.getValue(OpenPitStationBlock.FACING).getOpposite(), settings, level.getMinY()) : null;
    }

    private String settingText(int row) {
        int value = menu.value(OpenPitMenu.WIDTH_SETTING + row);
        return row == 4 && value > 0 ? "+" + value : Integer.toString(value);
    }

    /** 左クリックで8、Shift で1。段差だけは常に1ずつ。 */
    private int adjust(int row, boolean more) {
        return OpenPitMenu.ADJUST + row * 4 + (net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? 0 : 2) + (more ? 1 : 0);
    }

    private void rows(GuiGraphicsExtractor g, int mx, int my) {
        for (int row = 0; row < ROWS.length; row++) {
            int y = ROW_Y + row * ROW_PITCH;
            AndroidStationScreen.fit(g, font, label(ROWS[row]), leftPos + 20, topPos + y + 2, MINUS_X - 22, skin.text());
            smallButton(g, mx, my, MINUS_X, y, false, menu.canAdjust(adjust(row, false)));
            smallButton(g, mx, my, PLUS_X, y, true, menu.canAdjust(adjust(row, true)));
            Component value = row == 3 && menu.value(OpenPitMenu.STEP_SETTING) == 0 ? label("vertical") : Component.literal(settingText(row));
            int x = MINUS_X + SMALL + 1;
            AndroidStationScreen.fitCentered(g, font, value, leftPos + x, topPos + y + 2, PLUS_X - x - 1, running() ? skin.dim() : skin.text());
            var lines = new ArrayList<Component>();
            lines.add(label(ROWS[row] + "_hint", menu.value(OpenPitMenu.MAX_SIDE)));
            lines.add(label(running() ? "locked_hint" : row == 3 ? "one_hint" : "adjust_hint"));
            area(20, y, PLUS_X + SMALL - 20, SMALL, lines);
        }
    }

    private void smallButton(GuiGraphicsExtractor g, int mx, int my, int x, int y, boolean more, boolean active) {
        var state = !active ? Panel.Press.DISABLED : isHovering(x, y, SMALL, SMALL, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL;
        Panel.button(g, skin, leftPos + x, topPos + y, SMALL, SMALL, state);
        int color = active ? skin.text() : skin.dim();
        if (more) Panel.plusIcon(g, leftPos + x + 3, topPos + y + 3, color);
        else Panel.minusIcon(g, leftPos + x + 3, topPos + y + 3, color);
    }

    /** 奥行方向の断面。左がステーション側。掘り終えた段は空、今の段は明るい枠、残りは土と岩。 */
    private void section(GuiGraphicsExtractor g) {
        int x = leftPos + VIEW_X, y = topPos + VIEW_Y;
        Panel.well(g, skin, x, y, VIEW_W, VIEW_H);
        g.fill(x, y, x + VIEW_W, y + 9, 0xFF2F4453);
        var plan = plan();
        if (plan == null) return;
        int ground = y + 9, deepest = VIEW_H - 12, depth = plan.reachedDepth();
        g.fill(x, ground, x + VIEW_W, ground + 1, GRASS);
        g.fill(x, ground + 1, x + VIEW_W, ground + 9, DIRT);
        g.fill(x, ground + 9, x + VIEW_W, y + VIEW_H, ROCK);
        int left = x + 12, width = VIEW_W - 42, length = plan.settings.length();
        g.fill(x + 3, ground - 6, x + 9, ground, skin.accentLo());
        g.fill(x + 4, ground - 5, x + 8, ground - 2, NOW);
        if (depth <= 0 || length <= 0) return;
        int now = menu.value(OpenPitMenu.LIFT);
        boolean finished = phase() == Status.FINISHED;
        for (int lift = 0; lift <= plan.lastLift(); lift++) {
            int inset = lift * plan.settings.step();
            int x0 = left + width * inset / length, x1 = left + width * (length - inset) / length;
            int top = ground + deepest * (plan.datum - plan.high(lift)) / depth;
            int bottom = ground + Math.max(1, deepest * (plan.datum - plan.low(lift) + 1) / depth);
            boolean open = finished || now > lift || now < 0;
            if (open) g.fill(x0, top, x1, bottom, HOLE);
            else g.fill(x0, top, x1, bottom, now == lift ? 0x904FD8E4 : 0x50000000);
            if (now == lift && !finished) g.fill(x0, bottom - 1, x1, bottom, NOW);
        }
        var text = Component.literal(depth + "m");
        boolean closed = depth < plan.datum - plan.bottom + 1;
        g.text(font, text, x + VIEW_W - 3 - font.width(text), y + VIEW_H - 10, closed ? GuiSkin.WARN : 0xFFE9EDF0, true);
        var lines = new ArrayList<Component>();
        lines.add(label("section", plan.settings.width(), length, depth));
        lines.add(method());
        if (closed) lines.add(label("closed_hint", depth));
        lines.add(label("volume", String.format(java.util.Locale.ROOT, "%,d", plan.volumeFrom(0))));
        int chunks = menu.value(OpenPitMenu.CHUNKS);
        lines.add(chunks > 0 ? label("chunks_hint", chunks) : label("chunks_off"));
        area(VIEW_X, VIEW_Y, VIEW_W, VIEW_H, lines);
    }

    private void action(GuiGraphicsExtractor g, int mx, int my, int x, int width, int button, String key, boolean active) {
        var state = !active ? Panel.Press.DISABLED : isHovering(x, ACTION_Y, width, ACTION_H, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL;
        Panel.labelButton(g, font, skin, leftPos + x, topPos + ACTION_Y, width, ACTION_H, label(key), state);
        area(x, ACTION_Y, width, ACTION_H, List.of(label(key + "_hint")));
    }

    private void crew(GuiGraphicsExtractor g, int mx, int my) {
        int limit = menu.value(OpenPitMenu.CREW_LIMIT);
        for (boolean more : new boolean[]{false, true}) {
            int x = more ? CREW_PLUS : CREW_MINUS;
            boolean active = canChangeCrew(more);
            var state = !active ? Panel.Press.DISABLED : isHovering(x, CREW_Y, CREW_BUTTON, CREW_BUTTON, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL;
            Panel.button(g, skin, leftPos + x, topPos + CREW_Y, CREW_BUTTON, CREW_BUTTON, state);
            int color = active ? skin.text() : skin.dim();
            if (more) Panel.plusIcon(g, leftPos + x + 4, topPos + CREW_Y + 4, color);
            else Panel.minusIcon(g, leftPos + x + 4, topPos + CREW_Y + 4, color);
        }
        int left = CREW_MINUS + CREW_BUTTON + 2, width = CREW_PLUS - 2 - left;
        var text = Component.literal(menu.value(OpenPitMenu.CREW) + "/" + limit);
        int icon = left + Math.max(0, width - 10 - font.width(text)) / 2;
        Panel.icon(g, leftPos + icon, topPos + CREW_Y + 3, Panel.Icon.PERSON, skin.ink(Panel.GLOW));
        AndroidStationScreen.fit(g, font, text, leftPos + icon + 10, topPos + CREW_Y + 3, left + width - icon - 10, skin.text());
        area(CREW_MINUS, CREW_Y, CREW_PLUS + CREW_BUTTON - CREW_MINUS, CREW_BUTTON,
                List.of(label("crew"), label("crew_hint", menu.value(OpenPitMenu.RECRUIT_RANGE), menu.value(OpenPitMenu.CREW_MAX))));
    }

    private boolean canChangeCrew(boolean more) {
        int limit = menu.value(OpenPitMenu.CREW_LIMIT);
        return more ? limit < menu.value(OpenPitMenu.CREW_MAX) : limit > 1;
    }

    /** モジュールで決まる掘り方。 */
    private Component method() {
        if (menu.value(OpenPitMenu.ORES) != 0) return label("method_ores");
        return label(menu.value(OpenPitMenu.FLIGHT) != 0 ? "method_flight" : "method_scaffold");
    }

    private List<Component> details() {
        var lines = new ArrayList<Component>();
        lines.add(statusText());
        lines.add(method());
        if (phase() == Status.WAITING) lines.add(label("crew_hint", menu.value(OpenPitMenu.RECRUIT_RANGE), menu.value(OpenPitMenu.CREW_MAX)));
        if (phase() == Status.FULL) lines.add(label("full_hint"));
        if (menu.value(OpenPitMenu.PROBLEM) != 0) {
            var pos = new BlockPos(menu.value(OpenPitMenu.PROBLEM_X), menu.value(OpenPitMenu.PROBLEM_Y), menu.value(OpenPitMenu.PROBLEM_Z));
            var level = minecraft == null ? null : minecraft.level;
            var at = Component.literal(pos.toShortString());
            lines.add(level != null && level.isLoaded(pos) && !level.isEmptyBlock(pos)
                    ? level.getBlockState(pos).getBlock().getName().copy().append("  ").append(at) : at);
        }
        if (menu.value(OpenPitMenu.MINED) > 0) lines.add(label("mined", String.format(java.util.Locale.ROOT, "%,d", menu.value(OpenPitMenu.MINED))));
        if (menu.value(OpenPitMenu.DISCARDED) > 0) lines.add(label("discarded", String.format(java.util.Locale.ROOT, "%,d", menu.value(OpenPitMenu.DISCARDED))));
        if (menu.value(OpenPitMenu.CONVERTED) > 0) lines.add(label("converted", String.format(java.util.Locale.ROOT, "%,d", menu.value(OpenPitMenu.PELLETS)),
                String.format(java.util.Locale.ROOT, "%,d", menu.value(OpenPitMenu.CONVERTED))));
        if (menu.value(OpenPitMenu.EXCLUDED) > 0) lines.add(label("excluded", menu.value(OpenPitMenu.EXCLUDED)));
        return lines;
    }

    @Override
    protected List<Component> statusTooltip() {
        var lines = details();
        return lines.subList(1, lines.size());
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = super.getTooltipFromContainerItem(stack);
        if (!menu.modulesLocked() || hoveredSlot == null || hoveredSlot.index < menu.firstModule()) return lines;
        var all = new ArrayList<>(lines);
        all.add(label("modules_locked").copy().withStyle(ChatFormatting.GRAY));
        return all;
    }

    private static String tenths(int value) {
        return value % 10 == 0 ? Integer.toString(value / 10) : value / 10 + "." + value % 10;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
        clearStats();
        drawFrame(g, mx, my);
        for (int i = 0; i < OpenPitStationBlockEntity.SLOTS; i++) {
            var slot = menu.getSlot(i);
            Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
        }
        stationModules(g, menu.slots.subList(menu.firstModule(), menu.slots.size()), label("modules"), label("modules_hint"));
        int cap = Math.max(OpenPitStationBlockEntity.CAPACITY, menu.value(OpenPitMenu.CAPACITY));
        Panel.gauge(g, skin, leftPos + 9, topPos + 23, 7, 75, (double) menu.value(OpenPitMenu.ENERGY) / cap, Panel.GLOW);
        var costs = new ArrayList<>(Panel.energyLines(menu.value(OpenPitMenu.ENERGY), cap));
        costs.add(label("work_costs", menu.value(OpenPitMenu.BLOCK_FE), tenths(menu.value(OpenPitMenu.BLOCK_TICKS))));
        area(9, 23, 7, 75, costs);
        rows(g, mx, my);
        section(g);

        boolean warn = switch (status()) { case WARN, FULL, NO_POWER -> true; default -> false; };
        int permille = Math.clamp(menu.value(OpenPitMenu.PROGRESS), 0, 1000);
        var percent = Component.literal(permille / 10 + "." + permille % 10 + "%");
        int percentWidth = running() || phase() == Status.FINISHED ? font.width(percent) + 4 : 0;
        AndroidStationScreen.fit(g, font, statusText(), leftPos + VIEW_X, topPos + 69, VIEW_W - percentWidth, warn ? 0xFF9B4C14 : skin.text());
        if (percentWidth > 0) g.text(font, percent, leftPos + VIEW_X + VIEW_W - font.width(percent), topPos + 69, skin.text(), false);
        Panel.well(g, skin, leftPos + VIEW_X, topPos + 79, VIEW_W, 4);
        int filled = VIEW_W * permille / 1000;
        if (filled > 0) {
            g.fill(leftPos + VIEW_X, topPos + 79, leftPos + VIEW_X + filled, topPos + 83, skin.accent());
            Panel.glass(g, leftPos + VIEW_X, topPos + 79, filled, 4);
        }
        area(VIEW_X, 68, VIEW_W, 16, details());

        action(g, mx, my, 20, 48, primary(), !running() ? "start" : phase() == Status.PAUSED ? "resume" : "pause", true);
        action(g, mx, my, 70, 35, OpenPitMenu.CANCEL, "cancel", running());
        boolean outline = menu.value(OpenPitMenu.OUTLINE) != 0;
        Panel.labelButton(g, font, skin, leftPos + OUTLINE_X, topPos + CREW_Y, OUTLINE_W, CREW_BUTTON, label("outline"),
                outline ? Panel.Press.ON : isHovering(OUTLINE_X, CREW_Y, OUTLINE_W, CREW_BUTTON, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        area(OUTLINE_X, CREW_Y, OUTLINE_W, CREW_BUTTON, List.of(label("outline_hint")));
        crew(g, mx, my);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float dt) {
        super.extractRenderState(g, mouseX, mouseY, dt);
        if (!renderFrameTooltips(g, mouseX, mouseY) && !renderStatTooltips(g, mouseX, mouseY)) extractTooltip(g, mouseX, mouseY);
    }

    private boolean press(int button) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        return true;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y(); int button = event.button();
        if (button == 1 && menu.getCarried().isEmpty()) {
            for (var slot : menu.slots.subList(menu.firstModule(), menu.slots.size())) {
                if (isFilter(slot) && isHovering(slot.x, slot.y, 16, 16, mx, my)) return press(OpenPitMenu.EDIT_FILTER);
            }
        }
        if (button == 0) {
            for (int row = 0; row < ROWS.length; row++) {
                int y = ROW_Y + row * ROW_PITCH;
                for (boolean more : new boolean[]{false, true}) {
                    if (isHovering(more ? PLUS_X : MINUS_X, y, SMALL, SMALL, mx, my) && menu.canAdjust(adjust(row, more))) return press(adjust(row, more));
                }
            }
            if (isHovering(20, ACTION_Y, 48, ACTION_H, mx, my)) return press(primary());
            if (running() && isHovering(70, ACTION_Y, 35, ACTION_H, mx, my)) return press(OpenPitMenu.CANCEL);
            if (isHovering(OUTLINE_X, CREW_Y, OUTLINE_W, CREW_BUTTON, mx, my)) return press(OpenPitMenu.TOGGLE_OUTLINE);
            for (boolean more : new boolean[]{false, true}) {
                if (canChangeCrew(more) && isHovering(more ? CREW_PLUS : CREW_MINUS, CREW_Y, CREW_BUTTON, CREW_BUTTON, mx, my)) {
                    return press(more ? OpenPitMenu.MORE_WORKERS : OpenPitMenu.FEWER_WORKERS);
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
