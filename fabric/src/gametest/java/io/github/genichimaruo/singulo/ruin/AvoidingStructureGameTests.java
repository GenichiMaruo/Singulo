package io.github.genichimaruo.singulo.ruin;

import com.mojang.serialization.JsonOps;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** Actual registered vanilla structures under vanilla normal terrain, not synthetic replacement sets. */
public final class AvoidingStructureGameTests implements FabricGameTest, ModInitializer {
    private static final long SEED = 19370502L;
    @Override public void onInitialize() { AvoidingStructure.registerIsolated(); }

    @GameTest(template = EMPTY_STRUCTURE)
    public void originalAvoidingCodecFindsRealVanillaOverlapAndClearCandidate(GameTestHelper h) {
        var level = h.getLevel();
        var access = level.registryAccess();
        var presets = access.registryOrThrow(Registries.WORLD_PRESET);
        var stem = presets.getOrThrow(WorldPresets.NORMAL).overworld().orElseThrow();
        var generator = (NoiseBasedChunkGenerator) stem.generator();
        var random = RandomState.create(generator.generatorSettings().value(), access.registryOrThrow(Registries.NOISE).asLookup(), SEED);
        var height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
        var sets = access.registryOrThrow(Registries.STRUCTURE_SET);
        var trials = sets.getHolderOrThrow(key("trial_chambers"));
        var cities = sets.getHolderOrThrow(key("ancient_cities"));
        var trialsSpread = (RandomSpreadStructurePlacement) trials.value().placement();
        var state = generator.createState(sets.asLookup(), random, SEED);
        var inner = trials.value().structures().getFirst().structure().value();
        var settings = new Structure.StructureSettings(inner.biomes(), inner.spawnOverrides(), inner.step(), inner.terrainAdaptation());
        var wrapped = new AvoidingStructure(settings, inner, List.of(new AvoidingStructure.Avoid(cities, 12)));
        var codecOps = RegistryOps.create(JsonOps.INSTANCE, access);
        var encoded = Structure.DIRECT_CODEC.encodeStart(codecOps, wrapped).getOrThrow();
        var decoded = Structure.DIRECT_CODEC.parse(codecOps, encoded).getOrThrow();
        h.assertTrue(decoded instanceof AvoidingStructure check && check.avoid().size() == 1
                && check.avoid().getFirst().set().is(key("ancient_cities"))
                && check.avoid().getFirst().chunks() == 12, "The original registry-holder avoidance codec did not round-trip");

        // Choose actual trial-chamber candidates, independently enumerate every nearby chunk with the
        // real vanilla placement query, then compare the optimized original wrapper to that oracle.
        ChunkPos denied = null, clear = null;
        for (int rx = -18; rx <= 0 && (denied == null || clear == null); rx++) {
            for (int rz = -18; rz <= 18 && (denied == null || clear == null); rz++) {
                var cp = trialsSpread.getPotentialStructureChunk(SEED, rx * trialsSpread.spacing(), rz * trialsSpread.spacing());
                if (!trialsSpread.isStructureChunk(state, cp.x, cp.z)) continue;
                var context = new Structure.GenerationContext(access, generator, generator.getBiomeSource(), random,
                        level.getStructureManager(), SEED, cp, height, inner.biomes()::contains);
                if (inner.findValidGenerationPoint(context).isEmpty()) continue;
                boolean actualNeighbor = bruteVanillaNearby(cities.value(), state, context, 12);
                h.assertTrue(AvoidingStructure.generatesNear(cities.value(), context, 12) == actualNeighbor,
                        "Optimized region scan diverged from actual vanilla placement near " + cp);
                if (actualNeighbor && denied == null) {
                    h.assertTrue(decoded.findValidGenerationPoint(fresh(context)).isEmpty(),
                            "An actual overlapped vanilla candidate remained locatable");
                    denied = cp;
                } else if (!actualNeighbor && clear == null) {
                    // Jigsaw advances its context random source; compare fresh contexts just like two vanilla placements.
                    var original = inner.findValidGenerationPoint(fresh(context)).orElseThrow();
                    var retained = decoded.findValidGenerationPoint(fresh(context));
                    h.assertTrue(retained.isPresent() && retained.orElseThrow().position().equals(original.position()),
                            "A clear vanilla candidate changed its generation anchor: original=" + original.position()
                                    + " wrapper=" + retained.map(Structure.GenerationStub::position));
                    clear = cp;
                }
            }
        }
        h.assertTrue(denied != null && clear != null && denied.x < 0 && clear.x < 0,
                "No genuine negative-coordinate overlap and clear example in the pinned vanilla seed");
        System.out.println("SINGULO_ORIGINAL_AVOIDING_VANILLA_OK seed=" + SEED + " blocked=" + denied + " allowed=" + clear);
        h.succeed();
    }

    private static Structure.GenerationContext fresh(Structure.GenerationContext c) {
        return new Structure.GenerationContext(c.registryAccess(), c.chunkGenerator(), c.biomeSource(), c.randomState(),
                c.structureTemplateManager(), c.seed(), c.chunkPos(), c.heightAccessor(), c.validBiome());
    }

    private static ResourceKey<StructureSet> key(String vanilla) {
        return ResourceKey.create(Registries.STRUCTURE_SET, ResourceLocation.withDefaultNamespace(vanilla));
    }

    private static boolean bruteVanillaNearby(StructureSet set, ChunkGeneratorStructureState state,
                                               Structure.GenerationContext original, int radius) {
        for (int x = original.chunkPos().x - radius; x <= original.chunkPos().x + radius; x++) {
            for (int z = original.chunkPos().z - radius; z <= original.chunkPos().z + radius; z++) {
                if (!set.placement().isStructureChunk(state, x, z)) continue;
                var candidate = new ChunkPos(x, z);
                for (var entry : set.structures()) {
                    var actual = entry.structure().value();
                    var context = new Structure.GenerationContext(original.registryAccess(), original.chunkGenerator(),
                            original.biomeSource(), original.randomState(), original.structureTemplateManager(),
                            original.seed(), candidate, original.heightAccessor(), actual.biomes()::contains);
                    if (actual.findValidGenerationPoint(context).isPresent()) return true;
                }
            }
        }
        return false;
    }
}
