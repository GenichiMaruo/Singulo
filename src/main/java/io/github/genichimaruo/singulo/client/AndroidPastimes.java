package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.android.AndroidAccessoryItem;
import io.github.genichimaruo.singulo.android.AxeAndroid;
import io.github.genichimaruo.singulo.android.BitAndroid;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.GunnerAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.SaberAndroid;
import io.github.genichimaruo.singulo.android.ScytheAndroid;
import io.github.genichimaruo.singulo.android.WhipAndroid;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/**
 * 手が空いているアンドロイドの動き: その場の小さな仕草（伸び・服を気にする・つま先トントン・あくび・自己点検）と、
 * 拠点での過ごし方（ダンス・動物をなでる・ホログラムを読む・じゃんけん・雪遊び）の姿勢と、手元の光。
 *
 * <p>上体は前へ深く倒さない（お辞儀に見える）。腕の角度は、手先とひじの位置から逆算した値。
 */
final class AndroidPastimes {
    private AndroidPastimes() {}

    /** 本のページをめくる間隔と、めくる動きの始まり（tick。音は {@code AndroidLife.read}）。 */
    private static final int PAGE = 50, FLIP = 36;

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** a から b で上がり、c から d で下がる重み。 */
    private static float hold(float t, float a, float b, float c, float d) {
        return ease((t - a) / (b - a)) * (1 - ease((t - c) / (d - c)));
    }

    private static void turn(ModelPart part, float k, float x, float y, float z) {
        part.xRot = Mth.lerp(k, part.xRot, x);
        part.yRot = Mth.lerp(k, part.yRot, y);
        part.zRot = Mth.lerp(k, part.zRot, z);
    }

    private static void left(AndroidModel m, float k, float x, float y, float z, float elbow) {
        turn(m.armL, k, x, y, z);
        turn(m.forearmL, k, elbow, 0, 0);
    }

    /** 左腕の角度を左右反転して、右腕に使う。 */
    private static void right(AndroidModel m, float k, float x, float y, float z, float elbow) {
        turn(m.armR, k, x, -y, -z);
        turn(m.forearmR, k, elbow, 0, 0);
    }

    /** 右手に武器を持っているか（持っている間は、右手を上げたり胸へ寄せたりしない）。 */
    private static boolean armed(RuinAndroid android) {
        return !android.weaponStowed() && (android instanceof BladeAndroid || android instanceof WhipAndroid || android instanceof SaberAndroid
                || android instanceof AxeAndroid || android instanceof BitAndroid || android instanceof GunnerAndroid || android instanceof ScytheAndroid);
    }

    // ------------------------------------------------------------------ その場の小さな仕草

    /** 仕草 g の姿勢を重ねる。この型の仕草でなければ何もしない。 */
    static void gesture(AndroidModel m, RuinAndroid android, int g, float t) {
        switch (g) {
            case RuinAndroid.GESTURE_STRETCH -> stretch(m, android, t);
            case RuinAndroid.GESTURE_FUSS -> fuss(m, android, t);
            case RuinAndroid.GESTURE_TAP -> tap(m, android, t);
            case RuinAndroid.GESTURE_YAWN -> yawn(m, t);
            case RuinAndroid.GESTURE_CHECK -> check(m, t);
            case RuinAndroid.GESTURE_WIN -> win(m, t);
            case RuinAndroid.GESTURE_LOSE -> lose(m, t);
            case RuinAndroid.GESTURE_SNOWED -> snowed(m, t);
            default -> { }
        }
    }

    /** 伸び: 両手を頭の上へ上げ、左右へゆっくり揺れてから、力を抜く。武器を持っていれば左手だけで、体の横を伸ばす。 */
    private static void stretch(AndroidModel m, RuinAndroid android, float t) {
        float k = hold(t, 0, 15, 46, 64);
        float open = AndroidDecorations.wideOnHead(android.decorStyle(AndroidAccessoryItem.HEAD)) ? 0.8F : 0.42F;
        float sway = Mth.sin((t - 15) * 0.2F) * k;
        left(m, k, -2.95F, 0, open, -0.2F);
        m.armL.y -= 0.9F * k;                                     // 肩ごと引き上げる
        if (armed(android)) {
            m.torso.zRot -= 0.13F * k + 0.03F * sway;
            m.head.zRot -= 0.1F * k;
        } else {
            right(m, k, -2.95F, 0, open, -0.2F);
            m.armR.y -= 0.9F * k;
            m.torso.zRot += 0.07F * sway;
        }
        m.torso.xRot -= 0.08F * k;
        m.head.xRot -= 0.24F * k;
        m.head.xRot += 0.1F * hold(t, 50, 60, 62, 70);           // 力を抜いて、ひと息
        m.ahoge.xRot -= 0.25F * k;
    }

