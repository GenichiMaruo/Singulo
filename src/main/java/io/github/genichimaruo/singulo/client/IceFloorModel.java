package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.block.GlassJoin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * 半透明の面は中心が遠い順に描かれる。氷の上面が1枚だと奥の腕より後に描かれ、
 * ガラス越しに見えるはずの氷の端が欠ける。塀の直下だけ、氷も塀の格子で分ける。
 */
final class IceFloorModel implements BlockStateModel {
    // tools/building_variants.py の WALL_GRID の X・Z。柱と腕の側面に区切りをそろえる。
    private static final int[] CUTS = {0, 4, 5, 8, 11, 12, 16};
    private final BlockStateModel original;
    private final BlockStateModelPart part;

    private IceFloorModel(BlockStateModel original, BlockStateModelPart part, List<BakedQuad> tiles) {
        this.original = original;
        this.part = new BlockStateModelPart() {
            @Override public List<BakedQuad> getQuads(@Nullable Direction side) { return side == Direction.UP ? tiles : part.getQuads(side); }
            @Override public boolean useAmbientOcclusion() { return part.useAmbientOcclusion(); }
            @Override public Material.Baked particleMaterial() { return part.particleMaterial(); }
            @Override public int materialFlags() { return part.materialFlags(); }
        };
    }

    static BlockStateModel wrap(BlockStateModel model) {
        // 独自の動的モデルや、上面が通常の単位正方形でないリソースパックには触れない。
        if (model.getClass() != net.minecraft.client.renderer.block.dispatch.SingleVariant.class) return model;
        List<BlockStateModelPart> parts = new ArrayList<>(1);
        model.collectParts(RandomSource.create(0), parts);
        if (parts.size() != 1) return model;
        var top = parts.getFirst().getQuads(Direction.UP);
        if (top.size() != 1 || top.getFirst().direction() != Direction.UP) return model;
        BakedQuad quad = top.getFirst();
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            var p = quad.position(i);
            if (p.x() != (i < 2 ? 0 : 1) || p.y() != 1 || p.z() != (i == 0 || i == 3 ? 0 : 1)) return model;
        }
        return new IceFloorModel(model, parts.getFirst(), tiles(quad));
    }

    private static List<BakedQuad> tiles(BakedQuad top) {
        List<BakedQuad> out = new ArrayList<>();
        for (int x = 0; x + 1 < CUTS.length; x++) {
            for (int z = 0; z + 1 < CUTS.length; z++) {
                float x0 = CUTS[x] / 16F, x1 = CUTS[x + 1] / 16F, z0 = CUTS[z] / 16F, z1 = CUTS[z + 1] / 16F;
                out.add(new BakedQuad(new Vector3f(x0, 1, z0), new Vector3f(x0, 1, z1), new Vector3f(x1, 1, z1), new Vector3f(x1, 1, z0),
                        uv(top, x0, z0), uv(top, x0, z1), uv(top, x1, z1), uv(top, x1, z0),
                        top.direction(), top.materialInfo(), top.bakedNormals(), top.bakedColors()));
            }
        }
        return List.copyOf(out);
    }

    /** 元の絵の回転とアトラスの縁の補正を保ち、区画の継ぎ目で同じUVを使う。 */
    private static long uv(BakedQuad top, float x, float z) {
        return UVPair.pack(
                (float) Mth.lerp2(x, z, UVPair.unpackU(top.packedUV0()), UVPair.unpackU(top.packedUV3()),
                        UVPair.unpackU(top.packedUV1()), UVPair.unpackU(top.packedUV2())),
                (float) Mth.lerp2(x, z, UVPair.unpackV(top.packedUV0()), UVPair.unpackV(top.packedUV3()),
                        UVPair.unpackV(top.packedUV1()), UVPair.unpackV(top.packedUV2())));
    }

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
        if (level.getBlockState(pos.above()).getBlock() instanceof GlassJoin.Wall) parts.add(part);
        else original.collectParts(level, pos, state, random, parts);
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> parts) { original.collectParts(random, parts); }
    @Override public Material.Baked particleMaterial() { return original.particleMaterial(); }
    @Override public int materialFlags() { return original.materialFlags(); }
}
