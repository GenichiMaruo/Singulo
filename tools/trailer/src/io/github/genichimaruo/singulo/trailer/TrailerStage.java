package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.command.SinguloCommands;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 場面を建てる場所と、建てるための道具（サーバーのスレッドで使う）。 */
public final class TrailerStage {
    /** 置き換えでブロックが落ちたり、壊れたときの処理（崩壊など）が走ったりしないようにする。 */
    static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_MOVE_BY_PISTON;

    public final ServerLevel level;
    public final ServerPlayer player;
    /** 床の中心（この高さの1つ下が地面の草）。 */
    public final BlockPos origin;

    TrailerStage(ServerLevel level, ServerPlayer player, BlockPos origin) {
        this.level = level;
        this.player = player;
        this.origin = origin;
    }

    /**
     * (x, z) の近くで、場面を建てる床の中心を選ぶ。水の上や木の上を避け、半径 radius の円の縁の高さが
     * なるべくそろう所にする。見つからなければ、水でない最初の所。
     */
    public static BlockPos chooseSite(ServerLevel level, int x, int z, int radius) {
        int outer = radius + blendWidth(radius);
        BlockPos best = null;
        int bestSpread = Integer.MAX_VALUE;
        // (x, z) から外へ、96 ブロック間隔の格子を近い順に調べる（半径 1344 まで）
        for (int ring = 0; ring <= 14; ring++) {
            for (int gx = -ring; gx <= ring; gx++) {
                for (int gz = -ring; gz <= ring; gz++) {
                    if (Math.max(Math.abs(gx), Math.abs(gz)) != ring) {
                        continue;
                    }
                    int cx = x + gx * 96, cz = z + gz * 96;
                    BlockPos floor = planned(level, cx, cz);
                    if (floor == null) {
                        continue;
                    }
                    int spread = spread(level, cx, cz, floor.getY(), radius / 2, 8);
                    spread = Math.max(spread, spread(level, cx, cz, floor.getY(), outer, 16));
                    if (spread <= 5) {
                        return new BlockPos(cx, surfaceHeight(level, cx, cz), cz);
                    }
                    if (spread < bestSpread) {
                        bestSpread = spread;
                        best = floor;
                    }
                }
            }
        }
        if (best != null) {
            return new BlockPos(best.getX(), surfaceHeight(level, best.getX(), best.getZ()), best.getZ());
        }
        return new BlockPos(x, level.getSeaLevel() + 1, z);
    }