    /** 服を気にする: 左の袖を胸の前へ出して見て、右手で軽く払う。それから体をひねって、後ろを確かめる。 */
    private static void fuss(AndroidModel m, RuinAndroid android, float t) {
        float k = hold(t, 0, 9, 36, 45), brush = Mth.sin(Math.max(0, t - 10) * 0.75F) * hold(t, 9, 12, 32, 36);
        left(m, k, -1.13F, 0.71F, -0.8F, -0.79F);
        if (armed(android)) {
            m.forearmL.zRot += 0.18F * brush;                     // 右手がふさがっていれば、袖を振って整える
        } else {
            float slide = 0.5F + 0.5F * brush;
            right(m, k, Mth.lerp(slide, -1.52F, -2.03F), Mth.lerp(slide, 0.73F, 0.68F), Mth.lerp(slide, -0.83F, -1.23F), -0.31F);
        }
        m.head.xRot = Mth.lerp(k, m.head.xRot, 0.38F);
        m.head.yRot = Mth.lerp(k, m.head.yRot, -0.16F);
        float back = hold(t, 44, 55, 76, 88);
        m.torso.yRot += 0.42F * back;
        m.head.yRot = Mth.lerp(back, m.head.yRot, 0.8F);
        m.head.xRot = Mth.lerp(back, m.head.xRot, 0.34F);
        m.armL.xRot -= 0.2F * back;
        m.armL.zRot -= 0.22F * back;
        if (!armed(android)) {
            m.armR.xRot += 0.35F * back;
            m.armR.zRot += 0.28F * back;
        }
        m.skirtFront.zRot += 0.05F * Mth.sin(t * 0.5F) * back;
    }

    /** つま先トントン: 手を後ろで組み、片足を少し引いて、つま先で床を2回ずつ鳴らす。 */
    private static void tap(AndroidModel m, RuinAndroid android, float t) {
        float k = hold(t, 0, 10, 68, 80);
        float phase = Math.floorMod((int) t, 22) + Mth.frac(t);
        float lift = phase < 14 ? Math.abs(Mth.sin(phase * Mth.PI / 7)) : 0;
        m.legR.xRot += (0.14F + 0.05F * lift) * k;
        m.shinR.xRot += (0.36F + 0.34F * lift) * k;
        m.hips.zRot += 0.03F * k;
        m.torso.zRot -= 0.05F * k;
        float gaze = hold(t, 34, 42, 58, 66);                     // はじめは足元、途中から空を見る
        m.head.xRot = Mth.lerp(k, m.head.xRot, Mth.lerp(gaze, 0.3F, -0.2F));
        m.head.zRot += 0.1F * k * Mth.lerp(gaze, 1, -1);
        if (!armed(android) && !android.showsHeldDecor()) {
            behind(m, k);
        }
    }

    /** 両手を腰の後ろで組む。 */
    private static void behind(AndroidModel m, float k) {
        turn(m.armL, k, 0.55F, 0, -0.12F);
        turn(m.armR, k, 0.55F, 0, 0.12F);
        turn(m.forearmL, k, -0.15F, 0, 0.85F);
        turn(m.forearmR, k, -0.15F, 0, -0.85F);
    }

    /** あくび: 左手で口元を隠し、少し上を向いて目を細める（まぶたは RuinAndroid.eyelidClosure）。 */
    private static void yawn(AndroidModel m, float t) {
        float k = hold(t, 0, 12, 38, 52);
        left(m, k, -1.36F, 0.24F, -0.66F, -1.56F);
        m.head.yRot *= 1 - 0.85F * k;
        m.head.xRot = Mth.lerp(k, m.head.xRot, -0.06F);
        m.head.zRot += 0.05F * k;
        m.torso.xRot -= 0.05F * k;
        m.ahoge.xRot += 0.3F * k;
    }

