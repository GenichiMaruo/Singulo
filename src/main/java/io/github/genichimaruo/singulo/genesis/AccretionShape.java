package io.github.genichimaruo.singulo.genesis;

import net.minecraft.util.Mth;

/**
 * 銀河のブラックホールを囲む降着円盤が、見る角度でどう見えるか。画面の上で円盤の軸を縦に取り、半径 r の輪の半分が
 * 縦にどこまで広がって見えるかを返す。facing は円盤の軸と、目へ向かう向きの内積（1: 真上、0: 真横、-1: 真下）。
 * 角度を変えても同じ立体に見えるよう、真上の円から真横の線まで途切れなく変わる。
 */
public final class AccretionShape {
    /** 円盤の向こう側の光が、影のまわりへ回り込む強さ。 */
    private static final float BEND = 0.15F;

    private AccretionShape() {}

    /** 手前の半分。平らな円盤をそのまま見た形。 */
    public static float near(float r, float facing) {
        return r * Math.abs(facing);
    }

    /** 向こう側の半分。光が曲がるので、真横から見ても影の上（sign = 1）と下（sign = -1）に持ち上がって見える。 */
    public static float far(float r, int sign, float facing) {
        float flat = 0.5F * (sign * facing + Mth.sqrt(facing * facing + 0.04F));
        float side = Mth.sqrt(Math.max(0, 1 - facing * facing));
        return Mth.sqrt(r * r * flat * flat + BEND * side * r);
    }
}
