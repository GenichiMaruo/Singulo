package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.genesis.GalaxySkyLayout;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** 1回の描画。円盤の座標系と、光芒や重力レンズ用の、目に正対する座標系を持つ。長さの単位は銀河の半径。 */
final class GalaxyView {
    private final PoseStack.Pose pose;
    private final VertexConsumer vc;
    private final Vector3f right, up, toward, xAxis, zAxis, normal;
    private final GalaxyDraw.Shape shape;
    private final float radius, brightness, grain;
    enum Target { WORLD, SKY, GUI }
    private final Target target;

    GalaxyView(PoseStack.Pose pose, VertexConsumer vc, Vector3f right, Vector3f up, Quaternionf tilt,
               GalaxyDraw.Shape shape, float radius, float spin, float brightness, Target target) {
        this.pose = pose;
        this.vc = vc;
        this.right = new Vector3f(right);
        this.up = new Vector3f(up);
        float distance = target == Target.GUI ? 0 : GalaxySkyLayout.faceEye(pose.pose(), this.right, this.up);   // GUI は平行投影
        grain = target == Target.SKY ? Math.min(1, GalaxySkyLayout.STAR_GRAIN * distance / radius) : 1;
        this.toward = this.right.cross(this.up, new Vector3f());
        Quaternionf frame = new Quaternionf(tilt).rotateY(-spin);
        xAxis = frame.transform(new Vector3f(1, 0, 0));
        zAxis = frame.transform(new Vector3f(0, 0, 1));
        normal = frame.transform(new Vector3f(0, 1, 0));
        this.shape = shape;
        this.radius = radius;
        this.brightness = brightness;
        this.target = target;
    }

    void draw(float time, float heat, int stride, float birth, float density) {
        float seconds = birth * 30;
        if (birth < 1) ignition(seconds);
        if (seconds <= 6) return;
        float glow = ramp(6, 9, seconds);
        float spread = ramp(10, 20, seconds);
        if (spread > 0) cloud(stride, spread, heat);
        if (seconds > 18) stars(time, heat, stride, density, ramp(18, 30, seconds));
        if (shape.singularity()) {
            singularity(glow, spread);
        } else {
            float size = switch (shape.form()) {
                case GalaxyTraits.IRREGULAR -> 0.37F;
                case GalaxyTraits.RING -> 0.6F;
                default -> 1F;
            };
            int gold = color(0xFFAD50);
            circle(0, size * 0.36F, 0.025F, gold, 0.65F * glow, 0);
            circle(0, size * 0.16F, 0.065F, shape.coreRgb(), glow, 0);
            circle(0, size * 0.075F, 0.085F, 0xFFFFFF, 1.4F * glow, 0);
        }
    }