    /** 自己点検: 左の前腕を目の前に立て、手首を返しながら眺める。光の輪が前腕をなぞる（{@link #render}）。 */
    private static void check(AndroidModel m, float t) {
        float k = hold(t, 0, 11, 64, 78);
        float roll = Mth.sin(Math.max(0, t - 12) * 0.13F);
        left(m, k, -1.02F, 0.15F + 0.3F * roll, -0.46F, -1.52F);
        m.forearmL.yRot += 0.5F * roll * k;
        m.forearmL.xRot -= 0.16F * k * Math.max(0, Mth.sin(t * 0.55F)) * hold(t, 40, 44, 58, 62);          // 最後に、握って開いて確かめる
        m.head.yRot = Mth.lerp(k, m.head.yRot, -0.3F);
        m.head.xRot = Mth.lerp(k, m.head.xRot, 0.1F);
        m.head.zRot -= 0.08F * k * roll;
    }

    /** 勝った: 左手を小さく2回引いてガッツポーズ、軽く弾む。 */
    private static void win(AndroidModel m, float t) {
        float k = hold(t, 0, 6, 30, 40), pump = Math.max(0, Mth.sin((t - 5) * 0.6F)) * hold(t, 5, 7, 24, 27);
        left(m, k, -0.57F + 0.22F * pump, -0.23F, -0.46F, -2.27F + 0.25F * pump);
        m.hips.y -= 0.7F * pump * k;
        m.head.zRot += 0.1F * k;
        m.head.xRot -= 0.1F * k;
        m.ahoge.xRot -= 0.3F * pump;
    }

    /** 負けた: 肩と頭を落とす（上体は倒さない）。 */
    private static void lose(AndroidModel m, float t) {
        float k = hold(t, 0, 9, 30, 40);
        m.head.xRot = Mth.lerp(k, m.head.xRot, 0.42F);
        m.head.yRot *= 1 - k;
        m.head.zRot += 0.1F * k * Mth.sin(t * 0.3F);
        m.armL.y += 0.5F * k;
        m.armR.y += 0.5F * k;
        turn(m.armL, k, -0.12F, 0, 0.02F);
        turn(m.armR, k, -0.12F, 0, -0.02F);
        m.ahoge.xRot += 0.7F * k;
    }

    /** 雪玉が当たった: 首をすくめて、左手で顔をかばう。 */
    private static void snowed(AndroidModel m, float t) {
        float k = hold(t, 0, 3, 7, 16);
        left(m, k, -1.53F, -0.23F, -0.87F, -1.22F);
        m.head.xRot += 0.2F * k;
        m.head.yRot += 0.3F * k;
        m.torso.xRot -= 0.1F * k;
        m.torso.yRot += 0.14F * k;
    }

    // ------------------------------------------------------------------ 拠点での過ごし方

    /** 腰を drop だけ落としてしゃがむ（足の裏は床に付けたまま）。 */
    private static void crouch(AndroidModel m, float k, float drop) {
        float d = drop * k, bend = (float) Math.acos(1 - d / 12);
        m.hips.y += d;
        m.legL.y += d;
        m.legR.y += d;
        m.legL.xRot = Mth.lerp(k, m.legL.xRot, -bend);
        m.legR.xRot = Mth.lerp(k, m.legR.xRot, -bend);
        m.shinL.xRot = Mth.lerp(k, m.shinL.xRot, 2 * bend);
        m.shinR.xRot = Mth.lerp(k, m.shinR.xRot, 2 * bend);
        m.skirtFront.xRot -= 0.75F * bend;
        m.skirtLeft.zRot -= 0.2F * bend;
        m.skirtRight.zRot += 0.2F * bend;
        m.skirtBack.xRot += 0.15F * bend;
    }

