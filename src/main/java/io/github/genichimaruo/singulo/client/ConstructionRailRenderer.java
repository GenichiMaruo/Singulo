package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.construction.ConstructionScaffoldBlock;
import io.github.genichimaruo.singulo.construction.ConstructionScaffoldBlock.Anchor;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** 仮設床の外周。黄黒の帯の両面を実体色で描き、支柱と上下の光の線が空にも映るようにする。 */
public final class ConstructionRailRenderer extends SnapshotBlockRenderer<Anchor> {
    private static final float INSET = ConstructionScaffoldBlock.RAIL_WIDTH / 2;
    private static final float TOP = ConstructionScaffoldBlock.RAIL_HEIGHT;
    private static final float BAND = 0.028F, COLLAR = 0.047F, CAP = 0.051F;
    private static final int STEEL = 0x233148, BLACK = 0x111827, YELLOW = 0xFFCC38;
    private static final int CYAN = 0x39DCFF, CORE = 0xB4FDFF, LIGHT = FxDraw.FULL_BRIGHT;

    public ConstructionRailRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(Anchor be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var level = be.getLevel();
        if (level == null || !(be.getBlockState().getBlock() instanceof ConstructionScaffoldBlock)) return;
        var pos = be.getBlockPos();
        int mask = ConstructionScaffoldBlock.rails(be.getBlockState(), level, pos);
        if (mask == 0) return;
        float time = (level.getGameTime() % 80 + pt) * Mth.TWO_PI / 80;
        int pulse = (int) (140 + 32 * Mth.sin(time - ((pos.getX() + pos.getZ()) & 7) * Mth.PI / 4));
        for (var side : Direction.Plane.HORIZONTAL) {
            if (!ConstructionScaffoldBlock.hasRail(mask, side)) continue;
            var left = joint(level, pos, mask, side, side.getCounterClockWise());
            var right = joint(level, pos, mask, side, side.getClockWise());
            var rail = new Rail(pose.last(), side.getStepX(), side.getStepZ(), left, right);
            rail.hardware(buffers.getBuffer(RenderTypes.entityCutout(FxDraw.WHITE)));
            rail.hologram(FxDraw.lateGlow(buffers), pulse);
        }
    }

    private enum Joint { END, STRAIGHT, CORNER }

    private static Joint joint(Level level, BlockPos pos, int mask, Direction side, Direction along) {
        if (ConstructionScaffoldBlock.hasRail(mask, along)) return Joint.CORNER;
        var next = pos.relative(along);
        if (!level.isLoaded(next)) return Joint.END;
        var state = level.getBlockState(next);
        return state.getBlock() instanceof ConstructionScaffoldBlock
                && ConstructionScaffoldBlock.hasRail(ConstructionScaffoldBlock.rails(state, level, next), side)
                ? Joint.STRAIGHT : Joint.END;
    }

    /** 北辺を基準に、x は帯に沿う方向、z は足場の内向き。継ぎ目を直交軸のまま合わせる。 */
    private record Rail(PoseStack.Pose pose, int dx, int dz, Joint left, Joint right) {
        void hardware(VertexConsumer vc) {
            // 台座の底は足場の上面。黄色い金具との境も、外に出ている縁だけを描く。
            post(vc, INSET, 0, 0.095F, STEEL, 255);
            float foot = 0.05F;
            for (int n = -1; n <= 1; n += 2) {
                flat(vc, 0.095F, 1, -INSET, INSET, n * INSET, -INSET, INSET, n * foot, STEEL, 255);
                flat(vc, 0.095F, 1, n * foot, n * INSET, -foot, n * foot, n * INSET, foot, STEEL, 255);
            }
            post(vc, foot, 0.095F, 0.13F, YELLOW, 255);
            lid(vc, foot, 0.13F, 1, YELLOW);
            post(vc, COLLAR, 0.766F, 0.955F, STEEL, 255);
            lid(vc, COLLAR, 0.766F, -1, STEEL);
            lid(vc, COLLAR, 0.955F, 1, STEEL);
            post(vc, CAP, TOP - 0.11F, TOP - 0.035F, STEEL, 255);
            lid(vc, CAP, TOP - 0.11F, -1, STEEL);
            lid(vc, CAP, TOP - 0.035F, 1, STEEL);
            beam(vc, BAND, 0.79F, 0.935F, COLLAR, COLLAR, BLACK, 255);
        }

        void hologram(VertexConsumer vc, int pulse) {
            // 縦の光柱を上下の金具で切り、接触面には半透明の蓋を張らない。
            post(vc, 0.024F, 0.13F, 0.766F, CORE, pulse);
            post(vc, 0.044F, 0.13F, 0.766F, CYAN, 44);
            post(vc, 0.024F, 0.955F, TOP - 0.11F, CORE, pulse);
            post(vc, 0.044F, 0.955F, TOP - 0.11F, CYAN, 44);
            beam(vc, 0.012F, 0.405F, 0.432F, 0.044F, 0.044F, CYAN, 143);
            beam(vc, 0.018F, TOP - 0.035F, TOP, 0, CAP, CORE, 211);
            beam(vc, 0.046F, TOP - 0.065F, TOP + 0.024F, CAP, CAP, CYAN, 42);
            for (int n = -1; n <= 1; n += 2) {
                face(vc, n * 0.046F, TOP - 0.035F, TOP + 0.024F, -CAP, CAP, -CAP, CAP, CYAN, 42);
            }
            flat(vc, TOP + 0.024F, 1, -CAP, CAP, -0.046F, -CAP, CAP, 0.046F, CYAN, 42);
        }

