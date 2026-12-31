package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.generated.GeneratedAndroidOutfits.Cloth;
import io.github.genichimaruo.singulo.generated.GeneratedAndroidOutfits;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 腰から垂れる長い布（ロングスカート・白衣の裾など）の形。今の絵の脚の位置から毎回決め、前の絵には頼らない。
 *
 * <p>腰まわりの点から1ピクセルずつ下へたどり、脚（太もも・すね）の筒に当たれば外へ押し出し、床に着けば床の上を外へ広がる。
 * 広がる角度は制服のスカートの4枚の板の角度（歩き・技の揺れは、もう付いている）からもらうので、どの動きでも同じように揺れる。
 * 座標は体の根元（root）の中のピクセルで、下が +y、前が -z、体の左が +x。
 */
final class AndroidDrape {
    private static final int COLUMNS = 20, MAX_ROWS = 16;
    /** 腰の四角の辺を分ける数: 前と後ろは6つ、左右は4つ（角にちょうど列が来るので、腰の箱の角がのぞかない）。 */
    private static final int WIDE = 6;
    /** 脚の筒の半径（箱の角と、布の厚みのぶん）。 */
    private static final float LEG = 2.0F;
    /** 床に着いた布が、1ピクセルごとに外へ広がる長さ（残りはたるみ）。 */
    private static final float SPREAD = 0.55F;
    /** 立っているときの、制服の後ろのスカートの角度。 */
    static final float REST_BACK = 0.28F;
    /** 足元の高さ（床）。 */
    private static final float FLOOR = 23.9F;
    /** 星のまたたく布の、裾の夜空の色。 */
    private static final int NIGHT = 0x151A46;

    private final float[] x = new float[COLUMNS * (MAX_ROWS + 1)], y = new float[x.length], z = new float[x.length];
    private final float[] outX = new float[COLUMNS], outZ = new float[COLUMNS];
    /** 重ねた布を浮かせる前の形（{@link #stand}）。 */
    private final float[] foldX = new float[x.length], foldY = new float[x.length], foldZ = new float[x.length];
    /** 脚の筒の両端: 左の太もも・左のすね・右の太もも・右のすね。 */
    private final Vector3f[] bones = new Vector3f[8];
    /** 曲げたひざの角の張り出し（左・右）。 */
    private final float[] knees = new float[2];
    private final Matrix4f matrix = new Matrix4f();
    private final Vector3f v = new Vector3f(), a = new Vector3f(), b = new Vector3f(), c = new Vector3f(), n = new Vector3f();
    private int rows;

    AndroidDrape() {
        for (int i = 0; i < bones.length; i++) bones[i] = new Vector3f();
    }

    private static Matrix4f move(Matrix4f m, ModelPart part) {
        return m.translate(part.x, part.y, part.z).rotateZYX(part.zRot, part.yRot, part.xRot);
    }

    private void leg(int at, ModelPart thigh, ModelPart shin) {
        move(matrix.identity(), thigh);
        matrix.transformPosition(bones[at].set(0, 0.5F, 0));
        matrix.transformPosition(bones[at + 1].set(0, 6, 0));
        knees[at / 4] = 0.55F * Math.min(1, Math.abs(shin.xRot));
        move(matrix, shin);
        bones[at + 2].set(bones[at + 1]);
        matrix.transformPosition(bones[at + 3].set(0, 6, 0));
    }

    /** 点 v が脚（半径 r）の中にあれば、外向き (ox, oz) と上下の向きの中で、いちばん近い所へ押し出す。 */
    private void clear(float ox, float oz, float r) {
        for (int i = 0; i < bones.length; i += 2) {
            Vector3f p = bones[i], q = bones[i + 1];
            float dx = q.x - p.x, dy = q.y - p.y, dz = q.z - p.z;
            float t = Mth.clamp(((v.x - p.x) * dx + (v.y - p.y) * dy + (v.z - p.z) * dz) / (dx * dx + dy * dy + dz * dz), 0, 1);
            float nx = v.x - p.x - dx * t, ny = v.y - p.y - dy * t, nz = v.z - p.z - dz * t;
            float d = Mth.sqrt(nx * nx + ny * ny + nz * nz);
            // 太ももの先とすねの元（ひざ）は、曲げると箱の角が筒の外へ出る
            float reach = r + knees[i / 4] * Math.max(0, 1 - (i % 4 == 0 ? 1 - t : t) * 3);
            if (d >= reach) continue;
            // 脚の間へは押さない: 横ずれを抜いて、外向きと上下だけの向きにする
            float along = nx * ox + nz * oz;
            if (along < 0.15F) along = 0.15F;
            float up = Math.min(ny, 0.3F * along);
            float len = Mth.sqrt(along * along + up * up);
            along /= len;
            up /= len;
            float k = (reach - d) / Math.max(0.35F, d < 1e-3F ? 1 : (nx * ox * along + nz * oz * along + ny * up) / d);
            v.add(ox * along * k, up * k, oz * along * k);
        }
    }

