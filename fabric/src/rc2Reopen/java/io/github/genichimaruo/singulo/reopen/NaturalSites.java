package io.github.genichimaruo.singulo.reopen;

import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.PHASE;
import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.PROOF;
import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.REOPEN;
import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.check;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.nature.MeteorCraterPiece;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.AvoidingStructure;
import io.github.genichimaruo.singulo.ruin.GradedStructure;
import io.github.genichimaruo.singulo.ruin.GuardianCoreBlockEntity;
import io.github.genichimaruo.singulo.ruin.OrbitalDropPodPiece;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import io.github.genichimaruo.singulo.ruin.SealConsoleBlockEntity;
import io.github.genichimaruo.singulo.ruin.lab.ReactorConsoleBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** Discover real starts in the overworld and promote one structure footprint at a time. */
final class NaturalSites {
    private static final List<String> EXTRA = List.of("meteor_crater", "orbital_drop_pod", "research_building",
            "culture_facility", "final_lab", "sunken_reactor", "hangar", "android_lab");
    private static final TicketType<ChunkPos> TERRAIN = TicketType.create(
            "singulo_reopen_terrain", Comparator.comparingLong(ChunkPos::toLong));

    private NaturalSites() {}

    static void prepare(GameTestHelper helper, String observation, BiConsumer<ChunkPos, BoundingBox> ready) {
        // A full seed must be checked in full even when the reopen command omits the flag.
        boolean all = Boolean.getBoolean("singulo.rc2.probeStructures");
        if (REOPEN && all) check(PROOF.containsKey("structure.meteor_crater"), "Seed with -PprobeStructures first");
        if (REOPEN) all = PROOF.containsKey("structure.meteor_crater");
        visit(helper, all ? 0 : EXTRA.size(), observation, ready);
    }

