package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.android.AndroidAccessoryItem;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import java.util.Set;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * アンドロイドの腰の装飾のうち、1.0.0 で足した尻尾4種類（狐・犬・小悪魔・ドラゴン）。
 *
 * <p>背骨の節（長さと曲げ）を根元から順につなぎ、節の境目に置いた角を落とした四角い輪を、面でつないで1枚の皮にする。節ごとに別の箱を
 * 並べないので、曲げても継ぎ目にすき間や重なりができない。節の先が床より下へ行くときは、床に着く向きまで曲げを足す（地面に座ったとき）。
 * 座標は腰の部位の中のピクセルで、下が +y、後ろが +z。描くのは描画スレッドだけなので、背骨の入れ物は使い回す。
 */
final class AndroidTails {
    private static final Set<String> STYLES = Set.of("cat_tail", "fox_tail", "dog_tail", "imp_tail", "dragon_tail");
    /** 腰の上まで掛かる背中の装飾（巻いた尾を、その下へよける）。 */
    private static final Set<String> BEHIND = Set.of("cape", "windup_key", "fairy_wings", "mech_wings");
    private static final float P = 1 / 16F, FLOOR = 23.6F;
    private static final int SIDES = 8, MAX = 13, WHITE = 0xFFFFFF;
    // 皮の面の番号（体の左 +x から、下、右、上の順。奇数は角を落とした斜めの面）
    private static final int UNDER_L = 1, UNDER = 2, UNDER_R = 3, TOP_R = 5, TOP = 6, TOP_L = 7;

    // 輪: {前の輪からの長さ, 幅の半分, 高さの半分, 節の曲げ（度。+ が上）}
    private static final float[][] FOX = {{0, 0.8F, 0.8F, 0}, {1.7F, 1.15F, 1.1F, -36}, {2.1F, 1.9F, 1.75F, 2}, {2.3F, 2.45F, 2.25F, 9}, {2.3F, 2.6F, 2.4F, 13},
            {2.2F, 2.3F, 2.1F, 15}, {1.9F, 1.55F, 1.45F, 13}, {1.6F, 0.5F, 0.5F, 10}};
    // 犬だけは、続けて {低く巻くときの曲げ, 横への巻き（度。+ が体の左）} も持つ。上へ曲げ続けると先が背中に刺さって見えるので、
    // 立ち上げてから横へ巻き、先は手前（後ろ）へ出す
    private static final float[][] DOG = {{0, 1.0F, 0.9F, 0, 0, 0}, {2.1F, 1.45F, 1.3F, 14, -46, 0}, {1.9F, 1.8F, 1.6F, 30, 36, 0}, {2.0F, 1.9F, 1.7F, 34, 46, -10},
            {2.0F, 1.8F, 1.6F, 4, 34, 24}, {2.0F, 1.55F, 1.4F, -14, -8, 46}, {1.9F, 1.15F, 1.05F, -20, -18, 54}, {1.3F, 0.45F, 0.4F, -16, -16, 44}};
    private static final float[][] IMP = {{0, 0.62F, 0.62F, 0}, {1.7F, 0.55F, 0.55F, -54}, {1.7F, 0.5F, 0.5F, 8}, {1.7F, 0.47F, 0.47F, 27}, {1.7F, 0.44F, 0.44F, 32},
            {1.7F, 0.42F, 0.42F, 32}, {1.7F, 0.4F, 0.4F, 26}, {1.7F, 0.38F, 0.38F, 10}, {1.6F, 0.36F, 0.36F, -16}, {1.6F, 0.34F, 0.34F, -20}, {1.4F, 0.32F, 0.32F, 22}};
    private static final float[][] DRAGON = {{0, 1.75F, 1.6F, 0}, {2.0F, 1.85F, 1.7F, -44}, {2.2F, 1.8F, 1.6F, -6}, {2.2F, 1.6F, 1.4F, 2}, {2.2F, 1.35F, 1.2F, 10},
            {2.2F, 1.1F, 0.95F, 14}, {2.2F, 0.85F, 0.75F, 16}, {2.0F, 0.6F, 0.52F, 16}, {1.8F, 0.32F, 0.3F, 12}, {1.0F, 0.1F, 0.1F, 6}};

