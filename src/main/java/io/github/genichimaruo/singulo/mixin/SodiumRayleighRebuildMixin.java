package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.RayleighLighting;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkUpdateTypes;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.BuilderTaskOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Revisit panel-lit terrain if Sodium's visibility walk skipped its rebuild during an older mesh job. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
public abstract class SodiumRayleighRebuildMixin {
    @Unique private final Set<RenderSection> singulo$waitingForMesh = Collections.newSetFromMap(new WeakHashMap<>());

    @Shadow private boolean needsGraphUpdate;

    @Inject(method = "upgradePendingUpdate", at = @At("HEAD"), require = 0)
    private void singulo$trackPanelChange(RenderSection section, int update, CallbackInfoReturnable<Boolean> ci) {
        if (RayleighLighting.isSchedulingLightUpdates() && ChunkUpdateTypes.isRebuild(update)) {
            singulo$waitingForMesh.add(section);
        }
    }

    @Inject(method = "processChunkBuildResults", at = @At("RETURN"), require = 0)
    private void singulo$revisitPanelChanges(ArrayList<BuilderTaskOutput> results, Viewport viewport,
            UniformBufferManager uniforms, CallbackInfoReturnable<Integer> ci) {
        if (singulo$waitingForMesh.isEmpty()) return;
        for (BuilderTaskOutput result : results) {
            RenderSection section = result.section;
            if (singulo$waitingForMesh.remove(section) && !section.isDisposed() && ChunkUpdateTypes.isRebuild(section.getPendingUpdate())) {
                needsGraphUpdate = true;
            }
        }
    }
}
