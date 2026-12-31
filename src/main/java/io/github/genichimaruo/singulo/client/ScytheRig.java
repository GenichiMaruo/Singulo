package io.github.genichimaruo.singulo.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 大鎌型の持ち方。鎌の向きと両手の位置を胴の座標で決め、腕の角度は手が柄に届くように逆算する（両手が柄から離れない）。
 * 座標はモデルのもの（+X が体の左、+Y が下、-Z が前。単位は1/16）。
 */
final class ScytheRig {
    /** 右手の位置・鎌の向き（+Y が柄の先、+X が刃の先）・左手が柄を握る所（右手からの長さ。先の側が正）と、その強さ。 */
    record Grasp(Vector3f hand, Quaternionf aim, float leftAt, float leftHold) {
        static Grasp of(float x, float y, float z, Vector3f shaft, Vector3f blade, float leftAt, float leftHold) {
            Vector3f up = new Vector3f(shaft).normalize();
            Vector3f side = new Vector3f(blade).sub(new Vector3f(up).mul(up.dot(blade))).normalize();
            Quaternionf aim = new Matrix3f(side, up, new Vector3f(side).cross(up)).getNormalizedRotation(new Quaternionf());
            return new Grasp(new Vector3f(x, y, z), aim, leftAt, leftHold);
        }

        Grasp mix(Grasp to, float k) {
            return new Grasp(new Vector3f(hand).lerp(to.hand, k), new Quaternionf(aim).slerp(to.aim, k), Mth.lerp(k, leftAt, to.leftAt),
                    Mth.lerp(k, leftHold, to.leftHold));
        }
    }

    /** 立てて持つ: 柄を体の右に立て、刃を頭の上から左前へ。左手は空ける。 */
    static final Grasp REST = Grasp.of(-6.4F, -2.6F, -4.2F, new Vector3f(0.03F, -1, 0.07F), new Vector3f(0.9F, 0, -0.42F), -4.5F, 0);
    /** 頭や傘を避けて立てる: 柄を右へ少し離して外へ傾け、刃は頭の上ではなく前へ向ける。 */
    static final Grasp CLEAR = Grasp.of(-7.6F, -2.6F, -4.6F, new Vector3f(-0.16F, -1, 0.02F), new Vector3f(0.05F, 0, -1), -4.5F, 0);
    /** 皆既の間: 鎌を右後ろへ高く掲げ、左手は黒い太陽へ差し向ける。 */
    static final Grasp CHANNEL = Grasp.of(-7.6F, -6.4F, -2.2F, new Vector3f(-0.42F, -0.84F, 0.34F), new Vector3f(0.8F, -0.3F, -0.5F), -4.5F, 0);
    /** 引き寄せ: 刃を下へ向けて前へ伸ばす → 手前へ引き上げる。どちらも、両手と石突きが胴の外を通る位置。 */
    static final Grasp HOOK_REACH = Grasp.of(-2.8F, -6.6F, -8, new Vector3f(0.15F, -0.3F, -0.93F), new Vector3f(0.25F, 0.9F, -0.35F), -4.5F, 1);
    static final Grasp HOOK_DRAW = Grasp.of(-3.8F, -6.2F, -4.8F, new Vector3f(-0.5F, -0.8F, -0.3F), new Vector3f(0.3F, 0.76F, -0.6F), -4, 1);

    /** 水平に薙ぐ途中の持ち方。turn は柄の向き（度。0 が正面、正が体の左）、lift は刃先の上がり方。 */
    static Grasp swing(float turn, float lift) {
        float s = Mth.sin(turn * Mth.DEG_TO_RAD), c = Mth.cos(turn * Mth.DEG_TO_RAD);
        return Grasp.of(palmX(s), -4.5F, palmZ(s, c), new Vector3f(s, -lift, -c), new Vector3f(c, 0, s), spread(s), 1);
    }

    /** 横へ振るほど、柄を体から前へ離す（柄に添えた左の前腕が、胴に食い込まない）。左へ振るときは、両手の間も詰めて、左手を柄に届かせる。 */
    private static float palmX(float s) { return -2 + 4.5F * s - 1.5F * Math.max(0, s); }

    private static float palmZ(float s, float c) { return -3.6F - 4 * c - 1.3F * Math.abs(s); }

    private static float spread(float s) { return -4.5F + Math.max(0, s); }

