package io.github.genichimaruo.singulo.ruin;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.registry.SinguloWorldgen;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * 小規模地表イベント遺構: 軌道落下ポッド／墜落衛星（0.26.0 Phase 6）。
 * 水の上や急な斜面を避け、地表探索の合間に見つかる小さな墜落跡を地形に合わせて描き込む。
 */
public class OrbitalDropPodStructure extends Structure {
    public static final MapCodec<OrbitalDropPodStructure> CODEC = simpleCodec(OrbitalDropPodStructure::new);
    static final int SLOPE_REACH = 5;
    static final int MAX_SLOPE = 3;

    public OrbitalDropPodStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        ChunkPos cp = context.chunkPos();
        int x = cp.getMinBlockX() + context.random().nextInt(16);
        int z = cp.getMinBlockZ() + context.random().nextInt(16);
        ChunkGenerator gen = context.chunkGenerator();
        LevelHeightAccessor height = context.heightAccessor();
        RandomState state = context.randomState();
        int ground = dryGround(gen, x, z, height, state);
        if (ground == Integer.MIN_VALUE) {
            return Optional.empty();
        }
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            int sx = x + (int) Math.round(Math.cos(a) * SLOPE_REACH);
            int sz = z + (int) Math.round(Math.sin(a) * SLOPE_REACH);
            int g = dryGround(gen, sx, sz, height, state);
            if (g == Integer.MIN_VALUE || Math.abs(g - ground) > MAX_SLOPE) {
                return Optional.empty();
            }
        }
        long seed = context.random().nextLong();
        BlockPos center = new BlockPos(x, ground, z);
        return Optional.of(new GenerationStub(center, builder -> builder.addPiece(new OrbitalDropPodPiece(center, seed))));
    }

    private static int dryGround(ChunkGenerator gen, int x, int z, LevelHeightAccessor height, RandomState state) {
        int surface = gen.getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, height, state);
        int floor = gen.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, state);
        return surface == floor ? floor : Integer.MIN_VALUE;
    }

    @Override
    public StructureType<?> type() {
        return SinguloWorldgen.ORBITAL_DROP_POD.get();
    }
}
