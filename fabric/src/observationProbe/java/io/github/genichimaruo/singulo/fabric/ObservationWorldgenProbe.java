package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.android.RuinAndroidRegistration;
import io.github.genichimaruo.singulo.ruin.GradedStructure;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import java.io.IOException;
import java.nio.file.Files;
import java.util.TreeMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;

/** Dedicated disposable world only. No writes to the normal artifact or a production registry. */
public final class ObservationWorldgenProbe implements ModInitializer {
    private static final String PHASE = System.getProperty("singulo.fabric.observationPhase", "");

    @Override
    public void onInitialize() {
        check(PHASE.equals("seed") || PHASE.equals("reopen"), "Explicit observation phase required");
        RuinAndroidRegistration.register(); // Original IDs, entity types and live fabricator, not a dummy block.
        ServerLifecycleEvents.SERVER_STARTED.register(ObservationWorldgenProbe::inspect);
    }

    private static void inspect(MinecraftServer server) {
        var root = server.getWorldPath(LevelResource.ROOT).normalize();
        check(root.getFileName().toString().equals("observation-probe"), "Use the disposable observation-probe world only");
        var marker = root.resolve("singulo-observation-probe.txt");
        check(Files.exists(marker) == PHASE.equals("reopen"), "Seed requires a blank marker; reopen requires the exact seed world");

        var level = server.overworld();
        var key = ResourceKey.create(Registries.STRUCTURE, SinguloFabric.id("observation_post"));
        var holder = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        check(holder.value() instanceof GradedStructure, "Expected the real graded jigsaw wrapper");
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(
                level, HolderSet.direct(holder), new BlockPos(0, 80, 0), 64, false);
        check(found != null && found.getSecond().is(key), "Original random-spread placement did not locate the Observation Post");
        var center = new ChunkPos(found.getFirst());
        var site = new TreeMap<String, String>();
        for (int x = center.x - 2; x <= center.x + 2; x++) {
            for (int z = center.z - 2; z <= center.z + 2; z++) {
                var chunk = level.getChunk(x, z);
                // Packed worldgen BlockEntity data is materialized by vanilla here.
                for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                    var be = level.getBlockEntity(pos);
                    if (be instanceof RuinCacheBlockEntity cache && cache.ruin().equals("observation_post")) {
                        check(!cache.placedByPlayer() && !cache.isSealed(), "Site cache lost its original natural/open state");
                        if (PHASE.equals("seed")) cache.refillIfDue(level, level.getGameTime());
                        int controlUnits = 0;
                        for (int i = 0; i < cache.getContainerSize(); i++) {
                            var stack = cache.getItem(i);
                            if (stack.is(SinguloFabric.DEGRADED_CONTROL_UNIT)) controlUnits += stack.getCount();
                        }
                        check(controlUnits >= 6 && controlUnits <= 10, "Original generated cache did not roll the configured control-unit range");
                        site.put("cache@" + pos.toShortString(), Integer.toString(controlUnits));
                    } else if (be instanceof GuardDockBlockEntity dock) {
                        site.put("dock@" + pos.toShortString(), Integer.toString(dock.tier()));
                    } else if (be instanceof AndroidFabricatorBlockEntity) {
                        site.put("fabricator@" + pos.toShortString(), "present");
                    } else if (be instanceof io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity seal) {
                        check(seal.phase() == io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity.Phase.SEALED,
                                "Natural container was not sealed");
                        site.put("container@" + pos.toShortString(), Integer.toString(seal.tier()));
                    }
                }
            }
        }
        for (String part : new String[]{"cache", "dock", "fabricator", "container"}) {
            check(site.keySet().stream().filter(label -> label.startsWith(part + "@")).count() == 1,
                    "Expected exactly one generated " + part + ": " + site);
        }
        check(site.entrySet().stream().filter(e -> e.getKey().startsWith("dock@") || e.getKey().startsWith("container@"))
                .allMatch(e -> e.getValue().equals("1")), "Original dock and sealed-container tiers changed: " + site);
        String evidence = found.getFirst().toShortString() + "\n" + site;
        try {
            if (PHASE.equals("seed")) Files.writeString(marker, evidence);
            else check(evidence.equals(Files.readString(marker)), "Same-world reopen disagreed with natural generation: " + site);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read/write proof marker", e);
        }
        System.out.println("SINGULO_OBSERVATION_WORLDGEN_OK " + PHASE + " " + evidence.replace('\n', ' '));
        server.halt(false);
    }

    private static void check(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException(detail);
    }
}
