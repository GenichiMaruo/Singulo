package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.construction.BlueprintEdit;
import io.github.genichimaruo.singulo.construction.ConstructionBlueprintItem;
import io.github.genichimaruo.singulo.construction.ConstructionMenu;
import io.github.genichimaruo.singulo.construction.ConstructionPlan;
import io.github.genichimaruo.singulo.item.HoloProjectorItem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** ステーション側を下とする平面図。サーバーから戻った設計図で投影と同じ配置を表示する。 */
final class BlueprintEditorPopup {
    private static final int WIDTH = 196, HEIGHT = 106;
    private record Button(int action, String label, int x, int y, int w) {}
    private static final List<Button> BUTTONS = List.of(
            new Button(BlueprintEdit.RENAME, "rename", 135, 19, 54),
            new Button(BlueprintEdit.COPY, "copy", 135, 60, 54),
            new Button(BlueprintEdit.ROTATE, "rotate", 78, 81, 54),
            new Button(BlueprintEdit.MIRROR, "mirror", 135, 81, 54));
    final Popup window = new Popup("blueprint_editor");
    private final ConstructionMenu menu;
    private EditBox name;
    private ItemStack shown = ItemStack.EMPTY;
    private int offset, columns, rows, firstColumn;
    private int[] colors;

    BlueprintEditorPopup(ConstructionMenu menu) { this.menu = menu; }

    private static Component text(String key) {
        return Component.translatable("gui.singulo.construction." + key);
    }

    void toggle(Font font) {
        if (window.open) {
            close();
            return;
        }
        window.open = true;
        name = new EditBox(font, 0, 0, 124, 16, text("name"));
        name.setMaxLength(BlueprintEdit.NAME_LIMIT);
        name.setHint(text("name"));
    }

    void close() {
        window.open = false;
        window.release();
        shown = ItemStack.EMPTY;
        name = null;
    }

    private static String customName(ItemStack card) {
        var custom = card.get(DataComponents.CUSTOM_NAME);
        return custom == null ? "" : custom.getString(BlueprintEdit.NAME_LIMIT);
    }

    private void refresh(Level level) {
        var card = menu.getSlot(0).getItem();
        int shift = menu.value(ConstructionMenu.OFFSET);
        if (shift == offset && ItemStack.isSameItemSameComponents(shown, card)) return;
        if (shown.isEmpty() || !customName(shown).equals(customName(card))) name.setValue(customName(card));
        shown = card.copy();
        offset = shift;
        var plan = new ConstructionPlan(menu.station(), HoloProjectorItem.backOf(level.getBlockState(menu.station())), card, offset);
        var positions = plan.drawing().keySet();
        firstColumn = positions.stream().mapToInt(plan::column).min().orElseThrow();
        columns = positions.stream().mapToInt(plan::column).max().orElseThrow() - firstColumn + 1;
        int far = positions.stream().mapToInt(plan::depth).max().orElseThrow();
        rows = far - positions.stream().mapToInt(plan::depth).min().orElseThrow() + 1;
        var top = new BlockPos[columns * rows];
        plan.drawing().forEach((p, state) -> {
            if (state.isAir()) return;
            int i = (far - plan.depth(p)) * columns + plan.column(p) - firstColumn;
            if (top[i] == null || p.getY() > top[i].getY()) top[i] = p;
        });
        colors = new int[top.length];
        for (int i = 0; i < top.length; i++) {
            if (top[i] == null) continue;
            var color = plan.part(top[i]).getMapColor(EmptyBlockGetter.INSTANCE, top[i]);
            colors[i] = color == MapColor.NONE ? Panel.GLOW : GuiSkin.mix(color.col, 0xFFFFFF, 0.15F);
        }
        if (!plan.recorded()) colors[(far - plan.depth(plan.controller)) * columns + plan.column(plan.controller) - firstColumn] = Panel.AMBER;
    }

    private void preview(GuiGraphicsExtractor g, GuiSkin skin) {
        int x = window.x + 7, y = window.y + 40;
        Panel.well(g, skin, x, y, 64, 58);
        int cell = Math.min(12, Math.min(60 / columns, 54 / rows));
        x += (64 - columns * cell) / 2;
        y += (58 - rows * cell) / 2;
        for (int i = 0; i < colors.length; i++) {
            if (colors[i] == 0) continue;
            int left = x + i % columns * cell, top = y + i / columns * cell;
            g.fill(left, top, left + cell, top + cell, colors[i]);
            if (cell >= 5) Panel.glass(g, left, top, cell, cell);
        }
    }

