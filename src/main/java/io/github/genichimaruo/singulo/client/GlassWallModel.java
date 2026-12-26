package io.github.genichimaruo.singulo.client;

import com.mojang.math.Transformation;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.block.GlassJoin;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/**
 * ガラスの塀の腕（0.24.0。{@link GlassJoin.Wall}）。状態の模型（tools/building_variants.py の glass_wall_models）は柱だけで、
 * 腕はここで、向きごとに北向きの単独の模型を回して足す。腕の先がほかの種類の塀・ブロックなら、端に枠を描く模型（_cap）を選ぶ。
 * 端の枠を状態に持たせると、塀1種類の状態が 16 倍（5,184）になるので、描くときに隣を見て決める。
 * 柱のない十字は、高い対の腕をまっすぐ通し（_xspan）、もう一方をその脇で止める（_xbranch）。まっすぐな腕を2本重ねると、
 * 真ん中で面が重なってちらつくため。
 */
final class GlassWallModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Integer> CAPS = new ModelProperty<>();
    /** 縦に重なった、境目を描かない同じ塀（0.25.0。{@link GlassJoin.Wall#seamless}）。 */
    private static final ModelProperty<Stack> STACK = new ModelProperty<>();
    /** 1画素（ブロックの中の座標）。 */
    private static final float PIXEL = 1F / 16;
    /** 腕の模型の名前（柱があるときの腕・柱のないまっすぐな腕 × 低い・高い、十字の通る腕・止まる腕 × 自分と交わる腕の高さ）。 */
    private static final List<String> PARTS = parts();
    private static final ChunkRenderTypeSet TRANSLUCENT = ChunkRenderTypeSet.of(RenderType.translucent());

    /** 腕の模型（名前。端の枠を描くものは _cap 付き）。 */
    private final Map<String, BakedModel> parts;
    private final Map<Key, List<BakedQuad>> quads = new ConcurrentHashMap<>();

    /** 上と下に重なった同じ塀の状態（なければ null）。 */
    private record Stack(@Nullable BlockState above, @Nullable BlockState below) {}

    /** 面の組の覚え（状態・向き・端の枠・描き方と、上と下に重なった塀の状態。重なっていなければ -1）。 */
    private record Key(int state, int side, int caps, boolean anyType, int above, int below) {}

    private static List<String> parts() {
        List<String> out = new ArrayList<>(List.of("arm", "arm_tall", "span", "span_tall"));
        for (String own : new String[] {"low", "tall"}) {
            for (String other : new String[] {"low", "tall"}) {
                out.add("xspan_" + own + "_" + other);
                out.add("xbranch_" + own + "_" + other);
            }
        }
        return List.copyOf(out);
    }

    private GlassWallModel(BakedModel original, Map<String, BakedModel> parts) {
        super(original);
        this.parts = parts;
    }

    private static List<Block> walls() {
        List<Block> out = new ArrayList<>();
        for (var variant : SinguloBlocks.VARIANTS.values()) {
            if (variant.get() instanceof GlassJoin.Wall) out.add(variant.get());
        }
        return out;
    }

    private static ModelResourceLocation part(Block wall, String part, boolean cap) {
        return ModelResourceLocation.standalone(Singulo.id("block/" + BuiltInRegistries.BLOCK.getKey(wall).getPath() + "_" + part + (cap ? "_cap" : "")));
    }

    static void registerModels(ModelEvent.RegisterAdditional event) {
        for (Block wall : walls()) {
            for (String p : PARTS) {
                event.register(part(wall, p, false));
                event.register(part(wall, p, true));
            }
        }
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        for (Block ice : List.of(Blocks.ICE, Blocks.FROSTED_ICE)) {
            for (BlockState state : ice.getStateDefinition().getPossibleStates()) {
                event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (k, model) -> IceFloor.wrap(model, state));
            }
        }
        for (Block wall : walls()) {
            Map<String, BakedModel> parts = new java.util.HashMap<>();
            boolean complete = true;
            for (String p : PARTS) {
                for (boolean cap : new boolean[] {false, true}) {
                    BakedModel model = event.getModels().get(part(wall, p, cap));
                    complete &= model != null;
                    parts.put(p + (cap ? "_cap" : ""), model);
                }
            }
            if (!complete) {
                Singulo.LOGGER.warn("Glass wall arm models missing for {}", BuiltInRegistries.BLOCK.getKey(wall));
                continue;
            }
            for (BlockState state : wall.getStateDefinition().getPossibleStates()) {
                event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (k, model) -> new GlassWallModel(model, parts));
            }
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        ModelData inner = super.getModelData(level, pos, state, data);
        if (!(state.getBlock() instanceof GlassJoin.Wall wall)) return inner;
        int caps = wall.caps(state, level, pos);
        BlockState above = wall.stacked(level, pos, Direction.UP), below = wall.stacked(level, pos, Direction.DOWN);
        if (caps == 0 && above == null && below == null) return inner;
        ModelData.Builder out = inner.derive();
        if (caps != 0) out.with(CAPS, caps);
        if (above != null || below != null) out.with(STACK, new Stack(above, below));
        return out.build();
    }

    /** 柱のない状態（まっすぐ続く塀）は状態の模型に面がないので、描き方は腕の半透明で決める。 */
    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        return TRANSLUCENT;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data,
                                    @Nullable RenderType renderType) {
        List<BakedQuad> base = super.getQuads(state, side, rand, data, renderType);
        if (state == null || !(state.getBlock() instanceof GlassJoin.Wall) || renderType != null && renderType != RenderType.translucent()) {
            return base;
        }
        Integer box = data.get(CAPS);
        int caps = box == null ? 0 : box;
        Stack stack = data.get(STACK);
        BlockState above = stack == null ? null : stack.above(), below = stack == null ? null : stack.below();
        Key key = new Key(Block.getId(state), side == null ? 6 : side.ordinal(), caps, renderType == null,
                above == null ? -1 : Block.getId(above), below == null ? -1 : Block.getId(below));
        return quads.computeIfAbsent(key, k -> {
            List<BakedQuad> built = build(base, state, side, rand, caps, renderType);
            return above == null && below == null ? built : unseam(built, state, above, below);
        });
    }

    /**
     * 縦に重なった同じ塀との境目を消す（0.25.0）。境目に重なる上下の面は、相手のガラスが覆う所を描かない。縦の面は、相手の同じ平面へ
     * 続くなら、境目の側の1画素の帯（縁）を、その1画素内側の絵（ガラスの地）で描き直す。どの面も格子の区画ごとに分かれているので、
     * 1枚の面の中で続く所と続かない所は混ざらない。
     */
    private static List<BakedQuad> unseam(List<BakedQuad> quads, BlockState state, @Nullable BlockState above, @Nullable BlockState below) {
        List<BakedQuad> out = new ArrayList<>(quads.size() + 8);
        for (BakedQuad quad : quads) {
            int[] v = quad.getVertices();
            float minY = 1, maxY = 0, cx = 0, cz = 0;
            for (int i = 0; i < 4; i++) {
                float y = get(v, i, IQuadTransformer.POSITION + 1);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                cx += get(v, i, IQuadTransformer.POSITION) / 4;
                cz += get(v, i, IQuadTransformer.POSITION + 2) / 4;
            }
            Direction facing = quad.getDirection();
            boolean top = above != null && maxY > 1 - 1E-4F && GlassJoin.Wall.continuesInto(state, above, Direction.UP, facing, cx, cz);
            boolean bottom = below != null && minY < 1E-4F && GlassJoin.Wall.continuesInto(state, below, Direction.DOWN, facing, cx, cz);
            if (facing.getAxis() == Direction.Axis.Y) {
                // 境目の面（とその裏）は、相手のガラスに覆われていれば描かない
                if (!top && !bottom) out.add(quad);
                continue;
            }
            List<BakedQuad> pieces = List.of(quad);
            if (top) pieces = open(pieces.get(0), true, pieces);
            if (bottom) pieces = open(pieces.get(0), false, pieces);
            out.addAll(pieces);
        }
        return List.copyOf(out);
    }

    /**
     * 縦の面 quad の上端（top）か下端の1画素の帯を切り分け、その帯に1画素内側の絵を貼る（縁を消す）。返すのは、残りの面を先頭にした、
     * rest の残り（quad 以外）と切り分けた帯を合わせた面。面の高さが2画素に満たなければ、そのまま返す。
     */
    private static List<BakedQuad> open(BakedQuad quad, boolean top, List<BakedQuad> rest) {
        int[] v = quad.getVertices();
        float minY = 1, maxY = 0;
        for (int i = 0; i < 4; i++) {
            float y = get(v, i, IQuadTransformer.POSITION + 1);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
        float h = maxY - minY;
        if (h < 2 * PIXEL - 1E-4F) return rest;
        float edgeY = top ? maxY : minY, cut = top ? maxY - PIXEL : minY + PIXEL;
        int[] main = v.clone(), strip = v.clone();
        for (int i = 0; i < 4; i++) {
            if (Math.abs(get(v, i, IQuadTransformer.POSITION + 1) - edgeY) > 1E-4F) continue;
            int j = partner(v, i);
            if (j < 0) return rest;
            for (int k = 0; k < 2; k++) {
                float at = get(v, i, IQuadTransformer.UV0 + k), far = get(v, j, IQuadTransformer.UV0 + k);
                float one = at + (far - at) * PIXEL / h, two = at + (far - at) * 2 * PIXEL / h;
                set(main, i, IQuadTransformer.UV0 + k, one);
                set(strip, i, IQuadTransformer.UV0 + k, one);
                set(strip, j, IQuadTransformer.UV0 + k, two);
            }
            set(main, i, IQuadTransformer.POSITION + 1, cut);
            set(strip, j, IQuadTransformer.POSITION + 1, cut);
        }
        List<BakedQuad> out = new ArrayList<>(rest.size() + 1);
        out.add(copy(quad, main));
        out.addAll(rest.subList(1, rest.size()));
        out.add(copy(quad, strip));
        return out;
    }

    /** 頂点 i と同じ縦の辺の、もう一方の頂点（x と z が同じ）。 */
    private static int partner(int[] v, int i) {
        for (int j = 0; j < 4; j++) {
            if (j != i && Math.abs(get(v, j, IQuadTransformer.POSITION) - get(v, i, IQuadTransformer.POSITION)) < 1E-4F
                    && Math.abs(get(v, j, IQuadTransformer.POSITION + 2) - get(v, i, IQuadTransformer.POSITION + 2)) < 1E-4F) {
                return j;
            }
        }
        return -1;
    }

    private static float get(int[] v, int vertex, int offset) {
        return Float.intBitsToFloat(v[vertex * IQuadTransformer.STRIDE + offset]);
    }

    private static void set(int[] v, int vertex, int offset, float value) {
        v[vertex * IQuadTransformer.STRIDE + offset] = Float.floatToRawIntBits(value);
    }

    private static BakedQuad copy(BakedQuad quad, int[] vertices) {
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
    }

    private List<BakedQuad> build(List<BakedQuad> base, BlockState state, @Nullable Direction side, RandomSource rand, int caps,
                                  @Nullable RenderType renderType) {
        List<BakedQuad> out = new ArrayList<>(base);
        boolean post = state.getValue(WallBlock.UP);
        Direction.Axis cross = GlassJoin.Wall.crossAxis(state);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            WallSide arm = GlassJoin.Wall.side(state, d);
            if (arm == WallSide.NONE) continue;
            String name;
            String leftName = null;
            if (cross != null) {
                String prefix = (d.getAxis() == cross ? "xspan_" : "xbranch_") + height(arm) + "_";
                WallSide right = GlassJoin.Wall.side(state, d.getClockWise());
                WallSide left = GlassJoin.Wall.side(state, d.getCounterClockWise());
                name = prefix + height(right);
                if (left != right) leftName = prefix + height(left);
            } else {
                name = (post ? "arm" : "span") + (arm == WallSide.TALL ? "_tall" : "");
            }
            String cap = (caps >> d.get2DDataValue() & 1) != 0 ? "_cap" : "";
            int turns = turns(d);
            Transformation rotation = BlockModelRotation.by(0, turns * 90).getRotation().blockCenterToCorner();
            // 回した後に side の面になるのは、回す前の面（北向きの模型の中の向き）
            Direction from = side == null ? null : unturn(side, turns);
            List<BakedQuad> armQuads = parts.get(name + cap).getQuads(null, from, rand, ModelData.EMPTY, renderType);
            if (leftName != null) {
                // T字に板ガラスが載ると左右の腕の高さが異なる。中央で分割済みの面を左右別々に選ぶ。
                List<BakedQuad> halves = new ArrayList<>();
                for (var q : armQuads) if (!leftHalf(q)) halves.add(q);
                for (var q : parts.get(leftName + cap).getQuads(null, from, rand, ModelData.EMPTY, renderType)) {
                    if (leftHalf(q)) halves.add(q);
                }
                armQuads = halves;
            }
            for (BakedQuad quad : armQuads) {
                BakedQuad turned = QuadTransformers.applying(rotation).process(quad);
                out.add(new BakedQuad(turned.getVertices(), turned.getTintIndex(), turn(quad.getDirection(), turns), turned.getSprite(),
                        turned.isShade(), turned.hasAmbientOcclusion()));
            }
        }
        return List.copyOf(out);
    }

    /**
     * 半透明の面は中心が遠い順に描かれる。氷の上面が1枚だと奥の腕より後に描かれ、
     * ガラス越しに見えるはずの氷の端が欠ける。塀の直下だけ、氷も塀の格子で分ける。
     */
    private static final class IceFloor extends BakedModelWrapper<BakedModel> {
        private static final ModelProperty<Boolean> UNDER_WALL = new ModelProperty<>();
        // tools/building_variants.py の WALL_GRID の X・Z。柱と腕の側面に区切りをそろえる。
        private static final int[] CUTS = {0, 4, 5, 8, 11, 12, 16};
        private final List<BakedQuad> tiles;

        private IceFloor(BakedModel model, BakedQuad top) {
            super(model);
            int[] src = top.getVertices();
            List<BakedQuad> out = new ArrayList<>();
            for (int x = 0; x + 1 < CUTS.length; x++) {
                for (int z = 0; z + 1 < CUTS.length; z++) {
                    int[] v = src.clone();
                    for (int i = 0; i < 4; i++) {
                        float px = CUTS[i < 2 ? x : x + 1] * PIXEL;
                        float pz = CUTS[i == 0 || i == 3 ? z : z + 1] * PIXEL;
                        set(v, i, IQuadTransformer.POSITION, px);
                        set(v, i, IQuadTransformer.POSITION + 2, pz);
                        // 元の絵の回転とアトラスの縁の補正を保ち、区画の継ぎ目で同じUVを使う。
                        for (int k = IQuadTransformer.UV0; k < IQuadTransformer.UV0 + 2; k++) {
                            set(v, i, k, (float) Mth.lerp2(px, pz, get(src, 0, k), get(src, 3, k), get(src, 1, k), get(src, 2, k)));
                        }
                    }
                    out.add(copy(top, v));
                }
            }
            tiles = List.copyOf(out);
        }

        static BakedModel wrap(BakedModel model, BlockState state) {
            // 独自の動的モデルや、上面が通常の単位正方形でないリソースパックには触れない。
            if (model.getClass() != SimpleBakedModel.class) return model;
            var top = model.getQuads(state, Direction.UP, RandomSource.create(0), ModelData.EMPTY, RenderType.translucent());
            if (top.size() != 1 || top.getFirst().getDirection() != Direction.UP) return model;
            int[] v = top.getFirst().getVertices();
            for (int i = 0; i < 4; i++) {
                if (get(v, i, IQuadTransformer.POSITION) != (i < 2 ? 0 : 1)
                        || get(v, i, IQuadTransformer.POSITION + 1) != 1
                        || get(v, i, IQuadTransformer.POSITION + 2) != (i == 0 || i == 3 ? 0 : 1)) return model;
            }
            return new IceFloor(model, top.getFirst());
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            ModelData inner = super.getModelData(level, pos, state, data);
            if (!(level.getBlockState(pos.above()).getBlock() instanceof GlassJoin.Wall)) return inner;
            return inner.derive().with(UNDER_WALL, true).build();
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data,
                                        @Nullable RenderType renderType) {
            if (side == Direction.UP && data.has(UNDER_WALL) && (renderType == null || renderType == RenderType.translucent())) return tiles;
            return super.getQuads(state, side, rand, data, renderType);
        }
    }

    /** 北向きの腕は x = 8/16 で左右に分かれる（tools/building_variants.py の WALL_GRID）。 */
    private static boolean leftHalf(BakedQuad quad) {
        float centerX = 0;
        for (int i = 0; i < 4; i++) centerX += get(quad.getVertices(), i, IQuadTransformer.POSITION) / 4;
        return centerX < 0.5F;
    }

    private static String height(WallSide side) {
        return side == WallSide.TALL ? "tall" : "low";
    }

    /** 北向きの腕を向き d へ回す、時計回りの 90 度の数（状態の模型の y の回し方と同じ）。 */
    private static int turns(Direction d) {
        return switch (d) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    private static Direction turn(Direction d, int turns) {
        if (d.getAxis() == Direction.Axis.Y) return d;
        for (int i = 0; i < turns; i++) d = d.getClockWise();
        return d;
    }

    private static Direction unturn(Direction d, int turns) {
        if (d.getAxis() == Direction.Axis.Y) return d;
        for (int i = 0; i < turns; i++) d = d.getCounterClockWise();
        return d;
    }
}
