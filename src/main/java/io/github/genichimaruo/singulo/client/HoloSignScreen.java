package io.github.genichimaruo.singulo.client;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.network.HoloSignPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * ホログラム看板の編集画面（0.26.0）。素手で看板を使うと開く。名前（{@link HoloSignBlockEntity#MAX_TEXT} 文字まで）と表示
 * （名前だけ・状態・数値も）を決め、「完了」か Enter で送る（{@link HoloSignPayload}。サーバーが距離と場所を確かめてから書く）。
 * Esc や「キャンセル」では何も変えない。
 */
public final class HoloSignScreen extends Screen {
    private static final int W = 220, H = 96;
    private static final int PANEL = 0xF01A1F29, EDGE = 0xFF5C6B82, TITLE = 0xFFE6F4FF;

    private final BlockPos pos;
    /** 書きかけの名前（画面の大きさが変わって作り直しても残す）。 */
    private String draft;
    private int mode;
    private EditBox text;

    private HoloSignScreen(BlockPos pos, String text, int mode) {
        super(Component.translatable("block.singulo.holo_sign"));
        this.pos = pos.immutable();
        this.draft = text;
        this.mode = Math.floorMod(mode, HoloSignBlockEntity.MODES);
    }

    /** 看板を素手で使ったときに開く（手元）。 */
    public static void open(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof HoloSignBlockEntity sign) {
            mc.setScreen(new HoloSignScreen(pos, sign.text(), sign.mode()));
        }
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    private Component modeLabel() {
        return Component.translatable("message.singulo.holo_sign.mode", Component.translatable("gui.singulo.holo_sign.mode." + mode));
    }

    @Override
    protected void init() {
        int x = left() + 8, y = top(), w = W - 16;
        text = new EditBox(font, x, y + 22, w, 16, title);
        // EditBox counts UTF-16 units. A valid 32-character saved label can use up to 64.
        text.setMaxLength(HoloSignPayload.MAX_LENGTH);
        text.setFilter(value -> value.codePointCount(0, value.length()) <= HoloSignBlockEntity.MAX_TEXT);
        text.setValue(draft);
        text.setResponder(v -> draft = v);
        text.setHint(Component.translatable("gui.singulo.holo_sign.hint").withColor(0xFF7F8A9C));
        addRenderableWidget(text);
        setInitialFocus(text);
        addRenderableWidget(Button.builder(modeLabel(), b -> {
            mode = (mode + 1) % HoloSignBlockEntity.MODES;
            b.setMessage(modeLabel());
        }).bounds(x, y + 46, w, 18).build());
        int half = (w - 4) / 2;
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> save()).bounds(x, y + 70, half, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose()).bounds(x + w - half, y + 70, half, 18).build());
    }

    private void save() {
        ClientPacketDistributor.sendToServer(new HoloSignPayload(pos, text.getValue(), mode));
        onClose();
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void tick() {
        // 看板が壊された・遠くへ離れたら閉じる
        var player = minecraft == null ? null : minecraft.player;
        if (player == null || minecraft.level == null || !(minecraft.level.getBlockEntity(pos) instanceof HoloSignBlockEntity)
                || !player.isWithinBlockInteractionRange(pos, 1.0)) {
            onClose();
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, PANEL);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        g.text(font, title, left() + 8, top() + 8, TITLE, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
