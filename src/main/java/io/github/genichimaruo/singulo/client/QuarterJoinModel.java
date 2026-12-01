package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.block.GlassJoin;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import org.joml.Vector3f;

/**
 * 面を 1/4 ずつに分け、となりに隠れずに見える 1/4 だけを、その組の枠の絵（<絵>_join_<bits>）で描くモデルの共通部分
 * （ガラスの {@link GlassJoinModel}・パネルの {@link PanelJoinModel}）。下の層と、重ねハーフブロックなら上の層を持ち、
 * どの 1/4 が見えるか（{@link Layer#clipped}）だけを、それぞれが決める。
 */
abstract class QuarterJoinModel extends BakedModelWrapper<BakedModel> {
    /** 面ごと: 0 は元の形のまま。それ以外は 1 + 見える 1/4 の組（下の層は下位4ビット、上の層は次の4ビット）。 */
    private static final ModelProperty<int[]> OPEN = new ModelProperty<>();
    private static final FaceBakery BAKERY = new FaceBakery();
    private static final Map<BlockState, int[]> FACE_MASKS = new ConcurrentHashMap<>();

    /** 層: 絵の名前と、その面の 1/4 のうち自分の形がある所・隣に覆われずに見える所。 */
    interface Layer {
        String texture();

        /** 自分の形がある 1/4 の組。 */
        int own(Direction face);

        /** 隣 neighbour で一部だけ覆われるなら、覆われずに見える 1/4 の組。元の形のまま描くなら -1。 */
        int clipped(BlockState neighbour, Direction face);
    }

    private final Layer first;
    @Nullable private final Layer second;
    private final Map<Integer, List<BakedQuad>> quads = new ConcurrentHashMap<>();

    QuarterJoinModel(BakedModel original, Layer first, @Nullable Layer second) {
        super(original);
        this.first = first;
        this.second = second;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        int[] open = null;
        for (Direction d : Direction.values()) {
            BlockState n = level.getBlockState(pos.relative(d));
            int a = first.clipped(n, d);
            int b = second == null ? -1 : second.clipped(n, d);
            if (a < 0 && b < 0) continue;
            if (open == null) open = new int[6];
            if (a < 0) a = first.own(d);
            if (b < 0) b = second == null ? 0 : second.own(d);
            open[d.ordinal()] = 1 + a + (b << 4);
        }
        return open == null ? data : data.derive().with(OPEN, open).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data,
                                    @Nullable RenderType renderType) {
        List<BakedQuad> plain = super.getQuads(state, side, rand, data, renderType);
        int[] open = data.get(OPEN);
        if (side == null || open == null || open[side.ordinal()] == 0 || plain.isEmpty()) {
            return plain;
        }
        int bits = open[side.ordinal()] - 1;
        if (bits == 0) return List.of();
        return quads.computeIfAbsent(side.ordinal() * 256 + bits, k -> {
            List<BakedQuad> out = new ArrayList<>(4);
            if ((bits & 15) != 0) bake(side, bits & 15, first.texture(), out);
            if (second != null && (bits >>> 4) != 0) bake(side, bits >>> 4, second.texture(), out);
            return List.copyOf(out);
        });
    }

    /**
     * 向き d の面の 1/4 のうち、shape（階段・ハーフブロック）の 1/8 の箱がある所（bits）。self なら自分の面の側の層、
     * そうでなければ向き d の隣にあるものとして、この面に接する層を見る。
     */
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

    /** 見える 1/4 だけの面（その組の枠の絵 <name>_join_<bits>）。 */
    static void bake(Direction side, int bits, String name, List<BakedQuad> out) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(Singulo.id("block/" + name + "_join_" + bits));
        for (int[] cell : cells(side)) {
            if ((bits & quarter(side, cell)) == 0) {
                continue;
            }
            BlockElementFace face = new BlockElementFace(side, -1, "", new BlockFaceUV(uv(side, cell), 0));
            out.add(BAKERY.bakeQuad(new Vector3f(cell[0], cell[1], cell[2]), new Vector3f(cell[0] + 8, cell[1] + 8, cell[2] + 8), face,
                    sprite, side, BlockModelRotation.X0_Y0, null, true, Singulo.id("generated_quarter_join")));
        }
    }
}