    private boolean enabled(int action) {
        return switch (action) {
            case BlueprintEdit.RENAME -> !name.getValue().strip().equals(customName(shown));
            case BlueprintEdit.COPY -> {
                var player = Minecraft.getInstance().player;
                yield player != null && BlueprintEdit.blankSlot(player.getInventory()) >= 0;
            }
            case BlueprintEdit.MIRROR -> BlueprintEdit.canMirror(shown);
            default -> true;
        };
    }

    void render(GuiGraphicsExtractor g, Font font, GuiSkin skin, int left, int top, int width, int height, int mx, int my, float dt) {
        if (!window.open) return;
        // 切断直後などワールドがない間は平面図を作れない。
        var level = Minecraft.getInstance().level;
        if (!menu.hasDesign() || menu.value(7) != 0 || level == null) {
            close();
            return;
        }
        refresh(level);
        window.layout(left, top, WIDTH, HEIGHT, ConstructionMenu.WIDTH + 26, 5, width, height);
        int x = window.x, y = window.y;
        g.pose().pushMatrix();
        g.nextStratum();
        window.draw(g, skin, mx, my);
        AndroidStationScreen.fit(g, font, text("edit"), x + 6, y + 4, 78, skin.text());
        name.setPosition(x + 7, y + 19);
        name.extractRenderState(g, mx, my, dt);
        preview(g, skin);
        AndroidStationScreen.fit(g, font, ConstructionBlueprintItem.description(shown), x + 78, y + 44, 111, skin.text());
        AndroidStationScreen.fitCentered(g, font, Component.literal(BlueprintEdit.turns(shown) * 90 + "°"), x + 78, y + 64, 54, skin.text());
        Component tip = null;
        for (var b : BUTTONS) {
            boolean active = enabled(b.action);
            boolean hover = Panel.inside(mx, my, x + b.x, y + b.y, b.w, 16);
            var state = !active ? Panel.Press.DISABLED : b.action == BlueprintEdit.MIRROR && BlueprintEdit.mirrored(shown)
                    ? Panel.Press.ON : hover ? Panel.Press.HOVER : Panel.Press.NORMAL;
            Panel.labelButton(g, font, skin, x + b.x, y + b.y, b.w, 16, text(b.label), state);
            if (hover) tip = text(switch (b.action) {
                case BlueprintEdit.RENAME -> "rename_hint";
                case BlueprintEdit.COPY -> active ? "copy_hint" : "no_blank";
                case BlueprintEdit.MIRROR -> active ? "mirror_hint" : "mirror_fixed";
                default -> "transform_hint";
            });
        }
        g.pose().popMatrix();
        if (tip != null) Panel.tooltip(g, font, List.of(tip), 200, mx, my);
    }

    private void send(int action) {
        if (!enabled(action)) return;
        ClientPacketDistributor.sendToServer(new BlueprintEdit(menu.containerId, action, action == BlueprintEdit.RENAME ? name.getValue() : ""));
    }

    boolean click(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y(); int button = event.button();
        if (!window.open) return false;
        name.setFocused(false);
        if (!window.contains(mx, my)) return false;
        if (button != 0) return true;
        if (window.clickChrome(mx, my)) {
            if (!window.open) close();
            return true;
        }
        if (name.mouseClicked(event, doubleClick)) {
            name.setFocused(true);
            return true;
        }
        for (var b : BUTTONS) {
            if (Panel.inside(mx, my, window.x + b.x, window.y + b.y, b.w, 16)) send(b.action);
        }
        return true;
    }

    boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (!window.open) return false;
        if (key == 256) {
            close();
            return true;
        }
        if (!name.isFocused()) return false;
        if (key == 257 || key == 335) {
            send(BlueprintEdit.RENAME);
            name.setFocused(false);
        } else name.keyPressed(event);
        return true;
    }

    boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        return window.open && name.isFocused() && name.charTyped(event);
    }
}
