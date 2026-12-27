package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.android.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;

@Mixin(FieldMenu.class)
abstract class GearDismantleMixin {
    @Inject(method = "clickMenuButton", at = @At("HEAD"), cancellable = true)
    private void singulo$dismantle(Player viewer, int id, CallbackInfoReturnable<Boolean> result) {
        var menu = (FieldMenu)(Object)this;
        if (id == 0 && menu.kind == FieldMenu.Kind.GEAR)
            result.setReturnValue(viewer instanceof ServerPlayer p && GearHandoff.dismantle(p,menu));
    }
}
