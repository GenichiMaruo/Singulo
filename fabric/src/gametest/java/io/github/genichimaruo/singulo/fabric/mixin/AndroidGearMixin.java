package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.android.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.nbt.CompoundTag;

@Mixin(RuinAndroid.class)
abstract class AndroidGearMixin implements AndroidGear.Cells {
    @Shadow(remap = false) private boolean canReceiveOrders() { throw new AssertionError(); }
    @Override public boolean singulo$canEquip() { return canReceiveOrders(); }

    @Unique private int singulo$externalCells;

    @Override public int singulo$cells() { return singulo$externalCells; }
    @Override public void singulo$cells(int count) { singulo$externalCells = count; }

    @Inject(method = "maxCharge", at = @At("RETURN"), cancellable = true, remap = false)
    private void singulo$capacity(CallbackInfoReturnable<Integer> info) {
        info.setReturnValue(AndroidGear.capacity((RuinAndroid)(Object)this, info.getReturnValue(), false));
    }

    @Inject(method = "readAdditionalSaveData", at = @At("RETURN"))
    private void singulo$restored(CompoundTag tag, CallbackInfo info) {
        AndroidGear.restored((RuinAndroid)(Object)this, tag);
    }
}