    /** 腰まわりの四角の、前の真ん中から体の左へ at 列ぶん回った点を v に入れる。 */
    private void waist(Cloth cloth, float at) {
        float half = WIDE / 2F, side = COLUMNS / 2F - WIDE, u = at % COLUMNS;
        float fx, fz;
        if (u <= half) {
            fx = u / half;
            fz = -1;
        } else if (u <= half + side) {
            fx = 1;
            fz = -1 + 2 * (u - half) / side;
        } else if (u <= half + side + WIDE) {
            fx = 1 - 2 * (u - half - side) / WIDE;
            fz = 1;
        } else if (u <= half + 2 * side + WIDE) {
            fx = -1;
            fz = 1 - 2 * (u - half - side - WIDE) / side;
        } else {
            fx = -1 + (u - half - 2 * side - WIDE) / half;
            fz = -1;
        }
        v.set((cloth.halfX() + cloth.over()) * fx, cloth.top(), (cloth.halfZ() + cloth.over()) * fz);
    }

    /** 腰から裾へ f（0〜1）進んだ所の、布の広がる角度。lift は体の動きで上がるぶん。 */
    static float bend(Cloth cloth, float lift, float f) {
        return Mth.clamp((cloth.flare() + lift) * (1 - cloth.settle() * f) + cloth.hem() * f * f, -0.1F, 1.35F);
    }

    /** 今の姿勢の布の形を決める。seated はいすに座っているとき（座面の外は、床が低い）。 */
    void solve(AndroidModel m, Cloth cloth, boolean seated) {
        rows = Math.min(MAX_ROWS, Math.round(cloth.length()));
        float step = cloth.length() / rows, r = LEG + cloth.over(), ground = FLOOR - 0.6F * cloth.over();
        leg(0, m.legL, m.shinL);
        leg(4, m.legR, m.shinR);
        float front = -m.skirtFront.xRot, back = m.skirtBack.xRot, left = -m.skirtLeft.zRot, right = m.skirtRight.zRot;
        move(matrix.identity(), m.hips);
        for (int k = 0; k < COLUMNS; k++) {
            float t = angle(cloth, (float) k / COLUMNS), s = Mth.sin(t), co = Mth.cos(t);
            waist(cloth, t / Mth.TWO_PI * COLUMNS);
            matrix.transformPosition(v);
            set(k, 0);
            matrix.transformDirection(n.set(s, 0, -co));
            matrix.transformDirection(c.set(0, 1, 0));
            float flat = Math.max(0.2F, Mth.sqrt(n.x * n.x + n.z * n.z));
            float ox = n.x / flat, oz = n.z / flat;
            outX[k] = ox;
            outZ[k] = oz;
            float rest = co > 0 ? 0.22F : REST_BACK;
            float open = (co > 0 ? front : back) * co * co + (s > 0 ? left : right) * s * s;
            float lift = (open - (rest * co * co + 0.28F * s * s)) * cloth.swing();
            for (int i = 1; i <= rows; i++) {
                float f = (float) (i - 1) / rows;
                float bend = bend(cloth, lift, f);
                float sin = Mth.sin(bend), cos = Mth.cos(bend);
                // 上は腰の向き、下は真下へ垂れる
                float dx = Mth.lerp(f, n.x * sin + c.x * cos, ox * sin), dy = Mth.lerp(f, n.y * sin + c.y * cos, cos),
                        dz = Mth.lerp(f, n.z * sin + c.z * cos, oz * sin);
                int up = at(k, i - 1);
                v.set(x[up] + dx * step, y[up] + dy * step, z[up] + dz * step);
                for (int pass = 0; pass < 3; pass++) {
                    clear(ox, oz, r);
                    float floor = seated && (v.z < -5.5F || Math.abs(v.x) > 7.5F) ? ground + 11 : ground;
                    if (v.y > floor) {
                        // 床に着いた布は、たるみながら外へ広がる
                        v.set(x[up] + ox * step * SPREAD, floor, z[up] + oz * step * SPREAD);
                        clear(ox, oz, r);
                        break;
                    }
                    if (pass == 2) break;
                    float ex = v.x - x[up], ey = v.y - y[up], ez = v.z - z[up];
                    float len = Mth.sqrt(ex * ex + ey * ey + ez * ez);
                    if (len > 1e-3F) v.set(x[up] + ex / len * step, y[up] + ey / len * step, z[up] + ez / len * step);
                }
                set(k, i);
            }
        }
        relax(cloth);
    }

