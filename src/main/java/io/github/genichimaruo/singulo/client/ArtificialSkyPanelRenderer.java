package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock.Sky;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlockEntity;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlockEntity;
import java.util.EnumMap;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 全ての面でカメラからの視線をワールド座標で引き、共通の全天図を映す。 */
public final class ArtificialSkyPanelRenderer extends SnapshotBlockRenderer<ArtificialSkyPanelBlockEntity> {
    static final float OFFSET = 0.5F + 1F / 512;
    private static final SkyPanelView VIEW = new SkyPanelView();
    private final EnumMap<Sky, Identifier> textures = new EnumMap<>(Sky.class);

    // 下地の絵の縁を1ドットだけ残せるように、どの細かさでも1と15で分ける。
    private static final int[] NEAR = {0, 1, 3, 5, 7, 9, 11, 13, 15, 16};
    private static final int[] MID = {0, 1, 4, 8, 12, 15, 16};
    private static final int[] FAR = {0, 1, 8, 15, 16};
    private static final int[] DISTANT = {0, 1, 15, 16};
    /** 遠くでは、枠を残さない側の 1 と 15 の分割も省く。添字は 1 = 先頭側、2 = 末尾側を省いたもの。 */
    private static final int[][] FAR_MERGED = {FAR, {0, 8, 15, 16}, {0, 1, 8, 16}, {0, 8, 16}};
    private static final int[][] DISTANT_MERGED = {DISTANT, {0, 15, 16}, {0, 1, 16}, {0, 16}};

    private enum Edge {
        FRAME, FLAT, CORNER;

        // 各面はブロックから少し浮く。入り隅は相手の投影面の位置までに揃える。
        float extent() {
            return this == CORNER ? 1 - OFFSET : 0.5F;
        }
    }

    /** もとの下向きモデルの東・南を面内の2軸に取る。u × v が必ず外向きになる。 */
    private record Surface(Direction normal, Direction u, Direction v) {
        static Surface of(Direction normal) {
            return switch (normal) {
                case DOWN -> new Surface(normal, Direction.EAST, Direction.SOUTH);
                case UP -> new Surface(normal, Direction.EAST, Direction.NORTH);
                default -> new Surface(normal, normal.getClockWise(), Direction.DOWN);
            };
        }

        /** 左・右・上・下の辺を2ビットずつ、続けて左上・右上・左下・右下の欠けを1ビットずつ。 */
        static int shape(RayleighPanelBlockEntity be) {
            Level level = be.getLevel();
            BlockPos pos = be.getBlockPos();
            BlockState state = be.getBlockState();
            Surface face = SURFACES[state.getValue(ArtificialSkyPanelBlock.FACING).ordinal()];
            Edge left = face.edge(level, pos, state, face.u.getOpposite()), right = face.edge(level, pos, state, face.u);
            Edge top = face.edge(level, pos, state, face.v.getOpposite()), bottom = face.edge(level, pos, state, face.v);
            return left.ordinal() | right.ordinal() << 2 | top.ordinal() << 4 | bottom.ordinal() << 6
                    | (face.cut(level, pos, state, left, -1, top, -1) ? 1 << 8 : 0)
                    | (face.cut(level, pos, state, right, 1, top, -1) ? 1 << 9 : 0)
                    | (face.cut(level, pos, state, left, -1, bottom, 1) ? 1 << 10 : 0)
                    | (face.cut(level, pos, state, right, 1, bottom, 1) ? 1 << 11 : 0);
        }

        /** 平らに並ぶ2辺の間で、斜めの1枚だけが欠けている。 */
        private boolean cut(BlockGetter level, BlockPos pos, BlockState state, Edge a, int du, Edge b, int dv) {
            return a == Edge.FLAT && b == Edge.FLAT && level.getBlockState(pos.relative(u, du).relative(v, dv)) != state;
        }

        Edge edge(BlockGetter level, BlockPos pos, BlockState state, Direction side) {
            BlockPos corner = ArtificialSkyPanelBlock.cornerNeighbor(level, pos, normal, side);
            if (corner != null) {
                BlockState turned = state.setValue(ArtificialSkyPanelBlock.FACING, side.getOpposite());
                return level.getBlockState(corner) == turned ? Edge.CORNER : Edge.FRAME;
            }
            return level.getBlockState(pos.relative(side)) == state ? Edge.FLAT : Edge.FRAME;
        }
    }

    private static final Edge[] EDGES = Edge.values();
    private static final ToIntFunction<RayleighPanelBlockEntity> SHAPE = Surface::shape;

    static void resetView() { VIEW.reset(); }

