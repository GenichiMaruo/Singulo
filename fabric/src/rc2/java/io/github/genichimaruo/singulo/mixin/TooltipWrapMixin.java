package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.client.SinguloClient;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Vanilla lets a long line run off the screen. Wrap it like NeoForge, but only in Singulo's own screens. */
@Mixin(GuiGraphics.class)
abstract class TooltipWrapMixin {
    @ModifyVariable(method = {
            "renderTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;II)V",
            "renderComponentTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;II)V"}, at = @At("HEAD"), argsOnly = true)
    private List<Component> singulo$wrap(List<Component> lines, @Local(argsOnly = true) Font font,
                                         @Local(argsOnly = true, ordinal = 0) int mouseX) {
        var screen = Minecraft.getInstance().screen;
        return screen != null && screen.getClass().getName().startsWith("io.github.genichimaruo.singulo.")
                ? SinguloClient.wrapTooltip(font, lines, mouseX, Integer.MAX_VALUE) : lines;
    }
}
