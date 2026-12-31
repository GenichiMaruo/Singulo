package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.AndroidAccessoryItem;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.recipe.AttireRecipe;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.tailor.TailoringPlan;
import io.github.genichimaruo.singulo.tailor.TailoringTableBlockEntity;
import io.github.genichimaruo.singulo.tailor.TailoringTableMenu;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * アンドロイド仕立て台の画面。左の姿見に、選んだ（重ねている・作っている）物を着たアンドロイドがゆっくり回って映る。
 * 真ん中の一覧を押すと材料が枠に並び（Shift で作れるだけ）、足りない材料は枠に薄く出る。
 */
public class TailoringTableScreen extends FramedScreen<TailoringTableMenu> {
    /** 着ける所の絞り込みの絵。 */
    private static final Map<Integer, java.util.function.Supplier<? extends net.minecraft.world.level.ItemLike>> TAB_ICONS = Map.of(
            AndroidAccessoryItem.HEAD, SinguloItems.ANDROID_RIBBON, AndroidAccessoryItem.FACE, SinguloItems.ANDROID_GLASSES,
            AndroidAccessoryItem.BACK, SinguloItems.ANDROID_CAPE, AndroidAccessoryItem.WAIST, SinguloItems.ANDROID_WAIST_RIBBON,
            AndroidAccessoryItem.HAND, SinguloItems.ANDROID_BOOK, AndroidAccessoryItem.OUTFIT, SinguloItems.ANDROID_MAID_DRESS);
    private static final int CELL = 18;
    /** 姿見が1周する時間（tick）。 */
    private static final float TURN = 240;

    private List<RecipeHolder<AttireRecipe>> all = List.of();
    /** 一覧に出している物（{@link #all} の番号）。 */
    private final List<Integer> shown = new ArrayList<>();
    /** 今の持ち物で並べられる物（{@link #all} の番号）。 */
    private final Set<Integer> ready = new HashSet<>();
    /** 絞り込んでいる所（-1 はすべて）と、選んでいる物の番号（-1 はなし）。 */
    private int part = -1, selected = -1;
    private int scroll, ticks;
    private boolean dragScroll, dragTurn;
    private float turn = 200;
    /** 最後に選んだ物か、最後に枠にそろった物（姿見に着せる）と、前に見た完成品。 */
    private ItemStack focus = ItemStack.EMPTY, made = ItemStack.EMPTY;
    /** 手で回したら、別の物を選ぶまで自動では回さない。 */
    private boolean held;
    @Nullable
    private RuinAndroid model;

