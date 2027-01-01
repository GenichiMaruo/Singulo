package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.android.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

@Mixin(RuinAndroid.class)
abstract class GearReverseMixin implements GearHandoff.Reverse {
    @Unique private boolean singulo$reversePrint;
    @Override public boolean singulo$reversing() { return singulo$reversePrint; }
    @Override public void singulo$reverse() {
        singulo$reversePrint = true;
    }

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void singulo$noReopen(net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
            CallbackInfoReturnable<net.minecraft.world.InteractionResult> info) {
        if (singulo$reversePrint) info.setReturnValue(net.minecraft.world.InteractionResult.FAIL);
    }

    @Inject(method = "canReceiveOrders", remap = false, at = @At("HEAD"), cancellable = true)
    private void singulo$stopOrders(CallbackInfoReturnable<Boolean> info) {
        if (singulo$reversePrint) info.setReturnValue(false);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("RETURN"))
    private void singulo$writeReverse(CompoundTag tag, CallbackInfo info) {
        if (singulo$reversePrint) tag.putBoolean("dismantling", true);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("RETURN"))
    private void singulo$loadReverse(CompoundTag tag, CallbackInfo info) {
        var actor = (RuinAndroid)(Object)this;
        singulo$reversePrint = tag.getBoolean("dismantling") && GearHandoff.emptyForResume(actor);
    }

    @Inject(method = "dropEquipment", at = @At("HEAD"))
    private void singulo$deathTransfer(CallbackInfo info) {
        var actor = (RuinAndroid)(Object)this;
        if (actor.isAlive() || singulo$reversePrint) return;
        var station = StationTransfer.home(actor);
        if (station != null && station.enabled()) station.deposit(actor, null, null);
    }

    // Keep vanilla movement. Replace only the server work/printing tail during disassembly.
    @Inject(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/monster/Monster;aiStep()V", shift = At.Shift.AFTER), cancellable = true)
    private void singulo$reverseTick(CallbackInfo info) {
        var actor = (RuinAndroid)(Object)this;
        if (!singulo$reversePrint || !(actor.level() instanceof ServerLevel) || !actor.isAlive()) return;
        if (actor.printProgress(0) > 0) actor.skipPrinting(-1);
        else if (GearHandoff.emptyForResume(actor)) {
            var station = StationTransfer.home(actor);
            if (station != null) station.dismantled(actor);
            actor.discard();
        }
        info.cancel();
    }
}
