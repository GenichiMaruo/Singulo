package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.block.GlassJoin;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** Geometry shared by the connected glass and mixed-slab renderers. */
final class QuarterJoinModel {
    private static final Map<BlockState, int[]> FACE_MASKS = new ConcurrentHashMap<>();

    private QuarterJoinModel() {}

    interface Layer {
        String texture();

        /** 自分の形がある 1/4 の組。 */
        int own(Direction face);

        /** 隣 neighbour で一部だけ覆われるなら、覆われずに見える 1/4 の組。元の形のまま描くなら -1。 */
        int clipped(BlockState neighbour, Direction face);
    }

    static int quarters(BlockState shape, Direction d, boolean self) {
        int[] masks = FACE_MASKS.computeIfAbsent(shape, s -> {
            int[] result = new int[12];
            for (Direction face : Direction.values()) {
                result[face.ordinal() * 2] = computeQuarters(s, face, false);
                result[face.ordinal() * 2 + 1] = computeQuarters(s, face, true);
            }
            return result;
        });
        return masks[d.ordinal() * 2 + (self ? 1 : 0)];
    }

    private static int computeQuarters(BlockState shape, Direction d, boolean self) {
        GlassJoin.Grid grid = GlassJoin.grid(shape);
        int bits = 0;
        for (int[] cell : cells(d)) {
            // この面に接する層の 1/8 の箱の中心（そのブロックの中の座標）
            double[] c = {cell[0] / 16.0 + 0.25, cell[1] / 16.0 + 0.25, cell[2] / 16.0 + 0.25};
            int axis = d.getAxis().ordinal();
            boolean positive = d.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            c[axis] = positive == self ? 0.75 : 0.25;
            if (grid.filledAt(c[0], c[1], c[2])) {
                bits |= quarter(d, cell);
            }
        }
        return bits;
    }

    /** 面 d に接する4つの 1/8 の箱の、始まりの座標（0 か 8）。 */
    static List<int[]> cells(Direction d) {
        List<int[]> out = new ArrayList<>(4);
        int axis = d.getAxis().ordinal();
        int at = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 8 : 0;
        for (int a = 0; a <= 8; a += 8) {
            for (int b = 0; b <= 8; b += 8) {
                int[] cell = new int[3];
                int k = 0;
                for (int i = 0; i < 3; i++) {
                    cell[i] = i == axis ? at : k++ == 0 ? a : b;
                }
                out.add(cell);
            }
        }
        return out;
    }

    /** 1/8 の箱の面 d の UV（面の位置どおり。tools/building_variants.py の _face_uv と同じ）。 */
    static float[] uv(Direction d, int[] f) {
        int[] t = {f[0] + 8, f[1] + 8, f[2] + 8};
        return switch (d) {
            case DOWN -> new float[] {f[0], 16 - t[2], t[0], 16 - f[2]};
            case UP -> new float[] {f[0], f[2], t[0], t[2]};
            case NORTH -> new float[] {16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]};
            case SOUTH -> new float[] {f[0], 16 - t[1], t[0], 16 - f[1]};
            case WEST -> new float[] {f[2], 16 - t[1], t[2], 16 - f[1]};
            case EAST -> new float[] {16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]};
        };
    }

    /** その 1/8 の箱の面が、UV のどの 1/4 か（bit）。 */
    static int quarter(Direction d, int[] cell) {
        float[] r = uv(d, cell);
        return 1 << ((r[0] >= 8 ? 1 : 0) + (r[1] >= 8 ? 2 : 0));
    }

}
