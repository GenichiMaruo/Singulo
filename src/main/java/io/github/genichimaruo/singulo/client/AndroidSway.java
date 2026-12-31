package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.BitAndroid;
import io.github.genichimaruo.singulo.android.GunnerAndroid;
import io.github.genichimaruo.singulo.android.KatanaAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;

/**
 * 装飾の、遅れてついてくる揺れ（垂れた耳・ポシェット・試験管の液面・ゼンマイのよけ）。個体ごとに、ばねの今の位置と速さを覚える。
 * 進めるのは絵の時刻の差のぶんだけなので、同じ絵の中で何度呼んでも、姿の枠とワールドの両方で描いても、速さは変わらない。
 */
final class AndroidSway {
    private static final Map<RuinAndroid, AndroidSway> ALL = new WeakHashMap<>();
    /** ばねを進める1こまの長さ（tick）。 */
    private static final float STEP = 0.25F;

    /** 上下の弾み（歩くと 0〜1 で弾み、止まると行き過ぎてから 0 に落ち着く）。 */
    float bounce;
    /** 左右の揺れ（体の向きを変えると、遅れてついてくる。ラジアン）。 */
    float turn;
    /** ゼンマイの軸が後ろへよける量（0〜1。少し行き過ぎてから止まる）。 */
    float dodge;
    /** 犬のしっぽを振る位相（ラジアン）と、うれしさ（近くに人がいると 1 へ近づき、速く大きく振る）。 */
    float wag, glad;
    private float bounceSpeed, turnSpeed, dodgeSpeed, yaw;
    private double last = Double.NEGATIVE_INFINITY;

    private AndroidSway() {}

    /** limbSwing・walk は体の歩きの位相と速さ、yaw は体の向き（度）。 */
    static AndroidSway of(RuinAndroid android, float partialTick, float limbSwing, float walk) {
        AndroidSway s = ALL.computeIfAbsent(android, a -> new AndroidSway());
        double now = android.animationAge(partialTick);
        float yaw = Mth.rotLerp(partialTick, android.yBodyRotO, android.yBodyRot);
        float step = walk * (0.55F + 0.45F * Mth.sin(limbSwing * 0.6662F * 2)), away = dodging(android) ? 1 : 0;
        float glad = android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST).equals("dog_tail")
                && android.level().getNearestPlayer(android, 5) != null ? 1 : 0;
        double dt = now - s.last;
        if (dt < 0 || dt > 10) {
            s.bounce = step;
            s.dodge = away;
            s.glad = glad;
            s.turn = s.bounceSpeed = s.turnSpeed = s.dodgeSpeed = 0;
        } else {
            float turned = Mth.clamp(Mth.wrapDegrees(yaw - s.yaw), -45, 45) * Mth.DEG_TO_RAD;
            s.turn = Mth.clamp(s.turn - 0.5F * turned, -0.7F, 0.7F);
            for (float left = (float) dt; left > 1e-4F; left -= STEP) {
                float h = Math.min(STEP, left);
                s.bounceSpeed += (0.32F * (step - s.bounce) - 0.30F * s.bounceSpeed) * h;
                s.bounce += s.bounceSpeed * h;
                s.turnSpeed += (-0.16F * s.turn - 0.18F * s.turnSpeed) * h;
                s.turn += s.turnSpeed * h;
                s.dodgeSpeed += (0.55F * (away - s.dodge) - 0.62F * s.dodgeSpeed) * h;
                s.dodge += s.dodgeSpeed * h;
                s.glad += 0.12F * (glad - s.glad) * h;
                s.wag = (s.wag + (0.28F + 0.5F * s.glad) * h) % Mth.TWO_PI;
            }
        }
        s.last = now;
        s.yaw = yaw;
        return s;
    }

    /** 背中の武器が動いている間か（紅い刀の抜き差し・ビットの展開と回収・レールガンの出し入れ）。 */
    private static boolean dodging(RuinAndroid android) {
        int state = android.state();
        if (android instanceof KatanaAndroid) {
            return state >= KatanaAndroid.STATE_IAI_STANCE && state <= KatanaAndroid.STATE_IAI_ZANSHIN || state == KatanaAndroid.STATE_IAI_VICTORY;
        }
        if (android instanceof BitAndroid bit) {
            return state == BitAndroid.STATE_DEPLOY || bit.recallProgress(1) < 1;
        }
        return android instanceof GunnerAndroid && GunnerAndroid.railOut(state);
    }
}
