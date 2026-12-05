package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.FlywheelLighting;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adapt the shader selected by Flywheel's resource loader, including resource-pack edits. */
@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.glsl.ShaderSources$SourceFinder", remap = false)
public abstract class FlywheelLightShaderMixin {
    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void singulo$reloadLighting(CallbackInfo ci) {
        FlywheelLighting.beginReload();
    }

    @ModifyArg(method = "readResource", at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/backend/glsl/SourceFile;parse(Ljava/util/function/Function;Lnet/minecraft/resources/ResourceLocation;Ljava/lang/String;)Ldev/engine_room/flywheel/backend/glsl/LoadResult;"), index = 2, require = 0)
    private String singulo$readLightmap(Function<?, ?> includes, ResourceLocation name, String source) {
        return FlywheelLighting.adapt(name, source);
    }
}
