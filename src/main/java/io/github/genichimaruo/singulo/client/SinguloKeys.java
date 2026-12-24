package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.genichimaruo.singulo.item.GravityGauntletItem;
import io.github.genichimaruo.singulo.item.HandbookItem;
import io.github.genichimaruo.singulo.network.ToggleAreaPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.lwjgl.glfw.GLFW;

/** キー割り当て。重力操作道具の範囲切り替え（既定 G）、測量メガネの診断の表示の切り替え（既定 N。掛けているときだけ）。 */
public final class SinguloKeys {
    private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(io.github.genichimaruo.singulo.Singulo.id("singulo"));
    public static final KeyMapping TOGGLE_AREA = new KeyMapping("key.singulo.toggle_area", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G, CATEGORY);
    /** カーソルを合わせた物（画面の外では手に持った物）の、ハンドブックのページを開く。 */
    public static final KeyMapping HANDBOOK = new KeyMapping(HandbookItem.LOOKUP_KEY, InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H, CATEGORY);
    /** 掛けている測量メガネの診断の表示を次へ（0.26.0）。 */
    public static final KeyMapping SURVEY_MODE = new KeyMapping("key.singulo.survey_mode", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N, CATEGORY);

    private SinguloKeys() {}

    static void register(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(TOGGLE_AREA);
        event.register(HANDBOOK);
        event.register(SURVEY_MODE);
    }

    /** 掛けている測量メガネの表示を、手元ですぐ変えてサーバーへ送る。 */
    static void cycleSurveyMode(Minecraft mc) {
        if (mc.player == null || mc.getConnection() == null) return;
        var head = mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
        if (!(head.getItem() instanceof io.github.genichimaruo.singulo.android.work.SurveyGlassesItem)) {
            mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("gui.singulo.glasses.mode.not_worn"));
            return;
        }
        int next = (io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.mode(head) + 1)
                % io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.MODES;
        io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.setMode(head, next);
        ClientPacketDistributor.sendToServer(new io.github.genichimaruo.singulo.network.GlassesModePayload(
                io.github.genichimaruo.singulo.network.GlassesModePayload.HEAD, next));
        mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("gui.singulo.glasses.mode.now",
                net.minecraft.network.chat.Component.translatable("gui.singulo.glasses.mode." + next)));
    }

    /** 持ち物などの画面で、カーソルを合わせた Singulo の物のハンドブックのページを開く。 */
    static void onScreenKey(net.neoforged.neoforge.client.event.ScreenEvent.KeyPressed.Pre event) {
        if (!HANDBOOK.isActiveAndMatches(InputConstants.getKey(new net.minecraft.client.input.KeyEvent(event.getKeyCode(), event.getScanCode(), event.getModifiers())))
                || !(event.getScreen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen)
                || screen.getFocused() instanceof net.minecraft.client.gui.components.EditBox) {
            return;                                    // 文字を打っている間は、ふつうの文字として打てるように
        }
        var slot = screen.getSlotUnderMouse();
        if (slot != null && HandbookScreen.lookup(slot.getItem())) {
            event.setCanceled(true);
        }
    }

    /** グラビトン・マニピュレーターの左右のクリックの状態（変わったときだけサーバーへ送る）。 */
    private static boolean leftDown;
    private static boolean rightDown;

    /**
     * マニピュレーターを持っている間は、左クリックで叩いたり壊したりせず、重力の操作に使う。
     * 右クリックも（スニーク中のモード切替・充電を除いて）ブロックを開いたりせず、ために使う。
     */
    static void onInteraction(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getHand() != InteractionHand.MAIN_HAND
                || !(mc.player.getMainHandItem().getItem() instanceof io.github.genichimaruo.singulo.item.GravitonManipulatorItem)) {
            return;
        }
        if (event.isAttack() || (event.isUseItem() && !mc.player.isShiftKeyDown())) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean holding = mc.player != null && mc.screen == null
                && mc.player.getMainHandItem().getItem() instanceof io.github.genichimaruo.singulo.item.GravitonManipulatorItem;
        boolean down = holding && mc.options.keyAttack.isDown();
        if (down != leftDown && mc.getConnection() != null) {
            leftDown = down;
            ClientPacketDistributor.sendToServer(new io.github.genichimaruo.singulo.network.ManipulatorInputPayload(false, down));
        }
        boolean right = holding && mc.options.keyUse.isDown() && !mc.player.isShiftKeyDown();
        if (right != rightDown && mc.getConnection() != null) {
            rightDown = right;
            ClientPacketDistributor.sendToServer(new io.github.genichimaruo.singulo.network.ManipulatorInputPayload(true, right));
        }
        while (SURVEY_MODE.consumeClick()) {
            if (mc.screen == null) cycleSurveyMode(mc);
        }
        while (HANDBOOK.consumeClick()) {
            if (mc.player != null && mc.screen == null) {
                HandbookScreen.lookup(mc.player.getMainHandItem());
            }
        }
        while (TOGGLE_AREA.consumeClick()) {
            if (mc.player == null) {
                continue;
            }
            for (InteractionHand hand : InteractionHand.values()) {
                if (mc.player.getItemInHand(hand).getItem() instanceof GravityGauntletItem g && g.supportsCone()) {
                    ClientPacketDistributor.sendToServer(ToggleAreaPayload.INSTANCE);
                    break;
                }
            }
        }
    }
}
