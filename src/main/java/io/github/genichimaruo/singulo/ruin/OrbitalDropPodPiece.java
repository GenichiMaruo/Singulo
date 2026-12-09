package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloWorldgen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * 軌道落下ポッド（variant 0）と墜落衛星（variant 1）の描画部品（0.26.0 Phase 6）。
 * 中心に {@code singulo:ruin_cache}（{@code ruin = "orbital_drop_pod"}）を置き、
 * 旧文明のサンプルプログラムカード・防衛設備の試作品断片・クリスタルメモリを回収できるようにする。
 */
public class OrbitalDropPodPiece extends StructurePiece {
    public static final String RUIN_ID = "orbital_drop_pod";
    static final int REACH = 6;
    private static final int SET = Block.UPDATE_CLIENTS;

    private final BlockPos center;
    private final long seed;
    private final int variant;
    private final boolean eastWest;

    public OrbitalDropPodPiece(BlockPos center, long seed) {
        super(SinguloWorldgen.ORBITAL_DROP_POD_PIECE.get(), 0, box(center));
        this.center = center.immutable();
        this.seed = seed;
        this.variant = (int) Math.floorMod(seed, 2);
        this.eastWest = ((seed >>> 3) & 1L) == 0;
    }

    public OrbitalDropPodPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        this(new BlockPos(tag.getIntOr("cx", 0), tag.getIntOr("cy", 0), tag.getIntOr("cz", 0)), tag.getLongOr("seed", 0L));
    }

    private static BoundingBox box(BlockPos c) {
        return new BoundingBox(c.getX() - REACH, c.getY() - 4, c.getZ() - REACH, c.getX() + REACH, c.getY() + 8, c.getZ() + REACH);
    }

    public BlockPos center() {
        return center;
    }

    /** 0 = 軌道落下ポッド、1 = 墜落衛星。 */
    public int variant() {
        return variant;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("cx", center.getX());
        tag.putInt("cy", center.getY());
        tag.putInt("cz", center.getZ());
        tag.putLong("seed", seed);
    }

    private RandomSource rng(int x, int y, int z) {
        return RandomSource.create(Mth.getSeed(x, y, z) ^ seed ^ 0x51A7E117E0260L);
    }

    private void put(WorldGenLevel level, BoundingBox box, int x, int y, int z, BlockState state) {
        if (box.isInside(x, y, z)) {
            level.setBlock(new BlockPos(x, y, z), state, SET);
        }
    }

    /** すり鉢の縁: もとの地面だけを焼け跡に置き換える（低いところの上に浮いた床を作らない）。 */
    private void reground(WorldGenLevel level, BoundingBox box, int x, int y, int z, BlockState state) {
        if (!box.isInside(x, y, z)) return;
        BlockState old = level.getBlockState(new BlockPos(x, y, z));
        if (!old.isAir() && old.getFluidState().isEmpty() && old.isSolid()) {
            level.setBlock(new BlockPos(x, y, z), state, SET);
        }
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource unused,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int cx = center.getX(), cy = center.getY(), cz = center.getZ();

        // 1. 墜落の焼け跡（浅いすり鉢と飛び散った瓦礫）
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                int x = cx + dx, z = cz + dz;
                if (!chunkBox.isInside(x, cy, z)) continue;
                double dist = Math.hypot(dx, dz);
                if (dist > 5.4) continue;
                RandomSource r = rng(x, cy, z);
                // 中心周りは少し掘り込み、上を空ける
                if (dist <= 3.6) {
                    for (int dy = 0; dy <= 4; dy++) {
                        put(level, chunkBox, x, cy + dy, z, Blocks.AIR.defaultBlockState());
                    }
                }
                if (dist <= 2.3) {
                    put(level, chunkBox, x, cy - 1, z, r.nextFloat() < 0.45F
                            ? SinguloBlocks.SCORCHED_RUIN_PANEL.get().defaultBlockState()
                            : Blocks.BLACKSTONE.defaultBlockState());
                    put(level, chunkBox, x, cy - 2, z, Blocks.COBBLESTONE.defaultBlockState());
                } else if (dist <= 4.3) {
                    BlockState ground = switch (r.nextInt(4)) {
                        case 0 -> Blocks.GRAVEL.defaultBlockState();
                        case 1 -> Blocks.COARSE_DIRT.defaultBlockState();
                        case 2 -> Blocks.BLACKSTONE.defaultBlockState();
                        default -> SinguloBlocks.SCORCHED_RUIN_PANEL.get().defaultBlockState();
                    };
                    reground(level, chunkBox, x, cy - 1, z, ground);
                } else if (r.nextFloat() < 0.35F) {
                    reground(level, chunkBox, x, cy - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
                }
            }
        }

        // 2. 本体（軌道落下ポッド / 墜落衛星）
        if (variant == 0) {
            buildDropPod(level, chunkBox, cx, cy, cz);
        } else {
            buildSatellite(level, chunkBox, cx, cy, cz);
        }

        // 3. 中心の保管庫（サンプルプログラムカード・防衛試作品断片・記録）
        if (chunkBox.isInside(cx, cy, cz)) {
            BlockPos cachePos = new BlockPos(cx, cy, cz);
            level.setBlock(cachePos, SinguloBlocks.RUIN_CACHE.get().defaultBlockState(), SET);
            if (level.getBlockEntity(cachePos) instanceof RuinCacheBlockEntity cache) {
                cache.setRuin(RUIN_ID);
            }
        }
    }

    /** Variant 0: 軌道落下ポッド（焦げた外殻と斜めに開いたハッチ、上部の非常灯）。 */
    private void buildDropPod(WorldGenLevel level, BoundingBox box, int cx, int cy, int cz) {
        BlockState scorched = SinguloBlocks.SCORCHED_RUIN_PANEL.get().defaultBlockState();
        BlockState striped = SinguloBlocks.STRIPED_RUIN_PANEL.get().defaultBlockState();
        BlockState panel = SinguloBlocks.RUIN_PANEL.get().defaultBlockState();
        BlockState vented = SinguloBlocks.VENTED_RUIN_PANEL.get().defaultBlockState();
        BlockState glass = SinguloBlocks.RUIN_GLASS.get().defaultBlockState();
        BlockState lamp = SinguloBlocks.RUIN_LAMP_AMBER.get().defaultBlockState();

        // 下段の耐熱スカート（正面北側だけ開けて中身にアクセスしやすくする）
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (dx == 0 && dz == -1) continue; // ハッチ開口部
                boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                put(level, box, cx + dx, cy, cz + dz, corner ? scorched : striped);
            }
        }
        // 中段の胴体
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (dx == 0 && dz == -1) continue;
                boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                BlockState b = corner ? panel : (dz == 1 ? vented : glass);
                put(level, box, cx + dx, cy + 1, cz + dz, b);
            }
        }
        // 上部のノーズコーンと非常灯
        put(level, box, cx, cy + 2, cz, panel);
        put(level, box, cx - 1, cy + 2, cz, scorched);
        put(level, box, cx + 1, cy + 2, cz, scorched);
        put(level, box, cx, cy + 2, cz + 1, scorched);
        put(level, box, cx, cy + 3, cz, lamp);
        // 吹き飛んだハッチ扉の破片を北側に置く
        put(level, box, cx, cy, cz - 3, striped);
        put(level, box, cx + 1, cy, cz - 2, scorched);
    }

    /** Variant 1: 墜落衛星（八角形コアと左右に折れた太陽電池翼・アンテナ）。 */
    private void buildSatellite(WorldGenLevel level, BoundingBox box, int cx, int cy, int cz) {
        BlockState panel = SinguloBlocks.RUIN_PANEL.get().defaultBlockState();
        BlockState cracked = SinguloBlocks.CRACKED_RUIN_PANEL.get().defaultBlockState();
        BlockState frame = SinguloBlocks.LAB_FRAME.get().defaultBlockState();
        BlockState intactGlass = SinguloBlocks.INTACT_RUIN_GLASS.get().defaultBlockState();
        BlockState brokenGlass = SinguloBlocks.RUIN_GLASS.get().defaultBlockState();
        BlockState lamp = SinguloBlocks.RUIN_LAMP_AMBER.get().defaultBlockState();

        // 中央バス（翼と直角の片側だけ割れた外板でふさぎ、反対側を開けて保管庫に手が届くようにする）
        int ox = eastWest ? 0 : 1, oz = eastWest ? 1 : 0;
        put(level, box, cx - ox, cy, cz - oz, cracked);
        put(level, box, cx, cy + 1, cz, panel);
        put(level, box, cx, cy + 2, cz, lamp);

        // 左右の太陽電池パネル翼（軸方向に 1..4 ブロック伸び、端が折れ曲がる）
        int wx = eastWest ? 1 : 0, wz = eastWest ? 0 : 1;
        for (int side : new int[]{-1, 1}) {
            put(level, box, cx + wx * side, cy, cz + wz * side, frame);
            put(level, box, cx + wx * side * 2, cy, cz + wz * side * 2, frame);
            put(level, box, cx + wx * side * 2, cy + 1, cz + wz * side * 2, side > 0 ? intactGlass : brokenGlass);
            put(level, box, cx + wx * side * 3, cy + 1, cz + wz * side * 3, intactGlass);
            put(level, box, cx + wx * side * 3 + ox, cy + 1, cz + wz * side * 3 + oz, brokenGlass);
            put(level, box, cx + wx * side * 4, cy, cz + wz * side * 4, cracked);
        }
    }
}