    /** ダンス: 足は付けたまま腰を左右へ送り、手は胸の横で拍を取る。中ほどで手を高めに上げ、最後は回る（回転は {@link #spin}）。 */
    static void dance(AndroidModel m, float t) {
        float k = ease(t / 10), beat = t % RuinAndroid.DANCE_PHRASE;
        float s = Mth.sin(t * Mth.PI / 10), dip = Math.abs(Mth.cos(t * Mth.PI / 10));
        float round = hold(beat, RuinAndroid.DANCE_PHRASE - RuinAndroid.DANCE_SPIN - 4, RuinAndroid.DANCE_PHRASE - RuinAndroid.DANCE_SPIN + 5,
                RuinAndroid.DANCE_PHRASE - 6, RuinAndroid.DANCE_PHRASE);
        float step = s * k * (1 - round), high = hold(beat, 38, 46, 74, 82);
        crouch(m, k * (1 - round), 0.35F + 0.35F * dip);
        m.hips.x += step;
        m.legL.x += step;
        m.legR.x += step;
        m.legL.zRot += 0.083F * step;
        m.legR.zRot += 0.083F * step;
        m.hips.zRot += 0.05F * step;
        m.torso.zRot -= 0.1F * step;
        m.head.zRot += 0.15F * step;
        m.head.yRot *= 1 - k;
        m.head.xRot = Mth.lerp(k, m.head.xRot, -0.05F);
        float wave = 0.22F * s * (1 - round);
        left(m, k, Mth.lerp(high, -0.45F, -0.62F) + wave, 0, -0.34F, Mth.lerp(high, -1.35F, -2.2F));
        right(m, k, Mth.lerp(high, -0.45F, -0.62F) - wave, 0, -0.34F, Mth.lerp(high, -1.35F, -2.2F));
        // 回る間は両腕を低く広げ、裾と髪が外へ流れる
        turn(m.armL, round, -0.1F, 0, -0.95F);
        turn(m.armR, round, -0.1F, 0, 0.95F);
        turn(m.forearmL, round, -0.25F, 0, 0);
        turn(m.forearmR, round, -0.25F, 0, 0);
        m.skirtFront.xRot -= 0.35F * round;
        m.skirtBack.xRot += 0.35F * round;
        m.skirtLeft.zRot -= 0.35F * round;
        m.skirtRight.zRot += 0.35F * round;
        m.ponytail.zRot -= (0.45F * round + 0.12F * step) * m.hairSide;
        m.backHair.xRot += 0.2F * round;
        m.ahoge.zRot -= 0.3F * step;
    }

    /** ダンスの終わりの1回転（度）。 */
    static float spin(RuinAndroid android, float pt) {
        if (android.state() != RuinAndroid.STATE_DANCE) return 0;
        float beat = android.stateTime(pt) % RuinAndroid.DANCE_PHRASE;
        return 360 * ease((beat - (RuinAndroid.DANCE_PHRASE - RuinAndroid.DANCE_SPIN)) / (RuinAndroid.DANCE_SPIN - 3));
    }

    /** 動物をなでる: しゃがんで、左手をゆっくり前後に動かす。右手はひざの上。 */
    static void pet(AndroidModel m, float t, float age) {
        float k = ease(t / 10), stroke = 0.5F + 0.5F * Mth.sin(age * 0.2F);
        crouch(m, k, 5.2F);
        m.torso.xRot += 0.2F * k;
        left(m, k, Mth.lerp(stroke, -1.2F, -0.85F), 0.45F, -0.72F, Mth.lerp(stroke, -0.3F, -0.6F));
        right(m, k, -0.85F, 0.1F, -0.08F, -0.5F);
        m.head.xRot = Mth.lerp(k, m.head.xRot, 0.3F);
        m.head.yRot = Mth.lerp(k, m.head.yRot, -0.12F);
        m.head.zRot += 0.1F * k + 0.03F * Mth.sin(age * 0.1F);
    }

    /** ホログラムを読む: 右手を画面の下に添え、左手の指でときどきめくる（画面は {@link #render}）。 */
    static void read(AndroidModel m, float t) {
        float k = ease(t / 10), page = t % PAGE;
        float reach = t < PAGE / 2F ? 0 : hold(page, FLIP - 10, FLIP - 2, FLIP + 8, FLIP + 14), swipe = ease((page - FLIP) / 6);
        right(m, k, -0.66F, 0.52F, -0.42F, -1.2F);
        left(m, k * 0.9F, -0.62F, 0.35F, -0.3F, -0.95F);
        left(m, k * reach, Mth.lerp(swipe, -0.89F, -1.3F), Mth.lerp(swipe, 0.18F, 0.4F), Mth.lerp(swipe, -0.6F, -0.78F), Mth.lerp(swipe, -1.25F, -1.0F));
        m.head.xRot = Mth.lerp(k, m.head.xRot, 0.3F);
        m.head.yRot = Mth.lerp(k, m.head.yRot, 0.06F * Mth.sin(t * 0.09F));            // 行を目で追う
        m.head.zRot += 0.05F * k;
    }

