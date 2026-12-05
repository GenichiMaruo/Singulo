package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.genichimaruo.singulo.client.RayleighLighting;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkUpdateType;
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

    @WrapOperation(method = "scheduleRebuild", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;getPendingUpdate()Lnet/caffeinemc/mods/sodium/client/render/chunk/ChunkUpdateType;"), require = 0)
    private ChunkUpdateType singulo$trackPanelChange(RenderSection section, Operation<ChunkUpdateType> original) {
        if (RayleighLighting.isSchedulingLightUpdates() && section.getTaskCancellationToken() != null) {
            singulo$waitingForMesh.add(section);
        }
        return original.call(section);
    }

    @ModifyReturnValue(method = "processChunkBuildResults", at = @At("RETURN"), require = 0)
    private boolean singulo$revisitPanelChanges(boolean graphChanged, ArrayList<BuilderTaskOutput> results) {
        if (singulo$waitingForMesh.isEmpty()) return graphChanged;
        for (var result : results) {
            RenderSection section = result.render;
            if (section.getTaskCancellationToken() == null && singulo$waitingForMesh.remove(section)) {
                graphChanged |= singulo$needsRebuild(section);
            }
        }
        return graphChanged;
    }

    @Unique
    private static boolean singulo$needsRebuild(RenderSection section) {
        var pending = section.getPendingUpdate();
        return pending == ChunkUpdateType.REBUILD || pending == ChunkUpdateType.IMPORTANT_REBUILD;
    }
}