    /** 皮の面の色: segment は根元から数えた節、side は面の番号。 */
    @FunctionalInterface
    private interface Paint {
        int rgb(int segment, int side);
    }

    private static final Vector3f[] AT = new Vector3f[MAX];
    private static final Quaternionf[] TURN = new Quaternionf[MAX];
    private static final float[] BEND = new float[MAX], SWING = new float[MAX], ALONG = new float[MAX];
    private static final Vector3f[][] RING = new Vector3f[2][SIDES];
    static {
        for (int i = 0; i < MAX; i++) {
            AT[i] = new Vector3f();
            TURN[i] = new Quaternionf();
        }
        for (Vector3f[] ring : RING) for (int k = 0; k < SIDES; k++) ring[k] = new Vector3f();
    }

    private AndroidTails() {}

    /** 後ろへ長く出る尻尾か（マントは、その上で終える短い丈にする）。 */
    static boolean isTail(String waist) {
        return STYLES.contains(waist);
    }

    static boolean draw(String style, RuinAndroid android, AndroidModel model, AndroidSway sway, PoseStack pose, MultiBufferSource buffers,
                        int light, int c, float walk, float age) {
        switch (style) {
            case "fox_tail" -> fox(android, model, sway, pose, buffers, light, c, walk, age);
            case "dog_tail" -> dog(android, model, sway, pose, buffers, light, c, walk, age);
            case "imp_tail" -> imp(android, model, sway, pose, buffers, light, c, walk, age);
            case "dragon_tail" -> dragon(android, model, sway, pose, buffers, light, c, walk, age);
            default -> {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ 形

    /** 狐: 真ん中のふくらんだ太い尾。重さがあるように、根元から先へ遅れてゆっくり振れる。歩くと後ろへ流れる。先は白い。 */
    private static void fox(RuinAndroid android, AndroidModel model, AndroidSway sway, PoseStack pose, MultiBufferSource buffers, int light, int c, float walk, float age) {
        for (int i = 1; i < FOX.length; i++) {
            BEND[i] = FOX[i][3] * (i == 1 ? 1 : 1 - 0.45F * walk) + (i == 1 ? 16 * walk : 0) + 1.6F * Mth.sin(age * 0.045F - i * 0.5F) - 3 * sway.bounce;
            SWING[i] = (2.6F + 2.4F * walk) * Mth.sin(age * (0.055F + 0.05F * walk) - i * 0.42F) + 9 * sway.turn;
        }
        spine(FOX, android, model, 0, false);
        int dark = mix(c, 0x000000, 0.22F), tip = 0xFFF8EC, last = FOX.length - 1;
        skin(FOX, pose, buffers.getBuffer(RenderType.entityCutoutNoCull(AndroidRenderer.Accessories.STRANDS)), light, 0.55F,
                // 毛の境目がまっすぐな線にならないよう、面ごとに1節ずらす
                (i, side) -> i >= last - (side % 2 == 0 ? 2 : 1) ? tip : i == 0 ? dark : side >= UNDER_L && side <= UNDER_R ? mix(c, WHITE, 0.22F) : c);
    }

    /** 犬: 後ろへ立ち上がり、先が横へくるんと巻いた短い尾（先は背中から離す）。内側と先は明るい。小刻みに振り、近くに人がいると速く大きくなる。 */
    private static void dog(RuinAndroid android, AndroidModel model, AndroidSway sway, PoseStack pose, MultiBufferSource buffers, int light, int c, float walk, float age) {
        AndroidKind kind = android.kind();
        // 背中に大きな物があるときは、根元を下げて、その下で巻く
        boolean busy = model.backpack.visible || BEHIND.contains(android.decorStyle(AndroidAccessoryItem.BACK))
                || kind == AndroidKind.KATANA || kind == AndroidKind.GUNNER || kind == AndroidKind.BIT;
        float wag = Mth.sin(sway.wag) * (9 + 13 * sway.glad), lag = Mth.sin(sway.wag - 0.9F) * (2 + 2.5F * sway.glad);
        for (int i = 1; i < DOG.length; i++) {
            BEND[i] = DOG[i][busy ? 4 : 3] + 3 * sway.bounce;
            SWING[i] = DOG[i][5] + (i == 1 ? wag : i < 5 ? lag : 0);
        }
        spine(DOG, android, model, 0, !busy);
        int cream = mix(c, 0xFFF6E6, 0.72F), dark = mix(c, 0x000000, 0.14F);
        skin(DOG, pose, buffers.getBuffer(RenderType.entityCutoutNoCull(AndroidRenderer.Accessories.STRANDS)), light, 0.55F,
                (i, side) -> side >= TOP_R || side <= UNDER_L && i >= 2 || i >= DOG.length - (side % 2 == 0 ? 4 : 3) ? cream : i == 0 ? dark : c);
    }

    /** 小悪魔: 細くて長い尾。横へくねり、ときどき先だけぴくっと跳ねる。先は、ハートに近い形の矢じり。 */
    private static void imp(RuinAndroid android, AndroidModel model, AndroidSway sway, PoseStack pose, MultiBufferSource buffers, int light, int c, float walk, float age) {
        float t = (age + android.getId() * 31) % 110, flick = t < 14 ? 22 * Mth.sin(t / 14 * Mth.PI) * Mth.cos(t * 0.9F) : 0;
        int last = IMP.length - 1;
        for (int i = 1; i <= last; i++) {
            BEND[i] = IMP[i][3] * (i == 1 ? 1 - 0.3F * walk : 1) + 3 * Mth.sin(age * 0.06F - i * 0.6F) + (i > last - 3 ? flick : 0);
            SWING[i] = (9 + 4 * walk) * Mth.sin(age * 0.075F - i * 0.75F) * (i == 1 ? 0.6F : 1) + 5 * sway.turn;
        }
        spine(IMP, android, model, 0, false);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(AndroidRenderer.Accessories.GRAIN));
        int dark = mix(c, 0x000000, 0.22F);
        skin(IMP, pose, vc, light, 0.5F, (i, side) -> i < 2 ? dark : c);
        pose.pushPose();
        pose.translate(AT[last].x * P, AT[last].y * P, AT[last].z * P);
        pose.mulPose(TURN[last]);
        // 平たい矢じり: 真ん中が高く、縁へ薄くなる。片側ずつ、付け根のくぼみ・丸い肩・張った角・先をつなぐ
        float[] z = {0.1F, -0.75F, -0.5F, 0.8F, 3.1F}, x = {0, 0.95F, 1.65F, 1.75F, 0};
        for (int side = -1; side <= 1; side += 2) {
            for (int up = -1; up <= 1; up += 2) {
                for (int k = 0; k < 4; k++) {
                    int rgb = k == 3 && up < 0 ? mix(c, WHITE, 0.12F) : c;
                    boolean ends = k == 0 || k == 3;
                    float ya = up * (k == 0 ? 0.5F : 0.18F), yb = up * (k == 3 ? 0.12F : 0.18F);
                    face(pose, vc, light, rgb, 0, up * 0.55F, 0.9F, side * x[k], ya, z[k], side * x[k + 1], yb, z[k + 1], side * x[k + 1], yb, z[k + 1],
                            0, up, 0, ends ? 0 : 1, 2);
                }
            }
            for (int k = 0; k < 4; k++) {                                 // 縁の厚み
                float ha = k == 0 ? 0.5F : 0.18F, hb = k == 3 ? 0.12F : 0.18F;
                face(pose, vc, light, dark, side * x[k], -ha, z[k], side * x[k + 1], -hb, z[k + 1], side * x[k + 1], hb, z[k + 1], side * x[k], ha, z[k],
                        side, 0, k == 0 ? -1 : 0.2F, 3, 1);
            }
        }
        pose.popPose();
    }

    /** ドラゴン: 根元が太く、先へ細る尾。低い所で大きくゆったり振る。背に小さなとげが並び、腹側は明るい。 */
    private static void dragon(RuinAndroid android, AndroidModel model, AndroidSway sway, PoseStack pose, MultiBufferSource buffers, int light, int c, float walk, float age) {
        for (int i = 1; i < DRAGON.length; i++) {
            BEND[i] = DRAGON[i][3] + (i == 1 ? 10 * walk : 0) + 1.2F * Mth.sin(age * 0.05F - i * 0.5F);
            SWING[i] = (3.4F + 2.2F * walk) * Mth.sin(age * (0.04F + 0.05F * walk) - i * 0.38F) + 7 * sway.turn;
        }
        spine(DRAGON, android, model, 0.5F, false);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(AndroidRenderer.Accessories.GRAIN));
        int belly = mix(c, 0xFFF0CE, 0.68F), band = mix(belly, c, 0.3F), shade = mix(c, 0x000000, 0.16F), thorn = 0xF0E2C2;
        skin(DRAGON, pose, vc, light, 0.52F, (i, side) -> side == UNDER ? (i % 2 == 0 ? belly : band) : side == TOP || i == 0 ? shade : c);
        for (int i = 1; i < DRAGON.length - 1; i++) {                       // とげ: 根元から先へ小さくなる
            float s = 1.15F - 0.1F * i, y = -DRAGON[i][2] + 0.15F, top = y - 0.15F - 1.25F * s, w = 0.42F * s, l = 0.85F * s;
            pose.pushPose();
            pose.translate(AT[i].x * P, AT[i].y * P, AT[i].z * P);
            pose.mulPose(TURN[i]);
            for (int side = -1; side <= 1; side += 2) {
                face(pose, vc, light, thorn, side * w, y, -l, side * w, y, l, 0, top, l * 0.9F, 0, top, l * 0.9F, side, -0.3F, 0, 1, 1);
                face(pose, vc, light, mix(thorn, 0x000000, 0.12F), -w, y, side * l, w, y, side * l, 0, top, l * 0.9F, 0, top, l * 0.9F, 0, -0.3F, side, 2, 2);
            }
            pose.popPose();
        }
    }

    // ------------------------------------------------------------------ 背骨と皮

    /**
     * 背骨を置く（BEND と SWING に、節ごとの曲げと横の振れを入れてから呼ぶ）。根元は腰の後ろで、服や機械の外へ出す。
     * 床に着いて起こした角度は、その先の上への曲げから引くので、尾は床に沿って伸び、先だけが上がる。curl なら引かない（巻いた形を保つ）。
     */
    private static void spine(float[][] rings, RuinAndroid android, AndroidModel model, float deep, boolean curl) {
        float out = model.room.tail();
        // 換装型は、右へ巻き上がる自分の尾の左どなり、放電型は腰の機械の外から生やす
        boolean fox = android.kind() == AndroidKind.SHIFT;
        AT[0].set(fox ? 2.6F : 0, -1.5F - 0.7F * out, 2 + out - deep + (fox ? -0.6F : android.kind() == AndroidKind.SPARK ? 2.3F : 0));
        Quaternionf q = new Quaternionf().rotationY(fox ? 38 * Mth.DEG_TO_RAD : 0);
        var h = model.hips;
        Matrix4f root = new Matrix4f().translate(h.x, h.y, h.z).rotateZYX(h.zRot, h.yRot, h.xRot);
        Vector3f p = new Vector3f();
        ALONG[0] = 0;
        float lifted = 0;
        for (int i = 1; i < rings.length; i++) {
            float len = rings[i][0], thick = rings[i][2], less = curl ? 0 : Mth.clamp(BEND[i], 0, lifted);
            lifted -= less;
            q.rotateY(SWING[i] * Mth.DEG_TO_RAD).rotateX((BEND[i] - less) * Mth.DEG_TO_RAD);
            for (int k = 0; k < 30; k++) {
                q.transform(p.set(0, 0, len)).add(AT[i - 1]);
                float y = root.transformPosition(p.x, p.y, p.z, new Vector3f()).y;
                if (y + thick <= FLOOR || k > 0 && y < root.transformPosition(AT[i - 1], new Vector3f()).y - len * 0.9F) break;
                q.rotateX(6 * Mth.DEG_TO_RAD);
                lifted += 6;
            }
            AT[i].set(p);
            TURN[i].set(q);
            ALONG[i] = ALONG[i - 1] + len;
        }
        // 輪の向きは、前後の節の真ん中（継ぎ目の太さがそろう）。両端は節の向きのまま
        TURN[0].set(TURN[1]);
        for (int i = 1; i < rings.length - 1; i++) TURN[i].slerp(TURN[i + 1], 0.5F);
    }

    private static void ring(Vector3f[] ring, int i, float w, float h, float cut) {
        for (int k = 0; k < SIDES; k++) {
            boolean flank = k == 0 || k == 1 || k == 4 || k == 5;
            float x = k < 3 || k == 7 ? 1 : -1, y = k >= 1 && k <= 4 ? 1 : -1;
            TURN[i].transform(ring[k].set(x * w * (flank ? 1 : cut), y * h * (flank ? cut : 1), 0)).add(AT[i]);
        }
    }

    private static void skin(float[][] rings, PoseStack pose, VertexConsumer vc, int light, float cut, Paint paint) {
        Vector3f[] a = RING[0], b = RING[1];
        ring(a, 0, rings[0][1], rings[0][2], cut);
        cap(pose, vc, light, paint.rgb(0, TOP), a, 1, 0);
        for (int i = 1; i < rings.length; i++) {
            ring(b, i, rings[i][1], rings[i][2], cut);
            Vector3f mid = AT[i - 1].add(AT[i], new Vector3f()).mul(0.5F);
            for (int k = 0; k < SIDES; k++) {
                int n = (k + 1) % SIDES;
                Vector3f p = a[k], q = a[n], r = b[n], s = b[k];
                float cx = (p.x + q.x + r.x + s.x) / 4 - mid.x, cy = (p.y + q.y + r.y + s.y) / 4 - mid.y, cz = (p.z + q.z + r.z + s.z) / 4 - mid.z;
                quad(pose, vc, light, paint.rgb(i - 1, k), p, q, r, s, cx, cy, cz, k * 3.7F, p.distance(q), s.distance(r), ALONG[i - 1], ALONG[i]);
            }
            Vector3f[] swap = a;
            a = b;
            b = swap;
        }
        int end = rings.length - 1;
        cap(pose, vc, light, paint.rgb(end - 1, TOP), a, end - 1, end);
    }

    /** 端のふた（from の輪から to の輪へ向かう向きが表）。 */
    private static void cap(PoseStack pose, VertexConsumer vc, int light, int rgb, Vector3f[] ring, int from, int to) {
        Vector3f n = AT[to].sub(AT[from], new Vector3f());
        for (int k = 1; k < SIDES - 1; k += 2) {
            quad(pose, vc, light, rgb, ring[0], ring[k], ring[k + 1], ring[(k + 2) % SIDES], n.x, n.y, n.z, k, 1, 1, 0, 1);
        }
    }

    private static final Vector3f A = new Vector3f(), B = new Vector3f(), C = new Vector3f(), D = new Vector3f();

    private static void face(PoseStack pose, VertexConsumer vc, int light, int rgb, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz, float u, float size) {
        quad(pose, vc, light, rgb, A.set(ax, ay, az), B.set(bx, by, bz), C.set(cx, cy, cz), D.set(dx, dy, dz), nx, ny, nz, u, size, size, 0, size);
    }

    /** 平らな面1枚。(nx, ny, nz) はおおよその外向きで、面の向きの表裏をそろえるのに使う。絵は 1ピクセルに1ドット。 */
    private static void quad(PoseStack pose, VertexConsumer vc, int light, int rgb, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                             float nx, float ny, float nz, float u, float wide0, float wide1, float v0, float v1) {
        float ex = c.x - a.x, ey = c.y - a.y, ez = c.z - a.z, fx = d.x - b.x, fy = d.y - b.y, fz = d.z - b.z;
        float x = ey * fz - ez * fy, y = ez * fx - ex * fz, z = ex * fy - ey * fx, len = Mth.sqrt(x * x + y * y + z * z);
        if (len < 1e-5F) return;
        if (x * nx + y * ny + z * nz < 0) len = -len;
        x /= len;
        y /= len;
        z /= len;
        PoseStack.Pose p = pose.last();
        float k = 1 / 32F;
        FxDraw.uvVertex(vc, p, a.x * P, a.y * P, a.z * P, u * k, v0 * k, light, rgb, 255, x, y, z);
        FxDraw.uvVertex(vc, p, b.x * P, b.y * P, b.z * P, (u + wide0) * k, v0 * k, light, rgb, 255, x, y, z);
        FxDraw.uvVertex(vc, p, c.x * P, c.y * P, c.z * P, (u + wide1) * k, v1 * k, light, rgb, 255, x, y, z);
        FxDraw.uvVertex(vc, p, d.x * P, d.y * P, d.z * P, u * k, v1 * k, light, rgb, 255, x, y, z);
    }

    private static int mix(int a, int b, float k) {
        return FxDraw.lerpRgb(a, b, k);
    }
}