    /** じゃんけん: 左手のこぶしを2回振って、3拍目に出す。勝ち負けが決まったら、仕草（win・lose）に任せる。 */
    static void janken(AndroidModel m, RuinAndroid android, float t) {
        int g = android.gesture();
        if (g == RuinAndroid.GESTURE_WIN || g == RuinAndroid.GESTURE_LOSE) return;
        float k = ease(t / 6), beat = t % RuinAndroid.JANKEN_ROUND, half = RuinAndroid.JANKEN_SHOW / 2F;
        float raise = beat < RuinAndroid.JANKEN_SHOW ? Mth.sin(beat % half / half * Mth.PI) : 0;
        float show = ease((beat - RuinAndroid.JANKEN_SHOW + 2) / 4) * (1 - ease((beat - RuinAndroid.JANKEN_ROUND + 6) / 6));
        left(m, k, Mth.lerp(raise, -0.8F, -0.93F) - 0.25F * show, 0.12F, -0.4F, Mth.lerp(raise, -1.03F, -1.75F) + 0.45F * show);
        m.hips.y += 0.35F * raise * k;
        m.legL.xRot -= 0.03F * raise;
        m.torso.yRot += 0.1F * show;
        m.head.zRot += 0.05F * k * Mth.sin(beat * Mth.PI / half);
        turn(m.armR, k, 0.1F, 0, 0.18F);
    }

    /** 雪遊び: しゃがんで雪を両手で丸め、立って振りかぶり、下から軽く放る。 */
    static void snow(AndroidModel m, float t) {
        float k = ease(t / 6), beat = t % RuinAndroid.SNOW_ROUND;
        float pack = hold(beat, 0, 7, 24, 32) * k, rub = Mth.sin(beat * 0.9F) * 0.12F;
        crouch(m, pack, 4.6F);
        m.torso.xRot += 0.14F * pack;
        m.head.xRot = Mth.lerp(pack, m.head.xRot, 0.36F);
        float both = hold(beat, 0, 6, 28, 36) * k;
        left(m, both, -0.86F + rub, 0.63F, -0.68F, -1.33F);
        right(m, both, -0.86F - rub, 0.63F, -0.68F, -1.33F);
        float wind = hold(beat, 28, 41, 43, RuinAndroid.SNOW_THROW), cast = hold(beat, 43, RuinAndroid.SNOW_THROW + 1, 52, 63);
        turn(m.armR, wind, -2.2F, 0, -0.5F);
        turn(m.forearmR, wind, -1.35F, 0, 0);
        turn(m.armR, cast, -1.15F, 0, 0.25F);
        turn(m.forearmR, cast, -0.2F, 0, 0);
        turn(m.armL, Math.max(wind, cast), -0.5F, 0, -0.4F);
        m.torso.yRot += 0.32F * wind - 0.28F * cast;
        m.head.yRot -= 0.3F * wind - 0.22F * cast;
        m.legL.xRot -= 0.22F * wind;
        m.legR.xRot += 0.16F * Math.max(wind, cast);
    }

    // ------------------------------------------------------------------ 手元の光

    /** じゃんけんの手（グー・パー・チョキ）の絵。上の段から。# は手、o は指の境目、. は何もない所（ふちは描くときに付ける）。 */
    private static final String[][] HANDS = {
            {".........", ".........", ".##.##.##", ".##o##o##", ".##o##o##", "#########", "#oooo####", "########.", ".######.."},
            {"....#.#..", "..#.#.#..", "..#.#.#.#", "..#.#.#.#", "..#.#.#.#", "#.#######", "#########", ".#######.", "..#####.."},
            {".##....##", ".##...##.", "..##.##..", "..##.##..", "..#####..", ".####o#o#", ".#oo#####", "..######.", "..#####.."}};

