package io.github.genichimaruo.singulo.client;

import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * アンドロイドが読むホログラムのページをめくる動き。払う指（{@link AndroidPastimes#read}）と流れる中身が同じ時刻・同じ長さで動くように、
 * 両方の値をここで決める。専用サーバーのテストからも読めるように、描画のクラスは使わない。
 */
final class HologramPage {
    private HologramPage() {}

    /** めくる間隔と、めくる動きの始まり（tick。音は {@code AndroidLife.read}）。 */
    static final int INTERVAL = 50, FLIP = 36;
    /** 胴から見た画面の位置（ブロック）と傾き。本を持つように、下の辺を手前・上の辺を奥へ倒して、面を見下ろす顔に向ける。 */
    static final float Y = -3.9F / 16, Z = -8.7F / 16, TILT = 0.62F;
    /** ページの中身が1度にずれる長さ（ドット）。指が払う長さと同じ。 */
    static final float SLIDE = 3;

    /** 左腕の角度（上腕の3軸と、ひじ）。 */
    record Arm(float x, float y, float z, float elbow) {}

    /** めくる進み（0〜1）。 */
    static float flip(float t) {
        float x = Mth.clamp((t % INTERVAL - FLIP) / 7, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** 画面の中ほどに指先を当て、外側（本人の左）へまっすぐ払う左腕。 */
    static Arm swipe(float t) {
        float k = flip(t);
        return new Arm(Mth.lerp(k, -1.08F, -0.79F), Mth.lerp(k, 0.54F, 0.33F), Mth.lerp(k, -0.62F, -0.77F), Mth.lerp(k, -0.5F, -0.72F));
    }

    /** 胸の前の画面の座標（1ドットが1、+X が本人の左、+Y が下、+Z が顔の側）から、胴の座標へ。 */
    static Matrix4f frame() {
        return new Matrix4f().translation(0, Y, Z).rotateX(TILT).scale(1F / 16);
    }
}
