package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.construction.ConstructionBlueprintItem;
import io.github.genichimaruo.singulo.construction.ConstructionScannerBlock;
import io.github.genichimaruo.singulo.construction.ConstructionScannerMenu;
import io.github.genichimaruo.singulo.construction.RecordedStructure;
import io.github.genichimaruo.singulo.construction.RecordedPlacement;
import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.MapColor;

/** 装置の設計図スロットとプレビュー。範囲選択中も、書き換え前の記録を層ごとに見比べられる。 */
public final class ConstructionScannerScreen extends FramedScreen<ConstructionScannerMenu> {
    private static final int MAP_X = 136, MAP_Y = 22, MAP_W = 104, MAP_H = 96;
    private static final int ACTION_Y = 122;
    private static final int INK = 0xFF14686F, SCREEN = 0xFF102734, LIGHT = 0xFFA5F7FA;
    private static final int GOLD = 0xFFFFC64D, SIZE_Y = 65;
    private static final int[] PART_COLORS = {0xFF58D7E9, 0xFFA19FEA, 0xFFA0D88D, 0xFFF68FBE, 0xFF4586BC,
            0xFF67CEAD, 0xFFEEE3CC, 0xFFB57BC9};
    private int layer;
    private boolean saved, following = true, wasScanning, ready;
    @Nullable private Component issue;
    @Nullable private BlockPos failedAt;
    @Nullable private GlobalPos first, second;
    @Nullable private RecordedStructure record;
    @Nullable private View selection, view;
    @Nullable private Slice slice;
    @Nullable private Design design;