    private static float ramp(float start, float end, float t) {
        float k = Mth.clamp((t - start) / (end - start), 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** 既存の空には触れず、誕生点の近くだけを暗くする。点火の閃光と波は閃光設定に従う。 */
    private void ignition(float s) {
        if (s >= 10) return;
        float dim = ramp(0, 3, s) * (1 - ramp(6, 10, s));
        circle(0, 1.12F, -0.1F, color(0x020318), 0.89F * dim, 0);
        float gather = ramp(3, 6, s);
        if (s > 3 && s < 6) {
            for (int i = 0; i < 36; i++) {
                float a = i * 2.4F + gather * 2;
                float r = (0.52F + i % 5 * 0.1F) * (1 - gather);
                float x = r * Mth.cos(a), y = r * Mth.sin(a);
                sprite(right.x * x + up.x * y, right.y * x + up.y * y, right.z * x + up.z * y,
                        0.012F, 0.012F, shape.coreRgb(), Mth.sin(gather * Mth.PI));
            }
        }
        if (s <= 3) return;
        float wave = ramp(6, 10, s);
        float pulse = (1 - wave) * gather;
        circle(0, 0.15F, 0, shape.coreRgb(), pulse, 0);
        circle(0, 0.05F, 0, 0xFFFFFF, pulse, 0);
        if (wave > 0) {
            float flash = FxSettings.flash() * pulse;
            circle(0, 0.52F, 0.1F, shape.coreRgb(), flash, 0);
            circle(wave * 0.89F, wave, 0, shape.armRgb(), 0, 0.67F * flash);
            circle(wave, wave * 1.04F, 0, shape.coreRgb(), 0.67F * flash, 0);
        }
    }

    private void cloud(int stride, float spread, float heat) {
        GalaxyCloud map = shape.cloud();
        int step = Math.min(4, stride);
        if (shape.mosaic()) step = Math.max(2, step);
        for (int j = 0; j < GalaxyCloud.CELLS; j += step) {
            float z0 = GalaxyCloud.coordinate(j) * spread, z1 = GalaxyCloud.coordinate(j + step) * spread;
            for (int i = 0; i < GalaxyCloud.CELLS; i += step) {
                int a, b, c, d;
                if (shape.mosaic()) {
                    a = b = c = d = map.at(i + step / 2, j + step / 2);
                } else {
                    a = map.at(i, j);
                    b = map.at(i + step, j);
                    c = map.at(i + step, j + step);
                    d = map.at(i, j + step);
                }
                if (((a | b | c | d) >>> 24) < 7) continue;
                float x0 = GalaxyCloud.coordinate(i) * spread, x1 = GalaxyCloud.coordinate(i + step) * spread;
                gas(x0, z0, a, spread, heat);
                gas(x1, z0, b, spread, heat);
                gas(x1, z1, c, spread, heat);
                gas(x0, z1, d, spread, heat);
            }
        }
    }

    private void gas(float x, float z, int argb, float spread, float heat) {
        int rgb = argb & 0xFFFFFF;
        vertex(xAxis.x * x + zAxis.x * z, xAxis.y * x + zAxis.y * z, xAxis.z * x + zAxis.z * z,
                heat > 0 ? FxDraw.lerpRgb(rgb, 0xFFFFFF, heat) : rgb, (argb >>> 24) * (spread / 255));
    }

    private void stars(float time, float heat, int stride, float density, float arrival) {
        GalaxyDraw.Star[] stars = shape.stars();
        int count = Math.round(stars.length * density / (stride * (shape.mosaic() ? 2 : 1)));
        float scale = (shape.mosaic() ? 0.94F : 0.56F) * Mth.sqrt(stride) * grain;
        for (int i = 0; i < count; i++) {
            GalaxyDraw.Star star = stars[i];
            float r = star.r();
            if (shape.singularity() && r < 0.2F) continue;
            float visible = arrival >= 1 ? 1 : ramp(r * 0.7F, r * 0.7F + 0.25F, arrival);
            if (visible <= 0) continue;
            float u = r * Mth.cos(star.angle()), v = r * Mth.sin(star.angle());
            float x = xAxis.x * u + zAxis.x * v + normal.x * star.y();
            float y = xAxis.y * u + zAxis.y * v + normal.y * star.y();
            float z = xAxis.z * u + zAxis.z * v + normal.z * star.y();
            float alpha = visible * (0.84F + 0.16F * Mth.sin(time * star.twinkle() + star.phase()));
            int rgb = heat > 0 ? FxDraw.lerpRgb(star.rgb(), 0xFFFFFF, heat) : star.rgb();
            if (star.size() > 0.036F) rgb = FxDraw.lerpRgb(rgb, 0xFFFFFF, 0.49F);
            float size = star.size() * scale;
            sprite(x, y, z, size, size, rgb, alpha);
            if (star.size() > 0.036F && !shape.mosaic() && stride == 1) {
                sprite(x, y, z, size * 2.6F, size * 0.22F, rgb, alpha * 0.65F);
                sprite(x, y, z, size * 0.22F, size * 2.6F, rgb, alpha * 0.65F);
            }
        }
    }

    private void sprite(float x, float y, float z, float w, float h, int rgb, float alpha) {
        float dx = right.x * w, dy = right.y * w, dz = right.z * w;
        float ux = up.x * h, uy = up.y * h, uz = up.z * h;
        vertex(x - dx - ux, y - dy - uy, z - dz - uz, rgb, alpha);
        vertex(x + dx - ux, y + dy - uy, z + dz - uz, rgb, alpha);
        vertex(x + dx + ux, y + dy + uy, z + dz + uz, rgb, alpha);
        vertex(x - dx + ux, y - dy + uy, z - dz + uz, rgb, alpha);
    }

    /** 円盤の軸を視野に投影し、その向きに噴流と降着円盤をそろえる。背景の読み取りは不要。 */
    private void singularity(float glow, float spread) {
        float nx = normal.dot(right), ny = normal.dot(up);
        float projection = Mth.sqrt(nx * nx + ny * ny);
        float sin = projection < 0.01F ? 0 : nx / projection;
        float cos = projection < 0.01F ? 1 : ny / projection;
        int blue = color(0x7DC8FF), gold = color(0xFF9F40), white = color(0xFFF2CE);
        for (int sign = -1; sign <= 1; sign += 2) {
            float tip = sign * (0.22F + 0.83F * projection * spread);
            float k = projection * spread;
            ribbon(cos, sin, sign * 0.205F, tip, 0.04F, 0.085F, 0.20F, blue, k * 0.54F, 0);
            ribbon(cos, sin, sign * 0.205F, tip, 0.017F, 0.009F, 0.21F, 0xFFFFFF, k, 0);
        }
        circle(0.18F, 0.35F, 0.22F, gold, 0.7F * glow, 0);
        circle(0, 0.193F, 0.25F, color(0x03020B), glow, glow);
        circle(0.179F, 0.204F, 0.26F, white, 0, glow);
        circle(0.204F, 0.226F, 0.26F, gold, glow, 0);
        // 透過面を奥から描くため、光が回り込んだ弧と手前の円盤は影よりわずかに前に置く。
        for (int sign = -1; sign <= 1; sign += 2) {
            float height = sign > 0 ? 0.245F : 0.213F;
            for (int i = 0; i < 32; i++) {
                float a = Mth.PI * i / 32, b = Mth.PI * (i + 1) / 32;
                float x = sign * 0.42F * Mth.cos(a), y = sign * height * Mth.sin(a);
                float u = sign * 0.42F * Mth.cos(b), v = sign * height * Mth.sin(b);
                disc(cos, sin, x, y, 0.28F, gold, glow * 0.84F);
                disc(cos, sin, x, y * 1.16F, 0.28F, gold, 0);
                disc(cos, sin, u, v * 1.16F, 0.28F, gold, 0);
                disc(cos, sin, u, v, 0.28F, gold, glow * 0.84F);
            }
            // 光の帯は中心をわずかに回り込み、外縁では透き通る。
            int steps = shape.mosaic() ? 8 : 20;
            for (int i = 0; i < steps; i++) {
                float a = i / (float) steps, b = (i + 1F) / steps;
                float x = sign * a * 0.61F, u = sign * b * 0.61F;
                float y = 0.058F * (1 - a * a), v = 0.058F * (1 - b * b);
                band(cos, sin, x, y, u, v, 0.082F, 0.30F, gold, glow * 0.8F);
                band(cos, sin, x, y, u, v, 0.024F, 0.31F, white, glow);
            }
        }
    }

    private void band(float cos, float sin, float x, float y, float u, float v, float width, float depth, int rgb, float glow) {
        // GUI は裏面を描かないので、帯の上下・左右で頂点の巻き方向をそろえる。
        float w = u < x ? -width : width;
        disc(cos, sin, x, y, depth, rgb, glow * y / 0.058F);
        disc(cos, sin, u, v, depth, rgb, glow * v / 0.058F);
        disc(cos, sin, u, v + w, depth, rgb, 0);
        disc(cos, sin, x, y + w, depth, rgb, 0);
        disc(cos, sin, x, y - w, depth, rgb, 0);
        disc(cos, sin, u, v - w, depth, rgb, 0);
        disc(cos, sin, u, v, depth, rgb, glow * v / 0.058F);
        disc(cos, sin, x, y, depth, rgb, glow * y / 0.058F);
    }

    private void ribbon(float cos, float sin, float start, float end, float w0, float w1, float depth, int rgb,
                        float alpha, float fade) {
        if (end < start) {
            w0 = -w0;
            w1 = -w1;
        }
        disc(cos, sin, -w0, start, depth, rgb, alpha);
        disc(cos, sin, w0, start, depth, rgb, alpha);
        disc(cos, sin, w1, end, depth, rgb, fade);
        disc(cos, sin, -w1, end, depth, rgb, fade);
    }

    private void disc(float cos, float sin, float x, float y, float depth, int rgb, float alpha) {
        screen(cos * x + sin * y, cos * y - sin * x, depth, rgb, alpha);
    }

    private void circle(float inner, float outer, float depth, int rgb, float a, float b) {
        int steps = shape.mosaic() ? 20 : 48;
        for (int i = 0; i < steps; i++) {
            float t = Mth.TWO_PI * i / steps, u = Mth.TWO_PI * (i + 1) / steps;
            float x = Mth.cos(t), y = Mth.sin(t), p = Mth.cos(u), q = Mth.sin(u);
            screen(x * inner, y * inner, depth, rgb, a);
            screen(x * outer, y * outer, depth, rgb, b);
            screen(p * outer, q * outer, depth, rgb, b);
            screen(p * inner, q * inner, depth, rgb, a);
        }
    }

    private void screen(float x, float y, float z, int rgb, float alpha) {
        vertex(right.x * x + up.x * y + toward.x * z, right.y * x + up.y * y + toward.y * z,
                right.z * x + up.z * y + toward.z * z, rgb, alpha);
    }

    private int color(int rgb) {
        return GalaxyCloud.saturate(rgb, shape.saturation());
    }

    private void vertex(float x, float y, float z, int rgb, float alpha) {
        int a = Mth.clamp(Math.round(255 * alpha * brightness), 0, 255);
        if (target != Target.WORLD) {
            vc.addVertex(pose.pose(), x * radius, y * radius, target == Target.GUI ? 0 : z * radius)
                    .setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, a);
        } else {
            FxDraw.vertex(vc, pose, x * radius, y * radius, z * radius, rgb, a, FxDraw.FULL_BRIGHT, 0, 0, 1);
        }
    }
}