    /**
     * 1枚目の布 base の表に沿わせた、2枚目の布（エプロン・裏地）の形を決める。表から over だけ離す（負なら内側）ので、
     * 脚に押された所や床でたるんだ所でも、2枚が交わらない。
     */
    void follow(AndroidDrape base, Cloth under, Cloth cloth) {
        rows = Math.min(MAX_ROWS, Math.round(cloth.length()));
        for (int k = 0; k < COLUMNS; k++) {
            float t = angle(cloth, (float) k / COLUMNS) % Mth.TWO_PI, open = under.openFront();
            boolean ring = open == 0;
            float u = ring ? t / Mth.TWO_PI * COLUMNS : Mth.clamp((t - open) / (Mth.TWO_PI - 2 * open) * (COLUMNS - 1), 0, COLUMNS - 1);
            int c0 = ring ? (int) u % COLUMNS : Math.min((int) u, COLUMNS - 2), c1 = (c0 + 1) % COLUMNS;
            float f = u - (int) u;
            if (!ring && u >= COLUMNS - 1) f = 1;
            outX[k] = Mth.lerp(f, base.outX[c0], base.outX[c1]);
            outZ[k] = Mth.lerp(f, base.outZ[c0], base.outZ[c1]);
            for (int i = 0; i <= rows; i++) {
                float at = Mth.clamp((cloth.top() - under.top() + cloth.length() * i / rows) / under.length(), 0, 1) * base.rows;
                int r0 = Math.min((int) at, base.rows - 1);
                float g = at - r0;
                int p = at(c0, r0), q = at(c1, r0), pd = p + COLUMNS, qd = q + COLUMNS;
                base.corner(a, p);
                base.corner(b, q);
                // 表の向き: 下の向き × 横の向き（折り返した所でも、同じ面の側になる）
                n.set(b).sub(a).cross(base.x[pd] - a.x, base.y[pd] - a.y, base.z[pd] - a.z);
                n.normalize(-cloth.over());
                v.set(a).lerp(b, f);
                base.corner(a, pd);
                base.corner(b, qd);
                a.lerp(b, f);
                v.lerp(a, g).add(n);
                set(k, i);
            }
        }
        stand(cloth.over(), cloth.openFront() == 0);
    }

    /**
     * 重ねた布は、下の布と段や列の位置がずれているので、ひざなどで鋭く折れた所では、点の間をまっすぐ渡って下の布に負ける。
     * 離す側（over の符号の側）へ折れた所だけ、折れた分をさらに浮かせる。
     */
    private void stand(float over, boolean ring) {
        System.arraycopy(x, 0, foldX, 0, at(0, rows + 1));
        System.arraycopy(y, 0, foldY, 0, at(0, rows + 1));
        System.arraycopy(z, 0, foldZ, 0, at(0, rows + 1));
        for (int i = 1; i <= rows; i++) {
            for (int k = 0; k < COLUMNS; k++) {
                int o = at(k, i);
                v.set(foldX[o], foldY[o], foldZ[o]);
                a.zero();
                if (i < rows) fold(o, o - COLUMNS, o + COLUMNS, over, outX[k], outZ[k]);
                if (ring || k > 0 && k < COLUMNS - 1) fold(o, at((k + COLUMNS - 1) % COLUMNS, i), at((k + 1) % COLUMNS, i), over, outX[k], outZ[k]);
                v.add(a);
                set(k, i);
            }
        }
    }

