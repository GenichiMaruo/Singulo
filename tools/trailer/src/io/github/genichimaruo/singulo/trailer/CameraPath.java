package io.github.genichimaruo.singulo.trailer;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * カメラの道筋。節ごとに「時刻・目の位置・見る点」を決め、間はなめらかにつなぐ（時間で微分しても切れ目のない
 * Hermite 補間）。始めと終わりは加速・減速させ、動き出しと止まりで画面がつんのめらないようにする。
 */
public final class CameraPath {
    public record Key(double t, Vec3 eye, Vec3 look) { }
    public record Pose(Vec3 eye, float yaw, float pitch) { }

    private final List<Key> keys;
    private final double ramp;

    private CameraPath(List<Key> keys, double ramp) {
        this.keys = List.copyOf(keys);
        this.ramp = ramp;
    }

    public double duration() {
        return keys.get(keys.size() - 1).t();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final List<Key> keys = new ArrayList<>();
        private double ramp = 1.5;

        /** 時刻 t 秒に、eye から look を見る。 */
        public Builder at(double t, Vec3 eye, Vec3 look) {
            if (!keys.isEmpty() && t <= keys.get(keys.size() - 1).t()) {
                throw new IllegalArgumentException("節の時刻は増えていく必要がある: " + t);
            }
            keys.add(new Key(t, eye, look));
            return this;
        }

        /** 加速・減速にかける秒数（0で一定の速さ）。 */
        public Builder ramp(double seconds) {
            ramp = seconds;
            return this;
        }

        /** center の周りを、半径・高さを変えながら角度 a0 から a1（度）まで回る。見る点は look。 */
        public Builder orbit(double t0, double t1, Vec3 center, Vec3 look, double r0, double r1, double h0, double h1,
                double a0, double a1, int steps) {
            for (int i = 0; i <= steps; i++) {
                double f = (double) i / steps;
                if (i == 0 && !keys.isEmpty() && keys.get(keys.size() - 1).t() >= t0) {
                    continue;
                }
                double a = Math.toRadians(a0 + (a1 - a0) * f);
                double r = r0 + (r1 - r0) * f;
                double h = h0 + (h1 - h0) * f;
                at(t0 + (t1 - t0) * f, center.add(Math.sin(a) * r, h, Math.cos(a) * r), look);
            }
            return this;
        }

        public CameraPath build() {
            if (keys.isEmpty()) {
                throw new IllegalStateException("節がない");
            }
            if (keys.get(0).t() != 0) {
                keys.add(0, new Key(0, keys.get(0).eye(), keys.get(0).look()));
            }
            return new CameraPath(keys, ramp);
        }
    }

    /** 経過 seconds 秒の姿勢。 */
    public Pose sample(double seconds) {
        double total = duration();
        double t = warp(Math.max(0, Math.min(total, seconds)), total);
        Vec3 eye = interpolate(t, true);
        Vec3 look = interpolate(t, false);
        Vec3 d = look.subtract(eye);
        double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, horizontal));
        return new Pose(eye, yaw, pitch);
    }

    /** 台形の速さで時間を進める（はじめと終わりの ramp 秒で加速・減速し、合計の時間は変えない）。 */
    private double warp(double t, double total) {
        double r = Math.min(ramp, total / 3);
        if (r <= 0 || total <= 0) {
            return t;
        }
        double v = total / (total - r);
        if (t < r) {
            return v * t * t / (2 * r);
        }
        if (t > total - r) {
            double rest = total - t;
            return total - v * rest * rest / (2 * r);
        }
        return v * (t - r / 2);
    }

    private Vec3 interpolate(double t, boolean eye) {
        int n = keys.size();
        if (n == 1) {
            return value(0, eye);
        }
        int i = 0;
        while (i < n - 2 && keys.get(i + 1).t() <= t) {
            i++;
        }
        double t0 = keys.get(i).t(), t1 = keys.get(i + 1).t(), h = t1 - t0;
        double u = h <= 0 ? 0 : Math.max(0, Math.min(1, (t - t0) / h));
        Vec3 p0 = value(i, eye), p1 = value(i + 1, eye);
        Vec3 m0 = tangent(i, eye).scale(h), m1 = tangent(i + 1, eye).scale(h);
        double u2 = u * u, u3 = u2 * u;
        double h00 = 2 * u3 - 3 * u2 + 1, h10 = u3 - 2 * u2 + u, h01 = -2 * u3 + 3 * u2, h11 = u3 - u2;
        return p0.scale(h00).add(m0.scale(h10)).add(p1.scale(h01)).add(m1.scale(h11));
    }

    /** 前後の節から求めた、時間あたりの変化（両端は片側の差）。 */
    private Vec3 tangent(int i, boolean eye) {
        int n = keys.size();
        int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
        double dt = keys.get(b).t() - keys.get(a).t();
        return dt <= 0 ? Vec3.ZERO : value(b, eye).subtract(value(a, eye)).scale(1 / dt);
    }

    private Vec3 value(int i, boolean eye) {
        return eye ? keys.get(i).eye() : keys.get(i).look();
    }
}
