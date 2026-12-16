package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.construction.BlueprintEdit;
import io.github.genichimaruo.singulo.construction.ConstructionBlueprintItem;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Mode;
import io.github.genichimaruo.singulo.construction.ConstructionMenu;
import io.github.genichimaruo.singulo.construction.ConstructionRoster;
import io.github.genichimaruo.singulo.construction.ConstructionRoster.Worker;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

public class ConstructionScreen extends FramedScreen<ConstructionMenu> {
    private static final int LIST_X = 133, LIST_Y = 43, LIST_W = 106, ROW_HEIGHT = 14, ROWS = 3;
    private static final int LIST_H = ROW_HEIGHT * ROWS, TRACK_W = 4;
    private static final int ACTION_Y = 66;
    private static final int CREW_MINUS = 169, CREW_PLUS = 226, CREW_Y = 88, CREW_BUTTON = 13, REPORT_W = 158;
    private static final int SHIFT_Y = 48, SHIFT_LEFT = 21, SHIFT_RIGHT = 58, SHIFT_W = 16, SHIFT_H = 14;
    private int scroll, projectedOffset;
    private double scrollGrab = -1;
    private boolean projectedClearance, projectedExcavation, projectedApproach;
    private ItemStack projected = ItemStack.EMPTY;
    private final BlueprintEditorPopup editor;
    private final ConstructionReportPopup report;
    private static final int REPORT = 1;

