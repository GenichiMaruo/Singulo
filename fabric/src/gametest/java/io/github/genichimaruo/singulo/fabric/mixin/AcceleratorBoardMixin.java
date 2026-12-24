package io.github.genichimaruo.singulo.fabric.mixin;

import com.mojang.serialization.DataResult;
import io.github.genichimaruo.singulo.fabric.AcceleratorContainment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Accept only the exact RC1 frame and collector boards in the server fixture. Normal validation stays untouched. */
@Mixin(targets = "io.github.genichimaruo.singulo.fabric.ProcessingMachineRecipe", remap = false)
abstract class AcceleratorBoardMixin {
    @Inject(method = "validateAssembly", at = @At("HEAD"), cancellable = true, remap = false)
    private void singulo$acceleratorBoards(CallbackInfoReturnable<DataResult<Object>> result) {
        if (AcceleratorContainment.matchesBoard(this)) result.setReturnValue(DataResult.success(this));
        // The ordinary assembler accepts generic stage-two boards. Never allow a downgraded frame.
        else if (AcceleratorContainment.frameOutput(this))
            result.setReturnValue(DataResult.error(() -> "Expected the original stage-three Nihonium Frame board"));
    }
}
