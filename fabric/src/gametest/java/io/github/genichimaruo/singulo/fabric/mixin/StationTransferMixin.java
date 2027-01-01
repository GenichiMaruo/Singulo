package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.android.OwnedAndroidStation;
import io.github.genichimaruo.singulo.android.StationTransfer;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(OwnedAndroidStation.class)
abstract class StationTransferMixin implements StationTransfer.Binding {
    @Shadow(remap = false) private UUID owner;
    @Shadow(remap = false) private int delay;
    @Unique private StationTransfer singulo$box;

    @Override public UUID singulo$printerOwner() { return owner; }
    @Override public StationTransfer singulo$transfer() {
        if (singulo$box == null) singulo$box = new StationTransfer((OwnedAndroidStation)(Object)this);
        return singulo$box;
    }

    @Inject(method = "accepts", at = @At("HEAD"), remap = false, cancellable = true)
    private static void singulo$valid(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> info) {
        if (slot == StationTransfer.SLOT) info.setReturnValue(StationTransfer.accepts(stack));
    }

    @Inject(method = "quickSlot", at = @At("HEAD"), remap = false, cancellable = true)
    private static void singulo$slot(ItemStack stack, CallbackInfoReturnable<Integer> info) {
        if (StationTransfer.accepts(stack)) info.setReturnValue(StationTransfer.SLOT);
    }

    @Inject(method = "quickInsert", at = @At("HEAD"), remap = false, cancellable = true)
    private void singulo$put(ServerPlayer player, ItemStack held, int slot, CallbackInfo info) {
        if (slot == StationTransfer.SLOT) {
            singulo$transfer().insert(player,held);
            info.cancel();
        }
    }

    @Inject(method = "saveAdditional", at = @At("RETURN"))
    private void singulo$save(CompoundTag tag, HolderLookup.Provider regs, CallbackInfo info) {
        singulo$transfer().save(tag,regs);
    }

    @Inject(method = "loadAdditional", at = @At("RETURN"))
    private void singulo$read(CompoundTag tag, HolderLookup.Provider regs, CallbackInfo info) {
        singulo$transfer().load(tag,regs);
    }

    @Inject(method = "tick", at = @At("HEAD"), remap = false, cancellable = true)
    private void singulo$noReentry(ServerLevel level, CallbackInfo info) {
        if (singulo$transfer().busy()) info.cancel();
    }

    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean singulo$checkSpawn(ServerLevel level, Entity entity) {
        return singulo$transfer().spawn(level,entity);
    }

    @Inject(method = "tick", at = @At("RETURN"), remap = false)
    private void singulo$afterPayment(ServerLevel level, CallbackInfo info) {
        singulo$transfer().afterTick(level);
    }

    @Inject(method = "forget", at = @At("RETURN"), remap = false)
    private void singulo$delay(UUID previous, CallbackInfo info) {
        if (singulo$transfer().released(previous)) delay = 10;
    }

    @Inject(method = "unbindOnBreak", at = @At("HEAD"), remap = false)
    private void singulo$remove(ServerLevel level, CallbackInfo info) {
        singulo$transfer().onBreak(level);
    }
}
