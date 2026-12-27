package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.genesis.AccretionShape;
import io.github.genichimaruo.singulo.genesis.GalaxySkyLayout;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/** 1回の描画。円盤の座標系と、光芒や重力レンズ用の、目に正対する座標系を持つ。長さの単位は銀河の半径。 */
final class GalaxyView {
    private final PoseStack.Pose pose;
    private final VertexConsumer vc;
    /** GPU で形を作れるときの描く先（作れなければ null で、頂点を1つずつ計算する）。 */
    @Nullable
    private final FxBatch batch;
    private final Vector3f right, up, toward, xAxis, zAxis, normal;
    private final GalaxyDraw.Shape shape;
    private final float radius, brightness, grain;
    /** 円盤の軸を画面に投影した向き（axisCos・axisSin）と長さ（side。真横から 1）、目を向く度合い（facing。1: 真上、0: 真横、-1: 真下）。 */
    private final float axisCos, axisSin, side, facing;
    /** GLOW: ワールドの銀河に重ねる、足し合わせの光（{@link #glow}）。 */
    enum Target { WORLD, SKY, GUI, GLOW }
    private final Target target;

    GalaxyView(PoseStack.Pose pose, Vector3f eye, VertexConsumer vc, Vector3f right, Vector3f up, Quaternionf tilt,
               GalaxyDraw.Shape shape, float radius, float spin, float brightness, Target target) {
        this.pose = pose;
        this.vc = vc;
        this.batch = GalaxyMesh.available() ? FxBatch.of(vc, pose.pose().m30(), pose.pose().m31(), pose.pose().m32()) : null;
        this.right = new Vector3f(right);
        this.up = new Vector3f(up);
        float distance = target == Target.GUI ? 0 : GalaxySkyLayout.faceEye(pose.pose(), eye, this.right, this.up);   // GUI は平行投影
        grain = target == Target.SKY ? Math.min(1, GalaxySkyLayout.STAR_GRAIN * distance / radius) : 1;
        this.toward = this.right.cross(this.up, new Vector3f());
        Quaternionf frame = new Quaternionf(tilt).rotateY(-spin);
        xAxis = frame.transform(new Vector3f(1, 0, 0));
        zAxis = frame.transform(new Vector3f(0, 0, 1));
        normal = frame.transform(new Vector3f(0, 1, 0));
        float nx = normal.dot(this.right), ny = normal.dot(this.up);
        facing = normal.dot(toward);
        side = Mth.sqrt(nx * nx + ny * ny);
        axisSin = side < 0.01F ? 0 : nx / side;
        axisCos = side < 0.01F ? 1 : ny / side;
        this.shape = shape;
        this.radius = radius;
        this.brightness = brightness;
        this.target = target;
    }

    void draw(double time, float heat, int stride, float birth, float density) {
        float seconds = birth * 30;
        if (birth < 1) ignition(seconds);
        if (seconds <= 6) return;
        float glow = ramp(6, 9, seconds);
        float spread = ramp(10, 20, seconds);
        if (batch != null) {
            float arrival = ramp(18, 30, seconds);
            if (spread > 0) mesh(Math.min(4, stride), spread, 1, heat, seconds > 18 ? starCount(stride, density) : 0,
                    starScale() * Mth.sqrt(stride) * grain, arrival, time, 1, stride == 1);
        } else {
            if (spread > 0) cloud(stride, spread, heat);
            if (seconds > 18) stars(time, heat, stride, density, ramp(18, 30, seconds));
        }
        if (shape.singularity()) {
            blackHole(glow, spread);
        } else {
            float size = switch (shape.form()) {
                case GalaxyTraits.IRREGULAR -> 0.37F;
                case GalaxyTraits.RING -> 0.6F;
                default -> 1F;
            };
            int gold = color(0xFFAD50);
            circle(0, size * 0.36F, 0.025F, gold, 0.65F * glow, 0);
            circle(0, size * 0.16F, 0.065F, shape.coreRgb(), glow, 0);
            circle(0, size * 0.075F, 0.085F, 0xFFFFFF, 1.4F * glow, 0);
        }
    }

