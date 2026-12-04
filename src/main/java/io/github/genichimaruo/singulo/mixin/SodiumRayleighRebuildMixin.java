package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.client.RayleighLighting;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import me.jellysquid.mods.sodium.client.render.chunk.ChunkUpdateType;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.At;

/** Revisit panel-lit terrain if Sodium's visibility walk skipped its rebuild during an older mesh job. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
public abstract class SodiumRayleighRebuildMixin {
    @Shadow public abstract void markGraphDirty();

    @Unique private final Set<RenderSection> singulo$waitingForMesh = Collections.newSetFromMap(new WeakHashMap<>());

    @WrapOperation(method = "scheduleRebuild", at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;getPendingUpdate()Lme/jellysquid/mods/sodium/client/render/chunk/ChunkUpdateType;"), require = 0)
    private ChunkUpdateType singulo$trackPanelChange(RenderSection section, Operation<ChunkUpdateType> original) {
        if (RayleighLighting.isSchedulingLightUpdates() && section.getBuildCancellationToken() != null) {
            singulo$waitingForMesh.add(section);
        }
        return original.call(section);
    }

    @Inject(method = "processChunkBuildResults", at = @At("RETURN"), require = 0)
    private void singulo$revisitPanelChanges(ArrayList<ChunkBuildOutput> results, CallbackInfo ci) {
        if (singulo$waitingForMesh.isEmpty()) return;
        boolean graphDirty = false;
        for (var result : results) {
            RenderSection section = result.render;
            if (section.getBuildCancellationToken() == null && singulo$waitingForMesh.remove(section)) {
                graphDirty |= singulo$needsRebuild(section);
            }
        }
        if (graphDirty) markGraphDirty();
    }

    @Unique
    private static boolean singulo$needsRebuild(RenderSection section) {
        var pending = section.getPendingUpdate();
        return pending == ChunkUpdateType.REBUILD || pending == ChunkUpdateType.IMPORTANT_REBUILD;
    }
}