    public ConstructionScreen(ConstructionMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, ConstructionMenu.WIDTH, ConstructionMenu.HEIGHT);
        skin = GuiSkin.android(0x32D6DE);
        editor = new BlueprintEditorPopup(menu);
        report = new ConstructionReportPopup(menu);
    }

    @Override
    protected List<Popup> popups() { return List.of(editor.window, report.window); }

    @Override
    protected boolean railUsed(int row) { return row == GuiFrame.RAIL_SETTINGS || row == REPORT; }

    @Override
    protected boolean railConnected(int row) { return row == REPORT ? report.window.open : editor.window.open; }

    @Override
    protected void drawRail(GuiGraphicsExtractor g, int row, int x, int y, boolean hover) {
        if (row == REPORT) {
            Panel.icon(g, x + 3, y + 3, Panel.Icon.BOX, report.window.open || hover ? skin.accent() : skin.text());
            return;
        }
        Panel.gearIcon(g, x + 2, y + 2, !previewing() ? skin.dim() : editor.window.open || hover ? skin.accent() : skin.text());
    }

    @Override
    protected Component railTooltip(int row) { return label(row == REPORT ? "report" : previewing() ? "edit" : "edit_hint"); }

    @Override
    protected boolean clickRail(int row, int button) {
        if (button == 0 && row == REPORT) {
            editor.close();
            report.window.open = !report.window.open;
        } else if (button == 0 && previewing()) {
            report.window.open = false;
            editor.toggle(font);
        }
        return true;
    }

    private Status phase() {
        return Status.values()[Math.clamp(menu.value(0), 0, Status.values().length - 1)];
    }

    private Component label(String key) {
        String id = "gui.singulo.construction." + key;
        return switch (key) {
            case "crew_hint" -> Component.translatable(id, menu.value(ConstructionMenu.CREW_MAX));
            case "auto_hint" -> Component.translatable(id, menu.value(ConstructionMenu.RECRUIT_RANGE));
            case "work_costs" -> Component.translatable(id, menu.value(ConstructionMenu.PLACE_FE), menu.value(ConstructionMenu.REMOVE_FE));
            case "flight_costs" -> Component.translatable(id, menu.value(ConstructionMenu.FLIGHT_FE), menu.value(ConstructionMenu.FLIGHT_CAPACITY));
            default -> Component.translatable(id);
        };
    }

    private boolean running() { return menu.value(7) != 0; }
    private Mode mode() { return Mode.values()[Math.clamp(menu.value(ConstructionMenu.MODE), 0, Mode.values().length - 1)]; }
    private boolean clearSite() { return menu.value(ConstructionMenu.CLEAR_ENABLED) != 0; }
    private boolean excavating() { return menu.value(ConstructionMenu.EXCAVATING) != 0; }

    private String clearanceLabel() {
        if (excavating()) return "excavate_on";
        if (menu.clearanceAction(net.minecraft.client.Minecraft.getInstance().hasShiftDown()) == ConstructionMenu.EXCAVATE) return "excavate";
        return clearSite() ? "clear_on" : "clear";
    }

    private boolean needsSiteWork() { return phase() == Status.NEEDS_DIG || phase() == Status.NEEDS_CLEAR; }

    private Component clearCount() {
        return Component.translatable("gui.singulo.construction.clear_count",
                menu.value(ConstructionMenu.TO_REMOVE), menu.value(ConstructionMenu.EXCLUDED));
    }

    private void clearanceDetails(List<Component> lines) {
        if (!clearSite()) return;
        lines.add(clearCount());
        if (!previewing() || menu.value(ConstructionMenu.EXCLUDED) == 0) return;
        var pos = new BlockPos(menu.value(ConstructionMenu.EXAMPLE_X), menu.value(ConstructionMenu.EXAMPLE_Y),
                menu.value(ConstructionMenu.EXAMPLE_Z));
        var level = minecraft == null ? null : minecraft.level;
        if (level != null && level.isLoaded(pos) && !level.isEmptyBlock(pos)) {
            lines.add(Component.translatable("gui.singulo.construction.excluded_at",
                    level.getBlockState(pos).getBlock().getName(), pos.getX(), pos.getY(), pos.getZ()));
        }
    }
    private boolean previewing() { return !running() && phase() != Status.FINISHED && menu.hasDesign(); }
    private boolean editable() { return !running() || phase() == Status.PAUSED; }
    private long selected() { return menu.roster().workers().stream().filter(Worker::selected).count(); }
    private int crewLimit() {
        int limit = menu.value(ConstructionMenu.CREW_LIMIT);
        return limit > 0 ? limit : ConstructionStationBlockEntity.DEFAULT_CREW;
    }

    private int primary() {
        if (running()) return phase() == Status.PAUSED ? ConstructionMenu.RESUME : ConstructionMenu.PAUSE;
        return switch (mode()) {
            case BUILD -> ConstructionMenu.START;
            case REPAIR -> ConstructionMenu.START_REPAIR;
            case SALVAGE -> ConstructionMenu.START_SALVAGE;
        };
    }

    private boolean enabled(int action) {
        return switch (action) {
            case ConstructionMenu.START_SALVAGE, ConstructionMenu.START_REPAIR, ConstructionMenu.START,
                    ConstructionMenu.RESUME -> menu.hasDesign() && !needsSiteWork()
                    && phase() != Status.FINISHED && phase() != Status.BLOCKED && phase() != Status.MANUAL
                    && (menu.roster().automatic() || selected() > 0);
            case ConstructionMenu.PAUSE -> phase() != Status.RETURNING;
            case ConstructionMenu.CANCEL -> running();
            case ConstructionMenu.CLEAR, ConstructionMenu.EXCAVATE -> previewing() && mode() == Mode.BUILD;
            case ConstructionMenu.AUTO -> editable() && !menu.roster().automatic();
            case ConstructionMenu.SELECT -> editable() && menu.roster().automatic();
            case ConstructionMenu.FEWER_WORKERS -> editable() && crewLimit() > ConstructionStationBlockEntity.MIN_CREW
                    && (menu.roster().automatic() || selected() < crewLimit());
            case ConstructionMenu.MORE_WORKERS -> editable() && crewLimit() < menu.value(ConstructionMenu.CREW_MAX);
            case ConstructionMenu.LEFT -> previewing() && menu.value(ConstructionMenu.OFFSET) > menu.value(ConstructionMenu.MIN_OFFSET);
            case ConstructionMenu.RIGHT -> previewing() && menu.value(ConstructionMenu.OFFSET) < menu.value(ConstructionMenu.MAX_OFFSET);
            default -> false;
        };
    }

    private boolean selectable(Worker worker) {
        return editable() && !menu.roster().automatic() && (worker.selected() || selected() < crewLimit());
    }

    // 入れた直後に画面を閉じても、着工するまでは外から位置を確認できる。
    private void updateProjection() {
        var card = menu.getSlot(0).getItem();
        int offset = menu.value(ConstructionMenu.OFFSET);
        boolean approach = menu.value(ConstructionMenu.OPENING_APPROACH) != 0;
        if (!previewing()) {
            HologramRenderer.clearPreview(menu.station());
            projected = ItemStack.EMPTY;
        } else if (offset != projectedOffset || projectedClearance != clearSite() || projectedExcavation != excavating()
                || projectedApproach != approach || !ItemStack.isSameItemSameComponents(card, projected)) {
            projected = card.copy();
            projectedOffset = offset;
            projectedClearance = clearSite();
            projectedExcavation = excavating();
            projectedApproach = approach;
            HologramRenderer.preview(menu.station(), card, offset, true, projectedClearance, projectedExcavation, approach);
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (!previewing()) editor.close();
        updateProjection();
    }

    @Override
    public void removed() {
        updateProjection();
        super.removed();
    }

    @Override
    protected Panel.Status status() {
        return switch (phase()) {
            case BUILDING, RETURNING, CLEARING -> Panel.Status.RUN;
            case FINISHED, IDLE, READY -> Panel.Status.IDLE;
            case PAUSED -> Panel.Status.OFF;
            default -> Panel.Status.WARN;
        };
    }

    @Override
    protected Component statusText() {
        return phase() == Status.CLEARING && excavating() ? label("excavating") : phase().text();
    }

    @Override
    protected int statusColor() {
        return status() == Panel.Status.WARN ? GuiSkin.WARN : phase() == Status.IDLE || phase() == Status.PAUSED ? GuiSkin.IDLE : GuiSkin.OK;
    }

    private void button(GuiGraphicsExtractor g, int mx, int my, int x, int y, int width, int action, String key) {
        boolean mode = action == ConstructionMenu.AUTO || action == ConstructionMenu.SELECT;
        boolean on = action == ConstructionMenu.CLEAR ? clearSite() && phase() != Status.NEEDS_DIG
                : mode && (action == ConstructionMenu.AUTO) == menu.roster().automatic();
        var state = on ? Panel.Press.ON : !enabled(action) ? Panel.Press.DISABLED
                : isHovering(x, y, width, 16, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL;
        Panel.labelButton(g, font, skin, leftPos + x, topPos + y, width, 16, label(key), state);
        if (action == primary() && state == Panel.Press.DISABLED && editable() && !menu.roster().automatic()
                && selected() == 0) {
            area(x, y, width, 16, List.of(label("select_hint")));
        } else if (action == ConstructionMenu.START_SALVAGE) {
            area(x, y, width, 16, List.of(label("salvage_hint"), clearCount()));
        } else if (action == ConstructionMenu.START_REPAIR) {
            area(x, y, width, 16, List.of(label("repair_hint")));
        } else if (mode || action == ConstructionMenu.PAUSE || action == ConstructionMenu.CANCEL && running()) {
            area(x, y, width, 16, List.of(label(key + "_hint")));
        } else if (action == ConstructionMenu.CLEAR || action == ConstructionMenu.START && (clearSite() || needsSiteWork())) {
            var lines = new ArrayList<Component>();
            if (needsSiteWork()) lines.add(statusText());
            clearanceDetails(lines);
            lines.add(label("clear_hint"));
            lines.add(label("reclaim_hint"));
            if (excavating()) lines.add(label("excavate_active"));
            else if (action == ConstructionMenu.CLEAR || phase() == Status.NEEDS_DIG) lines.add(label("excavate_hint"));
            area(x, y, width, 16, lines);
        }
    }

    private void shiftButton(GuiGraphicsExtractor g, int mx, int my, int action) {
        boolean left = action == ConstructionMenu.LEFT;
        int x = left ? SHIFT_LEFT : SHIFT_RIGHT;
        var state = !enabled(action) ? Panel.Press.DISABLED
                : isHovering(x, SHIFT_Y, SHIFT_W, SHIFT_H, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL;
        Panel.labelButton(g, font, skin, leftPos + x, topPos + SHIFT_Y, SHIFT_W, SHIFT_H,
                Component.literal(left ? "◀" : "▶"), state);
        area(x, SHIFT_Y, SHIFT_W, SHIFT_H, List.of(label(left ? "left" : "right"), label("shift_hint")));
    }

    private void crewButton(GuiGraphicsExtractor g, int mx, int my, boolean more) {
        int x = more ? CREW_PLUS : CREW_MINUS;
        boolean active = enabled(more ? ConstructionMenu.MORE_WORKERS : ConstructionMenu.FEWER_WORKERS);
        var state = !active ? Panel.Press.DISABLED : isHovering(x, CREW_Y, CREW_BUTTON, CREW_BUTTON, mx, my)
                ? Panel.Press.HOVER : Panel.Press.NORMAL;
        Panel.button(g, skin, leftPos + x, topPos + CREW_Y, CREW_BUTTON, CREW_BUTTON, state);
        int color = active ? skin.text() : skin.dim();
        if (more) Panel.plusIcon(g, leftPos + x + 4, topPos + CREW_Y + 4, color);
        else Panel.minusIcon(g, leftPos + x + 4, topPos + CREW_Y + 4, color);
        boolean deselect = !more && editable() && crewLimit() > ConstructionStationBlockEntity.MIN_CREW
                && !menu.roster().automatic() && selected() >= crewLimit();
        area(x, CREW_Y, CREW_BUTTON, CREW_BUTTON, List.of(label(deselect ? "crew_deselect" : "crew_hint")));
    }

    private static int thumbHeight(int count) {
        return Math.max(4, ROWS * LIST_H / count);
    }

    private int thumbTop(int count) {
        return topPos + LIST_Y + (int) Math.round((LIST_H - thumbHeight(count)) * (double) scroll / (count - ROWS));
    }

    private void dragWorkers(double my, int count) {
        if (count <= ROWS) {
            scroll = 0;
            scrollGrab = -1;
            return;
        }
        double position = (my - topPos - LIST_Y - scrollGrab) / (LIST_H - thumbHeight(count));
        scroll = (int) Math.round(Math.clamp(position, 0, 1) * (count - ROWS));
    }

    private void workers(GuiGraphicsExtractor g, int mx, int my) {
        button(g, mx, my, LIST_X, 23, 51, ConstructionMenu.AUTO, "auto");
        button(g, mx, my, LIST_X + 54, 23, 52, ConstructionMenu.SELECT, "select");
        var workers = menu.roster().workers();
        scroll = Math.clamp(scroll, 0, Math.max(0, workers.size() - ROWS));
        int x = leftPos + LIST_X, y = topPos + LIST_Y;
        int rowWidth = workers.size() > ROWS ? LIST_W - TRACK_W : LIST_W;
        if (workers.size() <= ROWS) scrollGrab = -1;
        Panel.well(g, skin, x, y, LIST_W, LIST_H);
        if (workers.isEmpty()) {
            AndroidStationScreen.fitCentered(g, font, label("waiting"), x + 3, y + 17, LIST_W - 6, 0xFFE9EDF0);
            area(LIST_X, LIST_Y, LIST_W, LIST_H, List.of(label("auto_hint")));
        }
        for (int i = 0; i < ROWS && i + scroll < workers.size(); i++) {
            Worker worker = workers.get(i + scroll);
            int ry = y + i * ROW_HEIGHT;
            boolean chosen = worker.assigned() || !menu.roster().automatic() && worker.selected();
            boolean canPick = selectable(worker);
            boolean hover = canPick && scrollGrab < 0 && Panel.inside(mx, my, x, ry, rowWidth, ROW_HEIGHT);
            if (canPick) Panel.clickable(g, x, ry, rowWidth, ROW_HEIGHT);
            if (chosen || hover) g.fill(x, ry, x + rowWidth, ry + ROW_HEIGHT, chosen ? 0xFF18666B : skin.shade());
            g.fill(x + 4, ry + 4, x + 10, ry + 10, 0xFF000000 | worker.accent());
            var fullName = worker.name().copy().append(" #" + worker.id().toString().substring(0, 6));
            boolean duplicate = workers.stream().anyMatch(other -> other != worker && worker.name().equals(other.name()));
            AndroidStationScreen.fit(g, font, duplicate ? fullName : worker.name(), x + 14, ry + 3, LIST_W - 33,
                    canPick || chosen || menu.roster().automatic() ? 0xFFE9EDF0 : 0xFFBFC8D0);
            if (chosen && canPick) Panel.minusIcon(g, x + LIST_W - 14, ry + 3, GuiSkin.OK);
            else if (chosen) Panel.statusGlyph(g, x + LIST_W - 14, ry + 3, Panel.Status.RUN, GuiSkin.OK);
            else if (canPick) Panel.plusIcon(g, x + LIST_W - 14, ry + 3, 0xFFE9EDF0);
            area(LIST_X, ry - topPos, rowWidth, ROW_HEIGHT, List.of(fullName,
                    worker.assigned() ? label("task_" + ConstructionStationBlockEntity.Action.values()[worker.action()]
                            .name().toLowerCase(java.util.Locale.ROOT)) : label(menu.roster().automatic() ? "auto_hint" : "select_hint")));
        }
        if (workers.size() > ROWS) {
            int sy = thumbTop(workers.size());
            boolean hover = Panel.inside(mx, my, x + rowWidth, y, TRACK_W, LIST_H);
            g.fill(x + rowWidth, y, x + LIST_W, y + LIST_H, skin.dark());
            g.fill(x + rowWidth, sy, x + LIST_W, sy + thumbHeight(workers.size()),
                    hover || scrollGrab >= 0 ? skin.accentHi() : skin.accent());
        }
    }

    private void modules(GuiGraphicsExtractor g) {
        stationModules(g, menu.slots.subList(menu.firstModule(), menu.slots.size()), label("modules"), label("modules_hint"));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
        clearStats();
        drawFrame(g, mx, my);
        for (int i = 0; i < ConstructionStationBlockEntity.SLOTS; i++) {
            var slot = menu.getSlot(i);
            Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
            if (i == 0 && !slot.hasItem()) Panel.ghost(g, leftPos + slot.x, topPos + slot.y, "construction_blueprint");
        }
        modules(g);
        int cap = ConstructionStationBlockEntity.CAPACITY;
        Panel.gauge(g, skin, leftPos + 9, topPos + 25, 7, 57, (double) menu.value(1) / cap, Panel.GLOW);
        var costs = new ArrayList<>(Panel.energyLines(menu.value(1), cap));
        costs.add(label("work_costs"));
        costs.add(label(menu.value(ConstructionMenu.FLIGHT_CAPACITY) > 0 ? "flight_costs" : "no_flights"));
        area(9, 25, 7, 57, costs);
        var card = menu.getSlot(0).getItem();
        var name = card.isEmpty() ? Component.translatable("item.singulo.construction_blueprint") : ConstructionBlueprintItem.description(card);
        var custom = card.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
        AndroidStationScreen.fit(g, font, custom == null ? name : custom, leftPos + 43, topPos + 24, 83, skin.text());
        area(43, 23, 83, 11, custom == null ? List.of(name) : List.of(custom, name));
        var details = new ArrayList<Component>();
        details.add(statusText());
        if (needsSiteWork()) details.add(label(phase() == Status.NEEDS_DIG ? "excavate_hint" : "clear_hint"));
        clearanceDetails(details);
        if (menu.value(9) != 0) {
            var pos = new BlockPos(menu.value(10), menu.value(11), menu.value(12));
            var at = Component.literal(pos.toShortString());
            if (phase() == Status.MANUAL) {
                var target = BuiltInRegistries.BLOCK.byId(menu.value(ConstructionMenu.MANUAL_BLOCK));
                if (target != null) at = target.getName().copy().append("  ").append(at);
            } else {
                var level = minecraft == null ? null : minecraft.level;
                if (level != null && level.isLoaded(pos) && !level.isEmptyBlock(pos)) {
                    at = level.getBlockState(pos).getBlock().getName().copy().append("  ").append(at);
                }
            }
            details.add(at);
        }
        if (menu.value(8) != 0) details.add(Component.translatable("gui.singulo.construction.supply"));
        for (int i = 13; i < ConstructionMenu.OFFSET && menu.value(i + 1) > 0; i += 2) {
            if (i == 13) details.add(Component.translatable("gui.singulo.construction.missing"));
            details.add(new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.byId(menu.value(i))).getHoverName().copy().append(" × " + menu.value(i + 1)));
        }
        boolean shortage = phase() == Status.READY && menu.value(14) > 0;
        var summary = previewing() && clearSite() && status() != Panel.Status.WARN ? clearCount()
                : shortage ? label("missing") : statusText();
        AndroidStationScreen.fit(g, font, summary, leftPos + 43, topPos + 36, 83,
                status() == Panel.Status.WARN || shortage || previewing() && clearSite() ? 0xFF9B4C14 : 0xFF136968);
        area(43, 35, 83, 11, details);
        if (previewing()) {
            shiftButton(g, mx, my, ConstructionMenu.LEFT);
            shiftButton(g, mx, my, ConstructionMenu.RIGHT);
            int offset = menu.value(ConstructionMenu.OFFSET);
            AndroidStationScreen.fitCentered(g, font, Component.literal((offset > 0 ? "+" : "") + offset),
                    leftPos + SHIFT_LEFT + SHIFT_W, topPos + 51, SHIFT_RIGHT - SHIFT_LEFT - SHIFT_W, skin.text());
            area(SHIFT_LEFT + SHIFT_W, SHIFT_Y, SHIFT_RIGHT - SHIFT_LEFT - SHIFT_W, SHIFT_H, List.of(label("shift_hint")));
        } else if (menu.value(3) > 0) {
            stat(g, 22, 51, Panel.Icon.RANGE, skin.ink(Panel.GLOW), (menu.value(2) + 1) + "/" + menu.value(3), skin.text(), details);
        }
        if (previewing()) {
            Panel.labelButton(g, font, skin, leftPos + 77, topPos + SHIFT_Y, 48, SHIFT_H, label("rotate"),
                    isHovering(77, SHIFT_Y, 48, SHIFT_H, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL);
            area(77, SHIFT_Y, 48, SHIFT_H, List.of(label("transform_hint")));
        } else if (menu.value(3) > 0) {
            var progress = Component.literal(menu.value(5) + " / " + menu.value(6));
            AndroidStationScreen.fitCentered(g, font, progress, leftPos + 76, topPos + 51, 49, skin.text());
            area(76, 50, 49, 11, details);
        }
        String start = switch (mode()) {
            case BUILD -> "start";
            case REPAIR -> "start_repair";
            case SALVAGE -> "start_salvage";
        };
        button(g, mx, my, 21, ACTION_Y, 59, primary(), !running() ? start : phase() == Status.PAUSED ? "resume" : "pause");
        if (previewing() && mode() != Mode.BUILD) {
            Panel.labelButton(g, font, skin, leftPos + 83, topPos + ACTION_Y, 42, 16, label("build"),
                    isHovering(83, ACTION_Y, 42, 16, mx, my) ? Panel.Press.HOVER : Panel.Press.NORMAL);
            area(83, ACTION_Y, 42, 16, List.of(label("build_hint")));
        } else if (previewing()) button(g, mx, my, 83, ACTION_Y, 42, ConstructionMenu.CLEAR, clearanceLabel());
        else button(g, mx, my, 83, ACTION_Y, 42, ConstructionMenu.CANCEL, "cancel");
        workers(g, mx, my);
        crewButton(g, mx, my, false);
        crewButton(g, mx, my, true);
        long count = editable() ? Math.min(menu.value(ConstructionMenu.RECRUIT_LIMIT),
                menu.roster().automatic() ? menu.roster().workers().size() : selected())
                : menu.value(4);
        int crewLeft = CREW_MINUS + CREW_BUTTON + 2;
        int crewWidth = CREW_PLUS - 2 - crewLeft;
        var crew = Component.literal(count + "/" + crewLimit());
        int icon = crewLeft + Math.max(0, crewWidth - 10 - font.width(crew)) / 2;
        Panel.icon(g, leftPos + icon, topPos + 91, Panel.Icon.PERSON, skin.ink(Panel.GLOW));
        AndroidStationScreen.fit(g, font, crew, leftPos + icon + 10, topPos + 91, crewLeft + crewWidth - icon - 10, skin.text());
        area(crewLeft, 90, crewWidth, 10, List.of(label("workers"), label("crew_hint")));
        Panel.icon(g, leftPos + 10, topPos + 91, Panel.Icon.BOX, skin.ink(Panel.GLOW));
        AndroidStationScreen.fit(g, font, label("report"), leftPos + 21, topPos + 91, 106, skin.text());
        if (menu.value(6) > 0) AndroidStationScreen.fitCentered(g, font,
                Component.literal(Math.clamp(100 * menu.value(5) / menu.value(6), 0, 100) + "%"),
                leftPos + 130, topPos + 91, 37, skin.text());
        area(9, 90, REPORT_W, 11, List.of(label("report"), label("parts_hint")));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float dt) {
        super.extractRenderState(g, mouseX, mouseY, dt);
        editor.render(g, font, skin, leftPos, topPos, width, height, mouseX, mouseY, dt);
        report.render(g, font, skin, leftPos, topPos, width, height, mouseX, mouseY);
        if (scrollGrab >= 0 || overPopup(mouseX, mouseY)) return;
        if (!renderFrameTooltips(g, mouseX, mouseY) && !renderStatTooltips(g, mouseX, mouseY)) extractTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        return editor.keyPressed(event) || super.keyPressed(event);
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        return editor.charTyped(event) || super.charTyped(event);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        double mx = event.x(), my = event.y(); int button = event.button();
        if (button == 0 && scrollGrab >= 0) {
            dragWorkers(my, menu.roster().workers().size());
            return true;
        }
        return report.window.drag(leftPos, topPos, mx, my) || editor.window.drag(leftPos, topPos, mx, my)
                || super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double mx = event.x(), my = event.y(); int button = event.button();
        if (button == 0 && scrollGrab >= 0) {
            scrollGrab = -1;
            return true;
        }
        return report.window.release() || editor.window.release() || super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (report.scroll(mx, my, dy)) return true;
        if (overPopup(mx, my)) return true;
        if (Panel.inside(mx, my, leftPos + LIST_X, topPos + LIST_Y, LIST_W, LIST_H)) {
            scroll = Math.clamp(scroll - (int) Math.signum(dy), 0, Math.max(0, menu.roster().workers().size() - ROWS));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    private void click(int action) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y(); int button = event.button();
        if (report.click(mx, my, button) || editor.click(event, doubleClick)) return true;
        if (button == 0) {
            if (isHovering(9, 90, REPORT_W, 11, mx, my)) return clickRail(REPORT, button);
            if (previewing() && isHovering(77, SHIFT_Y, 48, SHIFT_H, mx, my)) {
                ClientPacketDistributor.sendToServer(new BlueprintEdit(menu.containerId, BlueprintEdit.ROTATE, ""));
                return true;
            }
            if (previewing() && mode() != Mode.BUILD && isHovering(83, ACTION_Y, 42, 16, mx, my)) {
                click(ConstructionMenu.BUILD);
                return true;
            }
            int action = -1;
            if (isHovering(21, ACTION_Y, 59, 16, mx, my)) action = primary();
            if (isHovering(83, ACTION_Y, 42, 16, mx, my)) {
                action = previewing() ? menu.clearanceAction(net.minecraft.client.Minecraft.getInstance().hasShiftDown()) : ConstructionMenu.CANCEL;
            }
            if (isHovering(LIST_X, 23, 51, 16, mx, my)) action = ConstructionMenu.AUTO;
            if (isHovering(LIST_X + 54, 23, 52, 16, mx, my)) action = ConstructionMenu.SELECT;
            if (isHovering(CREW_MINUS, CREW_Y, CREW_BUTTON, CREW_BUTTON, mx, my)) action = ConstructionMenu.FEWER_WORKERS;
            if (isHovering(CREW_PLUS, CREW_Y, CREW_BUTTON, CREW_BUTTON, mx, my)) action = ConstructionMenu.MORE_WORKERS;
            if (isHovering(SHIFT_LEFT, SHIFT_Y, SHIFT_W, SHIFT_H, mx, my)) action = ConstructionMenu.LEFT;
            if (isHovering(SHIFT_RIGHT, SHIFT_Y, SHIFT_W, SHIFT_H, mx, my)) action = ConstructionMenu.RIGHT;
            if (enabled(action)) {
                click(action);
                return true;
            }
            if (Panel.inside(mx, my, leftPos + LIST_X, topPos + LIST_Y, LIST_W, LIST_H)) {
                int count = menu.roster().workers().size();
                scroll = Math.clamp(scroll, 0, Math.max(0, count - ROWS));
                if (count > ROWS && mx >= leftPos + LIST_X + LIST_W - TRACK_W) {
                    // つまみをつかんだ位置を保つ。溝を押した場合はクリック位置につまみの中央を合わせる。
                    double offset = my - thumbTop(count);
                    int length = thumbHeight(count);
                    if (offset >= 0 && offset < length) scrollGrab = offset;
                    else {
                        scrollGrab = length / 2.0;
                        dragWorkers(my, count);
                    }
                    return true;
                }
                int index = scroll + (int) (my - topPos - LIST_Y) / ROW_HEIGHT;
                if (index < count) {
                    var worker = menu.roster().workers().get(index);
                    if (selectable(worker)) ClientPacketDistributor.sendToServer(new ConstructionRoster.Pick(menu.containerId, worker.id()));
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
