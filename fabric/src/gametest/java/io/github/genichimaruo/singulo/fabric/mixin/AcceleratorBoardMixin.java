package io.github.genichimaruo.singulo.fabric.mixin;

import com.mojang.serialization.DataResult;
import io.github.genichimaruo.singulo.fabric.AcceleratorContainment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Accept only the exact RC1 production boards in the server fixture. Normal validation stays untouched. */
@Mixin(targets = "io.github.genichimaruo.singulo.fabric.ProcessingMachineRecipe", remap = false)
abstract class AcceleratorBoardMixin {
    @Inject(method = "validateAssembly", at = @At("HEAD"), cancellable = true, remap = false)
    private void singulo$acceleratorBoards(CallbackInfoReturnable<DataResult<Object>> result) {
        if (AcceleratorContainment.matchesBoard(this)) result.setReturnValue(DataResult.success(this));
        else if (AcceleratorContainment.reactorOutput(this))
            result.setReturnValue(DataResult.error(() -> "Expected an original stage-five Penrose reactor board"));
        else if (AcceleratorContainment.crystalOutput(this))
            result.setReturnValue(DataResult.error(() -> "Expected an original stage-four time crystal board"));
        else if (AcceleratorContainment.encapsulatorOutput(this))
            result.setReturnValue(DataResult.error(() -> "Expected the original stage-five encapsulator board"));
        else if (AcceleratorContainment.compactorOutput(this))
            result.setReturnValue(DataResult.error(() -> "Expected an original stage-four compactor board"));
        // The ordinary assembler accepts generic stage-two boards. Never allow a downgraded frame.
        else if (AcceleratorContainment.frameOutput(this))
            result.setReturnValue(DataResult.error(() -> "Expected the original stage-three Nihonium Frame board"));
    }
}