    /** 逆向きに斬り上げる途中の持ち方。刃を返して、turn の減る向きへ刃先を向ける。 */
    static Grasp back(float turn, float lift) {
        float s = Mth.sin(turn * Mth.DEG_TO_RAD), c = Mth.cos(turn * Mth.DEG_TO_RAD);
        return Grasp.of(palmX(s), -4.5F - 1.5F * lift, palmZ(s, c), new Vector3f(s, -lift, -c), new Vector3f(-c, 0, -s), spread(s), 1);
    }

    /** 腰の後ろの円刃を取る所と、前へ投げきった左手の位置。 */
    static final Vector3f RING_DOCK = new Vector3f(4.6F, -0.8F, 3.2F), RING_THROW = new Vector3f(3.2F, -7.4F, -8);

    private static final float UPPER = 4.5F, FORE = 4.4F;

    private static Quaternionf rotation(ModelPart part) {
        return new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
    }

    private static void rotate(ModelPart part, Quaternionf q, float weight) {
        Vector3f e = angles(q);
        part.xRot = turn(part.xRot, e.x, weight);
        part.yRot = turn(part.yRot, e.y, weight);
        part.zRot = turn(part.zRot, e.z, weight);
    }

    /** 部品の回転（ZYX の順）に直した角度。JOML 1.10.5 の getEulerAnglesZYX は多くの向きで違う値を返すので、行列から求める。 */
    static Vector3f angles(Quaternionf q) {
        Matrix3f m = new Matrix3f().rotation(q);
        return new Vector3f((float) Math.atan2(m.m12, m.m22), (float) Math.asin(Mth.clamp(-m.m02, -1, 1)), (float) Math.atan2(m.m01, m.m00));
    }

    private static float turn(float from, float to, float weight) {
        return from + Mth.wrapDegrees((to - from) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * weight;
    }

    /** 手が hand に届くように、肩とひじを曲げる（届かなければ、その向きへいっぱいに伸ばす）。 */
    static void reach(ModelPart arm, ModelPart forearm, Vector3f hand, float weight) {
        if (weight <= 0) return;
        Vector3f way = new Vector3f(hand).sub(arm.x, arm.y, arm.z);
        float d = Mth.clamp(way.length(), 1.5F, UPPER + FORE - 0.02F);
        float bend = -(Mth.PI - (float) Math.acos((UPPER * UPPER + FORE * FORE - d * d) / (2 * UPPER * FORE)));
        Vector3f tip = new Vector3f(0, UPPER + FORE * Mth.cos(bend), FORE * Mth.sin(bend));
        rotate(arm, new Quaternionf().rotationTo(tip, way), weight);
        forearm.xRot = turn(forearm.xRot, bend, weight);
        forearm.yRot *= 1 - weight;
        forearm.zRot *= 1 - weight;
    }

    /** 左手を添える強さ: 柄が体の右から前へ回り始めてから手を伸ばし、右へ戻る前に離す（右に立てた柄へは、胴を突き抜けないと届かない）。 */
    static float grab(float k) {
        float u = Mth.clamp((k - 0.35F) / 0.65F, 0, 1);
        return u * u * (3 - 2 * u);
    }

    /** つなぎのあとの腕に合わせて、鎌の向きを aim に保ち、左手を柄へ添える。 */
    static void settle(ModelPart armR, ModelPart forearmR, ModelPart grip, ModelPart armL, ModelPart forearmL, Quaternionf aim, float leftAt, float leftHold) {
        Quaternionf upper = rotation(armR), fore = new Quaternionf(upper).mul(rotation(forearmR));
        rotate(grip, new Quaternionf(fore).conjugate().mul(aim), 1);
        float hold = grab(leftHold);
        if (hold <= 0) return;
        Vector3f hand = new Vector3f(armR.x, armR.y, armR.z).add(upper.transform(new Vector3f(0, UPPER, 0)))
                .add(fore.transform(new Vector3f(grip.x, grip.y, grip.z)));
        hand.add(aim.transform(new Vector3f(0, leftAt, 0))).sub(armL.x, armL.y, armL.z);
        KatanaRig.fitLimb(armL, forearmL, FORE, hand, new Vector3f(1, 0.35F, -0.6F), hold);     // ひじは体の前の外へ張る
        armL.zRot -= 1.4F * hold * (1 - hold);                                                    // 手を添える・離す間は、胴をよけて外を回す
    }

    /** 今の腕のまま、握った物 grip の +Y を、胴の座標の向き dir へ向ける。 */
    static void point(ModelPart arm, ModelPart forearm, ModelPart grip, Vector3f dir) {
        Quaternionf held = rotation(arm).mul(rotation(forearm)).conjugate();
        rotate(grip, held.mul(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), dir)), 1);
    }

    private ScytheRig() {}
}