    /** 展示の銀河の後ろに敷く、淡い夜空。明るい空や壁の前でも、銀河の色が白く飛ばずに光って見える。 */
    void backdrop(float strength) {
        float[] fade = {0.78F, 0.72F, 0.56F, 0.34F, 0.14F, 0.03F, 0};
        for (int i = 0; i + 1 < fade.length; i++) {
            circle(i * 0.25F, (i + 1) * 0.25F, -1, 0x070414, fade[i] * strength, fade[i + 1] * strength);
        }
    }

    /**
     * 展示の銀河に重ねる足し合わせの光。昼の明るい景色の前でも、光っていると分かるようにする。
     * 奥行きを持たない光なので、ブラックホールの影の向こう側は描かない。
     */
    void glow(int stride, float density) {
        int count = Math.min(shape.stars().length / (3 * stride), starCount(stride, density));   // 描いていない星は光らせない
        if (batch != null) {
            mesh(Math.min(4, Math.max(2, stride)), 1, 255F / 600, 0, count, starScale() * Mth.sqrt(stride), 1, 0, 0.7F, false);
            count = 0;
        } else {
            cloud(Math.max(2, stride), 1, 0);
        }
        for (int i = 0; i < count; i++) {
            GalaxyDraw.Star star = shape.stars()[i];
            if (swallowed(star)) continue;
            place(star);
            if (behindShadow(at.x, at.y, at.z)) continue;
            float size = star.size() * starScale() * Mth.sqrt(stride);
            sprite(size, size, star.rgb(), 0.7F);
        }
        if (shape.singularity()) {
            circle(0.2F, 0.7F, 0.2F, color(0xFF8A30), 0.25F, 0);
            circle(0.2F, 1.4F, 0, shape.armRgb(), 0.24F, 0);
            blackHole(0.5F, 1);
        } else {
            circle(0, 1.4F, 0, shape.armRgb(), 0.32F, 0);
            circle(0, 0.4F, 0.1F, shape.coreRgb(), 0.45F, 0);
        }
    }

    /**
     * 雲と星を、GPU に置いた形で描く。ブラックホールがあれば、影と円盤の前後で2回に分ける。
     * gain は雲の濃さ、size は星の大きさ、alpha は星の不透明度、spikes は明るい星の光芒。
     */
    private void mesh(int step, float spread, float gain, float heat, int count, float size, float arrival, double time, float alpha,
                      boolean spikes) {
        if (shape.mosaic()) step = Math.max(2, step);
        GalaxyMesh mesh = GalaxyMesh.of(shape, step);
        boolean overlay = target == Target.GLOW, hole = shape.singularity();
        Matrix4f place = new Matrix4f(pose.pose()).scale(radius);
        Vector4f cloud = new Vector4f(spread, spread * gain, heat, SHADOW_DEPTH);
        Vector4f stars = new Vector4f(count, size, arrival, (float) Mth.positiveModulo(time, GalaxyMesh.TIME_WRAP));
        Vector4f extra = new Vector4f(overlay ? 1 : 0, alpha, hole ? 0.2F : -1, 0);
        for (int part = hole && !overlay ? -1 : 0; part <= 1; part += 2) {
            var view = new GalaxyMesh.View(place, xAxis, zAxis, normal, right, up, toward, cloud, stars,
                    new Vector4f(part, hole ? SHADOW : 0, spikes ? 1 : 0, brightness), extra);
            // 手前の側は、影と円盤（奥行き 0.31 まで）のあとに重ねる
            Vector3f at = place.transformPosition(new Vector3f(toward).mul(part > 0 ? 0.34F : 0));
            batch.body(at.x, at.y, at.z, mesh.placed(view));
            if (part == 0) break;
        }
    }

    /** 中心の影（半径 {@link #SHADOW} の球）に隠れる所か。 */
    private boolean behindShadow(float x, float y, float z) {
        if (!shape.singularity()) return false;
        float a = right.x * x + right.y * y + right.z * z, b = up.x * x + up.y * y + up.z * z;
        return a * a + b * b < SHADOW * SHADOW && toward.x * x + toward.y * y + toward.z * z < 0;
    }