    /** 仕草・過ごし方に合わせた光（体を描いたあと。m はこの個体の姿勢のまま）。toModel は、体を描くときと同じ変形を積む。 */
    static void render(AndroidModel m, RuinAndroid android, float pt, PoseStack pose, MultiBufferSource buffers, Quaternionf camera, int accent,
                       int light, Runnable toModel) {
        int state = android.state(), g = android.gesture();
        if (state == RuinAndroid.STATE_READ) {
            pose.pushPose();
            toModel.run();
            m.hips.translateAndRotate(pose);
            m.torso.translateAndRotate(pose);
            page(pose, FxDraw.lateGlow(buffers), android.stateTime(pt), android.getId(), accent);
            pose.popPose();
        }
        if (g == RuinAndroid.GESTURE_CHECK) {
            float t = android.gestureTime(pt), k = hold(t, 10, 16, 58, 66);
            if (k > 0) {
                pose.pushPose();
                toModel.run();
                toLeftHand(m, pose);
                float along = 0.5F - 0.5F * Mth.cos((t - 14) * 0.17F);
                pose.translate(0, (0.4F + 4.4F * along) / 16, 0);
                VertexConsumer glow = FxDraw.lateGlow(buffers);
                FxDraw.ring(pose.last(), glow, 0.115F, 0.135F, 0xFFFFFF, (int) (170 * k), (int) (170 * k));
                FxDraw.ring(pose.last(), glow, 0.135F, 0.2F, accent, (int) (150 * k), 0);
                pose.popPose();
            }
        } else if (g >= RuinAndroid.GESTURE_ROCK && g <= RuinAndroid.GESTURE_SCISSORS) {
            float t = android.gestureTime(pt), k = ease(t / 4) * (1 - ease((t - 24) / 4));
            if (k > 0) {
                pose.pushPose();
                pose.translate(0, android.getBbHeight() + 0.42F + 0.05F * k, 0);
                pose.mulPose(camera);
                pose.scale(k, k, 1);
                sign(pose, FxDraw.lateGlow(buffers), HANDS[g - RuinAndroid.GESTURE_ROCK], accent);
                pose.popPose();
            }
        }
        if (state == RuinAndroid.STATE_SNOWPLAY) {
            float beat = android.stateTime(pt) % RuinAndroid.SNOW_ROUND;
            if (beat > 5 && beat < RuinAndroid.SNOW_THROW) {
                float size = 1.25F * ease((beat - 5) / 16);
                pose.pushPose();
                toModel.run();
                m.hips.translateAndRotate(pose);
                m.torso.translateAndRotate(pose);
                m.armR.translateAndRotate(pose);
                m.forearmR.translateAndRotate(pose);
                pose.translate(0.6F / 16, 5.4F / 16, -0.9F / 16);
                float r = size / 16;
                FxDraw.box(pose, buffers.getBuffer(RenderTypes.entitySolid(FxDraw.WHITE)), -r, -r, -r, r, r, r, light, 0xF4FAFF, 255);
                pose.popPose();
            }
        }
    }

    private static void toLeftHand(AndroidModel m, PoseStack pose) {
        m.hips.translateAndRotate(pose);
        m.torso.translateAndRotate(pose);
        m.armL.translateAndRotate(pose);
        m.forearmL.translateAndRotate(pose);
    }

    /** 頭の上の手の絵: 白い手と、型の色のふち。同じ段で続く同じ色のドットは、1つの板にまとめる。 */
    private static void sign(PoseStack pose, VertexConsumer glow, String[] rows, int accent) {
        float px = 0.045F;
        int n = rows.length, edge = FxDraw.lerpRgb(accent, 0x101820, 0.35F), line = FxDraw.lerpRgb(accent, 0xFFFFFF, 0.25F);
        for (int row = -1; row <= n; row++) {
            char run = '.';
            int from = -1;
            for (int col = -1; col <= n + 1; col++) {
                char c = col > n ? '.' : dot(rows, row, col);
                if (c == run) continue;
                if (run != '.') {
                    float y = (n / 2F - row - 1) * px, x0 = (from - n / 2F) * px, x1 = (col - n / 2F) * px;
                    FxDraw.box(pose, glow, x0, y, -0.003F, x1, y + px, 0.003F, FxDraw.FULL_BRIGHT, run == '#' ? 0xFFFFFF : run == 'o' ? line : edge,
                            run == '-' ? 200 : 245);
                }
                run = c;
                from = col;
            }
        }
    }

