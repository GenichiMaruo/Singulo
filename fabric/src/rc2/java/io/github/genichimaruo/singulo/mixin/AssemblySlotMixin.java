package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.client.MachineScreen;
import io.github.genichimaruo.singulo.client.SinguloClient;
import io.github.genichimaruo.singulo.client.StockCount;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractContainerScreen.class)
abstract class AssemblySlotMixin {
    @WrapOperation(method = "renderTooltip", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;getTooltipFromContainerItem(Lnet/minecraft/world/item/ItemStack;)Ljava/util/List;"))
    private List<Component> singulo$slotTooltip(AbstractContainerScreen<?> screen, ItemStack stack,
            Operation<List<Component>> original, @Local(argsOnly = true, ordinal = 0) int mouseX) {
        return SinguloClient.wrapTooltip(Minecraft.getInstance().font, stack, original.call(screen, stack), mouseX);
    }

    @WrapOperation(method = "renderSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V"))
    private void singulo$stackLabel(GuiGraphics graphics, Font font, ItemStack stack, int x, int y, String count,
                                     Operation<Void> original, @Local(argsOnly = true) Slot slot) {
        int total = (Object) this instanceof MachineScreen screen ? screen.assemblyDisplayCount(stack, slot) : 0;
        String label = total == 0 ? count : total < 100 ? Integer.toString(total) : "";
        original.call(graphics, font, stack, x, y, label);
        if (total >= 100) StockCount.draw(graphics, x, y, total);
    }
}