    private static final Surface[] SURFACES = java.util.Arrays.stream(Direction.values()).map(Surface::of).toArray(Surface[]::new);

    private static double along(Vec3 vector, Direction axis) {
        return vector.x * axis.getStepX() + vector.y * axis.getStepY() + vector.z * axis.getStepZ();
    }

    public ArtificialSkyPanelRenderer(BlockEntityRendererProvider.Context context) {
        var manager = Minecraft.getInstance().getTextureManager();
        for (Sky sky : Sky.values()) textures.put(sky, ArtificialSkyTexture.register(manager, sky));
    }

    @Override
    public AABB getRenderBoundingBox(ArtificialSkyPanelBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(1);
    }

    /** 辺に沿う距離だけで分割数を決めると、直交する2面でも共有する頂点が一致する。 */
    private static int[] axis(double center) {
        double distance = Math.abs(center);
        return distance < 2 ? NEAR : distance < 4 ? MID : distance < 8 ? FAR : DISTANT;
    }

    private static int[] merge(int[] axis, boolean first, boolean last) {
        int index = (first ? 1 : 0) | (last ? 2 : 0);
        return axis == DISTANT ? DISTANT_MERGED[index] : axis == FAR ? FAR_MERGED[index] : axis;
    }

    private static float coordinate(int pixel, Edge start, Edge end) {
        return pixel == 0 ? -start.extent() : pixel == 16 ? end.extent() : pixel / 16F - 0.5F;
    }

    @Override
    public void render(ArtificialSkyPanelBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        BlockState state = be.getBlockState();
        if (level == null || !(state.getBlock() instanceof ArtificialSkyPanelBlock) || !state.getValue(ArtificialSkyPanelBlock.LIT)) return;
        BlockPos pos = be.getBlockPos();
        Surface face = SURFACES[state.getValue(ArtificialSkyPanelBlock.FACING).ordinal()];
        Vec3 eye = VIEW.eye().subtract(pos.getCenter());
        if (along(eye, face.normal) <= OFFSET) return;

        CameraDisplays screen = CameraDisplays.find(be);
        if (screen == null) return;
        Identifier image = screen.image(level);
        if (image == null) image = textures.get(state.getValue(ArtificialSkyPanelBlock.SKY));
        VertexConsumer vc = buffers.getBuffer(RenderTypes.entitySolid(image));
        draw(be.shape(SHAPE), face, eye, vc, pose.last());
    }

    private static void draw(int shape, Surface face, Vec3 eye, VertexConsumer vc, PoseStack.Pose last) {
        int[] us = axis(along(eye, face.u)), vs = axis(along(eye, face.v));
        Edge left = EDGES[shape & 3], right = EDGES[shape >> 2 & 3], top = EDGES[shape >> 4 & 3], bottom = EDGES[shape >> 6 & 3];
        boolean topLeft = (shape & 1 << 8) != 0, topRight = (shape & 1 << 9) != 0;
        boolean bottomLeft = (shape & 1 << 10) != 0, bottomRight = (shape & 1 << 11) != 0;
        // 入り隅と、枠の1ドットが残る角では、隣と頂点をそろえるため省かない。
        boolean flatU = top != Edge.CORNER && bottom != Edge.CORNER, flatV = left != Edge.CORNER && right != Edge.CORNER;
        us = merge(us, flatU && left == Edge.FLAT && !topLeft && !bottomLeft, flatU && right == Edge.FLAT && !topRight && !bottomRight);
        vs = merge(vs, flatV && top == Edge.FLAT && !topLeft && !topRight, flatV && bottom == Edge.FLAT && !bottomLeft && !bottomRight);
        int u0 = left == Edge.FRAME ? 1 : 0, u1 = us.length - (right == Edge.FRAME ? 2 : 1);
        int v0 = top == Edge.FRAME ? 1 : 0, v1 = vs.length - (bottom == Edge.FRAME ? 2 : 1);
        VIEW.begin(face.normal, face.u, face.v, eye);
        for (int u = u0; u < u1; u++) {
            float a0 = coordinate(us[u], left, right), a1 = coordinate(us[u + 1], left, right);
            int from = v0, to = v1;
            // 同一平面のL字だけ、斜めに欠けている1ドットに枠を残す。
            if (u == 0 && topLeft || u == us.length - 2 && topRight) from++;
            if (u == 0 && bottomLeft || u == us.length - 2 && bottomRight) to--;
            for (int v = from; v < to; v++) {
                float b0 = coordinate(vs[v], top, bottom), b1 = coordinate(vs[v + 1], top, bottom);
                VIEW.quad(vc, last, a0, a1, b0, b1);
            }
        }
    }
}