    private static float ramp(float start, float end, float t) {
        float k = Mth.clamp((t - start) / (end - start), 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** 既存の空には触れず、誕生点の近くだけを暗くする。点火の閃光と波は閃光設定に従う。 */
    private void ignition(float s) {
        if (s >= 10) return;
        float dim = ramp(0, 3, s) * (1 - ramp(6, 10, s));
        circle(0, 1.12F, -0.1F, color(0x020318), 0.89F * dim, 0);
        float gather = ramp(3, 6, s);
        if (s > 3 && s < 6) {
            for (int i = 0; i < 36; i++) {
                float a = i * 2.4F + gather * 2;
                float r = (0.52F + i % 5 * 0.1F) * (1 - gather);
                float x = r * Mth.cos(a), y = r * Mth.sin(a);
                at.set(right.x * x + up.x * y, right.y * x + up.y * y, right.z * x + up.z * y);
                sprite(0.012F, 0.012F, shape.coreRgb(), Mth.sin(gather * Mth.PI));
            }
        }
        if (s <= 3) return;
        float wave = ramp(6, 10, s);
        float pulse = (1 - wave) * gather;
        circle(0, 0.15F, 0, shape.coreRgb(), pulse, 0);
        circle(0, 0.05F, 0, 0xFFFFFF, pulse, 0);
        if (wave > 0) {
            float flash = FxSettings.flash() * pulse;
            circle(0, 0.52F, 0.1F, shape.coreRgb(), flash, 0);
            circle(wave * 0.89F, wave, 0, shape.armRgb(), 0, 0.67F * flash);
            circle(wave, wave * 1.04F, 0, shape.coreRgb(), 0.67F * flash, 0);
        }
    }

    private void cloud(int stride, float spread, float heat) {
        GalaxyCloud map = shape.cloud();
        int step = Math.min(4, stride);
        if (shape.mosaic()) step = Math.max(2, step);
        for (int j = 0; j < GalaxyCloud.CELLS; j += step) {
            float z0 = GalaxyCloud.coordinate(j) * spread, z1 = GalaxyCloud.coordinate(j + step) * spread;
            for (int i = 0; i < GalaxyCloud.CELLS; i += step) {
                int a, b, c, d;
                if (shape.mosaic()) {
                    a = b = c = d = map.at(i + step / 2, j + step / 2);
                } else {
                    a = map.at(i, j);
                    b = map.at(i + step, j);
                    c = map.at(i + step, j + step);
                    d = map.at(i, j + step);
                }
                if (((a | b | c | d) >>> 24) < 7) continue;
                float x0 = GalaxyCloud.coordinate(i) * spread, x1 = GalaxyCloud.coordinate(i + step) * spread;
                gas(x0, z0, a, spread, heat);
                gas(x1, z0, b, spread, heat);
                gas(x1, z1, c, spread, heat);
                gas(x0, z1, d, spread, heat);
            }
        }
    }

    private void gas(float x, float z, int argb, float spread, float heat) {
        int rgb = argb & 0xFFFFFF;
        float px = xAxis.x * x + zAxis.x * z, py = xAxis.y * x + zAxis.y * z, pz = xAxis.z * x + zAxis.z * z;
        float alpha = (argb >>> 24) * (spread / 255);
        if (target == Target.GLOW) alpha = behindShadow(px, py, pz) ? 0 : (argb >>> 24) * (spread / 600);   // 重ねる光は控えめに
        vertex(px, py, pz, heat > 0 ? FxDraw.lerpRgb(rgb, 0xFFFFFF, heat) : rgb, alpha);
    }

    /** 描く星の数（設定の密度と軽量表示、遠さに合わせて、後ろの星から間引く）。 */
    private int starCount(int stride, float density) {
        return Math.round(shape.stars().length * density / (stride * (shape.mosaic() ? 2 : 1)));
    }

    private void stars(double time, float heat, int stride, float density, float arrival) {
        GalaxyDraw.Star[] stars = shape.stars();
        int count = starCount(stride, density);
        float scale = starScale() * Mth.sqrt(stride) * grain;
        for (int i = 0; i < count; i++) {
            GalaxyDraw.Star star = stars[i];
            float r = star.r();
            if (swallowed(star)) continue;
            float visible = arrival >= 1 ? 1 : ramp(r * 0.7F, r * 0.7F + 0.25F, arrival);
            if (visible <= 0) continue;
            float alpha = visible * (0.84F + 0.16F * AnimationTime.sin(time * star.twinkle() + star.phase()));
            int rgb = heat > 0 ? FxDraw.lerpRgb(star.rgb(), 0xFFFFFF, heat) : star.rgb();
            if (star.size() > 0.036F) rgb = FxDraw.lerpRgb(rgb, 0xFFFFFF, 0.49F);
            float size = star.size() * scale;
            place(star);
            sprite(size, size, rgb, alpha);
            if (star.size() > 0.036F && !shape.mosaic() && stride == 1) {
                sprite(size * 2.6F, size * 0.22F, rgb, alpha * 0.65F);
                sprite(size * 0.22F, size * 2.6F, rgb, alpha * 0.65F);
            }
        }
    }

    /** 次に描く光の粒の位置（星ごとに新しく作らないよう、使い回す）。 */
    private final Vector3f at = new Vector3f();

    /** 円盤の上の星の位置を {@link #at} に入れる。 */
    private void place(GalaxyDraw.Star star) {
        float u = star.r() * Mth.cos(star.angle()), v = star.r() * Mth.sin(star.angle());
        at.set(xAxis.x * u + zAxis.x * v + normal.x * star.y(), xAxis.y * u + zAxis.y * v + normal.y * star.y(),
                xAxis.z * u + zAxis.z * v + normal.z * star.y());
    }

    /** ブラックホールの影と円盤に近すぎて、描かない星か。 */
    private boolean swallowed(GalaxyDraw.Star star) {
        return shape.singularity() && star.r() < 0.2F;
    }

    private float starScale() {
        return shape.mosaic() ? 0.94F : 0.56F;
    }

    /** {@link #at} に、目に正対する四角い光の粒を描く。 */
    private void sprite(float w, float h, int rgb, float alpha) {
        float x = at.x, y = at.y, z = at.z;
        float dx = right.x * w, dy = right.y * w, dz = right.z * w;
        float ux = up.x * h, uy = up.y * h, uz = up.z * h;
        vertex(x - dx - ux, y - dy - uy, z - dz - uz, rgb, alpha);
        vertex(x + dx - ux, y + dy - uy, z + dz - uz, rgb, alpha);
        vertex(x + dx + ux, y + dy + uy, z + dz + uz, rgb, alpha);
        vertex(x - dx + ux, y - dy + uy, z - dz + uz, rgb, alpha);
    }

    /** 影の半径と、影を描く奥行き（これより小さい奥行きの光は、影の向こう側）。 */
    private static final float SHADOW = 0.193F, SHADOW_DEPTH = 0.25F;
    private static final int GOLD = 0xFF9F40, WHITE = 0xFFF2CE;
    /** 降着円盤の輪: 半径・不透明度・色（0 で金、1 で白）。 */
    private static final float[][] RINGS = {{0.225F, 0, 1}, {0.265F, 1, 0.9F}, {0.36F, 0.86F, 0.25F}, {0.48F, 0.4F, 0}, {0.61F, 0, 0}};
    /** 降着円盤の外の半径。 */
    private static final float DISC = RINGS[RINGS.length - 1][0];

    /**
     * 銀河の面にのった降着円盤と、軸に沿った噴流を持つブラックホール。どの角度から見ても、同じ立体を見ているように描く:
     * 真上からは影を囲む輪、真横からは影の前を横切る細い帯と、上下へ回り込んだ弧になり、その間はなめらかに変わる。
     * 画面の上で、円盤の軸を y、円盤の面と視線の両方に直交する向きを x とする。
     */
    private void blackHole(float glow, float spread) {
        int near = facing >= 0 ? 1 : -1;
        jet(-near, glow, spread);
        // 円盤の向こう側。光が曲がって、影の上（上から見たとき）や下へ持ち上がって見える
        for (int sign = -1; sign <= 1; sign += 2) {
            float weight = Mth.clamp(0.75F + 1.5F * sign * facing, 0, 1);
            if (weight > 0) accretion(sign, true, 0.22F, glow * weight);
        }
        int gold = color(GOLD), white = color(WHITE);
        circle(0.18F, 0.35F, 0.23F, gold, 0.5F * glow, 0);
        // 足し合わせの光は、影を塗らずに空けておく
        if (target != Target.GLOW) circle(0, SHADOW, SHADOW_DEPTH, color(0x03020B), glow, glow);
        circle(0.179F, 0.204F, 0.26F, white, 0, glow);
        circle(0.204F, 0.226F, 0.26F, gold, glow, 0);
        // 円盤の手前側。真横に近いときは厚みのない線になるので、光の帯を重ねる
        accretion(-near, false, 0.28F, glow);
        float edge = 1 - ramp(0.1F, 0.5F, Math.abs(facing));
        if (edge > 0) {
            int steps = shape.mosaic() ? 8 : 20;
            for (int sign = -1; sign <= 1; sign += 2) {
                for (int i = 0; i < steps; i++) {
                    float a = i / (float) steps, b = (i + 1F) / steps;
                    float k = 1 - a * a, m = 1 - b * b, bow = -0.3F * facing;
                    float x = sign * a * DISC, u = sign * b * DISC;
                    band(x, bow * k, k, u, bow * m, m, 0.07F, 0.30F, gold, glow * 0.8F * edge);
                    band(x, bow * k, k, u, bow * m, m, 0.022F, 0.31F, white, glow * edge);
                }
            }
        }
        jet(near, glow, spread);
    }

    /** 円盤の半分（sign: 画面の軸の上側か下側か）。形は {@link AccretionShape}。 */
    private void accretion(int sign, boolean far, float depth, float glow) {
        int steps = shape.mosaic() ? 12 : 32;
        int gold = color(GOLD), white = color(WHITE);
        for (int ring = 0; ring + 1 < RINGS.length; ring++) {
            float[] in = RINGS[ring], out = RINGS[ring + 1];
            float h = sign * (far ? AccretionShape.far(in[0], sign, facing) : AccretionShape.near(in[0], facing));
            float g = sign * (far ? AccretionShape.far(out[0], sign, facing) : AccretionShape.near(out[0], facing));
            int c = FxDraw.lerpRgb(gold, white, in[2]), d = FxDraw.lerpRgb(gold, white, out[2]);
            for (int i = 0; i < steps; i++) {
                float a = Mth.PI * i / steps, b = Mth.PI * (i + 1) / steps;
                sheet(depth, in[0] * Mth.cos(a), h * Mth.sin(a), c, in[1] * glow, out[0] * Mth.cos(a), g * Mth.sin(a), d, out[1] * glow,
                        out[0] * Mth.cos(b), g * Mth.sin(b), d, out[1] * glow, in[0] * Mth.cos(b), h * Mth.sin(b), c, in[1] * glow);
            }
        }
    }

    /** 軸に沿って伸びる噴流の片側。手前へ伸びる側は影の前、奥へ伸びる側は影の後ろを通る。真上から見ると点になるので淡くする。 */
    private void jet(int sign, float glow, float spread) {
        float alpha = ramp(0.05F, 0.4F, side) * spread * glow;
        if (alpha <= 0) return;
        float from = 0.2F, to = 0.2F + 0.85F * spread, along = sign * facing;
        // 足し合わせの光は影が隠さないので、影の外へ出た所から描く
        if (along < 0 && target == Target.GLOW) from = Math.max(from, SHADOW * 1.05F / side);
        if (from >= to) return;
        float d0 = along >= 0 ? Math.max(0.32F, from * along) : from * along;
        float d1 = along >= 0 ? Math.max(0.32F, to * along) : to * along;
        int blue = color(0x7DC8FF);
        ribbon(sign * from * side, sign * to * side, 0.04F, 0.085F, d0, d1, blue, alpha * 0.54F);
        ribbon(sign * from * side, sign * to * side, 0.017F, 0.009F, d0 + 0.01F, d1 + 0.01F, 0xFFFFFF, alpha);
    }

    /** 帯の一区間。中心の線（y・v）で明るさ k・m、上下の縁で消える。 */
    private void band(float x, float y, float k, float u, float v, float m, float width, float depth, int rgb, float glow) {
        for (int sign = -1; sign <= 1; sign += 2) {
            float w = sign * width;
            sheet(depth, x, y, rgb, glow * k, u, v, rgb, glow * m, u, v + w, rgb, 0, x, y + w, rgb, 0);
        }
    }

    private void ribbon(float start, float end, float w0, float w1, float d0, float d1, int rgb, float alpha) {
        // GUI は裏面を描かないので、頂点の巻き方向をそろえる。
        if (end < start) {
            w0 = -w0;
            w1 = -w1;
        }
        disc(-w0, start, d0, rgb, alpha);
        disc(w0, start, d0, rgb, alpha);
        disc(w1, end, d1, rgb, 0);
        disc(-w1, end, d1, rgb, 0);
    }

    /** 4つの頂点（位置・色・明るさ）の面。GUI は裏面を描かないので、頂点の巻き方向をそろえる。 */
    private void sheet(float depth, float x0, float y0, int c0, float a0, float x1, float y1, int c1, float a1,
                       float x2, float y2, int c2, float a2, float x3, float y3, int c3, float a3) {
        boolean flip = (x2 - x0) * (y3 - y1) - (x3 - x1) * (y2 - y0) < 0;
        lit(x0, y0, depth, c0, a0);
        if (flip) lit(x3, y3, depth, c3, a3); else lit(x1, y1, depth, c1, a1);
        lit(x2, y2, depth, c2, a2);
        if (flip) lit(x1, y1, depth, c1, a1); else lit(x3, y3, depth, c3, a3);
    }

    /** 影の向こう側にある光は、足し合わせのときだけここで消す（ふつうの光は、あとから描く影が隠す）。 */
    private void lit(float x, float y, float depth, int rgb, float alpha) {
        boolean hidden = target == Target.GLOW && depth < SHADOW_DEPTH && x * x + y * y < SHADOW * SHADOW;
        disc(x, y, depth, rgb, hidden ? 0 : alpha);
    }

    private void disc(float x, float y, float depth, int rgb, float alpha) {
        screen(axisCos * x + axisSin * y, axisCos * y - axisSin * x, depth, rgb, alpha);
    }

    private void circle(float inner, float outer, float depth, int rgb, float a, float b) {
        if (batch != null) {
            float z = depth * radius;
            Vec3 center = new Vec3(toward.x * z, toward.y * z, toward.z * z), u = new Vec3(right), v = new Vec3(up);
            for (int i = 0, arcs = FxBatch.arcs(shape.mosaic() ? 20 : 48); i < arcs; i++) {
                batch.ring(pose.pose(), center, u, v, inner * radius, outer * radius, Mth.TWO_PI * i / arcs, Mth.TWO_PI * (i + 1) / arcs,
                        rgb, alpha(a), alpha(b));
            }
            return;
        }
        int steps = shape.mosaic() ? 20 : 48;
        for (int i = 0; i < steps; i++) {
            float t = Mth.TWO_PI * i / steps, u = Mth.TWO_PI * (i + 1) / steps;
            float x = Mth.cos(t), y = Mth.sin(t), p = Mth.cos(u), q = Mth.sin(u);
            screen(x * inner, y * inner, depth, rgb, a);
            screen(x * outer, y * outer, depth, rgb, b);
            screen(p * outer, q * outer, depth, rgb, b);
            screen(p * inner, q * inner, depth, rgb, a);
        }
    }

    private void screen(float x, float y, float z, int rgb, float alpha) {
        vertex(right.x * x + up.x * y + toward.x * z, right.y * x + up.y * y + toward.y * z,
                right.z * x + up.z * y + toward.z * z, rgb, alpha);
    }

    private int color(int rgb) {
        return GalaxyCloud.saturate(rgb, shape.saturation());
    }

    private int alpha(float alpha) {
        return Mth.clamp(Math.round(255 * alpha * brightness), 0, 255);
    }

    private void vertex(float x, float y, float z, int rgb, float alpha) {
        int a = alpha(alpha);
        if (target != Target.WORLD) {
            vc.addVertex(pose.pose(), x * radius, y * radius, target == Target.GUI ? 0 : z * radius)
                    .setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, a);
        } else {
            // 上向きの法線で、発光シェーダーの陰影に暗くされないようにする
            FxDraw.vertex(vc, pose, x * radius, y * radius, z * radius, rgb, a, FxDraw.FULL_BRIGHT, 0, 1, 0);
        }
    }
}