    private record View(BlockPos origin, int width, int height, int depth, @Nullable Map<BlockPos, BlockState> data,
                        int bottom) {
        View(BlockPos origin, int width, int height, int depth, @Nullable Map<BlockPos, BlockState> data) {
            this(origin, width, height, depth, data, data == null ? origin.getY()
                    : data.keySet().stream().mapToInt(BlockPos::getY).min().orElse(origin.getY()));
        }
    }
    private record Slice(View view, int layer, long tick, BlockState[] blocks, int[] colors, boolean[] manual, int count) {}
    private record Part(ItemStack icon, int count, int color) {}
    private record Design(Blueprints.Kind kind, int size, Component name, View view,
                          Map<Block, Part> parts, List<Component> materials, int total) {
        int controllerLayer() { return -view.origin.getY(); }
        int min() { return kind.defaultSize(); }
        int max() { return kind.sizes()[kind.sizes().length - 1]; }

        /** 空気指定も含む外寸と、コントローラーを含む実部材数を分けて集計する。 */
        static Design build(Blueprints.Kind kind, int size) {
            var layout = Blueprints.layout(kind, BlockPos.ZERO, Direction.SOUTH, size);
            var bounds = BoundingBox.encapsulatingPositions(layout.keySet()).orElseThrow();
            var view = new View(new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ()),
                    bounds.getXSpan(), bounds.getYSpan(), bounds.getZSpan(), layout);
            var controller = Blueprints.controllerBlock(kind);
            var counts = new LinkedHashMap<Block, Integer>();
            int total = 0;
            for (var state : layout.values()) {
                if (state.isAir()) continue;
                counts.merge(state.getBlock(), 1, Integer::sum);
                total++;
            }
            var parts = new LinkedHashMap<Block, Part>();
            var materials = new ArrayList<Component>();
            materials.add(label("materials", total));
            int i = 0;
            for (var e : counts.entrySet()) {
                var block = e.getKey();
                int color = block == controller ? GOLD : PART_COLORS[i++ % PART_COLORS.length];
                parts.put(block, new Part(new ItemStack(block), e.getValue(), color));
                materials.add(Component.empty().append(Component.literal("■ ").withStyle(style -> style.withColor(color)))
                        .append(block.getName()).append(" × " + e.getValue()));
            }
            return new Design(kind, size, Component.translatable("multiblock.singulo." + kind.id()),
                    view, parts, materials, total);
        }
    }

    public ConstructionScannerScreen(ConstructionScannerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, ConstructionScannerMenu.WIDTH, ConstructionScannerMenu.HEIGHT);
        skin = GuiSkin.android(0x32D6DE);
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("gui.singulo.construction_scanner." + key, args);
    }

    private static Component coords(BlockPos pos) {
        return Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
    }

    private static boolean blueprint(ItemStack stack) {
        return stack.getItem() instanceof ConstructionBlueprintItem;
    }

    @Nullable
    private View selectedArea() {
        if (first == null || second == null || minecraft.level == null
                || !first.dimension().equals(minecraft.level.dimension()) || !second.dimension().equals(first.dimension())) return null;
        var low = io.github.genichimaruo.singulo.compat.Legacy.min(first.pos(), second.pos());
        var high = io.github.genichimaruo.singulo.compat.Legacy.max(first.pos(), second.pos());
        int limit = RecordedStructure.MAX_SIDE;
        if ((long) high.getX() - low.getX() >= limit || (long) high.getY() - low.getY() >= limit
                || (long) high.getZ() - low.getZ() >= limit) return null;
        return new View(low, high.getX() - low.getX() + 1, high.getY() - low.getY() + 1,
                high.getZ() - low.getZ() + 1, null);
    }

    private void showSaved(boolean show) {
        saved = show && record != null;
        view = saved ? new View(BlockPos.ZERO, record.width(), record.height(), record.depth(), record.blocks()) : selection;
        layer = view == null ? 0 : Math.min(layer, view.height - 1);
        following = !saved;
    }

    private void sync() {
        var kind = menu.controller();
        if (kind != null) {
            ready = menu.canWrite();
            int size = menu.designSize();
            if (!kind.validSize(size)) size = kind.defaultSize();
            // カードを切り替えても機械の設計や確認中の層は変えない。
            if (design == null || design.kind != kind || design.size != size) {
                boolean changed = design == null || design.kind != kind;
                design = Design.build(kind, size);
                view = design.view;
                layer = changed ? design.controllerLayer() : Math.min(layer, view.height - 1);
            }
            saved = following = wasScanning = false;
            if (slice == null || slice.view != view || slice.layer != layer) slice = readSlice(0);
            return;
        }
        if (menu.table()) {
            design = null;
            view = null;
            slice = null;
            ready = false;
            return;
        }
        var card = menu.card();
        ready = menu.canStart();
        issue = menu.issue();
        var a = SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_CORNER.get());
        var b = SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_END.get());
        var stored = SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_RECORD.get());
        boolean scanning = menu.ownScan();
        if (!Objects.equals(a, first) || !Objects.equals(b, second) || record != stored
                || scanning && !wasScanning) {
            first = a;
            second = b;
            record = stored;
            selection = selectedArea();
            layer = 0;
            showSaved(selection == null && record != null);
        }
        wasScanning = scanning;
        var failure = menu.failedAt();
        // 読めなかった段に一度だけ移動する。その後の手動操作は妨げない。
        if (failure != null && !failure.equals(failedAt) && selection != null) {
            showSaved(false);
            layer = io.github.genichimaruo.singulo.compat.Legacy.clamp(failure.getY() - selection.origin.getY(), 0, selection.height - 1);
        }
        failedAt = failure;
        if (view == null || minecraft.level == null) {
            slice = null;
            return;
        }
        if (scanning && following) layer = io.github.genichimaruo.singulo.compat.Legacy.clamp(Mth.floor(menu.progress() * view.height), 0, view.height - 1);
        // ワールドは表示中の層だけ。記録を表示中は現地のチャンクも時間も参照しない。
        long tick = saved ? 0 : minecraft.level.getGameTime() / 4;
        if (slice == null || slice.view != view || slice.layer != layer || slice.tick != tick) slice = readSlice(tick);
    }

    private boolean manual(BlockPos pos, BlockState state, Map<BlockPos, Boolean> water) {
        if (view.data != null) return RecordedPlacement.manual(pos, state, view.bottom, view.data::get, water);
        return RecordedPlacement.manual(pos, state, view.bottom, other -> {
            var offset = other.subtract(view.origin);
            if (offset.getX() < 0 || offset.getX() >= view.width || offset.getY() < 0 || offset.getY() >= view.height
                    || offset.getZ() < 0 || offset.getZ() >= view.depth || !minecraft.level.isLoaded(other)) return null;
            return minecraft.level.getBlockState(other);
        }, water);
    }

    private Slice readSlice(long tick) {
        var states = new BlockState[view.width * view.depth];
        var colors = new int[states.length];
        var manual = new boolean[states.length];
        var water = new java.util.HashMap<BlockPos, Boolean>();
        int count = 0;
        for (int i = 0; i < states.length; i++) {
            BlockPos p = view.origin.offset(i % view.width, layer, i / view.width);
            if (view.data != null) states[i] = view.data.getOrDefault(p, Blocks.AIR.defaultBlockState());
            else if (minecraft.level.isLoaded(p)) states[i] = minecraft.level.getBlockState(p);
            var state = states[i];
            if (state == null || state.isAir()) continue;
            count++;
            if (design != null) colors[i] = design.parts.get(state.getBlock()).color;
            else if (manual(p, state, water)) {
                manual[i] = true;
                colors[i] = GOLD;
            } else {
                var color = state.getMapColor(saved ? EmptyBlockGetter.INSTANCE : minecraft.level, p);
                colors[i] = color == MapColor.NONE ? 0xFF96DAEF : GuiSkin.mix(color.col, 0xFFFFFF, 0.1F);
            }
        }
        return new Slice(view, layer, tick, states, colors, manual, count);
    }

    private boolean positionIssue() {
        return design == null && ConstructionScannerMenu.POSITION_ISSUE.equals(issue);
    }

    @Override
    protected Panel.Status status() {
        if (menu.busy()) return menu.ownScan() ? Panel.Status.RUN : Panel.Status.OFF;
        if (design != null) return ready ? Panel.Status.IDLE : Panel.Status.WARN;
        if (issue != null && second != null) return Panel.Status.WARN;
        return Panel.Status.IDLE;
    }

    @Override
    protected Component statusText() {
        if (menu.busy()) return label(menu.ownScan() ? "running" : "busy");
        if (menu.card().isEmpty()) return label("empty");
        if (menu.table()) return design == null || !ready ? label("pick_controller") : design.name;
        if (positionIssue()) return label("position");
        if (issue != null && second != null) return issue;
        if (ready) return label("ready");
        return label(record != null && first == null ? "saved" : "select");
    }

    @Override
    protected int statusColor() {
        if (design != null) return ready ? GOLD : GuiSkin.WARN;
        if (status() == Panel.Status.WARN) return GuiSkin.WARN;
        return menu.ownScan() || ready || saved ? GuiSkin.OK : GuiSkin.IDLE;
    }

    @Override
    protected List<Component> statusTooltip() {
        if (menu.busy()) return menu.ownScan() ? List.of(label("running_hint")) : List.of();
        if (design != null) {
            if (ready) return List.of(label("write_hint"));
            if (!menu.card().isEmpty()) return List.of(label("pick_hint"), label("card_hint"));
            return List.of(label("card_hint"));
        }
        if (menu.table()) return List.of(label("pick_hint"), label("card_hint"));
        if (menu.card().isEmpty()) return List.of(label("card_hint"));
        if (issue != null) return second == null || positionIssue() ? List.of(issue) : List.of(label("layer_hint"));
        if (ready) return List.of(label("start_hint"));
        return List.of(Component.translatable("message.singulo.construction.scanner_hint"));
    }

    private Panel.Press press(int mx, int my, int x, int y, int w, int h, boolean enabled, boolean on) {
        if (!enabled) return Panel.Press.DISABLED;
        if (Panel.inside(mx, my, leftPos + x, topPos + y, w, h)) return Panel.Press.HOVER;
        return on ? Panel.Press.ON : Panel.Press.NORMAL;
    }

    private void arrow(GuiGraphics g, int mx, int my, int x, int y, int sign, boolean vertical, boolean enabled) {
        var state = press(mx, my, x, y, 16, 16, enabled, false);
        Panel.button(g, skin, leftPos + x, topPos + y, 16, 16, state);
        int cx = leftPos + x + 8, cy = topPos + y + 8;
        for (int i = 0; i < 4; i++) {
            int k = sign * (1 - i);
            if (vertical) g.fill(cx - i, cy + k, cx + i + 1, cy + k + 1, enabled ? skin.text() : skin.dim());
            else g.fill(cx + k, cy - i, cx + k + 1, cy + i + 1, enabled ? skin.text() : skin.dim());
        }
    }

    private void cards(GuiGraphics g) {
        if (menu.table()) {
            int x = Math.max(108, inventoryLabelX + font.width(playerInventoryTitle) + 7);
            Panel.structureIcon(g, leftPos + x, topPos + inventoryLabelY, 0xFFA86A08);
            AndroidStationScreen.fit(g, font, label("pick_controller"), leftPos + x + 12, topPos + inventoryLabelY,
                    imageWidth - x - 20, 0xFF795010);
            area(x, inventoryLabelY, imageWidth - x - 8, 10, List.of(label("pick_hint")));
        }
        for (var slot : menu.slots) {
            int index = slot.getContainerSlot();
            if (slot.index == ConstructionScannerMenu.CARD_SLOT) continue;
            int sx = leftPos + slot.x, sy = topPos + slot.y;
            if (index == Inventory.SLOT_OFFHAND) {
                Panel.slot(g, skin, sx, sy);
                if (!slot.hasItem()) area(slot.x, slot.y, 16, 16, List.of(label("offhand")));
            }
            if (blueprint(slot.getItem())) {
                g.renderOutline(sx - 1, sy - 1, 18, 18, skin.accentLo());
            } else if (menu.table() && menu.controllerAt(index) != null) {
                Panel.clickable(g, sx, sy, 16, 16);
                g.renderOutline(sx - 1, sy - 1, 18, 18, GOLD);
                if (menu.controllerSlot() == index) {
                    g.fill(sx, sy, sx + 16, sy + 16, 0xFF81591C);
                    g.renderOutline(sx, sy, 16, 16, 0xFFFFF3BC);
                }
                area(slot.x, slot.y, 16, 16, List.of(slot.getItem().getHoverName(), label("pick_hint")));
            }
        }
        var slot = menu.getSlot(ConstructionScannerMenu.CARD_SLOT);
        Panel.slot(g, skin, leftPos + slot.x, topPos + slot.y);
        if (!slot.hasItem()) {
            Panel.ghost(g, leftPos + slot.x, topPos + slot.y, "construction_blueprint");
            area(slot.x, slot.y, 16, 16, List.of(label("card_hint")));
        }
        Panel.inset(g, skin, leftPos + 31, topPos + 22, 99, 22, SCREEN);
        var line = slot.hasItem() ? ConstructionBlueprintItem.description(slot.getItem()) : label("empty");
        AndroidStationScreen.fitCentered(g, font, line, leftPos + 34, topPos + 29, 93, LIGHT);
        area(31, 22, 99, 22, List.of(line, label(menu.busy() ? "running_hint" : "card_hint")));
    }

    private void sizeButton(GuiGraphics g, int mx, int my, int x, String text, int size) {
        var state = press(mx, my, x, SIZE_Y, 16, 16, !menu.busy() && size != design.size && design.kind.validSize(size), false);
        Panel.labelButton(g, font, skin, leftPos + x, topPos + SIZE_Y, 16, 16, Component.literal(text), state);
    }

    private void designDetails(GuiGraphics g, int mx, int my) {
        var controller = design.parts.get(Blueprints.controllerBlock(design.kind));
        g.renderItem(controller.icon, leftPos + 8, topPos + 46);
        AndroidStationScreen.fit(g, font, design.name, leftPos + 28, topPos + 50, 102, skin.text());
        area(8, 45, 122, 18, List.of(design.name, controller.icon.getHoverName(), label("controller_layer")));
        if (design.min() == design.max()) {
            Panel.inset(g, skin, leftPos + 8, topPos + SIZE_Y, 122, 16, SCREEN);
            AndroidStationScreen.fitCentered(g, font, label("fixed"), leftPos + 10, topPos + SIZE_Y + 4, 118, LIGHT);
        } else {
            sizeButton(g, mx, my, 8, "«", design.min());
            sizeButton(g, mx, my, 26, "−", design.size - 1);
            sizeButton(g, mx, my, 96, "+", design.size + 1);
            sizeButton(g, mx, my, 114, "»", design.max());
            String key = design.kind == Blueprints.Kind.COOLING_TOWER ? "height" : "side";
            AndroidStationScreen.fitCentered(g, font, label(key, design.size), leftPos + 44, topPos + SIZE_Y + 4, 50, INK);
            area(8, SIZE_Y, 122, 16, List.of(label(key, design.min() + "–" + design.max()), label("size_hint")));
        }
        var dimensions = Component.literal(view.width + "×" + view.height + "×" + view.depth);
        Panel.icon(g, leftPos + 9, topPos + 86, Panel.Icon.RANGE, INK);
        AndroidStationScreen.fit(g, font, dimensions, leftPos + 20, topPos + 86, 66, skin.text());
        area(8, 84, 79, 12, List.of(label("dimensions"), dimensions));
        Panel.icon(g, leftPos + 89, topPos + 86, Panel.Icon.BOX, INK);
        g.drawString(font, "×" + design.total, leftPos + 100, topPos + 86, skin.text(), false);
        area(87, 84, 43, 12, design.materials);
        // 凡例の色はプレビューと共通。全種類の名前と数は一覧にまとめて表示する。
        Panel.inset(g, skin, leftPos + 8, topPos + 97, 122, 22, SCREEN);
        int count = design.parts.size();
        int shown = count > 6 ? 5 : count;
        int start = leftPos + 11 + 10 * Math.max(0, 6 - count);
        int i = 0;
        for (var part : design.parts.values()) {
            if (i == shown) break;
            int x = start + 20 * i++;
            g.fill(x, topPos + 98, x + 16, topPos + 100, part.color);
            g.renderItem(part.icon, x, topPos + 101);
            g.renderItemDecorations(font, part.icon, x, topPos + 101, Integer.toString(part.count));
        }
        if (shown < count) g.drawString(font, "+" + (count - shown), leftPos + 112, topPos + 104, LIGHT, false);
        area(8, 97, 122, 22, design.materials);
        int writeWidth = 122;
        // 書き込みの音は成功したときにサーバーが鳴らす。
        Panel.quietLabelButton(g, font, skin, leftPos + 8, topPos + ACTION_Y, writeWidth, 17, label("write"),
                press(mx, my, 8, ACTION_Y, writeWidth, 17, ready, true));
        var writeTip = new ArrayList<Component>();
        writeTip.add(statusText());
        writeTip.addAll(statusTooltip());
        area(8, ACTION_Y, writeWidth, 17, writeTip);
    }

    private void corner(GuiGraphics g, int y, String name, @Nullable GlobalPos point) {
        g.drawString(font, name, leftPos + 9, topPos + y, INK, false);
        var value = point == null ? Component.literal("—") : coords(point.pos());
        AndroidStationScreen.fit(g, font, value, leftPos + 22, topPos + y, 107, point == null ? skin.dim() : skin.text());
        if (point != null) area(8, y, 122, 10, List.of(value, Component.literal(point.dimension().location().toString())));
    }

    private void details(GuiGraphics g, int mx, int my) {
        var info = new ArrayList<Component>();
        info.add(statusText());
        info.addAll(statusTooltip());
        int cost = menu.scanCost();
        var power = Component.translatable("message.singulo.construction.scan_power", cost, menu.energy());
        info.add(power);
        info.addAll(Panel.energyLines(menu.energy(), menu.capacity()));
        Panel.statusGlyph(g, leftPos + 9, topPos + 48, status(), skin.ink(statusColor()));
        if (status() == Panel.Status.WARN) {
            String reason = statusText().getString();
            if (font.width(reason) > 107) reason = font.plainSubstrByWidth(reason, 98) + "…";
            g.drawString(font, reason, leftPos + 22, topPos + 48, 0xFF994716, false);
        } else AndroidStationScreen.fit(g, font, statusText(), leftPos + 22, topPos + 48, 76, skin.text());
        float progress = menu.busy() ? Mth.clamp(menu.progress(), 0, 1) : saved ? 1 : 0;
        if (menu.busy() || saved && status() != Panel.Status.WARN) {
            String percent = Mth.floor(progress * 100) + "%";
            g.drawString(font, percent, leftPos + 129 - font.width(percent), topPos + 48, INK, false);
        }
        area(8, 46, 122, 12, info);
        Panel.labelButton(g, font, skin, leftPos + 8, topPos + 60, 60, 15, label("area"),
                press(mx, my, 8, 60, 60, 15, !saved || first != null, !saved));
        Panel.labelButton(g, font, skin, leftPos + 70, topPos + 60, 60, 15, label("saved"),
                press(mx, my, 70, 60, 60, 15, record != null, saved));
        area(8, 60, 122, 15, List.of(label("compare_hint")));

        Panel.icon(g, leftPos + 9, topPos + 80, Panel.Icon.RANGE, INK);
        var dimensions = view == null ? Component.literal("X × Y × Z")
                : Component.literal(view.width + " × " + view.height + " × " + view.depth);
        AndroidStationScreen.fit(g, font, dimensions, leftPos + 22, topPos + 80, 56, skin.text());
        int shown = selection != null ? cost : menu.energy();
        String amount = shown >= 1_000_000 ? EnergyText.shortForm(shown) : Integer.toString(shown);
        AndroidStationScreen.fitCentered(g, font, Component.literal(amount + " FE"),
                leftPos + 79, topPos + 80, 51, !menu.busy() && cost > menu.energy() ? 0xFF994716 : INK);
        area(8, 78, 122, 11, List.of(dimensions, power, label("layer_hint")));
        if (saved && slice != null) {
            Panel.icon(g, leftPos + 9, topPos + 91, Panel.Icon.BOX, INK);
            var total = Component.translatable("tooltip.singulo.construction.record_info", record.blocks().size(),
                    90 * ConstructionBlueprintItem.turns(menu.card()));
            AndroidStationScreen.fit(g, font, total, leftPos + 22, topPos + 91, 107, skin.text());
            area(8, 90, 122, 11, List.of(total));
            AndroidStationScreen.fit(g, font, label("blocks", slice.count), leftPos + 67, topPos + 102, 62, INK);
            AndroidStationScreen.fit(g, font, label("layer", layer + 1, view.height), leftPos + 9, topPos + 102, 55, INK);
        } else {
            corner(g, 91, "A", first);
            corner(g, 102, "B", second);
        }
        Panel.well(g, skin, leftPos + 9, topPos + 114, 120, 4);
        float charge = Mth.clamp(menu.energy() / (float) Math.max(1, menu.capacity()), 0, 1);
        int fill = Math.round((menu.busy() || saved ? progress : charge) * 120);
        if (fill > 0) {
            g.fill(leftPos + 9, topPos + 114, leftPos + 9 + fill, topPos + 118, skin.accent());
            Panel.glass(g, leftPos + 9, topPos + 114, fill, 4);
        }
        area(8, 113, 122, 6, info);
        Panel.labelButton(g, font, skin, leftPos + 8, topPos + ACTION_Y, 70, 17, label("start"),
                press(mx, my, 8, ACTION_Y, 70, 17, ready, true));
        Panel.labelButton(g, font, skin, leftPos + 81, topPos + ACTION_Y, 49, 17, label("cancel"),
                press(mx, my, 81, ACTION_Y, 49, 17, menu.ownScan(), false));
        area(8, ACTION_Y, 70, 17, ready ? List.of(power, label("start_hint"), label("running_hint")) : info);
        area(81, ACTION_Y, 49, 17, List.of(label("cancel_hint")));
    }

    private List<Component> cellInfo(int i) {
        var p = view.origin.offset(i % view.width, layer, i / view.width);
        var state = slice.blocks[i];
        if (state == null) return List.of(Component.translatable("message.singulo.construction.unloaded",
                p.getX(), p.getY(), p.getZ()));
        var name = state.getBlock().getName();
        if (design != null && p.equals(BlockPos.ZERO)) return List.of(name, label("controller_layer"));
        if (view.data == null && positionIssue()) return List.of(name, coords(p), issue);
        if (slice.manual[i]) return List.of(name, coords(p), label("manual_hint"));
        return List.of(name, coords(p), label("layer", layer + 1, view.height));
    }

    /**
     * 枠の角の印と左上の「N」に重ならない範囲で、1マスを最大の整数ピクセルにする。
     * 横長の降着ジェット鍛造炉のように、正方形に収めると小さくなる形も枠いっぱいに描く。
     */
    private static int previewCell(int width, int depth, int labelRight, int labelBottom) {
        final int margin = 5;
        for (int size = 24; size > 1; size--) {
            int w = size * width, h = size * depth;
            if (w > MAP_W - 2 * margin || h > MAP_H - 2 * margin) continue;
            // 外枠は1ピクセル外側に描く。「N」とは横か縦のどちらかで離れていればよい。
            if ((MAP_W - w) / 2 - 1 >= labelRight || (MAP_H - h) / 2 - 1 >= labelBottom) return size;
        }
        return 1;
    }

    /** 真上から見た実際の縦横比を保つ。未読込のマスと空気は区別する。 */
    private void preview(GuiGraphics g, int mx, int my) {
        int x = leftPos + MAP_X, y = topPos + MAP_Y;
        Panel.inset(g, skin, x, y, MAP_W, MAP_H, SCREEN);
        final int inset = 3, length = 6;
        for (int u : new int[]{x + inset, x + MAP_W - inset - length}) {
            for (int v : new int[]{y + inset, y + MAP_H - inset - length}) {
                int edge = u == x + inset ? u : u + length - 1;
                int top = v == y + inset ? v : v + length - 1;
                g.fill(u, top, u + length, top + 1, skin.accent());
                g.fill(edge, v, edge + 1, v + length, skin.accent());
            }
        }
        if (slice == null) {
            Panel.ghost(g, x + 44, y + 28, "construction_blueprint");
            AndroidStationScreen.fitCentered(g, font, label(menu.table() ? "pick_controller" : menu.card().isEmpty() ? "empty" : "select"),
                    x + 5, y + 54, MAP_W - 10, LIGHT);
            area(MAP_X, MAP_Y, MAP_W, MAP_H, statusTooltip());
        } else {
            g.drawString(font, "N", x + 5, y + 11, LIGHT, false);
            int size = previewCell(view.width, view.depth, 5 + font.width("N"), 11 + font.lineHeight);
            // 最大の加速器は一辺32マスに制御部が加わる。小さいマスには余白を設けない。
            int tile = size >= 4 ? size - 1 : size;
            int w = size * view.width, h = size * view.depth;
            int u = x + (MAP_W - w) / 2, v = y + (MAP_H - h) / 2;
            g.renderOutline(u - 1, v - 1, w + 1, h + 1, 0xFF427282);
            for (int i = 0; i < slice.blocks.length; i++) {
                int col = i % view.width, row = i / view.width;
                int left = u + col * size, top = v + row * size;
                int color = slice.colors[i];
                if (color == 0 && size >= 4) color = (col + row) % 2 == 0 ? 0xFF1A3747 : 0xFF1D4050;
                if (color != 0) g.fill(left, top, left + tile, top + tile, color);
                if (slice.blocks[i] == null) g.renderOutline(left, top, tile, tile, GuiSkin.WARN);
                else if (size >= 4 && !slice.blocks[i].isAir()) Panel.glass(g, left, top, tile, tile);
                if (view.data == null && failedAt != null && failedAt.equals(view.origin.offset(col, layer, row))) {
                    g.renderOutline(left - 1, top - 1, size + 1, size + 1, GuiSkin.WARN);
                }
                if (Panel.inside(mx, my, left, top, size, size)) {
                    g.renderOutline(left - 1, top - 1, size + 1, size + 1, 0xFFFFFFFF);
                    area(left - leftPos, top - topPos, size, size, cellInfo(i));
                }
            }
            if (design != null && layer == design.controllerLayer()) {
                int cx = u - view.origin.getX() * size, cy = v - view.origin.getZ() * size;
                g.renderOutline(cx - 1, cy - 1, tile + 2, tile + 2, GOLD);
            }
            if (menu.ownScan() && view.data == null) {
                float phase = menu.progress() * view.height - layer;
                if (phase >= 0 && phase <= 1) {
                    var right = minecraft.level.getBlockState(menu.scanner()).getOptionalValue(ConstructionScannerBlock.FACING)
                            .orElse(Direction.NORTH).getOpposite().getClockWise();
                    if ((right.getAxisDirection() == Direction.AxisDirection.POSITIVE) != (layer % 2 == 0)) phase = 1 - phase;
                    if (right.getAxis() == Direction.Axis.X) {
                        int at = u + Math.round(phase * (w - 1));
                        g.fill(at - 2, v, at + 3, v + h, 0x7733FFFF);
                        g.fill(at, v - 2, at + 1, v + h + 1, LIGHT);
                    } else {
                        int at = v + Math.round(phase * (h - 1));
                        g.fill(u, at - 2, u + w, at + 3, 0x7733FFFF);
                        g.fill(u - 2, at, u + w + 1, at + 1, LIGHT);
                    }
                }
            }
            boolean misplaced = view.data == null && positionIssue();
            if (misplaced) g.renderOutline(x + 1, y + 1, MAP_W - 2, MAP_H - 2, GuiSkin.WARN);
            area(MAP_X, MAP_Y, MAP_W, MAP_H, List.of(label("blocks", slice.count), misplaced ? issue : label("layer_hint")));
        }
        arrow(g, mx, my, MAP_X, ACTION_Y, 1, true, view != null && layer > 0);
        arrow(g, mx, my, MAP_X + 88, ACTION_Y, -1, true, view != null && layer + 1 < view.height);
        boolean track = menu.ownScan() && view != null && view.data == null;
        var line = view == null ? Component.literal("—") : label("layer", layer + 1, view.height);
        if (track || design != null) Panel.labelButton(g, font, skin, x + 18, topPos + ACTION_Y, 68, 16, line,
                press(mx, my, MAP_X + 18, ACTION_Y, 68, 16, true, track ? following : layer == design.controllerLayer()));
        else AndroidStationScreen.fitCentered(g, font, line, x + 18, topPos + ACTION_Y + 4, 68, skin.text());
        var hint = new ArrayList<Component>();
        hint.add(label("layer_hint"));
        if (track) hint.add(label("follow_hint"));
        if (design != null) hint.add(label("controller_layer"));
        area(MAP_X, ACTION_Y, MAP_W, 16, hint);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {
        sync();
        clearStats();
        drawFrame(g, mx, my);
        cards(g);
        if (!menu.table()) details(g, mx, my);
        else if (design != null) designDetails(g, mx, my);
        else {
            g.drawWordWrap(font, label("pick_hint"), leftPos + 10, topPos + 52, 119, skin.text());
            Panel.labelButton(g, font, skin, leftPos + 8, topPos + ACTION_Y, 122, 17, label("write"),
                    press(mx, my, 8, ACTION_Y, 122, 17, false, false));
        }
        preview(g, mx, my);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float dt) {
        super.render(g, mx, my, dt);
        if (!renderFrameTooltips(g, mx, my) && !renderStatTooltips(g, mx, my)) renderTooltip(g, mx, my);
    }

    private void send(int button) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
    }

    private void changeLayer(int step) {
        if (view == null) return;
        int next = io.github.genichimaruo.singulo.compat.Legacy.clamp(layer + step, 0, view.height - 1);
        if (next != layer) following = false;
        layer = next;
    }

    private void resize(int size) {
        if (!menu.busy() && design != null && size != design.size && design.kind.validSize(size)) {
            send(ConstructionScannerMenu.SET_SIZE + size);
        }
    }

    private boolean designClick(double mx, double my) {
        if (isHovering(8, SIZE_Y, 16, 16, mx, my)) resize(design.min());
        else if (isHovering(26, SIZE_Y, 16, 16, mx, my)) resize(design.size - 1);
        else if (isHovering(96, SIZE_Y, 16, 16, mx, my)) resize(design.size + 1);
        else if (isHovering(114, SIZE_Y, 16, 16, mx, my)) resize(design.max());
        else if (isHovering(8, ACTION_Y, 122, 17, mx, my) && menu.canWrite()) {
            send(ConstructionScannerMenu.WRITE);
        } else if (isHovering(MAP_X + 18, ACTION_Y, 68, 16, mx, my)) layer = design.controllerLayer();
        else return false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dy) {
        if (isHovering(MAP_X, MAP_Y, MAP_W, 116, mx, my)) {
            changeLayer((int) Math.signum(dy));
            return true;
        }
        if (design != null && isHovering(8, SIZE_Y, 122, 16, mx, my)) {
            resize(design.size + (int) Math.signum(dy));
            return true;
        }
        return super.mouseScrolled(mx, my, dy);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && menu.getCarried().isEmpty()) {
            if (menu.table()) {
                for (var slot : menu.slots) {
                    int index = slot.getContainerSlot();
                    if (slot.index != ConstructionScannerMenu.CARD_SLOT && isHovering(slot.x, slot.y, 16, 16, mx, my)
                            && menu.controllerAt(index) != null) {
                        send(ConstructionScannerMenu.CONTROLLER + index);
                        return true;
                    }
                }
                if (design == null) return super.mouseClicked(mx, my, button);
            }
            if (isHovering(MAP_X, ACTION_Y, 16, 16, mx, my)) changeLayer(-1);
            else if (isHovering(MAP_X + 88, ACTION_Y, 16, 16, mx, my)) changeLayer(1);
            else if (design != null) return designClick(mx, my) || super.mouseClicked(mx, my, button);
            else if (isHovering(8, 60, 60, 15, mx, my) && first != null) showSaved(false);
            else if (isHovering(70, 60, 60, 15, mx, my) && record != null) showSaved(true);
            else if (isHovering(8, ACTION_Y, 70, 17, mx, my) && menu.canStart()) send(ConstructionScannerMenu.START);
            else if (isHovering(81, ACTION_Y, 49, 17, mx, my) && menu.ownScan()) send(ConstructionScannerMenu.STOP);
            else if (isHovering(MAP_X + 18, ACTION_Y, 68, 16, mx, my) && menu.ownScan() && !saved) following = true;
            else return super.mouseClicked(mx, my, button);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }
}
