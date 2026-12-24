package io.github.genichimaruo.singulo.fabric.client;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.List;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

final class CompressorTooltip {
    private CompressorTooltip() {}

    static void register() {
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            if (!stack.is(SinguloFabric.COMPRESSOR.asItem()) || !I18n.exists("desc.singulo.compressor")) return;
            boolean summary = I18n.exists("summary.singulo.compressor");
            boolean how = I18n.exists("howto.singulo.compressor");
            boolean detailed = Screen.hasShiftDown();
            append(lines, summary && !detailed ? "summary.singulo.compressor" : "desc.singulo.compressor",
                    ChatFormatting.GRAY);
            if (detailed) {
                if (how) append(lines, "howto.singulo.compressor", ChatFormatting.DARK_AQUA);
                // The original uses line points only to a GameTest-only module on this port.
            } else if (summary || how) {
                append(lines, "tooltip.singulo.more", ChatFormatting.DARK_GRAY);
            }
        });
    }

    // NeoForge caps GatherComponents at 220. Split only these plain translated lines.
    private static void append(List<Component> lines, String key, ChatFormatting color) {
        var text = Component.translatable(key).withStyle(color);
        var font = Minecraft.getInstance().font;
        if (font == null || font.width(text) <= 220) {
            lines.add(text);
            return;
        }
        for (var line : font.getSplitter().splitLines(text, 220, Style.EMPTY)) {
            lines.add(Component.literal(line.getString()).withStyle(color));
        }
    }
}
