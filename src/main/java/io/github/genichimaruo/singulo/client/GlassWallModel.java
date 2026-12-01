package io.github.genichimaruo.singulo.client;

import com.mojang.math.OctahedralGroup;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.block.GlassJoin;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;

/**
 * ガラスの塀の腕（0.24.0。{@link GlassJoin.Wall}）。状態の模型（tools/building_variants.py の glass_wall_models）は柱だけで、
 * 腕はここで、向きごとに北向きの単独の模型を回して足す。腕の先がほかの種類の塀・ブロックなら、端に枠を描く模型（_cap）を選ぶ。
 * 端の枠を状態に持たせると、塀1種類の状態が 16 倍（5,184）になるので、描くときに隣を見て決める。
 * 柱のない十字は、南北の腕をまっすぐ通し（_xspan）、東西の腕を南北の腕の脇で止める（_xbranch）。まっすぐな腕を2本重ねると、
 * 真ん中で面が重なってちらつくため。
 */
final class GlassWallModel extends GlassModelBase {
    private record ArmKey(Block wall, String name, Direction facing) {}
    private static final List<String> PARTS = parts();
    private static final Map<ArmKey, StandaloneModelKey<QuadCollection>> KEYS = new ConcurrentHashMap<>();

    private final Map<Integer, ArmParts> geometry = new ConcurrentHashMap<>();

    private GlassWallModel(BlockStateModel original) {
        super(original);
    }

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

    private static List<Block> walls() {
        List<Block> out = new ArrayList<>();
        for (var variant : SinguloBlocks.VARIANTS.values()) {
            if (variant.get() instanceof GlassJoin.Wall) out.add(variant.get());
        }
        return out;
    }

    private static String modelPath(Block wall, String part) {
        return "block/" + BuiltInRegistries.BLOCK.getKey(wall).getPath() + "_" + part;
    }

    private static StandaloneModelKey<QuadCollection> armKey(Block wall, String part, Direction facing) {
        return KEYS.computeIfAbsent(new ArmKey(wall, part, facing),
                key -> new StandaloneModelKey<>(() -> Singulo.id(modelPath(key.wall(), key.name()) + "_" + key.facing().getName()).toString()));
    }

    static void registerModels(ModelEvent.RegisterStandalone event) {
        for (Block wall : walls()) {
            for (String part : PARTS) {
                for (String name : List.of(part, part + "_cap")) {
                    for (Direction facing : Direction.Plane.HORIZONTAL) {
                        event.register(armKey(wall, name, facing), new SimpleUnbakedStandaloneModel<>(
                                Singulo.id(modelPath(wall, name)), (model, baker, debugName) ->
                                        model.bakeTopGeometry(model.getTopTextureSlots(), baker, rotation(facing))));
                    }
                }
            }
        }
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        var models = event.getBakingResult().blockStateModels();
        for (Block wall : walls()) {
            for (BlockState state : wall.getStateDefinition().getPossibleStates()) {
                models.computeIfPresent(state, (key, original) -> new GlassWallModel(original));
            }
        }
    }

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
                             List<BlockStateModelPart> parts) {
        original.collectParts(level, pos, state, random, parts);
        if (!(state.getBlock() instanceof GlassJoin.Wall wall)) return;
        int caps = wall.caps(state, level, pos);
        ArmParts arms = geometry.computeIfAbsent(caps, ignored -> build(state, caps));
        if (!arms.isEmpty()) parts.add(part(arms::forFace));
    }

    private static ArmParts build(BlockState state, int caps) {
        List<QuadCollection> arms = new ArrayList<>(4);
        ModelManager manager = Minecraft.getInstance().getModelManager();
        boolean post = state.getValue(WallBlock.UP);
        boolean cross = !post;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            cross &= GlassJoin.Wall.side(state, direction) != WallSide.NONE;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            WallSide arm = GlassJoin.Wall.side(state, direction);
            if (arm == WallSide.NONE) continue;
            String name;
            if (cross) {
                boolean through = direction.getAxis() == Direction.Axis.Z;
                WallSide other = GlassJoin.Wall.side(state, direction.getClockWise());
                name = (through ? "xspan_" : "xbranch_") + height(arm) + "_" + height(other);
            } else {
                name = (post ? "arm" : "span") + (arm == WallSide.TALL ? "_tall" : "");
            }
            if ((caps >> direction.get2DDataValue() & 1) != 0) name += "_cap";
            QuadCollection quads = manager.getStandaloneModel(armKey(state.getBlock(), name, direction));
            if (quads != null) arms.add(quads);
        }
        Map<Direction, List<BakedQuad>> faces = new EnumMap<>(Direction.class);
        for (Direction direction : Direction.values()) {
            faces.put(direction, arms.stream().flatMap(quads -> quads.getQuads(direction).stream()).toList());
        }
        var unculled = arms.stream().flatMap(quads -> quads.getQuads(null).stream()).toList();
        return new ArmParts(faces, unculled);
    }

    private record ArmParts(Map<Direction, List<BakedQuad>> faces, List<BakedQuad> unculled) {
        List<BakedQuad> forFace(Direction side) { return side == null ? unculled : faces.get(side); }
        boolean isEmpty() { return unculled.isEmpty() && faces.values().stream().allMatch(List::isEmpty); }
    }

    private static String height(WallSide side) {
        return side == WallSide.TALL ? "tall" : "low";
    }

    private static BlockModelRotation rotation(Direction direction) {
        return switch (direction) {
            case EAST -> BlockModelRotation.get(OctahedralGroup.BLOCK_ROT_Y_90);
            case SOUTH -> BlockModelRotation.get(OctahedralGroup.BLOCK_ROT_Y_180);
            case WEST -> BlockModelRotation.get(OctahedralGroup.BLOCK_ROT_Y_270);
            default -> BlockModelRotation.IDENTITY;
        };
    }
}
