package io.github.genichimaruo.singulo.client;

import net.minecraft.world.phys.Vec3;

/** 重力レンズと、そのまわりに浮かぶ光の像との前後。 */
public final class LensOrder {
    private LensOrder() {}

    /**
     * 高さ lens のレンズが、高さ clouds の雲の層を背にするか（目 eye と層の同じ側にあるか）。層をはさんだ向こう側のレンズは、
     * 雲の奥にあるので、雲をあとから重ねる。雲のないワールドでは clouds が NaN になる。
     */
    public static boolean cloudsBehind(double eye, double lens, double clouds) {
        return !Double.isNaN(clouds) && eye < clouds == lens < clouds;
    }

    /**
     * lens を中心に半径 region まで及ぶ歪みが、目から見て像（中心 image・半径 radius）の奥にあり、画面で重なるか。
     * 重なるときは、歪みを掛けてから像を描く。先に描くと、奥の歪みが手前の像まで曲げてしまう。
     */
    public static boolean behind(Vec3 eye, Vec3 lens, double region, Vec3 image, double radius) {
        Vec3 toLens = lens.subtract(eye), toImage = image.subtract(eye);
        double far = toLens.length(), near = toImage.length();
        if (far <= near) return false;
        if (near <= radius || far <= region) return true;
        double angle = Math.acos(io.github.genichimaruo.singulo.compat.Legacy.clamp(toLens.dot(toImage) / (far * near), -1, 1));
        return angle < Math.asin(region / far) + Math.asin(radius / near);
    }
}
