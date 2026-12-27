package io.github.genichimaruo.singulo.platform.client;

import java.util.ArrayDeque;
import java.util.Deque;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/** RC2 layers for an item lookup and the optional link confirmation. Input stays with the top screen. */
public final class HandbookLayers {
    private static final int SEPARATION = 10_000;
    private static final Deque<Screen> below = new ArrayDeque<>();

    private HandbookLayers() {}

    public static void push(Minecraft client, Screen next) {
        if (client.screen == null) {
            client.setScreen(next);
            return;
        }
        below.addLast(client.screen);
        client.screen = next;
        var window = client.getWindow();
        next.init(client, window.getGuiScaledWidth(), window.getGuiScaledHeight());
        client.getNarrator().sayNow(next.getNarrationMessage());
    }

    public static void pop(Minecraft client) {
        var previous = below.peekLast();
        if (previous == null || previous instanceof AbstractContainerScreen<?> menu
                && (client.player == null || client.player.containerMenu != menu.getMenu())) {
            client.setScreen(null);
            return;
        }
        removeTop(client);
        client.getNarrator().sayNow(previous.getNarrationMessage());
    }

    private static void removeTop(Minecraft client) {
        var current = client.screen;
        if (current != null) {
            current.removed();
            ScreenEvents.remove(current).invoker().onRemove(current);
        }
        client.screen = below.removeLast();
    }

    /** A regular screen transition (including a server closing a menu) dismisses all overlays. */
    public static void clear(Minecraft client) {
        while (!below.isEmpty()) removeTop(client);
    }

    public static void resize(Minecraft client) {
        var window = client.getWindow();
        for (var layer : below) layer.resize(client, window.getGuiScaledWidth(), window.getGuiScaledHeight());
    }

    public static int extraDepth() {
        return SEPARATION * below.size();
    }

    public static void drawBehind(Screen screen, GuiGraphics graphics, float partial) {
        if (below.isEmpty() || screen != Minecraft.getInstance().screen) return;
        var matrices = graphics.pose();
        matrices.pushPose();
        try {
            // Keep the current screen at vanilla Z, extending the far plane for each background.
            matrices.translate(0, 0, -extraDepth());
            int outside = Integer.MAX_VALUE;
            for (var layer : below) {
                ScreenEvents.beforeRender(layer).invoker().beforeRender(layer, graphics, outside, outside, partial);
                layer.renderWithTooltip(graphics, outside, outside, partial);
                ScreenEvents.afterRender(layer).invoker().afterRender(layer, graphics, outside, outside, partial);
                matrices.translate(0, 0, SEPARATION);
            }
        } finally {
            matrices.popPose();
        }
    }
}