    /** 点 o が、となりの2点 p・q を結ぶ線から離す側へ出ている分を、a へ足す。 */
    private void fold(int o, int p, int q, float over, float ox, float oz) {
        b.set(foldX[o] - (foldX[p] + foldX[q]) / 2, foldY[o] - (foldY[p] + foldY[q]) / 2, foldZ[o] - (foldZ[p] + foldZ[q]) / 2);
        if ((b.x * ox + b.z * oz) * over > 0) a.add(b);
    }

    private void corner(Vector3f out, int o) {
        out.set(x[o], y[o], z[o]);
    }

    /** となりの列となじませる（脚に押された所だけがとがらないように）。上の段は腰に合わせたまま。 */
    private void relax(Cloth cloth) {
        boolean ring = cloth.openFront() == 0;
        for (int i = 1; i <= rows; i++) {
            float w = Math.min(0.5F, 0.12F * i);
            float x0 = x[at(0, i)], y0 = y[at(0, i)], z0 = z[at(0, i)], lx = x[at(COLUMNS - 1, i)], ly = y[at(COLUMNS - 1, i)], lz = z[at(COLUMNS - 1, i)];
            for (int k = 0; k < COLUMNS; k++) {
                int o = at(k, i);
                float cx = x[o], cy = y[o], cz = z[o];
                boolean last = k == COLUMNS - 1;
                if (ring || k > 0 && !last) {
                    float nx = last ? x0 : x[o + 1], ny = last ? y0 : y[o + 1], nz = last ? z0 : z[o + 1];
                    v.set(cx + ((lx + nx) / 2 - cx) * w, cy + ((ly + ny) / 2 - cy) * w, cz + ((lz + nz) / 2 - cz) * w);
                    clear(outX[k], outZ[k], LEG + cloth.over());
                    set(k, i);
                }
                lx = cx;
                ly = cy;
                lz = cz;
            }
        }
    }

    /** 帯の位置 u（0〜1。前の真ん中から体の左へ）の、体のまわりの角度。前や後ろを開ける布は、そのぶん両端を詰める。 */
    private static float angle(Cloth cloth, float u) {
        if (cloth.openFront() < 0) {
            return Mth.PI - cloth.openFront() + (Mth.TWO_PI + 2 * cloth.openFront()) * u * COLUMNS / (COLUMNS - 1);
        }
        return cloth.openFront() + (Mth.TWO_PI - 2 * cloth.openFront()) * (cloth.openFront() > 0 ? u * COLUMNS / (COLUMNS - 1) : u);
    }

    private static int at(int k, int row) {
        return row * COLUMNS + k;
    }

    private void set(int k, int row) {
        int o = at(k, row);
        x[o] = v.x;
        y[o] = v.y;
        z[o] = v.z;
    }

    /** 帯の位置 u（0〜1）・段 row の点。ひだは、1列おきに外と内へずらす。 */
    private Vector3f point(Cloth cloth, Vector3f out, int column, int row) {
        boolean ring = cloth.openFront() == 0;
        float at = ring ? column * (float) COLUMNS / cloth.columns() : column * (COLUMNS - 1F) / cloth.columns();
        int k = (int) at, l = ring ? (k + 1) % COLUMNS : Math.min(k + 1, COLUMNS - 1);
        float f = at - k;
        k %= COLUMNS;
        int p = at(k, row), q = at(l, row);
        float depth = cloth.pleat() * Math.min(1, row / 3F) * (1 + 4 * cloth.hem() * row / rows) * (column % 4 < 2 ? 1 : -1);
        return out.set(Mth.lerp(f, x[p], x[q]) + Mth.lerp(f, outX[k], outX[l]) * depth, Mth.lerp(f, y[p], y[q]),
                Mth.lerp(f, z[p], z[q]) + Mth.lerp(f, outZ[k], outZ[l]) * depth);
    }