    /**
     * 生成器の地形の高さ（チャンクを作らずに求まる。木や建物は入らない）。水の上や海面より低い所なら null。
     */
    private static BlockPos planned(ServerLevel level, int x, int z) {
        var source = level.getChunkSource();
        int top = source.getGenerator().getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG,
                level, source.randomState());
        int ground = source.getGenerator().getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG,
                level, source.randomState());
        return top != ground || ground <= level.getSeaLevel() ? null : new BlockPos(x, ground, z);
    }

    static int blendWidth(int radius) {
        return Math.max(12, radius / 2);
    }

    /** 半径 r の円周上 n 点の地面の高さと、中心の高さ y との差の最大（水や木の上があれば大きな値）。 */
    private static int spread(ServerLevel level, int x, int z, int y, int r, int n) {
        int worst = 0;
        for (int k = 0; k < n; k++) {
            double a = Math.PI * 2 * k / n;
            BlockPos p = planned(level, x + (int) Math.round(Math.cos(a) * r), z + (int) Math.round(Math.sin(a) * r));
            if (p == null) {
                return 1000;
            }
            worst = Math.max(worst, Math.abs(p.getY() - y));
        }
        return worst;
    }

    public Vec3 at(double dx, double dy, double dz) {
        return new Vec3(origin.getX() + 0.5 + dx, origin.getY() + dy, origin.getZ() + 0.5 + dz);
    }

    /**
     * 半径 radius の円の中を平らな草地にし、高さ height まで空ける。前に建てた物と、
     * プレイヤー以外の実体も片づける。
     */
    public void flatten(int radius, int height) {
        int depth = Boolean.getBoolean("singulo.trailerMv2") ? 24 : 6;
        AABB box = new AABB(origin).inflate(radius, 0, radius).expandTowards(0, height, 0).move(0, -depth, 0).expandTowards(0, depth, 0);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box, e -> !(e instanceof ServerPlayer))) {
            e.discard();
        }
        BlockState air = Blocks.AIR.defaultBlockState(), grass = Blocks.GRASS_BLOCK.defaultBlockState(),
                dirt = Blocks.DIRT.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // 円の外の帯で、床の高さから元の地面の高さへなだらかにつなぐ（縁が崖や穴にならないように）
        int blend = blendWidth(radius), outer = radius + blend;
        for (int dx = -outer; dx <= outer; dx++) {
            for (int dz = -outer; dz <= outer; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > outer) {
                    continue;
                }
                int x = origin.getX() + dx, z = origin.getZ() + dz;
                int ground = surfaceHeight(level, x, z);
                int top;
                if (d <= radius) {
                    top = origin.getY();
                } else {
                    double f = (d - radius) / blend;
                    f = f * f * (3 - 2 * f);
                    top = (int) Math.round(origin.getY() + (ground - origin.getY()) * f);
                }
                if (d > radius && top == ground) {
                    continue;
                }
                int clearTo = d <= radius ? origin.getY() + height : Math.max(ground, top) + 24;
                for (int y = top - 6; y < clearTo; y++) {
                    int below = top - y;
                    BlockState want = below <= 0 ? air : below == 1 ? grass : below <= 4 ? dirt : stone;
                    if (below > 4 && d > radius && !level.getBlockState(p.set(x, y, z)).isAir()
                            && level.getBlockState(p).getFluidState().isEmpty()) {
                        continue;                              // 帯の深い所は、元の地面（石や鉱石）をそのまま残す
                    }
                    p.set(x, y, z);
                    if (level.getBlockState(p) != want) {
                        level.setBlock(p, want, QUIET);
                    }
                }
            }
        }
    }

    /** 元の地面の高さ（水・木・葉を除いた、地面のすぐ上）。 */
    private static int surfaceHeight(ServerLevel level, int x, int z) {
        // 読み込まれていないチャンクの高さは世界の底になるので、先に読み込む（なければ作る）
        level.getChunk(x >> 4, z >> 4);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x,
                level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        while (p.getY() > level.getMinBuildHeight()) {
            BlockState below = level.getBlockState(p.below());
            if (below.isAir() || below.is(net.minecraft.tags.BlockTags.LOGS) || below.is(net.minecraft.tags.BlockTags.LEAVES)
                    || !below.getFluidState().isEmpty() || below.canBeReplaced()) {
                p.move(0, -1, 0);
            } else {
                break;
            }
        }
        return p.getY();
    }

    /** 建てた大型装置。controller はコントローラの位置、min/max は形の範囲。 */
    public record Built(BlockPos controller, BlockPos min, BlockPos max) {
        public Vec3 center() {
            return new Vec3((min.getX() + max.getX() + 1) / 2.0, (min.getY() + max.getY() + 1) / 2.0, (min.getZ() + max.getZ() + 1) / 2.0);
        }

        public Vec3 size() {
            return new Vec3(max.getX() - min.getX() + 1, max.getY() - min.getY() + 1, max.getZ() - min.getZ() + 1);
        }
    }

    /** 形の水平の中心が (origin + dx, dz) に、底が床に来るように大型装置を建てる。 */
    public Built build(Blueprints.Kind kind, int size, Direction back, int dx, int dz) {
        Map<BlockPos, BlockState> trial = Blueprints.layout(kind, BlockPos.ZERO, back, size);
        BlockPos min = corner(trial, true), max = corner(trial, false);
        BlockPos controller = origin.offset(dx - (min.getX() + max.getX()) / 2, -min.getY(), dz - (min.getZ() + max.getZ()) / 2);
        SinguloCommands.place(level, kind, controller, back, size);
        return new Built(controller, controller.offset(min), controller.offset(max));
    }

    /** 建てる前に、形の大きさ（幅・高さ・奥行き）を測る。 */
    public static Vec3 measure(Blueprints.Kind kind, int size, Direction back) {
        Map<BlockPos, BlockState> trial = Blueprints.layout(kind, BlockPos.ZERO, back, size);
        BlockPos min = corner(trial, true), max = corner(trial, false);
        return new Vec3(max.getX() - min.getX() + 1, max.getY() - min.getY() + 1, max.getZ() - min.getZ() + 1);
    }

    private static BlockPos corner(Map<BlockPos, BlockState> layout, boolean min) {
        int x = min ? Integer.MAX_VALUE : Integer.MIN_VALUE, y = x, z = x;
        for (BlockPos p : layout.keySet()) {
            x = min ? Math.min(x, p.getX()) : Math.max(x, p.getX());
            y = min ? Math.min(y, p.getY()) : Math.max(y, p.getY());
            z = min ? Math.min(z, p.getZ()) : Math.max(z, p.getZ());
        }
        return new BlockPos(x, y, z);
    }
}