    /** 絵のドット。手の外で、手の隣なら '-'（ふち）。 */
    private static char dot(String[] rows, int row, int col) {
        char c = at(rows, row, col);
        if (c != '.') return c;
        return at(rows, row - 1, col) != '.' || at(rows, row + 1, col) != '.' || at(rows, row, col - 1) != '.' || at(rows, row, col + 1) != '.' ? '-' : '.';
    }

    private static char at(String[] rows, int row, int col) {
        return row < 0 || row >= rows.length || col < 0 || col >= rows[row].length() ? '.' : rows[row].charAt(col);
    }

    /** 胸の前に浮かぶ画面: 薄い板と枠、見出し・本文の行・小さな図。めくると、行が横へ流れて次のページになる。 */
    private static void page(PoseStack pose, VertexConsumer glow, float t, int seed, int accent) {
        float open = ease((t - 4) / 8);
        if (open <= 0) return;
        pose.translate(0, -3.9F / 16, -8.7F / 16);
        pose.mulPose(com.mojang.math.Axis.XP.rotation(0.62F));         // 本を持つように、下の辺を手前・上の辺を奥へ倒して、面を見下ろす顔に向ける
        pose.scale(1F / 16, open / 16, 1F / 16);
        float w = 4.6F, h = 3.1F;
        plate(pose, glow, -w, -h, w, h, 0, accent, 46);
        for (int side = -1; side <= 1; side += 2) {
            plate(pose, glow, -w, side * h - 0.09F, w, side * h + 0.09F, 0.02F, accent, 210);
            plate(pose, glow, side * w - 0.09F, -h, side * w + 0.09F, h, 0.02F, accent, 210);
        }
        int page = (int) (t / PAGE);
        float turn = ease((t % PAGE - FLIP) / 7);
        lines(pose, glow, seed + page, -turn, accent);
        if (turn > 0 && turn < 1) lines(pose, glow, seed + page + 1, 1 - turn, accent);
        else if (turn >= 1) lines(pose, glow, seed + page + 1, 0, accent);
    }

    /** ページの中身。shift は横へのずれ（-1 で左へ消え、1 で右から入る）。左右は読んでいる本人から見た向きで、本人の左は +X。 */
    private static void lines(PoseStack pose, VertexConsumer glow, int page, float shift, int accent) {
        float fade = 1 - Math.abs(shift);
        if (fade <= 0.02F) return;
        int white = (int) (210 * fade), pale = (int) (150 * fade);
        float x = -3.9F + shift * 3F;
        plate(pose, glow, -x - 3.4F, -2.5F, -x, -2.05F, 0.05F, 0xFFFFFF, white);
        boolean picture = Math.floorMod(page, 2) == 0;
        for (int i = 0; i < 5; i++) {
            float len = 3.2F + Math.floorMod(page * 31 + i * 17, 9) * 0.5F;
            if (picture) len = Math.min(len, 4.1F);
            plate(pose, glow, -x - len, -1.4F + i * 0.8F, -x, -1.12F + i * 0.8F, 0.05F, FxDraw.lerpRgb(accent, 0xFFFFFF, 0.6F), pale);
        }
        if (picture) {
            for (int i = 0; i < 4; i++) {
                float tall = 0.6F + Math.floorMod(page * 13 + i * 7, 5) * 0.55F;
                plate(pose, glow, -x - 5.35F - i * 0.75F, 2.1F - tall, -x - 4.9F - i * 0.75F, 2.1F, 0.05F, accent, white);
            }
        }
    }

    private static void plate(PoseStack pose, VertexConsumer glow, float x0, float y0, float x1, float y1, float front, int rgb, int alpha) {
        FxDraw.box(pose, glow, x0, y0, -front - 0.02F, x1, y1, front + 0.02F, FxDraw.FULL_BRIGHT, rgb, alpha);
    }
}