    /**
     * 裾の近くでまたたく星（いつも明るい十字）を、布の表に置く。場所と間は番号で決まり、消えている間に次の場所へ移る。
     * pose は体の根元、vc は白い絵の足し合わせの描き込み先。
     */
    void stars(PoseStack.Pose pose, VertexConsumer vc, Cloth cloth, float age) {
        float px = 1 / 16F;
        for (int i = 0; i < cloth.stars(); i++) {
            float period = 46 + i * 7 % 40, clock = age / period + i * 0.618F;
            int turn = Mth.floor(clock), seed = i * 7919 + turn * 104729;
            float shine = Mth.sin((clock - turn) * Mth.PI);
            shine *= shine;
            int column = Math.floorMod(seed, cloth.columns() / 2) * 2;
            // 裾ほど多く
            float low = Math.floorMod(seed / 41, 100) / 100F;
            int row = Mth.clamp((int) (rows * (0.42F + 0.56F * Mth.sqrt(low))), 1, rows - 1);
            point(cloth, a, column, row);
            point(cloth, b, column + 2, row);
            int k = Math.min(COLUMNS - 1, column * COLUMNS / cloth.columns());
            float ox = outX[k], oz = outZ[k], cx = (a.x + b.x) / 2 + ox * 0.22F, cy = (a.y + b.y) / 2, cz = (a.z + b.z) / 2 + oz * 0.22F;
            float r = (0.30F + 0.35F * Math.floorMod(seed / 13, 10) / 10F) * (0.4F + 0.6F * shine), w = 0.12F;
            int rgb = FxDraw.lerpRgb(0, i % 4 == 0 ? 0xFFE9A8 : i % 4 == 1 ? 0xBFD4FF : 0xFFFFFF, shine);
            // 横向き（布に沿う向き）は (-oz, ox)
            quad(pose, vc, cx, cy, cz, -oz, ox, r, w, ox, oz, px, rgb);
            quad(pose, vc, cx, cy, cz, -oz, ox, w, r, ox, oz, px, rgb);
        }
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, float sx, float sz, float w, float h, float nx, float nz,
                             float px, int rgb) {
        for (int corner = 0; corner < 4; corner++) {
            float u = corner == 0 || corner == 3 ? 1 : -1, v = corner < 2 ? -1 : 1;
            FxDraw.uvVertex(vc, pose, (x + sx * w * u) * px, (y + h * v) * px, (z + sz * w * u) * px, 0.5F, 0.5F, FxDraw.FULL_BRIGHT, rgb, 255, nx, 0, nz);
        }
    }

    /** 裾の先に下げた鈴（1辺1.4ピクセルの箱）。上の端を布の先に合わせて真下へ下げ、布が振れた向きへ少し傾ける。 */
    void bells(PoseStack.Pose pose, VertexConsumer vc, Cloth cloth, int light) {
        int[] at = cloth.bells().at();
        float px = 1 / 16F, half = 0.7F;
        for (int i = 0; i < at.length; i += 2) {
            int row = Math.min(rows, at[i + 1] * rows / cloth.rows());
            point(cloth, a, at[i], row);
            point(cloth, b, at[i] + 1, row);
            v.set(a).add(b).mul(0.5F);
            point(cloth, a, at[i], row - 1);
            point(cloth, b, at[i] + 1, row - 1);
            a.add(b).mul(0.5F);
            // 下（布の向きと真下の間）・外・横
            c.set(v).sub(a).normalize().mul(0.4F).add(0, 0.6F, 0).normalize();
            int k = Math.min(COLUMNS - 1, at[i] * COLUMNS / cloth.columns());
            n.set(outX[k], 0, outZ[k]);
            n.sub(a.set(c).mul(n.dot(c))).normalize();
            b.set(c).cross(n);
            v.add(c.x * (half - 0.25F), c.y * (half - 0.25F), c.z * (half - 0.25F));
            for (int face = 0; face < 6; face++) {
                // 面の向き w と、面の中の横 s・縦 d
                Vector3f w = face < 2 ? n : face < 4 ? b : c, s = face < 2 ? b : n, d = face < 4 ? c : b;
                float sign = face % 2 == 0 ? 1 : -1;
                float u0 = cloth.bells().u() + (face < 4 ? face * 2 : 0), v0 = cloth.bells().v() + (face < 4 ? 2 : 0);
                for (int corner = 0; corner < 4; corner++) {
                    float x1 = corner == 0 || corner == 3 ? -half : half, y1 = corner < 2 ? -half : half;
                    FxDraw.uvVertex(vc, pose, (v.x + w.x * sign * half + s.x * x1 + d.x * y1) * px, (v.y + w.y * sign * half + s.y * x1 + d.y * y1) * px,
                            (v.z + w.z * sign * half + s.z * x1 + d.z * y1) * px, (u0 + (x1 < 0 ? 0 : 2)) / GeneratedAndroidOutfits.WIDTH,
                            (GeneratedAndroidOutfits.LAYER + v0 + (y1 < 0 ? 0 : 2)) / (3F * GeneratedAndroidOutfits.LAYER), light, 0xFFFFFF, 255,
                            w.x * sign, w.y * sign, w.z * sign);
                }
            }
        }
    }