        // 曲がり角は各面を45度で突き合わせる。太さの違う芯・光彩・帯がそれぞれ過不足なくつながる。
        private float edge(int sign, float z) {
            return sign * ((sign < 0 ? left : right) == Joint.CORNER ? 0.5F - INSET - z : 0.5F);
        }

        private void beam(VertexConsumer vc, float w, float bottom, float top, float gap, float bottomGap, int rgb, int alpha) {
            for (int s = -1; s <= 1; s += 2) {
                float outer = edge(s, -w), inner = edge(s, w);
                flat(vc, bottom, -1, s * bottomGap, outer, -w, s * bottomGap, inner, w, rgb, alpha);
                flat(vc, top, 1, s * gap, outer, -w, s * gap, inner, w, rgb, alpha);
                if ((s < 0 ? left : right) == Joint.END) end(vc, outer, bottom, top, w, rgb, alpha);
                for (int n = -1; n <= 1; n += 2) {
                    float z = n * w, end = edge(s, z);
                    if (rgb == BLACK) stripes(vc, z, end);
                    else face(vc, z, bottom, top, s * gap, end, s * gap, end, rgb, alpha);
                }
            }
        }

        /** 黒地と斜線は同じ深さの隣り合う多角形。中央の金具に斜線が当たる高さでも分割する。 */
        private void stripes(VertexConsumer vc, float z, float end) {
            float min = end < 0 ? end : COLLAR, max = end < 0 ? -COLLAR : end;
            face(vc, z, 0.79F, 0.794F, min, max, min, max, BLACK, 255);
            face(vc, z, 0.931F, 0.935F, min, max, min, max, BLACK, 255);
            float w = Math.abs(end) * 0.5F, shift = 0.41F * w, width = 0.53F * w;
            for (int i = 0; i < 2; i++) {
                float x = Math.min(end, 0) + i * w;
                float l = Math.max(min, x), r = Math.min(max, x + w);
                float cut = Mth.clamp((end < 0 ? r - x - width : l - x) / shift, 0, 1);
                float a = l, b = Math.min(r, x + width), bottom = 0.794F;
                for (int j = 0; j < 2; j++) {
                    float t = j == 0 ? cut : 1;
                    float top = Mth.lerp(t, 0.794F, 0.931F);
                    if (bottom >= top) continue;
                    float c = Math.max(l, x + shift * t), d = Math.min(r, x + shift * t + width);
                    if (c > l) face(vc, z, bottom, top, l, a, l, c, BLACK, 255);
                    face(vc, z, bottom, top, a, b, c, d, YELLOW, 255);
                    if (b < r) face(vc, z, bottom, top, b, r, d, r, BLACK, 255);
                    bottom = top;
                    a = c;
                    b = d;
                }
            }
        }

        private void post(VertexConsumer vc, float w, float bottom, float top, int rgb, int alpha) {
            for (int s = -1; s <= 1; s += 2) {
                face(vc, s * w, bottom, top, -w, w, -w, w, rgb, alpha);
                end(vc, s * w, bottom, top, w, rgb, alpha);
            }
        }

        private void lid(VertexConsumer vc, float w, float y, int n, int rgb) {
            flat(vc, y, n, -w, w, -w, -w, w, w, rgb, 255);
        }

        private void flat(VertexConsumer vc, float y, int n, float a, float b, float z0,
                          float c, float d, float z1, int rgb, int alpha) {
            point(vc, a, y, z0, rgb, alpha, 0, n, 0);
            point(vc, b, y, z0, rgb, alpha, 0, n, 0);
            point(vc, d, y, z1, rgb, alpha, 0, n, 0);
            point(vc, c, y, z1, rgb, alpha, 0, n, 0);
        }

        private void face(VertexConsumer vc, float z, float bottom, float top,
                          float a, float b, float c, float d, int rgb, int alpha) {
            int n = z < 0 ? -1 : 1;
            point(vc, a, bottom, z, rgb, alpha, 0, 0, n);
            point(vc, b, bottom, z, rgb, alpha, 0, 0, n);
            point(vc, d, top, z, rgb, alpha, 0, 0, n);
            point(vc, c, top, z, rgb, alpha, 0, 0, n);
        }

        private void end(VertexConsumer vc, float x, float bottom, float top, float w, int rgb, int alpha) {
            int n = x < 0 ? -1 : 1;
            point(vc, x, bottom, -w, rgb, alpha, n, 0, 0);
            point(vc, x, bottom, w, rgb, alpha, n, 0, 0);
            point(vc, x, top, w, rgb, alpha, n, 0, 0);
            point(vc, x, top, -w, rgb, alpha, n, 0, 0);
        }

        private void point(VertexConsumer vc, float x, float y, float z, int rgb, int alpha, int nx, int ny, int nz) {
            float out = 0.5F - INSET - z;
            FxDraw.vertex(vc, pose, 0.5F + dx * out - dz * x, 1 + y, 0.5F + dz * out + dx * x,
                    rgb, alpha, LIGHT, -dz * nx - dx * nz, ny, dx * nx - dz * nz);
        }
    }

    @Override
    public AABB getRenderBoundingBox(Anchor be) {
        return new AABB(be.getBlockPos()).expandTowards(0, TOP + 0.025, 0);
    }
}
