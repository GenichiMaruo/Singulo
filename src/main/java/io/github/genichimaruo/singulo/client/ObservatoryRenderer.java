package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.astro.DishPartBlock;
import io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * 組み上がった天文観測所（0.26.0）を、ひと続きの電波望遠鏡として描く。形ができると部品のブロックは見えなくなる
 * （{@link DishPartBlock#FORMED}）ので、ここでコアの上に、架台・回転台・皿の中心の軸受け・皿（放物面の反射鏡）・裏の骨組み・支柱・
 * 受信機と、それを支える4本の脚を描く。皿は白いパネルを少しずつすき間をあけて並べ、すき間から裏の暗い面が見えて継ぎ目になる。
 * <p>
 * 部品どうしは重ねない。同じ面に2枚の面を置いたり、面どうしが突き抜けたりすると、遠くでちらつく。
 * <ul>
 * <li>どの面も1回だけ、外向きの法線で描く（{@link #bar}。表と裏の2枚を重ねる描き方は、裏を落とさない描き方では2枚が争う）</li>
 * <li>積み重ねる部品は、細い方の端を太い方の中へ入れて、端の面を同じ高さにそろえない。台はコアの上面より少し下から始める</li>
 * <li>皿の面は中心の軸受けの外から始め、支柱は軸受けの中から立てる。裏の肋は裏の面の下に、曲面に沿って離して通す</li>
 * <li>脚は縁の上の受け金から立ち、皿の上を離れて受信機の中へ入る</li>
 * </ul>
 * 皿の面（曲面）のほかは、どの部品にも絵を貼る。1ブロックに絵1枚（16 ドット）を当て、長さのぶんだけくり返す（{@link #bar}・
 * {@link #cylinder}・縁の輪）。棒の太さはドット単位（偶数のドット）にして、面の幅が絵のドットの境目にそろうようにする。絵は
 * {@code tools/astro_models.py} の {@code SCOPE_TEXTURES}（textures/entity/telescope/）。
 * <p>
 * 観測中・合わせているあいだ（コアの {@code lit}）は、受信機の口が光り、空から降りる電波の輪と、皿の上を縁から中心へ集まる
 * 光の輪を、{@link GlowDepth#of} で淡く描く。形ができているかは、コアの上の架台の見た目（組み上がり）で決める（手元へ送る値を足さない）。
 */
public class ObservatoryRenderer extends SnapshotBlockRenderer<ObservatoryBlockEntity> {
    /** 皿の底と縁の高さ（コアの下の面から）と、縁の半径。皿は y = VERTEX + K r²。 */
    static final float VERTEX = 2.45F, RIM_Y = 3.95F, RIM_R = 2.42F, K = (RIM_Y - VERTEX) / (RIM_R * RIM_R);
    /** 表のパネルと裏の面の間（縦）。 */
    private static final float THICK = 0.06F;
    /** 中心の軸受けの半径と、皿の面が始まる半径。 */
    private static final float HUB_R = 0.26F, DISH_IN = 0.28F;
    /** 縁の輪: 外の半径、上の面の高さ（縁の表から）、厚み。 */
    private static final float RIM_OUT = RIM_R + 0.08F, RIM_LIFT = 0.02F, RIM_H = 0.11F;
    private static final int RINGS = 6, SEGMENTS = 32;
    /** 受信機（電波受信機の段のまん中）。幅は 6 ドット。 */
    private static final float RX_BOTTOM = 4.35F, RX_TOP = 4.95F, RX_HALF = 3F / 16;
    /** 1ドット（ブロック単位）。 */
    private static final float PX = 1F / 16;
    private static final Identifier T_COLUMN = tex("column"), T_MAST = tex("mast"), T_DARK = tex("dark"), T_TURNTABLE = tex("turntable"),
            T_RECEIVER = tex("receiver"), T_LEG = tex("leg"), T_RIM = tex("rim");

    private static final int PANEL = 0xEEF1F5, PANEL_ALT = 0xE2E7EE, BACK = 0x4A5262,
            HOLO = 0x96E1FF, CORE = 0xE6F8FF;

    public ObservatoryRenderer(BlockEntityRendererProvider.Context context) {}

    private static Identifier tex(String name) {
        return Singulo.id("textures/entity/telescope/" + name + ".png");
    }

    /**
     * 絵1枚ぶんの、動かない部品の頂点。形は定数だけで決まるので、初めて描くときに1度だけ作り、あとは位置と明るさを付けて書くだけにする。
     * data は頂点ごとに x・y・z・u・v、face は面（4頂点）ごとに法線の x・y・z、color は面ごとの色。
     */
    private record Part(RenderType type, float[] data, float[] face, int[] color) {
        void draw(PoseStack.Pose pose, VertexConsumer vc, int light) {
            Vector3f at = new Vector3f(), n = new Vector3f();
            for (int f = 0, i = 0; f < color.length; f++) {
                pose.transformNormal(face[f * 3], face[f * 3 + 1], face[f * 3 + 2], n);
                for (int k = 0; k < 4; k++, i += 5) {
                    pose.pose().transformPosition(data[i], data[i + 1], data[i + 2], at);
                    vc.addVertex(at.x, at.y, at.z, color[f], data[i + 3], data[i + 4], OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
                }
            }
        }
    }

    /** {@link Part} を作るときの受け口。面の法線と色は、4頂点とも同じ。 */
    private static final class Recorder implements VertexConsumer {
        private final FloatArrayList data = new FloatArrayList(), face = new FloatArrayList();
        private final IntArrayList color = new IntArrayList();
        private int vertex = -1;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertex++;
            data.add(x);
            data.add(y);
            data.add(z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            if (vertex % 4 == 0) color.add(alpha << 24 | red << 16 | green << 8 | blue);
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            return setColor(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24);
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            data.add(u);
            data.add(v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            if (vertex % 4 == 0) {
                face.add(x);
                face.add(y);
                face.add(z);
            }
            return this;
        }
    }

    private static @Nullable List<Part> parts;

    private static void part(Identifier texture, Consumer<VertexConsumer> shape) {
        Recorder out = new Recorder();
        shape.accept(out);
        parts.add(new Part(RenderTypes.entityCutout(texture), out.data.toFloatArray(), out.face.toFloatArray(), out.color.toIntArray()));
    }

    static float dishY(float r) {
        return VERTEX + K * r * r;
    }

    @Override
    public void render(ObservatoryBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockPos pos = be.getBlockPos();
        if (!DishPartBlock.formed(level.getBlockState(pos.above()))) return;
        BlockState core = be.getBlockState();
        boolean on = core.hasProperty(AbstractMachineBlock.LIT) && core.getValue(AbstractMachineBlock.LIT);
        int lit = LevelRenderer.getLightCoords(level, pos.above(3));
        double time = AnimationTime.at(level.getGameTime(), pt);

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        PoseStack.Pose last = pose.last();

        if (parts == null) build();
        for (Part part : parts) part.draw(last, buffers.getBuffer(part.type), lit);

        if (on) glow(pose, buffers, time);
        pose.popPose();
    }

    /** 動かない部品を、絵ごとに作る。 */
    private static void build() {
        parts = new ArrayList<>();
        PoseStack.Pose last = new PoseStack().last();
        int lit = 0;                                            // 明るさは描くときに付ける
        // 暗い鋼: 台（コアの上面より少し下から）、受信機のふた、裏の肋、脚の受け金
        float rimTop = dishY(RIM_R) + RIM_LIFT, footR = (RIM_R + RIM_OUT) / 2;
        part(T_DARK, vc -> {
            bar(last, vc, new Vec3(0, 0.97, 0), new Vec3(0, 1.12, 0), 14 * PX, lit);
            bar(last, vc, new Vec3(0, RX_TOP - 0.03, 0), new Vec3(0, RX_TOP + 0.06, 0), 8 * PX, lit);
            // 裏の骨組み: 軸受けから皿の裏へ広がる8本の肋（裏の面に沿って、下へ離して）
            for (int i = 0; i < 8; i++) {
                float a = Mth.TWO_PI * i / 8 + Mth.PI / 8;
                Vec3 prev = null;
                for (int k = 0; k <= 6; k++) {
                    float r = 0.2F + (RIM_R - 0.25F) * k / 6;
                    Vec3 p = new Vec3(Mth.cos(a) * r, dishY(r) - THICK - 0.13, Mth.sin(a) * r);
                    if (prev != null) bar(last, vc, prev, p, 2 * PX, lit);
                    prev = p;
                }
            }
            for (int k = 0; k < 4; k++) {
                float a = Mth.HALF_PI * k + Mth.PI / 4;
                Vec3 foot = new Vec3(Mth.cos(a) * footR, rimTop - 0.02, Mth.sin(a) * footR);
                bar(last, vc, foot, foot.add(0, 0.09, 0), 2 * PX, lit);
            }
        });

        // 鋼の板: 柱と、皿の中心の軸受け。細い方の端は太い方の中に入れる
        part(T_COLUMN, vc -> {
            bar(last, vc, new Vec3(0, 1.10, 0), new Vec3(0, 2.02, 0), 8 * PX, lit);
            cylinder(last, vc, 2.20F, VERTEX + 0.03F, HUB_R, lit);
        });
        part(T_TURNTABLE, vc -> bar(last, vc, new Vec3(0, 2.00, 0), new Vec3(0, 2.22, 0), 12 * PX, lit));

        // 支柱（軸受けの中から）と受信機（支柱の先は受信機の中へ）
        part(T_MAST, vc -> bar(last, vc, new Vec3(0, VERTEX, 0), new Vec3(0, RX_BOTTOM + 0.04, 0), 4 * PX, lit));
        part(T_RECEIVER, vc -> bar(last, vc, new Vec3(0, RX_BOTTOM, 0), new Vec3(0, RX_TOP, 0), RX_HALF * 2, lit));

        // 受信機を支える4本の脚: 縁の上の受け金から、受信機の中へ
        part(T_LEG, vc -> {
            for (int k = 0; k < 4; k++) {
                float a = Mth.HALF_PI * k + Mth.PI / 4;
                float c = Mth.cos(a), sn = Mth.sin(a);
                Vec3 foot = new Vec3(c * footR, rimTop - 0.02 + 0.06, sn * footR);
                Vec3 head = new Vec3(c * RX_HALF * 0.7, RX_BOTTOM + 0.25, sn * RX_HALF * 0.7);
                bar(last, vc, foot, head, PX, lit);
            }
        });

        // 縁の輪と、皿（表の白いパネルと裏の暗い面。曲面には絵を貼らない）
        part(T_RIM, vc -> rim(last, vc, lit));
        part(FxDraw.WHITE, vc -> dish(last, vc, lit));
    }

    private static Vec3 surface(float r, float a, float drop) {
        return new Vec3(Mth.cos(a) * r, dishY(r) - drop, Mth.sin(a) * r);
    }

    /** 放物面の皿。表はパネルごとに少し内側へ縮めて、すき間に裏の面が見えるようにする。 */
    private static void dish(PoseStack.Pose last, VertexConsumer vc, int light) {
        float gap = 0.018F;
        for (int i = 0; i < RINGS; i++) {
            float r0 = DISH_IN + (RIM_R - DISH_IN) * i / RINGS, r1 = DISH_IN + (RIM_R - DISH_IN) * (i + 1) / RINGS;
            int segments = i == 0 ? SEGMENTS / 4 : i < 3 ? SEGMENTS / 2 : SEGMENTS;
            for (int j = 0; j < segments; j++) {
                float a0 = Mth.TWO_PI * j / segments, a1 = Mth.TWO_PI * (j + 1) / segments;
                // 裏（すき間なく、少し下）
                quad(last, vc, surface(r0, a0, THICK), surface(r1, a0, THICK), surface(r1, a1, THICK), surface(r0, a1, THICK),
                        BACK, light, -1);
                // 表のパネル
                float ri = r0 + gap, ro = r1 - gap;
                float da = gap / ((ri + ro) / 2);
                float b0 = a0 + da, b1 = a1 - da;
                int rgb = (i + j) % 2 == 0 ? PANEL : PANEL_ALT;
                quad(last, vc, surface(ri, b0, 0), surface(ro, b0, 0), surface(ro, b1, 0), surface(ri, b1, 0), rgb, light, 1);
            }
        }
    }

    /**
     * 縁の輪（上・外・下・内の4面で閉じる）。内の面は皿の縁の裏の面の端から、上の面まで。絵は輪に沿って横に回して貼る
     * （u は外周に沿った長さ、v は面の幅を絵のまん中に寄せる）。
     */
    private static void rim(PoseStack.Pose last, VertexConsumer vc, int light) {
        float top = dishY(RIM_R) + RIM_LIFT, bottom = top - RIM_H;
        float vw = (RIM_OUT - RIM_R) / 2, vh = RIM_H / 2;
        for (int j = 0; j < SEGMENTS; j++) {
            float a0 = Mth.TWO_PI * j / SEGMENTS, a1 = Mth.TWO_PI * (j + 1) / SEGMENTS;
            float u0 = a0 * RIM_OUT, u1 = a1 * RIM_OUT;
            Vec3 i0 = ring(RIM_R, a0, top), i1 = ring(RIM_R, a1, top), o0 = ring(RIM_OUT, a0, top), o1 = ring(RIM_OUT, a1, top);
            Vec3 ib0 = ring(RIM_R, a0, bottom), ib1 = ring(RIM_R, a1, bottom), ob0 = ring(RIM_OUT, a0, bottom), ob1 = ring(RIM_OUT, a1, bottom);
            float mid = (a0 + a1) / 2;
            Vec3 out = new Vec3(Mth.cos(mid), 0, Mth.sin(mid));
            // p0 → p1 が輪に沿う向き（u）、p1 → p2 が面の幅（v）
            uvFace(last, vc, i0, i1, o1, o0, u0, u1, 0.5F - vw, 0.5F + vw, new Vec3(0, 1, 0), light);
            uvFace(last, vc, o0, o1, ob1, ob0, u0, u1, 0.5F - vh, 0.5F + vh, out, light);
            uvFace(last, vc, ob0, ob1, ib1, ib0, u0, u1, 0.5F - vw, 0.5F + vw, new Vec3(0, -1, 0), light);
            uvFace(last, vc, ib0, ib1, i1, i0, u0, u1, 0.5F - vh, 0.5F + vh, out.scale(-1), light);
        }
    }

    private static Vec3 ring(float r, float a, float y) {
        return new Vec3(Mth.cos(a) * r, y, Mth.sin(a) * r);
    }

    /**
     * 四角（1回だけ）。up = 1 なら放物面の内向きの法線、-1 なら外向き、0 なら外周の横向き、3 なら内周の内向き、2 / -2 なら真上 / 真下。
     */
    private static void quad(PoseStack.Pose last, VertexConsumer vc, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, int rgb, int light, int up) {
        Vec3 mid = p0.add(p1).add(p2).add(p3).scale(0.25);
        Vec3 n = switch (up) {
            case 0 -> new Vec3(mid.x, 0, mid.z).normalize();
            case 3 -> new Vec3(-mid.x, 0, -mid.z).normalize();
            case 2 -> new Vec3(0, 1, 0);
            case -2 -> new Vec3(0, -1, 0);
            default -> new Vec3(-2 * K * mid.x, 1, -2 * K * mid.z).normalize().scale(up);
        };
        for (Vec3 p : new Vec3[]{p0, p1, p2, p3}) {
            FxDraw.vertex(vc, last, (float) p.x, (float) p.y, (float) p.z, rgb, 255, light, (float) n.x, (float) n.y, (float) n.z);
        }
    }

    /**
     * 四角い断面の棒（どの面も1回だけ、外向きの法線で）。側面の絵は、横は面の幅を絵のまん中に寄せ（幅 w なら u = 0.5 ± w/2）、
     * 縦は to の端を絵の上の端にして、長さのぶんだけくり返す。両端の面は、絵のまん中の w × w を貼る。
     */
    private static void bar(PoseStack.Pose last, VertexConsumer vc, Vec3 from, Vec3 to, float width, int light) {
        Vec3 axis = to.subtract(from);
        if (axis.lengthSqr() < 1e-6) return;
        float length = (float) axis.length();
        Vec3 dir = axis.normalize();
        Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 a = dir.cross(up).normalize().scale(width / 2);
        Vec3 b = dir.cross(a).normalize().scale(width / 2);
        Vec3[] corner = {a.add(b), a.subtract(b), a.scale(-1).subtract(b), a.scale(-1).add(b)};
        float u0 = 0.5F - width / 2, u1 = 0.5F + width / 2;
        for (int k = 0; k < 4; k++) {
            Vec3 c0 = corner[k], c1 = corner[(k + 1) % 4];
            Vec3 n = c0.add(c1).normalize();
            // from + c0 (u0, 長さ) → from + c1 (u1, 長さ) → to + c1 (u1, 0) → to + c0 (u0, 0)
            uvFace(last, vc, from.add(c0), from.add(c1), to.add(c1), to.add(c0), u0, u1, length, 0, n, light);
        }
        uvFace(last, vc, from.add(corner[0]), from.add(corner[1]), from.add(corner[2]), from.add(corner[3]), u0, u1, u0, u1, dir.scale(-1), light);
        uvFace(last, vc, to.add(corner[0]), to.add(corner[1]), to.add(corner[2]), to.add(corner[3]), u0, u1, u0, u1, dir, light);
    }

    /**
     * 四角に絵を貼る。p0 = (u0, va)、p1 = (u1, va)、p2 = (u1, vb)、p3 = (u0, vb)。両端の面のように4つの角が回る面は、
     * va / vb を v0 / v1 として、p0 = (u0, v0)、p1 = (u1, v0)、p2 = (u1, v1)、p3 = (u0, v1)。
     */
    private static void uvFace(PoseStack.Pose last, VertexConsumer vc, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                               float u0, float u1, float va, float vb, Vec3 n, int light) {
        float nx = (float) n.x, ny = (float) n.y, nz = (float) n.z;
        FxDraw.uvVertex(vc, last, (float) p0.x, (float) p0.y, (float) p0.z, u0, va, light, 0xFFFFFF, 255, nx, ny, nz);
        FxDraw.uvVertex(vc, last, (float) p1.x, (float) p1.y, (float) p1.z, u1, va, light, 0xFFFFFF, 255, nx, ny, nz);
        FxDraw.uvVertex(vc, last, (float) p2.x, (float) p2.y, (float) p2.z, u1, vb, light, 0xFFFFFF, 255, nx, ny, nz);
        FxDraw.uvVertex(vc, last, (float) p3.x, (float) p3.y, (float) p3.z, u0, vb, light, 0xFFFFFF, 255, nx, ny, nz);
    }

    /** 縦の円柱（側面と上下のふた。16角）。側面の絵は外周に沿って横に回し、ふたは絵のまん中を貼る。 */
    private static void cylinder(PoseStack.Pose last, VertexConsumer vc, float y0, float y1, float r, int light) {
        int seg = 16;
        float h = y1 - y0;
        Vec3 cTop = new Vec3(0, y1, 0), cBottom = new Vec3(0, y0, 0);
        for (int j = 0; j < seg; j++) {
            float a0 = Mth.TWO_PI * j / seg, a1 = Mth.TWO_PI * (j + 1) / seg;
            Vec3 b0 = ring(r, a0, y0), b1 = ring(r, a1, y0), t0 = ring(r, a0, y1), t1 = ring(r, a1, y1);
            float mid = (a0 + a1) / 2;
            uvFace(last, vc, b0, b1, t1, t0, a0 * r, a1 * r, h, 0, new Vec3(Mth.cos(mid), 0, Mth.sin(mid)), light);
            float cu0 = 0.5F + Mth.cos(a0) * r, cv0 = 0.5F + Mth.sin(a0) * r, cu1 = 0.5F + Mth.cos(a1) * r, cv1 = 0.5F + Mth.sin(a1) * r;
            capTri(last, vc, cTop, t0, t1, cu0, cv0, cu1, cv1, new Vec3(0, 1, 0), light);
            capTri(last, vc, cBottom, b1, b0, cu1, cv1, cu0, cv0, new Vec3(0, -1, 0), light);
        }
    }

    /** ふたの三角（中心 c と外周の2点。4つ目の頂点は中心を重ねる）。 */
    private static void capTri(PoseStack.Pose last, VertexConsumer vc, Vec3 c, Vec3 p, Vec3 q, float pu, float pv, float qu, float qv,
                               Vec3 n, int light) {
        float nx = (float) n.x, ny = (float) n.y, nz = (float) n.z;
        FxDraw.uvVertex(vc, last, (float) c.x, (float) c.y, (float) c.z, 0.5F, 0.5F, light, 0xFFFFFF, 255, nx, ny, nz);
        FxDraw.uvVertex(vc, last, (float) p.x, (float) p.y, (float) p.z, pu, pv, light, 0xFFFFFF, 255, nx, ny, nz);
        FxDraw.uvVertex(vc, last, (float) q.x, (float) q.y, (float) q.z, qu, qv, light, 0xFFFFFF, 255, nx, ny, nz);
        FxDraw.uvVertex(vc, last, (float) c.x, (float) c.y, (float) c.z, 0.5F, 0.5F, light, 0xFFFFFF, 255, nx, ny, nz);
    }

    /** 観測中の光: 受信機の口、空から降りる電波の輪、皿の上を縁から中心へ集まる輪（どれも面から離して浮かべる）。 */
    private static void glow(PoseStack pose, MultiBufferSource buffers, double time) {
        VertexConsumer g = GlowDepth.of(buffers, FxDraw.WHITE);
        float breathe = 0.75F + 0.25F * AnimationTime.sin(time * 0.12);
        pose.pushPose();
        pose.translate(0, RX_BOTTOM - 0.04, 0);
        FxDraw.ring(pose.last(), g, 0.08F, RX_HALF * 0.85F, CORE, (int) (190 * breathe), (int) (90 * breathe));
        FxDraw.ring(pose.last(), g, RX_HALF * 0.85F, RX_HALF * 1.6F, HOLO, (int) (70 * breathe), 0);
        pose.popPose();
        for (int k = 0; k < 3; k++) {
            float t = (float) ((time * 0.012 + k / 3F) % 1F);
            // 空から降りて受信機へ（降りるほど小さく）
            pose.pushPose();
            pose.translate(0, RX_TOP + 0.2F + 2.4F * (1 - t), 0);
            float r = 0.35F + 1.5F * (1 - t);
            int a = (int) (70 * Math.min(1, t * 4) * Math.min(1, (1 - t) * 3));
            FxDraw.ring(pose.last(), g, r - 0.04F, r, HOLO, a, a / 3);
            pose.popPose();
            // 皿の縁から中心へ（皿の面に沿って、少し上を）
            float s = (float) ((time * 0.008 + k / 3F) % 1F);
            float rr = (RIM_R - 0.1F) * (1 - s) + (DISH_IN + 0.15F) * s;
            pose.pushPose();
            pose.translate(0, dishY(rr) + 0.05F, 0);
            int b = (int) (60 * Math.min(1, s * 5) * (1 - s));
            FxDraw.ring(pose.last(), g, rr - 0.05F, rr, HOLO, b, b);
            pose.popPose();
        }
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public AABB getRenderBoundingBox(ObservatoryBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(3, 0, 3).expandTowards(0, 6, 0);
    }
}