    /** 裾が夜空になる布の、段 row（0〜rows）での染めた色。 */
    private int night(int rgb, int row) {
        float k = Mth.clamp(((float) row / rows - 0.18F) / 0.52F, 0, 1);
        return FxDraw.lerpRgb(rgb, NIGHT, k * k * (3 - 2 * k));
    }

    /** 決めた形を描く。pose は体の根元、layer は絵の層（0 染める・1 染めない・2 光）。 */
    void draw(PoseStack.Pose pose, VertexConsumer vc, Cloth cloth, int layer, int light, int rgb) {
        int stepU = 2;
        for (int column = 0; column < cloth.columns(); column += stepU) {
            for (int row = 0; row < rows; row++) {
                point(cloth, a, column, row);
                point(cloth, b, column + stepU, row);
                float ax = a.x, ay = a.y, az = a.z, bx = b.x, by = b.y, bz = b.z;
                point(cloth, a, column, row + 1);
                point(cloth, b, column + stepU, row + 1);
                // 面の向き（外向き）
                n.set(b.x - ax, b.y - ay, b.z - az).cross(a.x - bx, a.y - by, a.z - bz);
                int k = Math.min(COLUMNS - 1, column * COLUMNS / cloth.columns());
                boolean flip = n.x * outX[k] + n.z * outZ[k] - 0.2F * n.y < 0;
                if (flip) n.negate();
                float len = n.length();
                if (len < 1e-4F) continue;
                n.div(len);
                float u0 = (cloth.u() + column) / (float) GeneratedAndroidOutfits.WIDTH, u1 = (cloth.u() + column + stepU) / (float) GeneratedAndroidOutfits.WIDTH;
                float h = 3F * GeneratedAndroidOutfits.LAYER, top = cloth.v() + layer * GeneratedAndroidOutfits.LAYER;
                float v0 = (top + (float) row * cloth.rows() / rows) / h, v1 = (top + (float) (row + 1) * cloth.rows() / rows) / h;
                float px = 1 / 16F;
                boolean sky = layer == 0 && cloth.stars() > 0;
                int upper = sky ? night(rgb, row) : rgb, lower = sky ? night(rgb, row + 1) : rgb;
                // 光の層は裏面を描かないので、外から見て表になる順に並べる
                FxDraw.uvVertex(vc, pose, ax * px, ay * px, az * px, u0, v0, light, upper, 255, n.x, n.y, n.z);
                if (flip) FxDraw.uvVertex(vc, pose, a.x * px, a.y * px, a.z * px, u0, v1, light, lower, 255, n.x, n.y, n.z);
                else FxDraw.uvVertex(vc, pose, bx * px, by * px, bz * px, u1, v0, light, upper, 255, n.x, n.y, n.z);
                FxDraw.uvVertex(vc, pose, b.x * px, b.y * px, b.z * px, u1, v1, light, lower, 255, n.x, n.y, n.z);
                if (flip) FxDraw.uvVertex(vc, pose, bx * px, by * px, bz * px, u1, v0, light, upper, 255, n.x, n.y, n.z);
                else FxDraw.uvVertex(vc, pose, a.x * px, a.y * px, a.z * px, u0, v1, light, lower, 255, n.x, n.y, n.z);
            }
        }
    }
}
