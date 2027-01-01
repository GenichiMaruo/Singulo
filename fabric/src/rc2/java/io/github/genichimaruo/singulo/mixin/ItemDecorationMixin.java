package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.client.SinguloClient;
import io.github.genichimaruo.singulo.platform.client.IItemDecorator;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGraphics.class)
abstract class ItemDecorationMixin {
    @ModifyExpressionValue(method = "renderTooltip(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V",
            at = @At(value = "INVOKE", target =
                    "Lnet/minecraft/client/gui/screens/Screen;getTooltipFromItem(Lnet/minecraft/client/Minecraft;Lnet/minecraft/world/item/ItemStack;)Ljava/util/List;"))
    private List<Component> singulo$tooltip(List<Component> lines, @Local(argsOnly = true) Font font,
            @Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true, ordinal = 0) int mouseX) {
        return SinguloClient.wrapTooltip(font, stack, lines, mouseX);
    }

    @Inject(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
            at = @At("TAIL"))
    private void singulo$decorate(Font font, ItemStack stack, int x, int y, String label, CallbackInfo ci) {
        IItemDecorator.draw((GuiGraphics) (Object) this, font, stack, x, y);
    }
}