    private static void visit(GameTestHelper helper, int index, String observation, BiConsumer<ChunkPos, BoundingBox> ready) {
        boolean last = index == EXTRA.size();
        String id = last ? observation : EXTRA.get(index);
        var level = helper.getLevel();
        var key = ResourceKey.create(Registries.STRUCTURE, Singulo.id(id));
        var holder = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        var source = level.getChunkSource();
        var found = source.getGenerator().findNearestMapStructure(
                level, HolderSet.direct(holder), new BlockPos(0, 80, 0), 160, false);
        check(found != null && found.getSecond().is(key), "Could not locate " + id);
        var center = new ChunkPos(found.getFirst());
        var start = level.getChunk(center.x, center.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(holder.value());
        check(start != null && start.isValid(), "Missing natural start for " + id);
        var pieces = start.getPieces().stream().map(p -> p.getBoundingBox()).toList();
        if (last) check(holder.value() instanceof GradedStructure && pieces.size() == 1, "Unexpected Observation Post");

        // Walk the actual pieces, excluding the surrounding terrain grading. Queue all
        // chunks at FULL without promoting them to entity ticking or changing /forceload.
        var required = new LinkedHashSet<ChunkPos>();
        required.add(center);
        for (var bounds : pieces) {
            for (int x = bounds.minX() >> 4; x <= bounds.maxX() >> 4; x++) {
                for (int z = bounds.minZ() >> 4; z <= bounds.maxZ() >> 4; z++) required.add(new ChunkPos(x, z));
            }
        }
        if (last && !REOPEN) required.add(ObservationSite.factoryChunk(center));
        for (var pos : required) source.addRegionTicket(TERRAIN, pos, 0, pos);
        System.out.println("SINGULO_RC2_REOPEN_TERRAIN " + PHASE + " center=" + center + " chunks=" + required.size() + " id=" + id);
        helper.startSequence().thenWaitUntil(() -> {
            for (var pos : required) {
                helper.assertTrue(LoadedChunks.get(level, pos.x, pos.z) != null, "Unfinished " + id + " terrain at " + pos);
            }
        }).thenExecute(() -> {
            try {
                var full = level.getChunk(center.x, center.z).getStartForStructure(holder.value());
                check(full != null && full.isValid() && pieces.equals(full.getPieces().stream().map(p -> p.getBoundingBox()).toList()),
                        "Start changed during generation of " + id);
                if (last) {
                    ready.accept(center, pieces.getFirst());
                    return;
                }
                String result = "start=" + center + " pieces=" + pieces.size() + " " + inspect(level, id, full, required);
                ReopenGameTest.verify("structure." + id, result);
                System.out.println("SINGULO_RC2_REOPEN_STRUCTURE " + PHASE + " " + id + " " + result);
            } finally {
                for (var pos : required) source.removeRegionTicket(TERRAIN, pos, 0, pos);
            }
            helper.runAfterDelay(1, () -> visit(helper, index + 1, observation, ready));
        });
    }

    private static String inspect(ServerLevel level, String id, StructureStart start, Set<ChunkPos> chunks) {
        var first = start.getPieces().getFirst();
        if (id.equals("meteor_crater")) {
            BlockPos core = ((MeteorCraterPiece) first).corePos();
            check(level.getBlockState(core).is(SinguloBlocks.METEORITE_CORE.get()), "No meteorite core at " + core);
            return "core=" + core.toShortString();
        }
        if (id.equals("orbital_drop_pod")) {
            var pod = (OrbitalDropPodPiece) first;
            check(level.getBlockEntity(pod.center()) instanceof RuinCacheBlockEntity cache && id.equals(cache.ruin())
                    && !cache.placedByPlayer() && !cache.isSealed(), "Missing orbital cache");
            return "variant=" + pod.variant() + " cache=" + pod.center().toShortString();
        }
        check(start.getStructure() instanceof AvoidingStructure, "Missing underground placement rules for " + id);
        BlockPos vault = null;
        GuardianCoreBlockEntity guardian = null;
        ReactorConsoleBlockEntity reactor = null;
        SealConsoleBlockEntity seal = null;
        for (var chunk : chunks) {
            for (var pos : List.copyOf(level.getChunk(chunk.x, chunk.z).getBlockEntitiesPos())) {
                if (!start.getBoundingBox().isInside(pos)) continue;
                var be = level.getBlockEntity(pos);
                if (be instanceof RuinCacheBlockEntity cache && id.equals(cache.ruin())) {
                    check(!cache.placedByPlayer() && cache.isSealed(), "Expected a sealed vault at " + pos + " in " + id);
                    vault = pos;
                } else if (be instanceof GuardianCoreBlockEntity core) guardian = core;
                else if (be instanceof ReactorConsoleBlockEntity console) reactor = console;
                else if (be instanceof SealConsoleBlockEntity console) seal = console;
            }
        }
        check(vault != null, "Missing vault in " + id);
        String result = "vault=" + vault.toShortString();
        if (id.equals("final_lab")) {
            check(seal != null && BoundingBox.fromCorners(vault.offset(-4, -2, -4), vault.offset(4, 2, 4))
                    .isInside(seal.getBlockPos()), "Missing seal console at " + vault);
            return result + " seal=" + seal.getBlockPos().toShortString();
        }
        int radius = GuardianCoreBlockEntity.VAULT_SEARCH_RADIUS;
        check(GuardianCoreBlockEntity.bossFor(id) != null && guardian != null &&
                BoundingBox.fromCorners(vault.offset(-radius, -8, -radius), vault.offset(radius, 4, radius))
                        .isInside(guardian.getBlockPos()), "Missing guardian core near " + vault + " in " + id);
        result += " guardian=" + guardian.getBlockPos().toShortString();
        if (id.equals("android_lab")) {
            check(reactor != null && guardian.facility() != null && guardian.facility().equals(reactor.facility())
                    && reactor.facility().isInside(reactor.getBlockPos()) && guardian.facility().isInside(guardian.getBlockPos()),
                    "Lab reactor and guardian have inconsistent facility bounds");
            result += " reactor=" + reactor.getBlockPos().toShortString() + " facility=" + reactor.facility();
        }
        return result;
    }
}