    public TailoringTableScreen(TailoringTableMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, TailoringTableMenu.WIDTH, TailoringTableMenu.HEIGHT);
        skin = GuiSkin.android(0xE58AA6);
    }

    @Override
    protected void init() {
        super.init();
        reload();
    }

    private void reload() {
        all = minecraft == null || minecraft.level == null ? List.of() : AttireRecipe.all(minecraft.level);
        if (selected >= all.size()) selected = -1;
        filter();
        check();
    }

    private void filter() {
        shown.clear();
        for (int i = 0; i < all.size(); i++) {
            if (part < 0 || all.get(i).value().part() == part) shown.add(i);
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private int maxScroll() {
        return Math.max(0, Mth.positiveCeilDiv(shown.size(), TailoringTableMenu.COLUMNS) - TailoringTableMenu.ROWS);
    }

    /** 見えている物だけ、材料がそろっているかを調べる。 */
    private void check() {
        ready.clear();
        if (minecraft == null || minecraft.player == null) return;
        int from = scroll * TailoringTableMenu.COLUMNS;
        for (int i = from; i < Math.min(shown.size(), from + TailoringTableMenu.COLUMNS * TailoringTableMenu.ROWS); i++) {
            if (TailoringPlan.of(menu.items(), minecraft.player.getInventory(), all.get(shown.get(i)).value(), false) != null) ready.add(shown.get(i));
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        ticks++;
        if (ticks % 5 == 0) check();
        ItemStack now = menu.getSlot(TailoringTableMenu.RESULT).getItem();
        if (!ItemStack.isSameItem(now, made)) {
            made = now.copy();
            if (!made.isEmpty()) focus = made;
        }
        if (model != null) model.tickCount++;
    }

    // ------------------------------------------------------------------ 入力

    /** その位置にある一覧の物（{@link #all} の番号。なければ -1）。 */
    private int listAt(double mx, double my) {
        int x = leftPos + TailoringTableMenu.LIST_X - 1, y = topPos + TailoringTableMenu.LIST_Y - 1;
        if (!Panel.inside(mx, my, x, y, TailoringTableMenu.COLUMNS * CELL, TailoringTableMenu.ROWS * CELL)) return -1;
        int i = (scroll + (int) (my - y) / CELL) * TailoringTableMenu.COLUMNS + (int) (mx - x) / CELL;
        return i < shown.size() ? shown.get(i) : -1;
    }

    private int tabAt(double mx, double my) {
        for (int i = 0; i < AttireRecipe.PART_ORDER.length; i++) {
            if (Panel.inside(mx, my, leftPos + TailoringTableMenu.TAB_X + i * TailoringTableMenu.TAB_W, topPos + TailoringTableMenu.TAB_Y,
                    TailoringTableMenu.TAB_W, TailoringTableMenu.TAB_H)) return AttireRecipe.PART_ORDER[i];
        }
        return -1;
    }

    private boolean overPortrait(double mx, double my) {
        return Panel.inside(mx, my, leftPos + TailoringTableMenu.PORTRAIT_X, topPos + TailoringTableMenu.PORTRAIT_Y,
                TailoringTableMenu.PORTRAIT_W, TailoringTableMenu.PORTRAIT_H);
    }

    private boolean overScroll(double mx, double my) {
        return Panel.inside(mx, my, leftPos + TailoringTableMenu.SCROLL_X - 1, topPos + TailoringTableMenu.LIST_Y - 1,
                TailoringTableMenu.SCROLL_W + 2, TailoringTableMenu.ROWS * CELL);
    }

    private void scrollTo(double my) {
        int height = TailoringTableMenu.ROWS * CELL, knob = knobHeight();
        double at = (my - topPos - TailoringTableMenu.LIST_Y + 1 - knob / 2.0) / Math.max(1, height - knob);
        scroll = Mth.clamp((int) Math.round(at * maxScroll()), 0, maxScroll());
        check();
    }

    private int knobHeight() {
        int rows = maxScroll() + TailoringTableMenu.ROWS;
        return Math.max(8, TailoringTableMenu.ROWS * CELL * TailoringTableMenu.ROWS / rows);
    }

    private void click() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int button = event.button();
        if (button == 0) {
            int item = listAt(mx, my), tab = tabAt(mx, my);
            if (tab >= 0) {
                part = part == tab ? -1 : tab;
                scroll = 0;
                filter();
                check();
                click();
                return true;
            }
            if (item >= 0) {
                if (selected != item) {
                    // 背中と腰の物は後ろから、ほかは前から見せ始める
                    int at = all.get(item).value().part();
                    turn = at == AndroidAccessoryItem.BACK || at == AndroidAccessoryItem.WAIST ? 330 : 150;
                    held = false;
                }
                selected = item;
                focus = all.get(item).value().result();
                click();
                if (minecraft.gameMode != null) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, minecraft.hasShiftDown() ? item | TailoringTableMenu.ALL : item);
                }
                return true;
            }
            if (overScroll(mx, my) && maxScroll() > 0) {
                dragScroll = true;
                scrollTo(my);
                return true;
            }
            if (overPortrait(mx, my) && menu.getCarried().isEmpty()) {
                dragTurn = held = true;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragScroll) {
            scrollTo(event.y());
            return true;
        }
        if (dragTurn) {
            turn -= (float) dx * 3;
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragScroll = dragTurn = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (Panel.inside(mx, my, leftPos + TailoringTableMenu.LIST_X - 1, topPos + TailoringTableMenu.TAB_Y,
                TailoringTableMenu.SCROLL_X + TailoringTableMenu.SCROLL_W - TailoringTableMenu.LIST_X + 2,
                TailoringTableMenu.LIST_Y - TailoringTableMenu.TAB_Y + TailoringTableMenu.ROWS * CELL)) {
            scroll = Mth.clamp(scroll - (int) Math.signum(dy), 0, maxScroll());
            check();
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    // ------------------------------------------------------------------ 描画

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        drawFrame(g, mouseX, mouseY);
        portrait(g, partialTick, mouseX, mouseY);
        tabs(g, mouseX, mouseY);
        list(g, mouseX, mouseY);
        AttireRecipe guide = selected >= 0 ? all.get(selected).value() : null;
        for (int i = 0; i < TailoringTableBlockEntity.SLOTS; i++) {
            Slot slot = menu.getSlot(i);
            ghostSlot(g, leftPos + slot.x, topPos + slot.y, slot, guide == null ? ItemStack.EMPTY : guide.at(i).map(this::sample).orElse(ItemStack.EMPTY));
        }
        Panel.downArrow(g, skin, leftPos + TailoringTableMenu.RESULT_X + 4, topPos + TailoringTableMenu.GRID_Y + 57);
        Panel.slot(g, skin, leftPos + TailoringTableMenu.RESULT_X, topPos + TailoringTableMenu.RESULT_Y);
    }

    /** 材料の見本（何種類か使える物は、1秒ごとに替える）。 */
    private ItemStack sample(Ingredient ingredient) {
        var items = ingredient.items().toList();
        return items.isEmpty() ? ItemStack.EMPTY : new ItemStack(items.get(ticks / 20 % items.size()));
    }

    private void tabs(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        for (int i = 0; i < AttireRecipe.PART_ORDER.length; i++) {
            int p = AttireRecipe.PART_ORDER[i];
            int x = leftPos + TailoringTableMenu.TAB_X + i * TailoringTableMenu.TAB_W, y = topPos + TailoringTableMenu.TAB_Y;
            Panel.button(g, skin, x, y, TailoringTableMenu.TAB_W, TailoringTableMenu.TAB_H, part == p ? Panel.Press.ON
                    : tabAt(mouseX, mouseY) == p ? Panel.Press.HOVER : Panel.Press.NORMAL);
            g.pose().pushMatrix();
            g.pose().translate(x + 1.5F, y + 1);
            g.pose().scale(0.75F, 0.75F);
            g.item(new ItemStack(TAB_ICONS.get(p).get()), 0, 0);
            g.pose().popMatrix();
        }
    }

    private void list(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = leftPos + TailoringTableMenu.LIST_X, y = topPos + TailoringTableMenu.LIST_Y;
        Panel.well(g, skin, x - 1, y - 1, TailoringTableMenu.COLUMNS * CELL, TailoringTableMenu.ROWS * CELL);
        int hover = listAt(mouseX, mouseY);
        for (int i = 0; i < TailoringTableMenu.COLUMNS * TailoringTableMenu.ROWS; i++) {
            int k = scroll * TailoringTableMenu.COLUMNS + i;
            if (k >= shown.size()) break;
            int index = shown.get(k), cx = x + i % TailoringTableMenu.COLUMNS * CELL, cy = y + i / TailoringTableMenu.COLUMNS * CELL;
            boolean can = ready.contains(index);
            int back = index == selected ? skin.accent() : can ? GuiSkin.mix(skin.fill(), 0xFFFFFFFF, 0.35F) : skin.fill();
            g.fill(cx - 1, cy - 1, cx + 17, cy + 17, skin.dark());
            g.fill(cx, cy, cx + 16, cy + 16, back);
            g.item(all.get(index).value().result(), cx, cy);
            if (!can || index == hover) {
                g.fill(cx, cy, cx + 16, cy + 16, index == hover ? 0x60FFFFFF : 0x90000000 | (skin.fill() & 0xFFFFFF));
            }
        }
        int sx = leftPos + TailoringTableMenu.SCROLL_X, height = TailoringTableMenu.ROWS * CELL;
        Panel.well(g, skin, sx, y - 1, TailoringTableMenu.SCROLL_W, height);
        if (maxScroll() > 0) {
            int knob = knobHeight(), ky = y - 1 + (height - knob) * scroll / maxScroll();
            Panel.button(g, skin, sx, ky, TailoringTableMenu.SCROLL_W, knob, dragScroll ? Panel.Press.PRESSED
                    : overScroll(mouseX, mouseY) ? Panel.Press.HOVER : Panel.Press.NORMAL);
        }
    }

    /** 姿見に着せる物: 重ねている物、なければ最後に選んだか、そろった物。 */
    private ItemStack worn(int mouseX, int mouseY) {
        int hover = listAt(mouseX, mouseY);
        return hover >= 0 ? all.get(hover).value().result() : focus;
    }

    private void portrait(GuiGraphicsExtractor g, float partialTick, int mouseX, int mouseY) {
        int px = leftPos + TailoringTableMenu.PORTRAIT_X, py = topPos + TailoringTableMenu.PORTRAIT_Y;
        int w = TailoringTableMenu.PORTRAIT_W, h = TailoringTableMenu.PORTRAIT_H;
        Panel.inset(g, skin, px - 1, py - 1, w + 2, h + 2, skin.face());
        g.fillGradient(px, py, px + w, py + h, GuiSkin.mix(skin.accent(), 0xFFF3F5F7, 0.88F), GuiSkin.mix(skin.accent(), 0xFFF3F5F7, 0.62F));
        if (minecraft == null || minecraft.level == null || minecraft.player == null) return;
        if (model == null) {
            model = SinguloEntities.BLADE_ANDROID.get().create(minecraft.level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
            if (model == null) return;
            model.setPos(minecraft.player.position());
        }
        ItemStack worn = worn(mouseX, mouseY);
        for (int i = 0; i < AndroidAccessoryItem.PARTS; i++) {
            model.wearSample(i, AndroidAccessoryItem.isAccessory(worn, i) ? worn : ItemStack.EMPTY);
        }
        if (!held) turn += minecraft.getDeltaTracker().getRealtimeDeltaTicks() * 360 / TURN;
        turn = Mth.positiveModulo(turn, 360);
        model.yBodyRot = model.yBodyRotO = model.yHeadRot = model.yHeadRotO = turn;
        model.setYRot(turn);
        model.setXRot(0);
        g.enableScissor(px, py, px + w, py + h);
        AndroidRenderer.inGui = true;
        try {
            Quaternionf tilt = new Quaternionf().rotateX(-6 * Mth.DEG_TO_RAD);
            var state = minecraft.getEntityRenderDispatcher().getRenderer(model).createRenderState(model, 1);
            state.shadowPieces.clear();
            state.outlineColor = 0;
            g.entity(state, 40, new Vector3f(0, model.getBbHeight() / 2 + 0.08F, 0), new Quaternionf().rotateZ(Mth.PI).mul(tilt), tilt, px, py, px + w, py + h);
        } finally {
            AndroidRenderer.inGui = false;
            g.disableScissor();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (dragTurn || dragScroll) return;
        extractTooltip(g, mouseX, mouseY);
        if (!menu.getCarried().isEmpty()) return;
        int item = listAt(mouseX, mouseY), tab = tabAt(mouseX, mouseY);
        if (item >= 0) {
            Panel.tooltip(g, font, materials(all.get(item).value()), 200, mouseX, mouseY);
        } else if (tab >= 0) {
            g.setTooltipForNextFrame(font, Component.translatable("gui.singulo.android.decor." + tab), mouseX, mouseY);
        } else if (overPortrait(mouseX, mouseY)) {
            g.setTooltipForNextFrame(font, Component.translatable("gui.singulo.android_tailoring_table.turn"), mouseX, mouseY);
        } else if (selected >= 0 && hoveredSlot != null && hoveredSlot.index < TailoringTableBlockEntity.SLOTS && !hoveredSlot.hasItem()) {
            ItemStack need = all.get(selected).value().at(hoveredSlot.index).map(this::sample).orElse(ItemStack.EMPTY);
            if (!need.isEmpty()) g.setTooltipForNextFrame(font, need.getHoverName(), mouseX, mouseY);
        }
    }

    /** 一覧の物の説明: 名前と、材料の数（足りない物は赤い）。 */
    private List<Component> materials(AttireRecipe recipe) {
        List<Component> lines = new ArrayList<>();
        lines.add(recipe.result().getHoverName());
        Map<List<net.minecraft.world.item.Item>, Integer> need = new LinkedHashMap<>();
        Map<List<net.minecraft.world.item.Item>, Ingredient> kinds = new LinkedHashMap<>();
        for (Ingredient in : recipe.getIngredients()) {
            var key = in.items().map(net.minecraft.core.Holder::value).toList();
            need.merge(key, 1, Integer::sum);
            kinds.put(key, in);
        }
        need.forEach((key, count) -> {
            Ingredient in = kinds.get(key);
            int have = 0;
            for (Slot slot : menu.slots) {
                if (slot.index != TailoringTableMenu.RESULT && in.test(slot.getItem())) have += slot.getItem().getCount();
            }
            lines.add(sample(in).getHoverName().copy().append(" ×" + count).withStyle(have < count ? ChatFormatting.RED : ChatFormatting.GRAY));
        });
        lines.add(Component.translatable("gui.singulo.android_tailoring_table.place").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }
}
