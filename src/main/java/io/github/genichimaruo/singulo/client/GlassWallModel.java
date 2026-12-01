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
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/**
 * ガラスの塀の腕（0.24.0。{@link GlassJoin.Wall}）。状態の模型（tools/building_variants.py の glass_wall_models）は柱だけで、
 * 腕はここで、向きごとに北向きの単独の模型を回して足す。腕の先がほかの種類の塀・ブロックなら、端に枠を描く模型（_cap）を選ぶ。
 * 端の枠を状態に持たせると、塀1種類の状態が 16 倍（5,184）になるので、描くときに隣を見て決める。
 * 柱のない十字は、南北の腕をまっすぐ通し（_xspan）、東西の腕を南北の腕の脇で止める（_xbranch）。まっすぐな腕を2本重ねると、
 * 真ん中で面が重なってちらつくため。
 */
final class GlassWallModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Integer> CAPS = new ModelProperty<>();
    /** 腕の模型の名前（柱があるときの腕・柱のないまっすぐな腕 × 低い・高い、十字の通る腕・止まる腕 × 自分と交わる腕の高さ）。 */
    private static final List<String> PARTS = parts();
    private static final ChunkRenderTypeSet TRANSLUCENT = ChunkRenderTypeSet.of(RenderType.translucent());

    /** 腕の模型（名前。端の枠を描くものは _cap 付き）。 */
    private final Map<String, BakedModel> parts;
    private final Map<Long, List<BakedQuad>> quads = new ConcurrentHashMap<>();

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
        int caps = state.getBlock() instanceof GlassJoin.Wall wall ? wall.caps(state, level, pos) : 0;
        return caps == 0 ? inner : inner.derive().with(CAPS, caps).build();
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
        long key = ((long) Block.getId(state) << 16) | ((side == null ? 6L : side.ordinal()) << 8) | ((long) caps << 1) | (renderType == null ? 1 : 0);
        return quads.computeIfAbsent(key, k -> build(base, state, side, rand, caps, renderType));
    }

    private List<BakedQuad> build(List<BakedQuad> base, BlockState state, @Nullable Direction side, RandomSource rand, int caps,
                                  @Nullable RenderType renderType) {
        List<BakedQuad> out = new ArrayList<>(base);
        boolean post = state.getValue(WallBlock.UP);
        boolean cross = !post;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            cross &= GlassJoin.Wall.side(state, d) != WallSide.NONE;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            WallSide arm = GlassJoin.Wall.side(state, d);
            if (arm == WallSide.NONE) continue;
            String name;
            if (cross) {
                // 十字: 南北は通し、東西は南北の腕の脇で止める（名前の高さは、自分・交わる腕）
                boolean through = d.getAxis() == Direction.Axis.Z;
                WallSide other = GlassJoin.Wall.side(state, d.getClockWise());
                name = (through ? "xspan_" : "xbranch_") + height(arm) + "_" + height(other);
            } else {
                name = (post ? "arm" : "span") + (arm == WallSide.TALL ? "_tall" : "");
            }
            BakedModel model = parts.get(name + ((caps >> d.get2DDataValue() & 1) != 0 ? "_cap" : ""));
            int turns = turns(d);
            Transformation rotation = BlockModelRotation.by(0, turns * 90).getRotation().blockCenterToCorner();
            // 回した後に side の面になるのは、回す前の面（北向きの模型の中の向き）
            Direction from = side == null ? null : unturn(side, turns);
            for (BakedQuad quad : model.getQuads(null, from, rand, ModelData.EMPTY, renderType)) {
                BakedQuad turned = QuadTransformers.applying(rotation).process(quad);
                out.add(new BakedQuad(turned.getVertices(), turned.getTintIndex(), turn(quad.getDirection(), turns), turned.getSprite(),
                        turned.isShade(), turned.hasAmbientOcclusion()));
            }
        }
        return List.copyOf(out);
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
