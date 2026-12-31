package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import java.util.Set;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * アンドロイドの装飾のうち、1.0.0 で足した物（尻尾は {@link AndroidTails}）と、丸みを {@link Lathe} で作る物の形（ほかは {@link AndroidRenderer} の Accessories）。
 * 座標は体の部位の中のピクセル（1/16 ブロック）で、下が +y、前が -z、体の左が +x。
 *
 * <p>描くのは描画スレッドだけなので、1つを使い回す。{@link #draw} が、その装飾の色・時刻・揺れを入れてから形を描く。
 */
final class AndroidDecorations {
    private static final AndroidDecorations INSTANCE = new AndroidDecorations();
    private static final float P = 1 / 16F;
    private static final int METAL = 0x3A4150, STEEL = 0xB8C0CC, LAMP = 0x7FE8FF, GOLD = 0xF0C24A, GOLD_SH = 0xB07F28, WHITE = 0xFFFFFF, INK = 0x2A2430;
    /** 着けている間、換装型の狐の耳を隠す頭の装飾（耳が4つにならないように。魔女の帽子は、とんがりの途中から耳の先だけが出てしまうため）。 */
    private static final Set<String> HIDES_FOX_EARS = Set.of("cat_ears", "bunny_ears", "deer_antlers", "dog_ears", "bear_ears", "fox_ears", "imp_horns",
            "dragon_horns", "space_helmet", "witch_hat");
    /** かぶっている間、アホ毛を中にしまう帽子。 */
    private static final Set<String> HIDES_AHOGE = Set.of("beret", "witch_hat", "straw_hat", "casquette", "mini_top_hat", "bunny_ears");
    /** 振りかぶった道具が当たりやすい、大きな頭の装飾。 */
    private static final Set<String> WIDE_ON_HEAD = Set.of("beret", "witch_hat", "straw_hat", "casquette", "space_helmet", "diamond_tiara", "bunny_ears", "deer_antlers",
            "dragon_horns");
    /** 顔の前へ出る装飾。 */
    private static final Set<String> COVERS_EYES = Set.of("glasses", "heart_glasses", "visor", "monocle");

    private PoseStack pose;
    private VertexConsumer vc;
    private MultiBufferSource buffers;
    private RuinAndroid android;
    private AndroidModel model;
    private AndroidSway sway;
    private int light, c, dark, pale;
    private float walk, age, swing;

    private AndroidDecorations() {}

    static boolean hidesFoxEars(String head) {
        return HIDES_FOX_EARS.contains(head);
    }

    /** 換装型の狐の耳を持ち上げる量（ピクセル。ふくらんだ帽子の上に耳を出す）。 */
    static float foxEarLift(String head) {
        return head.equals("casquette") ? 2.6F : head.equals("straw_hat") ? 3.4F : head.equals("beret") ? 1.5F : 0;
    }

    static boolean hidesAhoge(String head) {
        return HIDES_AHOGE.contains(head);
    }

    static boolean wideOnHead(String head) {
        return WIDE_ON_HEAD.contains(head);
    }

    static boolean coversEyes(String face) {
        return COVERS_EYES.contains(face);
    }

    /** 装飾 style を描く（知らない名前なら false）。pose は着ける部位まで積んであり、vc は布や木の模様の描き込み先。 */
    static boolean draw(String style, RuinAndroid android, AndroidModel model, PoseStack pose, VertexConsumer vc, MultiBufferSource buffers,
                        int light, int color, float walk, float age, float limbSwing, float partialTick) {
        AndroidDecorations d = INSTANCE;
        d.android = android;
        d.model = model;
        d.pose = pose;
        d.vc = vc;
        d.buffers = buffers;
        d.light = light;
        d.c = color;
        d.dark = mix(color, 0x000000, 0.25F);
        d.pale = mix(color, WHITE, 0.45F);
        d.walk = walk;
        d.age = age;
        d.swing = limbSwing;
        d.sway = AndroidSway.of(android, partialTick, limbSwing, walk);
        try {
            return d.shape(style);
        } finally {
            d.android = null;
            d.model = null;
            d.pose = null;
            d.vc = null;
            d.buffers = null;
            d.sway = null;
        }
    }

    private boolean shape(String style) {
        switch (style) {
            case "orbit_ring" -> orbitRing();
            case "space_helmet" -> spaceHelmet();
            case "mini_top_hat" -> miniTopHat();
            case "casquette" -> casquette();
            case "beret" -> beret();
            case "witch_hat" -> witchHat();
            case "straw_hat" -> strawHat();
            case "bunny_tail" -> bunnyTail();
            case "umbrella" -> umbrella();
            case "deer_antlers" -> deerAntlers();
            case "dog_ears" -> dogEars();
            case "bear_ears" -> bearEars();
            case "fox_ears" -> foxEars();
            case "imp_horns" -> impHorns();
            case "dragon_horns" -> dragonHorns();
            case "fox_mask" -> foxMask();
            case "lollipop" -> lollipop();
            case "windup_key" -> windupKey();
            case "shoulder_chick" -> shoulderChick();
            case "cape" -> cape();
            case "starry_capelet" -> starryCapelet();
            case "ruffle_collar" -> ruffleCollar();
            case "test_tube_belt" -> testTubeBelt();
            case "strawberry_pochette" -> strawberryPochette();
            case "black_hole_bottle" -> blackHoleBottle();
            case "sheep_pillow" -> sheepPillow();
            default -> {
                return AndroidTails.draw(style, android, model, sway, pose, buffers, light, c, walk, age);
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ 部品

    private static int mix(int a, int b, float k) {
        return FxDraw.lerpRgb(a, b, k);
    }

    private void b(float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
        FxDraw.texBox(pose, vc, x0 * P, y0 * P, z0 * P, x1 * P, y1 * P, z1 * P, light, rgb, 255);
    }

    /** いつも明るい箱。 */
    private void lamp(float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
        FxDraw.texBox(pose, vc, x0 * P, y0 * P, z0 * P, x1 * P, y1 * P, z1 * P, FxDraw.FULL_BRIGHT, rgb, 255);
    }

    /** 三角柱（前の面は x・y の三角、z0 から z1 へ）。 */
    private void tri(float ax, float ay, float bx, float by, float cx, float cy, float z0, float z1, float backScale, int rgb) {
        FxDraw.prism(pose, vc, ax * P, ay * P, bx * P, by * P, cx * P, cy * P, z0 * P, z1 * P, backScale, light, rgb);
    }

    /** 透ける箱（最後に描く）。 */
    private void glass(VertexConsumer pane, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int alpha) {
        FxDraw.box(pose, pane, x0 * P, y0 * P, z0 * P, x1 * P, y1 * P, z1 * P, light, rgb, alpha);
    }

    private VertexConsumer translucent() {
        return buffers.getBuffer(Glass.TYPE);
    }

    /** ろくろの形を、今の位置に描く。 */
    private void turn(Lathe shape, int rgb) {
        shape.draw(pose, vc, light, rgb);
    }

    private void turn(Lathe shape, Lathe.Paint paint) {
        shape.draw(pose, vc, light, 255, paint);
    }

    /** ろくろの軸を前後（z）へ倒す。形の +y が後ろ（+z）になり、輪は後ろから前へ並べる。 */
    private void lieZ() {
        turnX(90);
    }

    // 丸い物は、帽子と同じく、角を斜めに落とした箱（8面・1〜3段）にする。面を増やして丸くしすぎない
    /** 半径1の玉。 */
    private static final Lathe BALL = new Lathe(8, new float[]{0.92F, 0.62F, 0.62F, 3.5F}, new float[]{0.5F, 1, 1, 3.5F}, new float[]{-0.5F, 1, 1, 3.5F},
            new float[]{-0.92F, 0.62F, 0.62F, 3.5F});
    /** 半径1・厚み1の、ふちを落とした八角の板（厚みは軸の向き）と、長さ1の角を落とした棒（0〜1）。 */
    private static final Lathe DISC = new Lathe(8, new float[]{0.5F, 0.86F, 0.86F}, new float[]{0.28F, 1, 1}, new float[]{-0.28F, 1, 1},
            new float[]{-0.5F, 0.86F, 0.86F});
    private static final Lathe ROD = new Lathe(8, new float[]{1, 1, 1, 4}, new float[]{0, 1, 1, 4});

    /** 斜めの面で丸めた玉（x・y・z の半分の大きさ）。 */
    private void ball(float x, float y, float z, float rx, float ry, float rz, int rgb) {
        at(x, y, z);
        pose.scale(rx, ry, rz);
        turn(BALL, rgb);
        pose.popPose();
    }

    /** 前後に伸びる丸棒（半径 r、z0〜z1）。 */
    private void rod(float r, float z0, float z1, int rgb) {
        at(0, 0, z0);
        lieZ();
        pose.scale(r, z1 - z0, r);
        turn(ROD, rgb);
        pose.popPose();
    }

    /** 4つの角で決まる平らな面（ピクセル単位）。a・b・c・d は、表から見て左回り（下が +y）。 */
    private void quad(float[] a, float[] b, float[] c, float[] d, int rgb, int light) {
        Vector3f n = new Vector3f(c[0] - a[0], c[1] - a[1], c[2] - a[2]).cross(d[0] - b[0], d[1] - b[1], d[2] - b[2]);
        if (n.lengthSquared() < 1e-8F) return;
        n.normalize();
        float u = Math.floorMod((int) (a[0] * 3 + a[1] * 5), 24) / 32F, v = Math.floorMod((int) (a[2] * 4 + a[1]), 24) / 32F, k = 2 / 32F;
        FxDraw.uvVertex(vc, pose.last(), a[0] * P, a[1] * P, a[2] * P, u, v, light, rgb, 255, n.x, n.y, n.z);
        FxDraw.uvVertex(vc, pose.last(), b[0] * P, b[1] * P, b[2] * P, u + k, v, light, rgb, 255, n.x, n.y, n.z);
        FxDraw.uvVertex(vc, pose.last(), c[0] * P, c[1] * P, c[2] * P, u + k, v + k, light, rgb, 255, n.x, n.y, n.z);
        FxDraw.uvVertex(vc, pose.last(), d[0] * P, d[1] * P, d[2] * P, u, v + k, light, rgb, 255, n.x, n.y, n.z);
    }

    /** y を軸にした輪（半径 r、帯の幅 thick、高さ y0〜y1、parts 本の箱）。 */
    private void hoop(float r, float thick, float y0, float y1, int parts, boolean lit, int rgb) {
        float half = r * (float) Math.tan(Math.PI / parts) + 0.02F;
        for (int i = 0; i < parts; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(Mth.TWO_PI * i / parts));
            float in = i % 2 * 0.02F;                       // 隣と重なる角の上下の面を、同じ平面にしない（ちらつく）
            if (lit) lamp(-half, y0 + in, r - thick, half, y1 - in, r, rgb);
            else b(-half, y0 + in, r - thick, half, y1 - in, r, rgb);
            pose.popPose();
        }
    }

    private void at(float x, float y, float z) {
        pose.pushPose();
        pose.translate(x * P, y * P, z * P);
    }

    private void turnX(float degrees) {
        pose.mulPose(Axis.XP.rotationDegrees(degrees));
    }

    private void turnY(float degrees) {
        pose.mulPose(Axis.YP.rotationDegrees(degrees));
    }

    private void turnZ(float degrees) {
        pose.mulPose(Axis.ZP.rotationDegrees(degrees));
    }

    /** ときどき（period tick ごと、offset ずらして）length tick だけ 0→1→0 と動く。 */
    private float now(float period, float offset, float length) {
        float t = (age + offset + android.getId() * 31) % period;
        return t < length ? Mth.sin(t / length * Mth.PI) : 0;
    }

    /** 点の光（瞬く星）。1つずつ明るさの波をずらす。 */
    private int twinkle(int rgb, int seed) {
        float k = 0.5F + 0.5F * Mth.sin(age * (0.07F + seed % 5 * 0.02F) + seed * 2.4F);
        return mix(rgb, WHITE, k * k);
    }

    // ------------------------------------------------------------------ 頭（頭の箱: x -4〜4、y -8〜0、z -3.5〜3.5。髪の殻は 0.45 大きい）

    private static final Lathe PLANET = new Lathe(8, new float[]{0.95F, 0.55F, 0.55F, 3.2F}, new float[]{0.48F, 0.98F, 0.98F, 3.2F},
            new float[]{0.14F, 0.98F, 0.98F, 3.2F}, new float[]{-0.2F, 0.98F, 0.98F, 3.2F}, new float[]{-0.48F, 0.98F, 0.98F, 3.2F},
            new float[]{-0.95F, 0.55F, 0.55F, 3.2F});

    /** 軌道リング: 頭上に傾いて浮かぶ細い光の輪と、輪に沿って回る小さな惑星2つ（片方は自分の輪を持つ）。 */
    private void orbitRing() {
        boolean halo = android.kind() == AndroidKind.SCYTHE;           // 頭の後ろの光輪より上へ
        at(0, (halo ? -14.2F : -12.0F) + 0.35F * Mth.sin(age * 0.07F), halo ? -1.2F : 0);
        turnZ(13);
        turnX(-11 + 2 * Mth.sin(age * 0.045F));
        hoop(5.2F, 0.42F, -0.2F, 0.2F, 12, true, c);
        hoop(4.45F, 0.16F, -0.08F, 0.08F, 12, true, mix(c, WHITE, 0.45F));
        for (int i = 0; i < 8; i++) {                                    // 目盛り
            pose.pushPose();
            turnY(i * 45 + age * 0.4F);
            lamp(-0.12F, -0.12F, 4.4F, 0.12F, 0.12F, 5.3F, mix(c, WHITE, 0.3F));
            pose.popPose();
        }
        pose.pushPose();
        turnY(age * 2.4F);
        at(0, 0, 5.0F);
        turnZ(24);
        pose.pushPose();
        pose.scale(1.25F, 1.25F, 1.25F);
        turn(PLANET, (segment, i) -> segment == 2 || segment == 5 ? 0xA9D3F7 : segment < 1 ? 0x4A82C6 : 0x5C9BE0);          // 縞
        pose.popPose();
        hoop(2.05F, 0.45F, -0.07F, 0.07F, 8, false, 0xE8D9B0);
        pose.popPose();
        pose.popPose();
        pose.pushPose();
        turnY(180 - age * 1.0F + 0);
        at(0, 0, 4.9F);
        turnZ(-18);
        pose.scale(0.86F, 0.86F, 0.86F);
        turn(PLANET, (segment, i) -> segment >= 4 ? 0xF6E3D6 : segment == 2 ? 0xC9603F : 0xE07A5A);          // 極の白い冠
        pose.popPose();
        pose.popPose();
        pose.popPose();
    }

    /** ヘルメットの窓の、斜めの面までの長さ（{@link #BUBBLE} の形から決まる）。 */
    private static final float SHINE_Z = 7.27F;

    private static final Lathe EARPIECE = new Lathe(8, new float[]{0.35F, 1.75F, 1.75F, 2.6F}, new float[]{-0.65F, 1.75F, 1.75F, 2.6F},
            new float[]{-1.15F, 1.25F, 1.25F, 2.6F});
    private static final Lathe HEADLAMP = new Lathe(8, new float[]{-0.3F, 0.4F, 0.4F, 3}, new float[]{-1.1F, 0.62F, 0.62F, 3},
            new float[]{-2.75F, 0.62F, 0.62F, 3}, new float[]{-3.4F, 0.78F, 0.78F, 3});

    /** 宇宙飛行士のヘルメット: 透明な窓、首の輪、両耳の機械（前を照らす灯り）と、小さなアンテナ。 */
    private void spaceHelmet() {
        boolean fox = android.kind() == AndroidKind.SHIFT;
        at(0, 0, 0.3F);
        hoop(5.6F, 0.9F, -1.15F, 0.25F, 8, false, c);                    // 首の輪
        hoop(5.75F, 0.5F, -0.7F, -0.35F, 8, false, mix(c, 0x000000, 0.35F));
        hoop(5.35F, 0.5F, 0.25F, 0.6F, 8, false, METAL);
        for (int i = -1; i <= 1; i++) {
            lamp(i * 1.1F - 0.3F, -0.68F, -5.85F, i * 1.1F + 0.3F, -0.38F, -5.6F, i == 0 ? 0xFF7A5C : LAMP);
        }
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.scale(side, 1, 1);
            at(6.1F, -5.2F, 0);
            turnZ(90);
            turn(EARPIECE, (segment, i) -> segment < 1 ? c : METAL);       // 耳の機械
            pose.popPose();
            at(6.85F, -5.6F, 0);                                          // 前を照らす灯り
            lieZ();
            turn(HEADLAMP, (segment, i) -> segment < 2 ? c : METAL);
            pose.translate(0, -3.42F * P, 0);
            pose.scale(0.58F, 0.16F, 0.58F);
            DISC.draw(pose, vc, FxDraw.FULL_BRIGHT, 0xFFF6D0);
            pose.popPose();
            pose.popPose();
        }
        at(-6.7F, -6.6F, 0.4F);                                             // アンテナ（右）
        turnZ(-14);
        b(-0.16F, -4.4F, -0.16F, 0.16F, 0, 0.16F, STEEL);
        b(-0.4F, -0.5F, -0.4F, 0.4F, 0.3F, 0.4F, METAL);
        at(0, -4.75F, 0);
        pose.scale(0.58F, 0.58F, 0.58F);
        BALL.draw(pose, vc, FxDraw.FULL_BRIGHT, (int) age / 12 % 3 == 0 ? 0xFFB0A0 : 0xC23A2E);
        pose.popPose();
        pose.popPose();
        if (fox) {                                                        // 狐の耳のぶんのふくらみ
            for (int side = -1; side <= 1; side += 2) {
                at(side * 4.75F, -10.55F, 0);
                turnZ(side * 34);
                int inner = mix(c, 0x9ED8AE, 0.6F);
                b(-1.7F, -0.9F, -0.8F, 1.7F, 0.7F, 0.8F, c);              // 先へ細る直方体の段
                b(-1.15F, -2.2F, -0.72F, 1.15F, -0.8F, 0.72F, c);
                b(-0.6F, -3.4F, -0.64F, 0.6F, -2.1F, 0.64F, c);
                b(-1.0F, -0.8F, -0.95F, 1.0F, 0.3F, -0.7F, inner);
                b(-0.6F, -1.9F, -0.87F, 0.6F, -0.75F, -0.65F, inner);
                pose.popPose();
            }
        }
        bubble();
        pose.popPose();
    }

    /** 窓: 角を斜めに落とした箱の形のガラス（下は首の輪の中まで）。 */
    private static final Lathe BUBBLE = new Lathe(8, new float[]{-0.2F, 4.9F, 4.9F, 3.6F}, new float[]{-1.9F, 6.35F, 6.35F, 3.6F},
            new float[]{-8.9F, 6.35F, 6.35F, 3.6F}, new float[]{-11.7F, 4, 4, 3.6F});

    /** 透明な窓: 横を向いた面ほど濃いガラスと、明るい縁。こちらを向いた面だけを描き、左前の斜めの面に光の映り込みを置く。 */
    private void bubble() {
        VertexConsumer pane = translucent();
        PoseStack.Pose last = pose.last();
        Vector3f eye = new Vector3f();
        BUBBLE.faces(last, (n, center, corners) -> {
            float toward = facing(last, n, center, eye);
            if (toward <= 0.02F) return;
            float rim = 1 - toward;
            int alpha = (int) (20 + 120 * rim * rim);
            for (Vector3f v : corners) FxDraw.uvVertex(pane, last, v.x, v.y, v.z, 0.5F, 0.5F, light, 0xDDF1FF, alpha, n.x, n.y, n.z);
        });
        edges(pane, BUBBLE, 90);
        // 映り込み（左前の斜めの面の、髪の高さに太い筋と細い筋）
        pose.pushPose();
        turnY(45);
        shine(pane, -1.1F, -8.5F, -0.2F, -5.9F, 95);
        shine(pane, 0.25F, -8.5F, 0.6F, -6.8F, 70);
        shine(pane, -1.1F, -5.5F, -0.2F, -4.9F, 70);
        pose.popPose();
    }

    /** ガラスの面の縁の太さ（面の真ん中までの長さとの比）。 */
    private static final float EDGE = 0.09F;

    /** 角ばったガラスの、こちらを向いた側面の縁に明るい線を引く（ガラスのブロックの縁のように、形が分かる）。 */
    private void edges(VertexConsumer pane, Lathe shape, int alpha) {
        PoseStack.Pose last = pose.last();
        Vector3f eye = new Vector3f(), middle = new Vector3f();
        shape.faces(last, (n, center, corners) -> {
            if (n.y < -0.99F || facing(last, n, center, eye) <= 0.02F) return;      // ふたは何枚かに分かれているので、縁を引かない
            middle.set(corners[0]).add(corners[1]).add(corners[2]).add(corners[3]).mul(0.25F);
            for (int k = 0; k < 4; k++) {
                Vector3f a = corners[k], b = corners[(k + 1) % 4];
                edge(pane, last, a, middle, 0, n, alpha);
                edge(pane, last, b, middle, 0, n, alpha);
                edge(pane, last, b, middle, EDGE, n, alpha);
                edge(pane, last, a, middle, EDGE, n, alpha);
            }
        });
    }

    /** ガラスの縁の1点: 面の角 p を、真ん中へ k だけ寄せる。 */
    private void edge(VertexConsumer pane, PoseStack.Pose last, Vector3f p, Vector3f middle, float k, Vector3f n, int alpha) {
        FxDraw.uvVertex(pane, last, Mth.lerp(k, p.x, middle.x) + n.x * 0.001F, Mth.lerp(k, p.y, middle.y) + n.y * 0.001F, Mth.lerp(k, p.z, middle.z) + n.z * 0.001F,
                0.5F, 0.5F, light, 0xF2FAFF, alpha, n.x, n.y, n.z);
    }

    /** 斜めの面のすぐ外に置く、縦の光の筋。 */
    private void shine(VertexConsumer pane, float x0, float y0, float x1, float y1, int alpha) {
        FxDraw.box(pose, pane, x0 * P, y0 * P, -SHINE_Z * P, x1 * P, y1 * P, (-SHINE_Z + 0.02F) * P, FxDraw.FULL_BRIGHT, WHITE, alpha);
    }

    /** 面の向き n（形の中の向き）が、見ている側をどれだけ向いているか（-1〜1）。corner は見る人からの位置。 */
    private static float facing(PoseStack.Pose last, Vector3f n, Vector3f corner, Vector3f eye) {
        last.normal().transform(n.x, n.y, n.z, eye);
        if (AndroidRenderer.inGui) return eye.z;
        return -eye.dot(corner) / Math.max(1e-4F, corner.length());
    }

    /** つば（裏から、反った縁を回って表へ）、上ほど少し広い筒、リボン。 */
    private static final Lathe TOP_HAT_BRIM = new Lathe(8, new float[]{0.05F, 1.4F, 1.4F, 3}, new float[]{0.05F, 2.4F, 2.3F, 3},
            new float[]{-0.5F, 3, 2.65F, 3}, new float[]{-0.6F, 2.8F, 2.5F, 3}, new float[]{-0.36F, 2.2F, 2.1F, 3}, new float[]{-0.36F, 1.3F, 1.3F, 3});
    private static final Lathe TOP_HAT = new Lathe(8, new float[]{-0.3F, 1.5F, 1.5F, 3}, new float[]{-4.05F, 1.88F, 1.88F, 3},
            new float[]{-4.05F, 1.62F, 1.62F, 3}, new float[]{-3.9F, 1.55F, 1.55F, 3});
    private static final Lathe TOP_HAT_RIBBON = new Lathe(8, new float[]{-0.35F, 1.7F, 1.7F, 3}, new float[]{-1.5F, 1.78F, 1.78F, 3});

    /** ミニシルクハット: 頭の横に斜めに載る小さな黒い帽子。染まるのは巻いたリボンと蝶結び。横に、回る小さな歯車。 */
    private void miniTopHat() {
        boolean fox = android.kind() == AndroidKind.SHIFT;
        int felt = 0x2B2833, edge = 0x3D3947;
        // 髪留めや房と重ならない側（サイドテールの反対）の前寄り
        float side = -model.hairSide;
        at(side * (fox ? 0.4F : 2.1F), -8.35F, fox ? -1.6F : -1.0F);
        turnZ(side * (fox ? 6 : 17));
        turnX(-7);
        turn(TOP_HAT_BRIM, (segment, i) -> segment == 2 ? edge : felt);
        turn(TOP_HAT, (segment, i) -> segment > 0 ? edge : felt);
        turn(TOP_HAT_RIBBON, c);
        pose.pushPose();                                                // 前の蝶結び
        turnY(side * 8);
        pose.translate(-side * 0.3F * P, -0.95F * P, -1.95F * P);
        turnZ(-8);
        for (int s = -1; s <= 1; s += 2) {
            tri(0, 0, s * 1.55F, -0.95F, s * 1.55F, 0.75F, -0.2F, 0.2F, 1, c);
            tri(s * 0.1F, 0.1F, s * 0.45F, 0.1F, s * 0.95F, 1.75F, -0.12F, 0.16F, 1, dark);
        }
        b(-0.35F, -0.4F, -0.35F, 0.35F, 0.4F, 0.22F, pale);
        pose.popPose();
        pose.pushPose();                                                // 歯車
        turnY(-side * 45);                                              // 斜めの面に載せる
        pose.translate(0, -1.0F * P, -2.05F * P);
        turnZ(age * 1.6F);
        gear(0.75F, 0.3F, 8, GOLD, GOLD_SH);
        pose.popPose();
        pose.popPose();
    }

    /** 前を向いた歯車（半径 r、厚み depth、歯の数 teeth）。 */
    private void gear(float r, float depth, int teeth, int rgb, int hub) {
        for (int i = 0; i < teeth / 2; i++) {
            pose.pushPose();
            turnZ(i * 360F / teeth);
            b(-0.17F * r / 0.75F, -r * 1.35F, -depth / 2 + 0.001F * i, 0.17F * r / 0.75F, r * 1.35F, depth / 2 - 0.001F * i, rgb);
            pose.popPose();
        }
        for (int i = 0; i < 2; i++) {
            pose.pushPose();
            turnZ(i * 45);
            b(-0.72F * r, -0.72F * r, -depth / 2 - 0.03F - 0.01F * i, 0.72F * r, 0.72F * r, depth / 2 + 0.01F * i, rgb);
            pose.popPose();
        }
        b(-0.3F * r, -0.3F * r, -depth / 2 - 0.12F, 0.3F * r, 0.3F * r, depth / 2, hub);
    }

    /** キャスケット: 8枚はぎのふっくらした布帽子。後ろへ少し寝かせてかぶり、前に短いつば、てっぺんに布のボタン。 */
    private void casquette() {
        int seam = mix(c, 0x000000, 0.08F), deep = mix(c, 0x000000, 0.2F), light = mix(c, WHITE, 0.1F);
        at(0, -7.75F, 0.15F);
        turnX(-6);
        turnZ(-4);
        // 8枚のはぎは、1枚おきに少し色を変えて見せる
        turn(CASQUETTE, (segment, i) -> {
            if (segment < 1) return deep;
            int cloth = segment >= 3 ? light : c;
            return segment == 1 ? seam : (i & 1) == 0 ? cloth : mix(cloth, 0x000000, 0.1F);
        });
        turn(CASQUETTE_BUTTON, deep);
        pose.pushPose();                                                // つば
        pose.translate(0, -0.25F * P, -4.1F * P);
        turnX(17);
        peak(light, deep, seam);
        pose.popPose();
        for (int s = -1; s <= 1; s += 2) {                                // つばの付け根のボタン
            b(s * 3.75F - 0.4F, -0.95F, -4.8F, s * 3.75F + 0.4F, -0.15F, -4.2F, GOLD);
        }
        pose.popPose();
    }

    /** 帽子の前のつば: 角を落とした台形に張り出し、両端が少し下がる。表・裏・ふち・縫い目。 */
    private void peak(int top, int under, int stitch) {
        float[][] prev = null;
        for (int degrees : new int[]{-90, -42, 42, 90}) {
            float a = degrees * Mth.DEG_TO_RAD, x = Mth.sin(a), z = Mth.cos(a), drop = 0.45F * x * x;
            float[][] line = {{3.7F * x, -0.2F + drop, 0.9F}, {4.15F * x, -0.05F + drop, 0.55F - 3.65F * z}, {4.1F * x, 0.3F + drop, 0.55F - 3.55F * z},
                    {3.7F * x, 0.2F + drop, 0.9F}, {Mth.lerp(0.78F, 3.7F, 4.15F) * x, -0.12F + drop, Mth.lerp(0.78F, 0.9F, 0.55F - 3.65F * z)},
                    {Mth.lerp(0.86F, 3.7F, 4.15F) * x, -0.1F + drop, Mth.lerp(0.86F, 0.9F, 0.55F - 3.65F * z)}};
            if (prev != null) {
                quad(line[0], prev[0], prev[1], line[1], top, light);
                quad(line[1], prev[1], prev[2], line[2], stitch, light);
                quad(line[2], prev[2], prev[3], line[3], under, light);
                quad(line[4], prev[4], prev[5], line[5], stitch, light);
            }
            prev = line;
        }
    }

    // 帽子は、直方体の角を斜めに落とした形（8面）を、少ない段で積む。面を増やして丸くしすぎない（マインクラフトらしい、かくっとした形）。
    // 下の輪は、髪の角が突き抜けないよう、ほぼ四角にする
    private static final Lathe CASQUETTE = new Lathe(8, new float[]{0.1F, 4.8F, 4.4F, 12}, new float[]{-0.9F, 4.85F, 4.45F, 12},
            new float[]{-1.4F, 5.6F, 5.25F, 6, 0.05F, 0.1F}, new float[]{-2.9F, 5.45F, 5.1F, 6, 0.15F, 0.3F},
            new float[]{-3.95F, 3.5F, 3.3F, 5, 0.3F, 0.5F});
    private static final Lathe CASQUETTE_BUTTON = new Lathe(8, new float[]{-3.95F, 0.8F, 0.8F, 2, 0.3F, 0.5F}, new float[]{-4.3F, 0.75F, 0.75F, 2, 0.3F, 0.5F},
            new float[]{-4.48F, 0.4F, 0.4F, 2, 0.3F, 0.5F});

    // 前からある帽子（ベレー帽・魔女の帽子・麦わら帽子）は、箱を積んだ形のまま

    /** ベレー帽: 片側へ傾けたふっくらした帽子と、てっぺんの小さなつまみ。 */
    private void beret() {
        at(-0.3F, -8.4F, 0);
        turnZ(-10);
        b(-4.5F, -1.1F, -4.0F, 4.5F, 0.75F, 4.0F, c);
        b(-3.8F, -1.6F, -3.3F, 3.8F, -1.0F, 3.3F, c);
        b(-0.3F, -2.3F, -0.3F, 0.3F, -1.5F, 0.3F, dark);
        pose.popPose();
    }

    /** 魔女の帽子: 広いつばと、段々に細って先が後ろへ折れるとんがり。山のすそに金の帯と留め金。 */
    private void witchHat() {
        at(0, -8.5F, 0);
        turnZ(-3);
        b(-7, -1, -6, 7, 0, 6, c);                                       // つば
        b(-5, 0, -4.5F, 5, 1, 4.5F, dark);                                // 内側の帯
        b(-4, -4, -4, 4, -1, 4, c);                                      // 山
        b(-4.5F, -2, -4.5F, 4.5F, -1, 4.5F, 0xE0B850);                    // 金の帯
        b(-1, -2, -4.75F, 1, -1, -4.5F, 0xF4D27A);                        // 留め金
        b(-3, -6, -3, 3, -4, 3, c);
        b(-2, -8, -2, 2, -6, 2, dark);
        b(-1, -9, -1, 1, -8, 2, dark);                                    // 折れた先
        b(-1, -10, 1, 1, -9, 3, dark);
        b(-1, -10, 3, 1, -9.5F, 4, dark);
        pose.popPose();
    }

    /** 麦わら帽子: 縁と内側に編み目の筋があるつばと、2段の山。染めた色のリボンは後ろで結ぶ。 */
    private void strawHat() {
        int straw = 0xE8C878, straw2 = 0xF0D48A, weave = 0xC9A458;
        at(0, -8.5F, 0);
        turnZ(4);
        b(-4.5F, -2, -4.5F, 4.5F, -1, 4.5F, c);                           // リボン
        b(-1, -3, 4.5F, 1, -1, 5, dark);                                  // 後ろの結び目
        b(-1, -1, 4.6F, 0, 1, 5.1F, c);                                   // 垂れ
        b(0, -1, 4.6F, 1, 0.5F, 5.1F, c);
        vc = buffers.getBuffer(RenderType.entityCutoutNoCull(AndroidRenderer.Accessories.STRANDS));
        b(-7, -1, -7, 7, 0, 7, straw);                                    // つばと、縁の筋
        b(-7, 0, -7, 7, 0.5F, -6, weave);
        b(-7, 0, 6, 7, 0.5F, 7, weave);
        b(-7, 0, -6, -6, 0.5F, 6, weave);
        b(6, 0, -6, 7, 0.5F, 6, weave);
        b(-6, -1.06F, -6, 6, -1, -5, weave);                              // つばの上の編み目
        b(-6, -1.06F, 5, 6, -1, 6, weave);
        b(-6, -1.06F, -5, -5, -1, 5, weave);
        b(5, -1.06F, -5, 6, -1, 5, weave);
        b(-4, -4, -4, 4, -1, 4, straw);                                   // 山
        b(-3, -5, -3, 3, -4, 3, straw2);
        pose.popPose();
    }

    /** 耳系の装飾の土台のカチューシャ（猫耳と同じ位置）。 */
    private void band(int rgb) {
        b(-4.65F, -8.95F, -1.0F, 4.65F, -8.5F, -0.45F, rgb);
        b(-4.85F, -8.5F, -1.0F, -4.55F, -6.4F, -0.45F, rgb);
        b(4.55F, -8.5F, -1.0F, 4.85F, -6.4F, -0.45F, rgb);
    }

    /** 鹿のつの: 小さな二股のつの（いつも茶色）と、横を向いた葉の形の耳。耳だけがときどきぴくっと動く。 */
    private void deerAntlers() {
        int horn = 0x9A6D45, tip = 0xD9B98C, inner = 0xF7D9CB;
        band(dark);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.scale(side, 1, 1);
            at(1.75F, -8.8F, -0.7F);                                       // つの
            turnZ(16);
            turnX(5);
            b(-0.6F, -0.4F, -0.6F, 0.6F, 0.1F, 0.6F, mix(horn, 0x000000, 0.2F));
            b(-0.4F, -2.0F, -0.4F, 0.4F, -0.3F, 0.4F, horn);
            pose.pushPose();
            pose.translate(0, -1.75F * P, 0);
            turnZ(26);
            b(-0.33F, -1.75F, -0.33F, 0.33F, 0.1F, 0.33F, horn);
            b(-0.26F, -2.45F, -0.26F, 0.26F, -1.7F, 0.26F, tip);
            pose.popPose();
            pose.pushPose();
            pose.translate(-0.05F * P, -1.45F * P, 0);
            turnZ(-34);
            b(-0.3F, -1.35F, -0.3F, 0.3F, 0.1F, 0.3F, horn);
            b(-0.23F, -1.95F, -0.23F, 0.23F, -1.3F, 0.23F, tip);
            pose.popPose();
            pose.popPose();
            // 耳: 根元から外へ、少し下がって伸びる葉の形
            float flick = 16 * now(130, side * 43, 7) - 9 * now(130, side * 43 - 9, 6);
            at(3.95F, -8.35F, -0.6F);
            turnY(-14);
            turnZ(8 + flick - 7 * sway.bounce);
            leaf(inner);
            pose.popPose();
            pose.popPose();
        }
    }

    /** 葉の形の耳（根元 x 0、先は +x。前の面に明るい内側）。真ん中が広く、先へ細る直方体の段。 */
    private void leaf(int inner) {
        b(0, -0.6F, -0.3F, 1.0F, 0.6F, 0.4F, c);
        b(0.9F, -1.2F, -0.35F, 3.1F, 1.1F, 0.45F, c);
        b(3.0F, -0.75F, -0.3F, 4.1F, 0.75F, 0.4F, c);
        b(4.0F, -0.35F, -0.25F, 4.8F, 0.4F, 0.35F, dark);
        b(1.2F, -0.7F, -0.47F, 2.9F, 0.6F, -0.3F, inner);
        b(2.85F, -0.35F, -0.42F, 3.7F, 0.35F, -0.25F, inner);
    }

    /** 垂れ犬耳: 頭の横の高い所から、根元で折れて垂れる丸い耳。歩くと弾み、止まると遅れて落ち着く。 */
    private void dogEars() {
        int inner = mix(c, 0xFFE6D2, 0.55F);
        band(dark);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.scale(side, 1, 1);
            at(3.85F, -8.85F, -0.9F);                                      // 頭の横の白い板とサイドテールの手前に垂れる
            turnZ(16 - 10 * sway.bounce);
            b(-0.7F, -0.55F, -1.15F, 1.75F, 0.5F, 1.25F, c);              // 根元（外へ出てから折れる）
            pose.translate(1.6F * P, 0, 0);
            float lift = 42 * sway.bounce + 5 * now(150, side * 37, 10);
            turnZ(-8 - lift);
            turnX(6 * Mth.sin(age * 0.06F + side) + side * sway.turn * 30);
            b(-0.4F, -0.42F, -1.35F, 0.55F, 1.6F, 1.45F, c);                                      // 垂れ（下ほど広く、先は丸い）
            pose.translate(0, 1.5F * P, 0);
            turnZ(-12 * sway.bounce);
            b(-0.42F, 0, -1.7F, 0.52F, 2.9F, 1.8F, c);
            b(-0.38F, 2.8F, -1.15F, 0.46F, 3.9F, 1.25F, mix(c, 0x000000, 0.1F));
            b(-0.56F, -0.6F, -1.05F, -0.38F, 2.4F, 1.15F, inner);          // 内側
            pose.popPose();
            pose.popPose();
        }
    }

    /** くま耳: 左右に、丸くて小さな耳。ときどき両方そろってぴこぴこ動く。 */
    private void bearEars() {
        int inner = mix(c, 0xFFE3CC, 0.6F);
        band(dark);
        float wiggle = 9 * Mth.sin((age + android.getId() * 31) % 120 * 0.9F) * now(120, 0, 16);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.scale(side, 1, 1);
            at(3.05F, -8.6F, -0.7F);
            turnZ(26 + wiggle - 8 * sway.bounce);
            b(-1.85F, -2.45F, -0.55F, 1.85F, 0.3F, 0.6F, c);              // 角を1段だけ落とした直方体
            b(-1.25F, -3.15F, -0.5F, 1.25F, -2.4F, 0.55F, c);
            b(-1.0F, -2.25F, -0.72F, 1.0F, -0.1F, -0.5F, inner);
            pose.popPose();
            pose.popPose();
        }
    }

    /** 狐耳: 縦に長く、根元の広い耳。先は黒く、内側は白い毛。ときどき片方ずつ、音のする方へ向きを変えるように動く。 */
    private void foxEars() {
        int tip = 0x3B2A2C, fur = 0xFFF6E8, shade = mix(c, 0x000000, 0.1F);
        band(dark);
        for (int side = -1; side <= 1; side += 2) {
            float twitch = 11 * now(105, side * 41, 6), listen = 26 * now(260, side * 90, 34);
            pose.pushPose();
            pose.scale(side, 1, 1);
            at(2.75F, -8.6F, -0.65F);
            turnZ(13 + twitch - 7 * sway.bounce);
            turnY(-10 - listen);
            // 根元が広く、段ごとに細くなる直方体。外側の辺をまっすぐ立て、先を外へ寄せる
            b(-2.0F, -1.3F, -0.4F, 1.9F, 0.35F, 0.6F, c);
            b(-1.6F, -2.6F, -0.36F, 1.82F, -1.25F, 0.55F, c);
            b(-0.95F, -3.75F, -0.32F, 1.7F, -2.55F, 0.5F, tip);
            b(-0.2F, -4.75F, -0.28F, 1.45F, -3.7F, 0.42F, tip);
            b(-1.3F, -2.1F, 0.5F, 1.35F, 0.3F, 0.95F, shade);                  // 裏のふくらみ
            b(-1.35F, -1.25F, -0.52F, 1.3F, -0.05F, -0.36F, fur);              // 内側の毛
            b(-0.95F, -2.45F, -0.48F, 1.25F, -1.2F, -0.32F, fur);
            b(-0.3F, -3.3F, -0.44F, 1.05F, -2.4F, -0.28F, mix(fur, c, 0.3F));
            b(-1.0F, -0.95F, -0.72F, -0.35F, 0.1F, -0.5F, WHITE);              // 根元の、前へふくらむ房
            b(0.3F, -0.8F, -0.68F, 0.95F, 0.1F, -0.5F, mix(fur, 0x000000, 0.05F));
            pose.popPose();
            pose.popPose();
        }
    }

    /** 小悪魔のつの: 外へ開いてから内へ曲がる、小さなつの。先へ細くなる直方体を、向きを変えてつなぐ。 */
    private void impHorns() {
        int tip = mix(c, 0xFFE3D0, 0.62F), root = mix(c, 0x000000, 0.42F);
        band(root);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.scale(side, 1, 1);
            at(2.5F, -8.6F, -0.6F);
            turnX(-9);
            turnZ(40);
            b(-1.05F, -0.55F, -1.0F, 1.05F, 0.5F, 1.0F, root);
            b(-0.85F, -1.6F, -0.8F, 0.85F, -0.4F, 0.8F, c);
            pose.translate(0, -1.4F * P, 0);
            turnZ(-26);
            b(-0.68F, -1.5F, -0.64F, 0.68F, 0.25F, 0.64F, c);
            pose.translate(0, -1.3F * P, 0);
            turnZ(-26);
            b(-0.48F, -1.25F, -0.45F, 0.48F, 0.22F, 0.45F, mix(c, tip, 0.35F));
            pose.translate(0, -1.1F * P, 0);
            turnZ(-16);
            b(-0.27F, -0.95F, -0.26F, 0.27F, 0.18F, 0.26F, tip);
            pose.popPose();
            pose.popPose();
        }
    }

    /** ドラゴンのつの: 後ろへ流れて先が上を向く2本のつの（いつも象牙色）と、耳の位置の小さなひれ。ひれがときどきぱたっと動く。 */
    private void dragonHorns() {
        int horn = 0xE9DCBE, ring = 0xB8A27C, tip = 0x8D765A, web = mix(c, 0xFFF0CE, 0.45F);
        band(dark);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.scale(side, 1, 1);
            at(2.35F, -8.55F, -0.5F);
            turnZ(20);
            turnX(-44);
            b(-0.9F, -0.6F, -0.85F, 0.9F, 0.45F, 0.85F, dark);                 // 付け根のうろこ
            b(-0.7F, -2.1F, -0.65F, 0.7F, -0.4F, 0.65F, horn);
            b(-0.76F, -1.5F, -0.71F, 0.76F, -1.15F, 0.71F, ring);
            pose.translate(0, -1.9F * P, 0);
            turnX(-26);
            turnZ(-6);
            b(-0.57F, -1.95F, -0.53F, 0.57F, 0.25F, 0.53F, horn);
            b(-0.62F, -1.2F, -0.58F, 0.62F, -0.9F, 0.58F, ring);
            pose.translate(0, -1.75F * P, 0);
            turnX(26);
            turnZ(-8);
            b(-0.42F, -1.6F, -0.39F, 0.42F, 0.22F, 0.39F, horn);
            pose.translate(0, -1.45F * P, 0);
            turnX(20);
            b(-0.26F, -1.15F, -0.24F, 0.26F, 0.18F, 0.24F, tip);
            pose.popPose();
            // ひれ: 3本の骨の間に張った薄い膜。上ほど長い
            float flap = 20 * now(150, side * 47, 9) + 14 * sway.bounce;
            at(4.4F, -7.55F, -0.55F);
            turnY(-32 + flap);
            for (int k = 0; k < 3; k++) {
                float len = 3.5F - 0.75F * k;
                pose.pushPose();
                turnZ(-34 + 27 * k);
                b(-0.3F, -0.26F, -0.27F + 0.02F * k, len, 0.26F, 0.27F - 0.02F * k, k == 0 ? dark : c);
                if (k < 2) {
                    turnZ(13);
                    b(0, -0.5F, -0.1F - 0.02F * k, len - 0.95F, 0.6F, 0.1F + 0.02F * k, web);
                }
                pose.popPose();
            }
            pose.popPose();
            pose.popPose();
        }
    }

    /** 前を向いた、ふちを斜めに落とした円い板（半径 r、z0〜z1）。 */
    private void disc(float x, float y, float r, float z0, float z1, int rgb) {
        at(x, y, (z0 + z1) / 2);
        lieZ();
        pose.scale(r, z1 - z0, r);
        turn(DISC, rgb);
        pose.popPose();
    }

    // ------------------------------------------------------------------ 顔（頭と同じ変形）

    private static final Lathe MASK = new Lathe(8, new float[]{2.9F, 1, 0.26F, 8, 0, -0.3F}, new float[]{0.6F, 3.05F, 0.42F, 8, 0, -0.3F},
            new float[]{-2, 3.15F, 0.42F, 8, 0, -0.3F}, new float[]{-2.8F, 2.4F, 0.32F, 8, 0, -0.3F});
    private static final Lathe SNOUT = new Lathe(8, new float[]{-0.5F, 1.3F, 1.05F, 5}, new float[]{-1.35F, 0.95F, 0.82F, 5},
            new float[]{-1.95F, 0.6F, 0.5F, 5});

    /** 狐のお面: 頭の横の上に斜めに掛ける白いお面。顔は隠さない。染まるのは隈取り。赤いひもが頭の後ろへ回る。 */
    private static final Set<String> FULL_HATS = Set.of("beret", "casquette", "witch_hat", "straw_hat");

    private void foxMask() {
        float side = -model.hairSide;                                   // サイドテールの反対側
        int face = 0xFBF7F0, shade = 0xE3DACF, cord = 0xB8313C;
        // 頭を覆う帽子の下では、頭の横へずらして低く掛ける
        boolean hat = FULL_HATS.contains(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD));
        float low = hat ? 1.6F : 0;
        // ひも
        b(-4.62F, low - 7.5F, -4.1F, 4.62F, low - 7.1F, -3.8F, cord);
        b(-4.62F, low - 7.5F, 3.8F, 4.62F, low - 7.1F, 4.1F, cord);
        b(-4.62F, low - 7.46F, -4.0F, -4.3F, low - 7.1F, 4.0F, cord);
        b(4.3F, low - 7.46F, -4.0F, 4.62F, low - 7.1F, 4.0F, cord);
        pose.pushPose();
        pose.scale(side, 1, 1);
        boolean glass = android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD).equals("space_helmet");
        if (hat) at(5.3F, -3.4F, -1.6F);
        else if (glass) at(4.0F, -6.6F, -3.45F);
        else at(4.15F, -7.7F, -3.6F);
        turnY(hat ? -84 : -47);
        turnZ(15);
        turnX(-8);
        float size = hat ? 0.76F : glass ? 0.68F : 0.86F;
        pose.scale(size, size, size);
        turn(MASK, (segment, i) -> segment == 2 || i > 2 && i < 6 ? shade : face);     // 額からあごへ細る面
        at(0, 1.45F, 0);                                                  // 鼻づら
        lieZ();
        turn(SNOUT, (segment, i) -> i == 0 || i == 1 || i == 7 ? shade : face);
        pose.popPose();
        b(-0.42F, 0.6F, -2.1F, 0.42F, 1.15F, -1.6F, INK);                   // 鼻
        for (int s = -1; s <= 1; s += 2) {
            pose.pushPose();
            pose.scale(s, 1, 1);
            b(0.95F, -3.3F, -0.6F, 3.0F, -2.2F, 0.08F, face);             // 耳（先へ細る直方体の段）
            b(1.45F, -4.2F, -0.57F, 2.95F, -3.2F, 0.05F, face);
            b(2.0F, -5.0F, -0.54F, 2.85F, -4.1F, 0.02F, face);
            b(1.45F, -3.3F, -0.7F, 2.6F, -2.45F, -0.5F, c);
            b(1.9F, -4.0F, -0.68F, 2.6F, -3.25F, -0.5F, c);
            pose.pushPose();                                            // 目（細くつり上がった線）と、その下の隈取り
            pose.translate(1.65F * P, -0.35F * P, 0);
            turnZ(-20);
            b(-0.95F, -0.2F, -0.83F, 0.95F, 0.2F, -0.6F, INK);
            b(-0.8F, 0.32F, -0.8F, 1.25F, 0.62F, -0.6F, c);
            pose.popPose();
            b(1.6F, 1.0F, -0.84F, 2.75F, 1.28F, -0.6F, c);                // ほおの線
            b(1.35F, 1.6F, -0.84F, 2.3F, 1.88F, -0.6F, c);
            pose.popPose();
        }
        tri(-0.65F, -2.3F, 0.65F, -2.3F, 0, -0.8F, -0.82F, -0.6F, 1, c);  // 額の印
        pose.popPose();
        // 房のついた結び目
        at(4.7F, low - 7.0F, hat ? 2.6F : 1.2F);
        turnX(6 * Mth.sin(age * 0.08F) + 14 * walk);
        b(-0.3F, -0.6F, -0.35F, 0.35F, 0.1F, 0.35F, cord);
        b(-0.15F, 0, -0.2F, 0.2F, 2.0F, 0.2F, cord);
        b(-0.3F, 1.9F, -0.35F, 0.35F, 3.1F, 0.35F, c);
        pose.popPose();
        pose.popPose();
    }

    /** 棒付きキャンディー: 口の端にくわえた短い棒の先に、うずまきの丸い飴。ときどき棒が上下に動く。 */
    private void lollipop() {
        float nibble = (6 * Mth.sin(age * 0.9F)) * now(90, 0, 34);
        at(0.75F, -0.55F, -3.45F);
        turnY(-24);
        turnX(-6 + nibble);
        b(-0.16F, -0.16F, -2.3F, 0.16F, 0.16F, 0.3F, 0xFBFAF5);
        pose.translate(0, 0, -3.0F * P);
        turnY(24);                                                      // 飴の面は正面へ向ける
        disc(0, 0, 1.45F, -0.42F, 0.42F, c);
        // うずまき（両面。白い筋が、板の角に合わせて45度ずつ折れながら、外へ太くなって回る）
        final int turns = 12;
        for (int s = -1; s <= 1; s += 2) {
            float[] in0 = null, out0 = null;
            for (int i = 0; i <= turns; i++) {
                float a = (i + 0.5F) * Mth.PI / 4, r = 0.12F + 0.085F * i, w = 0.08F + 0.01F * i;
                float[] in = {(r - w) * Mth.cos(a), (r - w) * Mth.sin(a), s * 0.45F}, out = {(r + w) * Mth.cos(a), (r + w) * Mth.sin(a), s * 0.45F};
                if (in0 != null) {
                    if (s < 0) quad(in0, in, out, out0, 0xFFF6F2, light);
                    else quad(out0, out, in, in0, 0xFFF6F2, light);
                }
                in0 = in;
                out0 = out;
            }
        }
        pose.popPose();
    }

    // ------------------------------------------------------------------ 首・背中（胴の箱: x -3〜3、y -8〜0、z -1.5〜1.5）

    /**
     * ゼンマイ: 背中の真ん中の上寄りで回る、大きな巻き鍵。立っている間はゆっくり、歩くと速く回る。体から出るのは軸だけで、
     * つまみは背負った物より外側。背中の武器が動く間だけ、軸が後ろへ伸びてよける。
     */
    private void windupKey() {
        AndroidKind kind = android.kind();
        boolean pack = android.hasBackpack() || kind == AndroidKind.MEDIC;
        // 紅い刀の鞘は右腰へ斜めに下りるので、軸はその上側の右（-x）へ寄せる
        float x = kind == AndroidKind.KATANA ? -1.5F : 0;
        float y = kind == AndroidKind.KATANA || kind == AndroidKind.SHIFT ? -5.9F : -5.2F;   // 換装型は、下から巻き上がる尾の上へ
        float out = switch (kind) {
            case SHIFT -> 5.6F;
            case SCYTHE -> 8.0F;                                         // 頭の後ろの光輪より後ろ
            case KATANA -> 6.9F;
            case GUNNER -> 6.6F;
            default -> pack ? 6.4F : 5.8F;
        } + 2.6F * sway.dodge;
        int shine = mix(c, WHITE, 0.35F);
        at(x, y, 0);
        rod(1.5F, 1.3F, 1.95F, METAL);                                    // 体に付く台座
        lamp(-0.25F, -1.25F, 1.9F, 0.25F, -0.95F, 2.02F, LAMP);
        turnZ(-(age * 1.7F + swing * 26));
        rod(0.5F, 1.5F, out + 0.2F, c);                                   // 軸と、段のついた輪
        disc(0, 0, 0.86F, 2.35F, 2.95F, dark);
        disc(0, 0, 0.94F, out - 0.8F, out - 0.08F, dark);
        // つまみ: 八角の輪2つ（穴が開いている）を、真ん中の板でつなぐ
        float z0 = out - 0.05F, z1 = out + 1.05F;
        b(-1.25F, -0.95F, z0 - 0.04F, 1.25F, 0.95F, z1 + 0.04F, c);
        b(-0.6F, -0.6F, z1, 0.6F, 0.6F, z1 + 0.35F, dark);
        for (int s = -1; s <= 1; s += 2) {
            pose.pushPose();
            pose.scale(s, 1, 1);
            pose.translate(3.05F * P, 0, (z0 + z1) / 2 * P);
            turnX(90);
            pose.scale(1, 1, 1.12F);
            hoop(2.35F, 0.98F, -0.55F, 0.55F, 8, false, c);
            hoop(2.0F, 0.32F, 0.5F, 0.62F, 8, false, shine);               // 面の細い光の輪
            hoop(2.0F, 0.32F, -0.62F, -0.5F, 8, false, shine);
            pose.popPose();
        }
        pose.popPose();
    }

    private static final Lathe CHICK = new Lathe(8, new float[]{-0.05F, 1.2F, 1.2F, 3.2F, 0, 0.05F}, new float[]{-0.55F, 1.8F, 1.8F, 3.2F, 0, 0.05F},
            new float[]{-1.9F, 1.8F, 1.8F, 3.2F, 0, 0.05F}, new float[]{-2.35F, 1.45F, 1.45F, 3.2F, 0, -0.25F},
            new float[]{-3.75F, 1.45F, 1.45F, 3.2F, 0, -0.3F}, new float[]{-4.2F, 0.95F, 0.95F, 3.2F, 0, -0.3F});
    private static final Lathe BEAK = new Lathe(8, new float[]{-1.6F, 0.52F, 0.36F, 6}, new float[]{-2.4F, 0.3F, 0.16F, 6});
    private static final Lathe WING = new Lathe(8, new float[]{1.75F, 0.12F, 0.35F, 5, 0.1F, 0.5F}, new float[]{0.8F, 0.26F, 0.95F, 5, 0.12F, 0.1F},
            new float[]{-0.15F, 0.16F, 0.6F, 5, 0.05F, 0});
    private static final Lathe CHICK_TAIL = new Lathe(8, new float[]{0, 0.8F, 0.55F, 5}, new float[]{-1.35F, 0.35F, 0.2F, 5});

    /** 肩乗りひよこ: 右肩に乗る丸いひよこ。歩くと弾んで羽をぱたつかせ、立っている間は目を閉じて眠る。 */
    private void shoulderChick() {
        int belly = mix(c, WHITE, 0.4F), beak = 0xF08A2C;
        boolean asleep = walk < 0.08F && android.state() != RuinAndroid.STATE_ASSIST && !android.alert();
        float breath = asleep ? 0.05F * Mth.sin(age * 0.09F) : 0;
        float hop = 1.1F * Math.max(0, sway.bounce);
        // 右肩が上がれば、肩当てと一緒に少し持ち上がる
        float raise = Math.max(0, model.armR.zRot - 0.3F) * 1.6F;
        float[] seat = besideHead(-5.3F, -0.5F, 0.85F);                     // 頭が横を向いたら、髪に押されない所へずれる
        String hat = android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD);
        if (hat.equals("space_helmet") || hat.equals("headphones")) {       // 肩がふさがっているときは、頭の上に乗る
            pose.popPose();
            pose.pushPose();
            model.toHead(pose);
            at(0, (hat.equals("space_helmet") ? -11.75F : -8.5F) - 0.6F * hop, hat.equals("space_helmet") ? 0.3F : -2.1F);
        } else {
            at(seat[0], -9.05F - hop - raise, seat[1]);
        }
        turnY(asleep ? 14 : 14 + 24 * now(100, 0, 26));
        turnZ(-3 - 5 * sway.turn);
        b(-0.75F, -0.2F, -0.75F, -0.3F, 0.35F + hop * 0.3F, -0.2F, beak);          // 足
        b(0.3F, -0.2F, -0.75F, 0.75F, 0.35F + hop * 0.3F, -0.2F, beak);
        pose.scale(1 + breath, 1 - breath, 1 + breath);
        turn(CHICK, (segment, i) -> segment >= 0 && segment < 2 && i == 0 ? belly : c);
        at(0, -2.75F, 0);                                                 // くちばし
        lieZ();
        turn(BEAK, beak);
        pose.popPose();
        for (int s = -1; s <= 1; s += 2) {
            pose.pushPose();
            pose.scale(s, 1, 1);
            if (asleep) b(0.38F, -3.1F, -1.83F, 0.86F, -2.95F, -1.6F, INK);      // 目
            else b(0.42F, -3.4F, -1.83F, 0.82F, -2.9F, -1.6F, INK);
            pose.pushPose();                                            // ほおは、頭の斜めの面に載せる
            pose.translate(0, 0, -0.3F * P);
            turnY(-45);
            b(-0.34F, -2.8F, -1.68F, 0.14F, -2.45F, -1.4F, 0xFFA98A);
            pose.popPose();
            pose.translate(1.7F * P, -2.05F * P, 0.1F * P);                 // 羽
            turnZ(-(6 + (asleep ? 0 : 38 * Math.abs(Mth.sin(age * 0.9F)) * Math.min(1, 1.6F * walk))));
            turn(WING, dark);
            pose.popPose();
        }
        at(0, -1.85F, 1.3F);                                              // 尾
        turnX(118);
        turn(CHICK_TAIL, dark);
        pose.popPose();
        pose.pushPose();                                                // 頭の毛
        pose.translate(0, -4.15F * P, -0.3F * P);
        turnX(-12 + 10 * Mth.sin(age * 0.12F));
        b(-0.18F, -0.8F, -0.18F, 0.18F, 0.15F, 0.18F, pale);
        b(0.05F, -0.55F, 0.05F, 0.35F, 0.1F, 0.35F, c);
        pose.popPose();
        if (asleep) {                                                   // 寝息
            float t = (age * 0.018F) % 1;
            float r = 0.25F + 0.45F * t;
            VertexConsumer pane = translucent();
            glass(pane, 0.6F - r, -3.0F - r, -2.35F - r, 0.6F + r, -3.0F + r, -2.35F + r, 0xDDF3FF, (int) (110 * (1 - t * t)));
        }
        pose.popPose();
    }

    /** 頭の横の点 (x, z) を、向きを変えた頭（髪の殻）から room だけ離す。角を丸めて測るので、頭が回る間もなめらかに動く。 */
    private float[] besideHead(float x, float z, float room) {
        float c = Mth.cos(model.head.yRot), s = Mth.sin(model.head.yRot), round = 2;
        float lx = c * x - s * z, lz = s * x + c * z;
        float dx = lx - Mth.clamp(lx, -4.45F + round, 4.45F - round), dz = lz - Mth.clamp(lz, -3.95F + round, 4.6F - round);
        float d = Mth.sqrt(dx * dx + dz * dz), push = round + room - d;
        if (push <= 0 || d < 1e-3F) return new float[]{x, z};
        dx *= push / d;
        dz *= push / d;
        return new float[]{x + c * dx + s * dz, z - s * dx + c * dz};
    }

    private static final int CAPE_ROWS = 16;
    private static final float CAPE_STEP = 15.5F / CAPE_ROWS, CAPE_THICK = 0.4F;
    /** マントの横から見た形: 体に近い面の点（y・z）と、その点での外向き。描くのは描画スレッドだけなので使い回す。 */
    private final float[] capeY = new float[CAPE_ROWS + 1], capeZ = new float[CAPE_ROWS + 1], capeNy = new float[CAPE_ROWS + 1], capeNz = new float[CAPE_ROWS + 1];
    /** マントが上に掛かる物の角（胴の座標の y・z を順に）。 */
    private final float[] ledges = new float[32];
    private int ledgeCount;

    private void ledge(float y, float z) {
        ledges[ledgeCount++] = y;
        ledges[ledgeCount++] = z + 0.25F;
    }

    /** 腰から先の部位の点（m は胴の座標への変形）。 */
    private void ledge(org.joml.Matrix4f m, float y, float z) {
        Vector3f p = m.transformPosition(new Vector3f(0, y, z));
        ledge(p.y, p.z);
    }

    /** マントの下にある物（背負った物・腰の機械・スカート）の角を集める。 */
    private void capeLedges(org.joml.Matrix4f torso) {
        ledgeCount = 0;
        AndroidKind kind = android.kind();
        if (model.backpack.visible) {
            ledge(-7.2F, 4.7F);
            ledge(-4.2F, 5.6F);
            ledge(-0.8F, 5.6F);
        }
        float stowed = 1 - Mth.clamp(sway.dodge, 0, 1);
        if (kind == AndroidKind.GUNNER) {
            ledge(-4.2F, 1.8F + 2.6F * stowed);
            ledge(0.4F, 1.8F + 2.6F * stowed);
        } else if (kind == AndroidKind.BIT) {
            ledge(-7.3F, 1.8F + 1.6F * stowed);
            ledge(-2.5F, 1.8F + 1.6F * stowed);
        } else if (kind == AndroidKind.KATANA) {                          // 手入れ箱
            ledge(-2.5F, android.hasBackpack() ? 7.1F : 3.1F);
            ledge(0.4F, android.hasBackpack() ? 7.1F : 3.1F);
        }
        org.joml.Matrix4f hips = new org.joml.Matrix4f(torso).invert();
        if (kind == AndroidKind.SPARK) {
            ledge(hips, -4.4F, 4.5F);
            ledge(hips, -0.8F, 4.5F);
        } else if (kind == AndroidKind.SCYTHE) {
            ledge(hips, -3, 2.8F);
            ledge(hips, -1.8F, 2.8F);
        }
        String waist = android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST);
        if (waist.equals("waist_ribbon") || waist.equals("apron")) ledge(hips, -3.4F, 3.0F);
        if (waist.equals("bunny_tail")) {
            ledge(hips, -3.4F, 4.6F);
            ledge(hips, -1.6F, 6.2F);
        }
        AndroidOutfit outfit = AndroidOutfit.of(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT));
        var hem = outfit == null ? null : outfit.hem(model);
        if (hem != null) ledge(hips, hem.x, hem.y);
        // スカート（長い服の布は、制服のスカートと同じ角度で下まで続く）と、後ろの面のバッテリー
        var skirt = model.skirtBack;
        hips.translate(skirt.x, skirt.y, skirt.z).rotateZYX(skirt.zRot, skirt.yRot, skirt.xRot);
        boolean dress = skirt.skipDraw;
        if (model.batteryL.visible || model.batteryR.visible) {
            ledge(hips, -0.2F, 2.4F);
            ledge(hips, 2.9F, 2.4F);
        }
        ledge(hips, dress ? 7.2F : 6.1F, dress ? 0.9F : 0.4F);
    }

    /**
     * マント: 肩から背中へ垂れる1枚の布。背負った物やスカートの角に上から掛かり、そこから下へ垂れる。床に着けば床の上へ広がる。
     * 歩くと後ろへなびく。背中の大きな尾（換装型の尾・長いしっぽ）には掛けられないので、その上で終える短い丈にする。
     */
    private void cape() {
        b(-3.4F, -8.3F, -1.8F, 3.4F, -7.5F, 1.9F, dark);                    // 襟
        var t = model.torso;
        var torso = new org.joml.Matrix4f().translate(t.x, t.y, t.z).rotateZYX(t.zRot, t.yRot, t.xRot);
        capeLedges(torso);
        var h = model.hips;
        var root = new org.joml.Matrix4f().translate(h.x, h.y, h.z).rotateZYX(h.zRot, h.yRot, h.xRot).mul(torso);
        var out = root.invert(new org.joml.Matrix4f()).transformDirection(new Vector3f(0, 0, 1));     // 床に沿って後ろへ向かう向き
        boolean tail = android.kind() == AndroidKind.SHIFT
                || AndroidTails.isTail(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST));
        int rows = tail ? 8 : CAPE_ROWS;
        float hang = (6 + 22 * walk + 3 * Mth.sin(age * 0.08F)) * Mth.DEG_TO_RAD, y = -7.8F, z = 1.7F;
        if (tail) hang *= 0.4F;
        capeY[0] = y;
        capeZ[0] = z;
        Vector3f p = new Vector3f();
        for (int i = 1; i <= rows; i++) {
            float angle = hang;
            for (int k = 0; k < ledgeCount; k += 2) {
                if (ledges[k] > y + 0.05F) angle = Math.max(angle, (float) Mth.atan2(ledges[k + 1] - z, ledges[k] - y));
            }
            float dy = Mth.cos(angle) * CAPE_STEP, dz = Mth.sin(angle) * CAPE_STEP;
            if (root.transformPosition(p.set(0, y + dy, z + dz)).y > 23.4F) {
                dy = out.y * CAPE_STEP;
                dz = out.z * CAPE_STEP;
            }
            capeY[i] = y += dy;
            capeZ[i] = z += dz;
        }
        for (int i = 0; i <= rows; i++) {                                 // 布の面の外向き（となりの段との平均）
            float ty = capeY[Math.min(rows, i + 1)] - capeY[Math.max(0, i - 1)], tz = capeZ[Math.min(rows, i + 1)] - capeZ[Math.max(0, i - 1)];
            float len = Math.max(1e-3F, Mth.sqrt(ty * ty + tz * tz));
            capeNy[i] = -tz / len;
            capeNz[i] = ty / len;
        }
        for (int i = 0; i < rows; i++) {
            for (int face = 0; face < 2; face++) {
                float in = face * CAPE_THICK, sign = face == 0 ? -1 : 1;
                for (int k = 0; k < 4; k++) {
                    int r = k < 2 ? i : i + 1;
                    float x = k == 0 || k == 3 ? -capeHalf(r) : capeHalf(r);
                    FxDraw.uvVertex(vc, pose.last(), x * P, (capeY[r] + capeNy[r] * in) * P, (capeZ[r] + capeNz[r] * in) * P,
                            (4 + x) / 32, r * CAPE_STEP / 32, light, c, 255, 0, sign * capeNy[r], sign * capeNz[r]);
                }
            }
            for (int s = -1; s <= 1; s += 2) {                            // 左右の端の厚み
                for (int k = 0; k < 4; k++) {
                    int r = k < 2 ? i : i + 1;
                    float in = k == 0 || k == 3 ? 0 : CAPE_THICK;
                    FxDraw.uvVertex(vc, pose.last(), s * capeHalf(r) * P, (capeY[r] + capeNy[r] * in) * P, (capeZ[r] + capeNz[r] * in) * P,
                            in / 32, r * CAPE_STEP / 32, light, c, 255, s, 0, 0);
                }
            }
        }
        for (int k = 0; k < 4; k++) {                                     // 裾の厚み
            float in = k < 2 ? 0 : CAPE_THICK, x = k == 0 || k == 3 ? -capeHalf(rows) : capeHalf(rows);
            FxDraw.uvVertex(vc, pose.last(), x * P, (capeY[rows] + capeNy[rows] * in) * P, (capeZ[rows] + capeNz[rows] * in) * P,
                    (4 + x) / 32, in / 32, light, c, 255, 0, capeNz[rows], -capeNy[rows]);
        }
    }

    /** マントの、段 row での幅の半分（肩は腕の内側に収め、裾へ少し広がる）。 */
    private static float capeHalf(int row) {
        return Math.min(4, 3.4F + 0.06F * row);
    }

    /** ケープの、襟から裾までの段（高さ、前後と左右の半分の大きさ）。 */
    private static final float[][] CAPE = {{-8.35F, 2.5F, 2.0F}, {-8.15F, 4.3F, 2.55F}, {-7.35F, 5.85F, 3.1F}, {-5.8F, 6.4F, 3.6F}, {-4.1F, 6.75F, 4.0F}};

    /**
     * 星空のケープ: 肩と胸の前だけを覆う短いケープ。背中は立てた襟だけなので、背負った物と重ならない。前の合わせ目を折り返して、
     * 星のまたたく裏地を見せる。腕が上がると、布が腕の上に載る。
     */
    private void starryCapelet() {
        int lining = 0x141A44, trim = GOLD;
        final int columns = 8;
        float from = 9, to = 118;
        for (int s = -1; s <= 1; s += 2) {
            float[][] prev = null;
            for (int i = 0; i <= columns; i++) {
                float a = Mth.lerp((float) i / columns, from, to) * Mth.DEG_TO_RAD;
                float[][] line = new float[CAPE.length][];
                for (int k = 0; k < CAPE.length; k++) {
                    float ripple = k * 0.09F * Mth.sin(i * 2.1F + 0.6F);
                    float lift = 0.12F * k * Mth.sin(age * 0.06F + i * 0.4F) + k * 0.18F * sway.bounce;
                    line[k] = new float[]{s * (CAPE[k][1] + ripple) * Mth.sin(a), CAPE[k][0] - lift, -(CAPE[k][2] + ripple) * Mth.cos(a)};
                    drape(line[k], s, (s > 0 ? 1.95F : 2.2F) + model.room.sleeve());
                }
                if (prev != null) {
                    for (int k = 0; k + 1 < CAPE.length; k++) {
                        boolean hem = k == CAPE.length - 2;
                        patch(prev[k], line[k], line[k + 1], prev[k + 1], (i + k) % 7 == 0 ? mix(c, WHITE, 0.06F) : c, light);
                        if (hem) hem(prev[k], line[k], line[k + 1], prev[k + 1], trim);
                    }
                    if (i % 2 == 1) {                                     // 表にも、裾の近くにだけ小さな星
                        spark(mean(prev[3], line[4], line[4], 0.5F, 0), prev[3], line[3], line[4], prev[4], 0.13F, twinkle(mix(c, 0xCFE0FF, 0.5F), i + s * 9));
                    }
                } else {
                    // 前の合わせ目の折り返し（裏地）
                    for (int k = 0; k + 1 < CAPE.length; k++) {
                        float w0 = 0.25F + 0.55F * k, w1 = 0.25F + 0.55F * (k + 1);
                        float[] a0 = {line[k][0], line[k][1], line[k][2] - 0.16F}, a1 = {line[k + 1][0], line[k + 1][1], line[k + 1][2] - 0.16F};
                        float[] b0 = {line[k][0] + s * w0, line[k][1] + 0.05F, line[k][2] - 0.42F}, b1 = {line[k + 1][0] + s * w1, line[k + 1][1] + 0.05F, line[k + 1][2] - 0.5F};
                        patch(a0, b0, b1, a1, lining, light);
                        if (k > 0) {
                            spark(mean(a0, b1, a1, 0.5F, 0), a0, b0, b1, a1, 0.15F + 0.04F * (k % 2), twinkle(0x9FB8FF, k * 5 + s + 40));
                            spark(mean(a0, b1, a1, 0.35F, 0.45F), a0, a0, b1, a1, 0.1F, twinkle(0xFFE9A8, k * 3 + s + 70));
                        }
                    }
                }
                prev = line;
            }
        }
        // 襟: 後ろで高く立つ。前は留め具
        for (int i = -4; i <= 4; i++) {
            pose.pushPose();
            turnY(i * 27);
            float tall = 1.9F - 0.14F * i * i * 0.7F;
            b(-0.95F, -8.3F - tall, 2.35F, 0.95F, -8.0F, 2.75F, c);
            b(-0.93F, -8.2F - tall, 2.22F, 0.93F, -8.05F, 2.36F, lining);
            b(-0.96F, -8.55F - tall, 2.3F, 0.96F, -8.25F - tall, 2.8F, trim);
            pose.popPose();
        }
        b(-0.75F, -8.3F, -2.95F, 0.75F, -6.9F, -2.4F, trim);
        lamp(-0.4F, -7.95F, -3.08F, 0.4F, -7.2F, -2.9F, mix(0x8FA8FF, WHITE, 0.4F));
    }

    /** 上がった腕に当たる布の点を、腕の外へ押し出す（s は体の左右、r は腕の太さ）。 */
    private void drape(float[] p, int s, float r) {
        var arm = s > 0 ? model.armL : model.armR;
        Vector3f d = new Vector3f(0, 1, 0).rotateX(arm.xRot).rotateY(arm.yRot).rotateZ(arm.zRot);
        float t = Mth.clamp((p[0] - arm.x) * d.x + (p[1] - arm.y) * d.y + (p[2] - arm.z) * d.z, 0, 5);
        float nx = p[0] - arm.x - d.x * t, ny = p[1] - arm.y - d.y * t, nz = p[2] - arm.z - d.z * t;
        float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < r && len > 1e-3F) {
            float k = (r - len) / len;
            p[0] += nx * k;
            p[1] += ny * k;
            p[2] += nz * k;
        }
    }

    /**
     * 肩の上に掛かる布の点を、上腕の箱より gap だけ上へ持ち上げる（肩から離れるほど垂れる）。drape だけでは、点の間に張った布を
     * 肩の角が突き抜ける。高く上げた腕には掛からない。
     */
    private void lie(float[] p, int s, float gap) {
        var arm = s > 0 ? model.armL : model.armR;
        for (int i = 0; i < 36; i++) {
            corner.set(0.95F * (i % 3 - 1), -0.45F + 1.4F * (i / 9), 0.95F * (i / 3 % 3 - 1)).rotateX(arm.xRot).rotateY(arm.yRot).rotateZ(arm.zRot);
            float dx = p[0] - arm.x - corner.x, dz = p[2] - arm.z - corner.z, away = Mth.sqrt(dx * dx + dz * dz) - 0.5F;
            if (away < 2) p[1] = Math.min(p[1], Math.max(arm.y + corner.y, -8.6F) - gap + 1.6F * Math.max(0, away));
        }
    }

    private final Vector3f corner = new Vector3f();

    /** 4つの角で決まる布の1枚（ピクセル単位。両面）。 */
    private void patch(float[] a, float[] b, float[] c, float[] d, int rgb, int light) {
        patch(a, b, c, d, rgb, light, 1);
    }

    /** up は、上を向いた面の光の受け方（1 = 面の向きのまま。小さいほど、縦に垂れた布と同じ明るさになる）。 */
    private void patch(float[] a, float[] b, float[] c, float[] d, int rgb, int light, float up) {
        Vector3f n = new Vector3f(c[0] - a[0], c[1] - a[1], c[2] - a[2]).cross(d[0] - b[0], d[1] - b[1], d[2] - b[2]);
        // 体の中心から外を向かせる
        if (n.x * (a[0] + c[0]) + n.z * (a[2] + c[2]) - n.y < 0) n.negate();
        n.y *= up;
        if (n.lengthSquared() < 1e-8F) return;
        n.normalize();
        float u = Math.floorMod((int) (a[0] * 3 + a[1] * 5), 24) / 32F, v = Math.floorMod((int) (a[2] * 4 + a[1]), 24) / 32F, k = 2 / 32F;
        FxDraw.uvVertex(vc, pose.last(), a[0] * P, a[1] * P, a[2] * P, u, v, light, rgb, 255, n.x, n.y, n.z);
        FxDraw.uvVertex(vc, pose.last(), b[0] * P, b[1] * P, b[2] * P, u + k, v, light, rgb, 255, n.x, n.y, n.z);
        FxDraw.uvVertex(vc, pose.last(), c[0] * P, c[1] * P, c[2] * P, u + k, v + k, light, rgb, 255, n.x, n.y, n.z);
        FxDraw.uvVertex(vc, pose.last(), d[0] * P, d[1] * P, d[2] * P, u, v + k, light, rgb, 255, n.x, n.y, n.z);
    }

    /** 裾の縁取り: 布の下の端に、少し外へ浮かせた細い帯。 */
    private void hem(float[] a, float[] b, float[] c, float[] d, int rgb) {
        float[][] q = new float[4][];
        float[][] in = {d, c};
        float[][] up = {a, b};
        for (int i = 0; i < 2; i++) {
            float len = Mth.sqrt(in[i][0] * in[i][0] + in[i][2] * in[i][2]), ox = in[i][0] / len * 0.1F, oz = in[i][2] / len * 0.1F;
            q[i] = new float[]{Mth.lerp(0.72F, up[i][0], in[i][0]) + ox, Mth.lerp(0.72F, up[i][1], in[i][1]), Mth.lerp(0.72F, up[i][2], in[i][2]) + oz};
            q[3 - i] = new float[]{in[i][0] + ox, in[i][1] + 0.05F, in[i][2] + oz};
        }
        patch(q[0], q[1], q[2], q[3], rgb, light);
    }

    /** 3点の間の点（b を kb、c を kc、残りを a の重みで混ぜる）。 */
    private static float[] mean(float[] a, float[] b, float[] c, float kb, float kc) {
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) out[i] = a[i] * (1 - kb - kc) + b[i] * kb + c[i] * kc;
        return out;
    }

    /** 小さな星（いつも明るい十字）。布の1枚（a・b・c・d。{@link #patch} と同じ並び）の面に沿わせて、面の上の点 at に貼る。 */
    private void spark(float[] at, float[] a, float[] b, float[] c, float[] d, float r, int rgb) {
        Vector3f n = new Vector3f(c[0] - a[0], c[1] - a[1], c[2] - a[2]).cross(d[0] - b[0], d[1] - b[1], d[2] - b[2]);
        if (n.lengthSquared() < 1e-8F) return;
        n.normalize();
        if (n.x * (a[0] + c[0]) + n.z * (a[2] + c[2]) - n.y < 0) n.negate();
        Vector3f across = new Vector3f(c[0] - d[0], c[1] - d[1], c[2] - d[2]);
        across.fma(-across.dot(n), n).normalize();
        Vector3f down = new Vector3f(n).cross(across);
        for (int k = 0; k < 2; k++) {
            float w = r * (k == 0 ? 1.6F : 0.4F), h = r * (k == 0 ? 0.4F : 1.6F);
            float[][] q = new float[4][];
            for (int i = 0; i < 4; i++) {
                float x = i == 0 || i == 3 ? -w : w, y = i < 2 ? -h : h;
                q[i] = new float[]{at[0] + n.x * 0.05F + across.x * x + down.x * y, at[1] + n.y * 0.05F + across.y * x + down.y * y,
                        at[2] + n.z * 0.05F + across.z * x + down.z * y};
            }
            patch(q[0], q[1], q[2], q[3], rgb, FxDraw.FULL_BRIGHT);
        }
    }

    /** フリルの付け襟: 首のまわりに、波打つ白い布を2段。縁に染めた色の細い線、前に蝶結び。 */
    private void ruffleCollar() {
        // 寝た白い布は光をまともに受けて、服の白より光って見えるので、色と光の受け方を抑える
        int cloth = 0xF6F4F2, fold = 0xDFDCDA;
        float up = 0.45F;
        for (int tier = 0; tier < 2; tier++) {
            float rx = tier == 0 ? 5.3F : 4.5F, rz = tier == 0 ? 3.75F : 3.2F, y = tier == 0 ? -7.7F : -8.15F, drop = tier == 0 ? 1.75F : 0.95F;
            int waves = tier == 0 ? 12 : 10;
            float[] in0 = null, mid0 = null, out0 = null, edge0 = null;
            for (int i = 0; i <= waves * 2; i++) {
                float a = Mth.PI * i / waves, wave = i % 2 == 0 ? 1 : -1, r = 1 + 0.045F * wave;
                float[] in = {2.4F * Mth.sin(a), y - 0.2F, -1.8F * Mth.cos(a)};
                float[] out = {rx * r * Mth.sin(a), y + drop + 0.17F * wave, -rz * r * Mth.cos(a)};
                // 肩と上がった腕の上へ載せる（間の段も持ち上げないと、肩の角が布を突き抜ける）
                float[] mid = {0.6F * out[0] + 0.4F * in[0], y - 0.1F + 0.45F * drop, 0.6F * out[2] + 0.4F * in[2]};
                int s = out[0] > 0 ? 1 : -1;
                float round = 1.75F + 0.12F * tier, gap = 0.32F + 0.14F * tier + 0.65F * model.room.sleeve();
                drape(mid, s, round);
                drape(out, s, round);
                lie(in, s, gap);
                lie(mid, s, gap);
                lie(out, s, gap);
                float[] edge = {out[0] * 1.02F, out[1] + 0.2F, out[2] * 1.02F};
                if (in0 != null) {
                    patch(in0, in, mid, mid0, i % 2 == 0 ? cloth : fold, light, up);
                    patch(mid0, mid, out, out0, i % 2 == 0 ? cloth : fold, light, up);
                    patch(out0, out, edge, edge0, i % 2 == 0 ? c : dark, light, up);
                }
                in0 = in;
                mid0 = mid;
                out0 = out;
                edge0 = edge;
            }
        }
        at(0, -6.9F, -3.95F);
        for (int s = -1; s <= 1; s += 2) {
            pose.pushPose();
            pose.scale(s, 1, 1);
            tri(0.1F, 0, 2.1F, -1.05F, 2.1F, 0.85F, -0.28F, 0.28F, 1, c);
            tri(0.5F, -0.02F, 1.9F, -0.6F, 1.9F, 0.45F, -0.36F, -0.2F, 1, dark);
            pose.pushPose();
            turnZ(-12 + 3 * Mth.sin(age * 0.07F + s) - 6 * sway.bounce);
            b(0.1F, 0.2F, -0.16F, 0.8F, 2.6F, 0.18F, mix(c, 0x000000, 0.1F));
            tri(0.1F, 2.6F, 0.8F, 2.6F, 0.8F, 3.2F, -0.16F, 0.18F, 1, mix(c, 0x000000, 0.1F));
            pose.popPose();
            pose.popPose();
        }
        b(-0.5F, -0.55F, -0.45F, 0.5F, 0.5F, 0.35F, pale);
        pose.popPose();
    }

    // ------------------------------------------------------------------ 腰（腰の箱: x -3.5〜3.5、y -3〜0、z -2〜2）

    private static final Lathe TUBE_CORK = new Lathe(8, new float[]{-0.52F, 0.74F, 0.74F, 4}, new float[]{-0.82F, 0.74F, 0.74F, 4},
            new float[]{-0.82F, 0.42F, 0.42F, 4}, new float[]{-1.3F, 0.5F, 0.5F, 4});
    /** 試験管（底の角は斜め）。 */
    private static final Lathe TUBE = new Lathe(8, new float[]{3.72F, 0.34F, 0.34F, 4}, new float[]{3.3F, 0.62F, 0.62F, 4},
            new float[]{-0.55F, 0.62F, 0.62F, 4});

    /** 試験管の中の光る液体: 液面の高さ top（x の向きに tilt だけ傾く）から、底まで。前の面は少し明るい。 */
    private void liquid(float top, float tilt, int rgb, int front) {
        final int n = 8;
        float[][] prev = null;
        for (int i = 0; i <= n; i++) {
            float a = (i - 0.5F) * Mth.TWO_PI / n, x = Lathe.flat(Mth.sin(a), n, 4), z = -Lathe.flat(Mth.cos(a), n, 4);
            float[][] line = {{0, top, 0}, {0.44F * x, top + tilt * x, 0.44F * z}, {0.44F * x, 3.2F, 0.44F * z}, {0.24F * x, 3.5F, 0.24F * z}, {0, 3.5F, 0}};
            if (prev != null) {
                for (int k = 0; k < 4; k++) {
                    quad(line[k], prev[k], prev[k + 1], line[k + 1], k == 0 || i == 1 ? front : rgb, FxDraw.FULL_BRIGHT);
                }
            }
            prev = line;
        }
    }

    /** 試験管ベルト: 腰を回る革のベルトと、前に下げた3本の試験管。中の光る液体は、歩くと液面が傾いて揺れる。 */
    private void testTubeBelt() {
        int leather = 0x5A4236, stitch = 0x3E2C24, cork = 0xC79A66;
        b(-4, -3.1F, -2.5F, 4, -2.1F, -2, leather);
        b(-4, -3.1F, 2, 4, -2.1F, 2.5F, leather);
        b(-4, -3.1F, -2, -3.5F, -2.1F, 2, leather);
        b(3.5F, -3.1F, -2, 4, -2.1F, 2, leather);
        b(-3.7F, -3.3F, -2.7F, -2.5F, -1.9F, -2.4F, GOLD);                // 留め金
        b(-3.4F, -3.0F, -2.75F, -2.8F, -2.2F, -2.65F, stitch);
        pose.popPose();
        pose.pushPose();
        model.toSkirtFront(pose);
        float[] xs = {-1.45F, 0.55F, 2.55F}, fill = {0.62F, 0.78F, 0.5F};
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.translate(xs[i] * P, 0, -1.05F * P);
            turnZ(4 * Mth.sin(age * 0.05F + i) * walk + sway.turn * 14);
            b(-0.85F, -0.15F, -0.75F, 0.85F, 0.55F, 0.7F, leather);        // 差し込む輪
            b(-0.87F, 0.05F, -0.77F, 0.87F, 0.3F, 0.72F, stitch);
            turn(TUBE_CORK, (segment, k) -> segment < 1 ? 0xE4F2FA : cork);  // 口の縁と、栓
            // 液体: 液面は体の揺れに遅れて傾く
            float top = 3.35F - 3.0F * fill[i], slope = Mth.clamp(sway.turn * 1.2F + sway.bounce * 0.75F * Mth.sin(swing * 0.6662F + i), -0.6F, 0.6F);
            int glow = mix(c, WHITE, 0.2F + 0.12F * Mth.sin(age * 0.1F + i * 2));
            liquid(top, slope * 0.6F, glow, mix(glow, WHITE, 0.3F));
            float t = (age * 0.02F + i * 0.37F) % 1;                       // のぼる泡
            float by = Mth.lerp(t, 3.1F, top + 0.3F), bx = 0.18F * Mth.sin(age * 0.11F + i * 3);
            lamp(bx - 0.11F, by - 0.11F, -0.5F, bx + 0.11F, by + 0.11F, -0.4F, WHITE);
            pose.popPose();
        }
        VertexConsumer pane = translucent();
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.translate(xs[i] * P, 0, -1.05F * P);
            turnZ(4 * Mth.sin(age * 0.05F + i) * walk + sway.turn * 14);
            TUBE.draw(pose, pane, light, 46, (segment, k) -> 0xDDF2FF);
            FxDraw.box(pose, pane, -0.42F * P, -0.3F * P, -0.64F * P, -0.24F * P, 2.6F * P, -0.61F * P, FxDraw.FULL_BRIGHT, WHITE, 120);   // 映り込み
            pose.popPose();
        }
    }

    private static final int BERRY_SIDES = 8;
    private static final float BERRY_SQUARE = 2.8F;
    private static final float[][] BERRY_RINGS = {{4.95F, 0.65F, 0.5F, BERRY_SQUARE}, {3.3F, 1.7F, 1.15F, BERRY_SQUARE}, {1.7F, 2.0F, 1.35F, BERRY_SQUARE}, {0.8F, 1.3F, 0.9F, BERRY_SQUARE}};
    private static final Lathe BERRY = new Lathe(BERRY_SIDES, BERRY_RINGS);
    /** 種の場所: 面（0 が前、+ が体の左）、面の中の横の位置（0〜1）、高さ。初めの1つは、つやの白い点。 */
    private static final float[][] SEEDS = {{-1, 0.55F, 1.95F}, {0, 0.24F, 1.85F}, {0, 0.76F, 2.15F}, {0, 0.36F, 2.85F}, {0, 0.8F, 3.2F}, {0, 0.3F, 3.85F}, {0, 0.7F, 4.25F},
            {1, 0.5F, 2.3F}, {1, 0.5F, 3.35F}, {-1, 0.5F, 2.8F}, {-1, 0.5F, 3.7F}, {2, 0.4F, 2.7F}, {-2, 0.6F, 2.5F}};
    private static final Lathe CALYX = new Lathe(8, new float[]{0.12F, 0.85F, 0.68F, 3}, new float[]{-0.3F, 0.7F, 0.55F, 3},
            new float[]{-0.3F, 0.24F, 0.24F, 4}, new float[]{-1, 0.2F, 0.2F, 4, 0.12F});

    private static final Lathe BUNNY_TAIL = new Lathe(8, new float[]{4.1F, 1.25F, 1.25F, 3.2F}, new float[]{3.2F, 2.05F, 2.05F, 3.2F},
            new float[]{1, 2.05F, 2.05F, 3.2F}, new float[]{0.2F, 1.25F, 1.25F, 3.2F}, new float[]{-0.5F, 0.9F, 0.9F, 3.2F});

    /** うさぎのしっぽ: 角を落とした、ころんとした玉。先が明るい。ときどき左右へぴこぴこ振る。 */
    private void bunnyTail() {
        float t = age % 80;
        float wag = (t < 16 ? 14 * Mth.sin(t * Mth.PI / 4) : 0) + 6 * walk * Mth.sin(age * 0.5F);
        int soft = mix(c, WHITE, 0.45F);
        // 換装型は自分の尾の左どなり、放電型は腰の機械の外に付ける
        boolean fox = android.kind() == AndroidKind.SHIFT;
        at(fox ? 2.7F : 0, -1.0F, android.kind() == AndroidKind.SPARK ? 4.2F : fox ? 1.6F : 2.0F);
        turnY(fox ? wag + 34 : wag);
        turnX(18);
        lieZ();
        turn(BUNNY_TAIL, (segment, i) -> segment < 1 ? soft : segment == 3 ? dark : c);
        pose.popPose();
    }

    /** いちごのポシェット: 腰の前の左に下げた、ふっくらしたいちご。歩くと弾み、緑のへたが遅れて揺れる。 */
    private void strawberryPochette() {
        int seed = 0xFFE9A0, leaf = 0x5FB04A, leafDark = 0x3F8636, strap = 0xF4E6D8;
        b(-4, -3.07F, -2.45F, 4, -2.3F, -2, strap);                       // 細いベルト
        b(-4, -3.07F, 2, 4, -2.3F, 2.45F, strap);
        b(-3.95F, -3.07F, -2, -3.5F, -2.3F, 2, strap);
        b(3.5F, -3.07F, -2, 3.95F, -2.3F, 2, strap);
        pose.popPose();
        pose.pushPose();
        model.toSkirtFront(pose);
        pose.translate(2.2F * P, (-0.7F - 0.9F * Math.max(0, sway.bounce)) * P, -0.6F * P);
        turnZ(6 + 26 * sway.turn + 5 * Mth.sin(swing * 0.6662F) * walk);
        turnX(-9 * sway.bounce);
        b(-0.95F, -0.5F, -0.95F, -0.65F, 1.2F, -0.65F, strap);            // 下げひも
        b(0.65F, -0.5F, -0.95F, 0.95F, 1.2F, -0.65F, strap);
        float z = -1.15F;
        at(0, 0, z);
        turn(BERRY, c);
        for (int i = 0; i < SEEDS.length; i++) {                          // 種は、面に沿わせる
            float y = SEEDS[i][2];
            int k = 0;
            while (k < BERRY_RINGS.length - 2 && y < BERRY_RINGS[k + 1][0]) k++;
            float[] lo = BERRY_RINGS[k], hi = BERRY_RINGS[k + 1];
            float t = (y - lo[0]) / (hi[0] - lo[0]), rx = Mth.lerp(t, lo[1], hi[1]), rz = Mth.lerp(t, lo[2], hi[2]);
            float a = (SEEDS[i][0] - 0.5F) * Mth.TWO_PI / BERRY_SIDES, a1 = a + Mth.TWO_PI / BERRY_SIDES;
            float x0 = rx * Lathe.flat(Mth.sin(a), BERRY_SIDES, BERRY_SQUARE), x1 = rx * Lathe.flat(Mth.sin(a1), BERRY_SIDES, BERRY_SQUARE);
            float z0 = -rz * Lathe.flat(Mth.cos(a), BERRY_SIDES, BERRY_SQUARE), z1 = -rz * Lathe.flat(Mth.cos(a1), BERRY_SIDES, BERRY_SQUARE);
            at(Mth.lerp(SEEDS[i][1], x0, x1), y, Mth.lerp(SEEDS[i][1], z0, z1));
            turnY((float) -Math.toDegrees(Mth.atan2(z1 - z0, x1 - x0)));
            if (i == 0) b(-0.2F, -0.3F, -0.09F, 0.2F, 0.3F, 0.15F, pale);     // つや
            else b(-0.12F, -0.19F, -0.09F, 0.12F, 0.19F, 0.15F, seed);
            pose.popPose();
        }
        pose.popPose();
        pose.pushPose();                                                // へた
        pose.translate(0, 0.75F * P, z * P);
        turn(CALYX, (segment, i) -> segment < 2 ? leafDark : leaf);
        for (int i = 0; i < 5; i++) {
            pose.pushPose();
            turnY(i * 72 + 36);
            turnX(18 + 20 * sway.bounce + 4 * Mth.sin(age * 0.07F + i));
            // 真ん中が少し高い、先のとがった葉
            float[] root = {0, -0.2F, 0.3F}, tip = {0, 0.05F, 2.15F}, left = {-0.55F, 0.1F, 1.05F}, right = {0.55F, 0.1F, 1.05F}, mid = {0, -0.16F, 1.1F};
            quad(root, left, mid, root, leaf, light);
            quad(mid, left, tip, tip, leaf, light);
            quad(root, mid, right, root, mix(leaf, leafDark, 0.35F), light);
            quad(mid, tip, right, right, mix(leaf, leafDark, 0.35F), light);
            pose.popPose();
        }
        pose.popPose();
    }

    // ------------------------------------------------------------------ 手（左手の先。前腕を前へ水平に出すので、上は -z、前は +y）

    private static final Lathe BOTTLE_CORK = new Lathe(8, new float[]{-4, 1.02F, 1.02F, 3}, new float[]{-4.38F, 1.02F, 1.02F, 3},
            new float[]{-4.38F, 0.68F, 0.68F, 3}, new float[]{-5.2F, 0.8F, 0.8F, 3});
    private static final Lathe BOTTLE_BASE = new Lathe(8, new float[]{0.9F, 1.4F, 1.4F, 3}, new float[]{0.45F, 1.4F, 1.4F, 3});
    private static final Lathe BOTTLE = new Lathe(8, new float[]{0.5F, 1.35F, 1.35F, 3}, new float[]{-0.1F, 1.98F, 1.98F, 3},
            new float[]{-2.6F, 1.98F, 1.98F, 3}, new float[]{-3.6F, 0.9F, 0.9F, 3}, new float[]{-4.1F, 0.9F, 0.9F, 3});
    private static final Lathe BOTTLE_NECK = new Lathe(8, new float[]{-2.75F, 1.86F, 1.86F, 3}, new float[]{-3.6F, 0.94F, 0.94F, 3},
            new float[]{-4.1F, 0.94F, 0.94F, 3});

    private static final Lathe CANOPY = new Lathe(8, new float[]{-22.8F, 0.6F, 0.6F}, new float[]{-22, 4.9F, 4.9F}, new float[]{-20.15F, 8.8F, 8.8F},
            new float[]{-20.35F, 8.95F, 8.95F}, new float[]{-22.3F, 5, 5}, new float[]{-23.1F, 0.6F, 0.6F});

    /** 傘: 柄を上へ。頭の上に、2段に折れた8枚張りの染めた布と骨の先、てっぺんの石突き。手元は曲がった持ち手（z は負の向きが上）。 */
    private void umbrella() {
        b(-0.25F, 0.2F, -22.8F, 0.25F, 0.7F, 0.6F, 0x5A4A3A);              // 柄
        b(-0.25F, 0.2F, 0.6F, 1.2F, 0.7F, 1.1F, 0x4A3A2C);                // 持ち手（下へ曲がる）
        b(0.8F, 0.2F, -0.4F, 1.3F, 0.7F, 0.6F, 0x4A3A2C);
        b(-0.25F, 0.2F, -24.0F, 0.25F, 0.7F, -23.0F, 0xC8C8C8);            // 石突き
        at(0, 0.45F, 0);
        for (int i = 0; i < 8; i++) {                                    // 骨の先
            pose.pushPose();
            turnZ(i * 45 + 22.5F);
            b(-0.2F, 9.3F, -20.45F, 0.2F, 9.95F, -20.05F, 0xC8C8C8);
            pose.popPose();
        }
        lieZ();
        int cloth = mix(c, 0x000000, 0.1F);
        turn(CANOPY, (segment, i) -> segment < 2 ? dark : (i & 1) == 0 ? c : cloth);
        pose.popPose();
    }

    /** ブラックホールの小瓶: コルク栓の角ばった瓶の中に、小さな黒い球と、傾いて回る降着円盤。 */
    private void blackHoleBottle() {
        at(0, 0.45F, -0.6F);
        turnX(90);                                                      // ここから先は、下が +y、前が -z
        turn(BOTTLE_CORK, (segment, i) -> segment < 1 ? GOLD : 0xB98A58);   // 金の口輪と、コルク
        turn(BOTTLE_BASE, GOLD_SH);                                       // 底の台
        pose.pushPose();
        pose.translate(0, (-1.65F + 0.12F * Mth.sin(age * 0.08F)) * P, 0);
        pose.pushPose();
        turnZ(-16);
        turnX(14);
        turnY(age * 5);
        hoop(1.72F, 0.34F, -0.05F, 0.05F, 8, true, dark);
        hoop(1.4F, 0.36F, -0.08F, 0.08F, 8, true, c);
        hoop(1.06F, 0.26F, -0.1F, 0.1F, 8, true, mix(c, WHITE, 0.7F));
        for (int i = 0; i < 3; i++) {                                    // 円盤の明るい所
            pose.pushPose();
            turnY(i * 120);
            lamp(-0.3F, -0.11F, 1.05F, 0.3F, 0.11F, 1.6F, mix(c, WHITE, 0.45F));
            pose.popPose();
        }
        pose.popPose();
        ball(0, 0, 0, 0.72F, 0.72F, 0.72F, 0x050308);
        pose.popPose();
        // 光の輪（正面から見える縁）と、瓶のガラス
        VertexConsumer pane = translucent();
        BOTTLE.draw(pose, pane, light, 60, (segment, i) -> 0xD8ECFF);
        BOTTLE_NECK.draw(pose, pane, light, 60, (segment, i) -> 0xE6F4FF);   // 肩から口は厚いガラス
        edges(pane, BOTTLE, 100);
        turnY(45);                                                      // 映り込みは、左前の斜めの面に
        FxDraw.box(pose, pane, -0.25F * P, -2.5F * P, -2.23F * P, 0.2F * P, -1.1F * P, -2.19F * P, FxDraw.FULL_BRIGHT, WHITE, 140);
        FxDraw.box(pose, pane, -0.25F * P, -0.85F * P, -2.23F * P, 0.2F * P, -0.55F * P, -2.19F * P, FxDraw.FULL_BRIGHT, WHITE, 115);
        pose.popPose();
    }

    /** ひつじの抱き枕: 両腕で胸に抱えた、もこもこのひつじ。息に合わせてゆっくり上下する。 */
    private void sheepPillow() {
        int face = 0x5A4A4C, soft = mix(c, WHITE, 0.35F), hoof = 0x3F3437;
        float breath = Mth.sin(age * 0.08F);
        at(0, -3.6F + 0.18F * breath, -4.3F);
        turnZ(5);
        turnX(4 + breath);
        ball(0, 0, 0, 3.6F, 2.75F, 1.9F, c);                             // 体
        // 毛のもこもこ（ふちに沿って玉を並べる）
        float[][] tufts = {{-3.0F, -1.0F, 1.25F}, {-2.75F, 1.05F, 1.2F}, {-1.3F, 2.2F, 1.15F}, {0.7F, 2.35F, 1.2F}, {2.5F, 1.4F, 1.25F}, {3.1F, -0.5F, 1.2F},
                {2.1F, -2.0F, 1.2F}, {-1.9F, -2.1F, 1.15F}};
        for (float[] q : tufts) {
            ball(q[0], q[1], -0.15F, q[2], q[2], 1.55F, q[0] > 0 ? c : soft);
        }
        at(-0.2F, -1.55F, -1.95F);                                        // 顔
        turnZ(-5);
        ball(0, 0, 0, 1.6F, 1.35F, 1.0F, face);
        ball(0, -1.35F, 0.2F, 1.55F, 0.85F, 1.0F, soft);                 // 前髪の毛
        for (int s = -1; s <= 1; s += 2) {
            pose.pushPose();
            pose.scale(s, 1, 1);
            b(0.5F, -0.15F, -1.05F, 1.1F, 0.03F, -0.8F, INK);             // 閉じた目
            b(0.62F, 0.35F, -1.02F, 1.12F, 0.65F, -0.8F, 0xE89C9C);        // ほお
            pose.translate(1.45F * P, -0.45F * P, 0.1F * P);             // 耳
            turnZ(20 + 6 * now(140, s * 30, 9));
            b(0, -0.35F, -0.3F, 1.3F, 0.4F, 0.3F, face);
            b(0.2F, -0.15F, -0.36F, 1.05F, 0.25F, -0.2F, 0xC99A98);
            pose.popPose();
        }
        b(-0.3F, 0.35F, -1.12F, 0.3F, 0.6F, -0.9F, INK);
        pose.popPose();
        for (int s = -1; s <= 1; s += 2) {                                // 足
            b(s * 1.7F - 0.55F, 2.3F, -1.35F, s * 1.7F + 0.55F, 3.7F, -0.3F, face);
            b(s * 1.7F - 0.57F, 3.3F, -1.37F, s * 1.7F + 0.57F, 3.85F, -0.28F, hoof);
        }
        pose.popPose();
    }

    /**
     * 飾りの透けるガラス（{@code entity_translucent} と同じ描き方）。まとめて描くとき（{@link EntityBatches}）に、奥の目の光より後へ回せるよう、
     * 名前を分ける。
     */
    static final class Glass extends RenderType {
        static final RenderType TYPE = create(EntityBatches.DECOR_GLASS, com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY,
                com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, TRANSIENT_BUFFER_SIZE, true, true, CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                        .setTextureState(new TextureStateShard(FxDraw.WHITE, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .createCompositeState(true));

        private Glass(String name, com.mojang.blaze3d.vertex.VertexFormat format, com.mojang.blaze3d.vertex.VertexFormat.Mode mode, int size,
                      boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sort, setup, clear);
        }
    }
}
