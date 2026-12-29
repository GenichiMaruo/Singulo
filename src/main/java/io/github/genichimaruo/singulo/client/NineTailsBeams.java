package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.ruin.NineTails;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 九尾の光砲。ビームは降着ジェット鍛造炉と同じ光で、予告と着弾の光はボスの技の光と一緒に描く。 */
final class NineTailsBeams {
    private static final int[] WHITE = {255, 249, 229}, ICE = {192, 242, 255};
    private static final int[] CORE_WHITE = {255, 255, 253};
    private static final int[] CYAN = {101, 216, 250};
    private static final int[] CORONA = {87, 205, 255};
    private static final int[] MOLTEN = {255, 166, 78}, SPARK = {255, 222, 160};
    private static final int[] RED = {255, 84, 67}, AMBER = {255, 172, 96};
    /** 当たった面の中へ伸ばす長さ（薄い壁の裏へは出ない）。 */
    private static final double BURY = .3;
    private static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0);
    private static final float FLOW_SPEED = .5F; // blocks per tick, from muzzle to impact
    /** 鍛造炉で絞りきったビームと同じ太さ。まわりの暈まで入れた見える幅が、当たり（{@link NineTails#RAY_WIDTH}）とほぼそろう。 */
    private static final float BEAM_RADIUS = .28F;

    private NineTailsBeams() {}

    static boolean firing(NineTails boss, float pt) {
        float t = boss.moveTime(pt);
        return boss.move() == NineTails.Move.RAYS && t >= NineTails.RAY_FIRE && t < NineTails.RAY_FIRE + NineTails.RAY_TIME;
    }

    /** Emit one continuous jet at the nearest point of the active beams, regardless of tail count. */
    static Vec3 soundPosition(NineTails boss, Vec3 listener) {
        Vec3 nearest = boss.getBoundingBox().getCenter();
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < NineTails.MAX_RAYS; i++) {
            if (!boss.isRayActive(i)) continue;
            Vec3 start = boss.rayOrigin(i, boss.position(), boss.getYRot());
            Vec3 axis = boss.rayPoint(i).subtract(start);
            double t = Mth.clamp(listener.subtract(start).dot(axis) / Math.max(1e-6, axis.lengthSqr()), 0, 1);
            Vec3 point = start.add(axis.scale(t));
            double distance = listener.distanceToSqr(point);
            if (distance < best) {
                nearest = point;
                best = distance;
            }
        }
        return nearest;
    }

    /**
     * 光砲の本体: 降着ジェット鍛造炉の絞りきったビームと同じ、光の暈・プラズマ・白い芯の3層（{@link JetForgeRenderer#focusedBeam}）。
     * シェーダーパック使用時は、鍛造炉のジェットと同じように合成のあとで足す。
     */
    static void drawJets(NineTails boss, float pt, PoseStack pose, MultiBufferSource buffers) {
        if (!firing(boss, pt) || boss.rayCount() == 0) return;
        Vec3 here = boss.getPosition(pt);
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(here);
        float yaw = Mth.rotLerp(pt, boss.yRotO, boss.getYRot());
        GlowDepth.JetGroup group = GravitationalLensing.afterShaderPack() ? GlowDepth.group(boss.getBoundingBox().getCenter()) : null;
        MultiBufferSource light = GlowDepth.additive(buffers, group, true);
        for (int i = 0; i < NineTails.MAX_RAYS; i++) {
            if (!boss.isRayActive(i)) continue;
            Vec3 muzzle = boss.rayOrigin(i, here, yaw).subtract(here), delta = boss.rayPoint(i, pt).subtract(here).subtract(muzzle);
            double length = delta.length();
            if (length < .02) continue;
            Vec3 axis = delta.scale(1 / length);
            // 筒の端は軸に垂直に切れるので、斜めに当たる面では少し中まで伸ばす（面の中は奥行きで隠れる）
            double reach = boss.rayFace(i) == null ? length : length + BURY;
            int sections = Mth.clamp((int) Math.ceil(reach / 1.5), 4, 48);
            Vec3[] points = new Vec3[sections + 1];
            float[] radius = new float[sections + 1], glow = new float[sections + 1], along = new float[sections + 1];
            for (int s = 0; s <= sections; s++) {
                // 口もとは細く出て、1ブロックほどで決まった太さになる
                double d = s == 0 ? 0 : s == 1 ? Math.min(.85, reach / sections) : reach * s / sections;
                points[s] = muzzle.add(axis.scale(d));
                radius[s] = BEAM_RADIUS * (float) Mth.lerp(Math.min(d / .85, 1), .35, 1);
                glow[s] = eyeFade(camera, points[s]);
                along[s] = (float) d + 3.7F * i;        // 砲ごとに波をずらす
            }
            JetForgeRenderer.focusedBeam(pose.last(), camera, light, JetForgeRenderTypes.beam(group), points, radius, glow, along);
        }
    }

    /** 予告の線・砲口・当たった所の光。 */
    static void draw(NineTailsFx.Fx fx, NineTails boss, float t, float pt) {
        if (t < 5 || t >= NineTails.RAY_FIRE + NineTails.RAY_TIME) return;
        var view = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 camera = view.getPosition();
        float yaw = Mth.rotLerp(pt, boss.yRotO, boss.getYRot());
        float charge = Mth.clamp((t - 5) / (NineTails.RAY_FIRE - 5), 0, 1);
        boolean firing = t >= NineTails.RAY_FIRE;
        Map<BlockPos, List<AABB>> contactShapes = null;
        for (int i = 0; i < NineTails.MAX_RAYS; i++) {
            if (!boss.isRayActive(i)) continue;
            Vec3 muzzle = boss.rayOrigin(i, fx.origin(), yaw);
            float flow = 3.7F * i - (t - NineTails.RAY_FIRE) * FLOW_SPEED;
            float pulse = firing ? plasma(flow) : .5F + .5F * Mth.sin(t * .72F + i);
            double size = firing ? .174 + .005 * pulse : .055 + charge * (.22 + .055 * pulse);
            fx.star(muzzle, size * 1.55, firing ? ICE : CYAN, firing ? .32F : .28F + .28F * charge);
            fx.star(muzzle, size, WHITE, firing ? .88F : .35F + .65F * charge);
            if (t < NineTails.RAY_AIM) continue;

            Vec3 end = boss.rayPoint(i, pt);
            Vec3 delta = end.subtract(muzzle);
            double length = delta.length();
            if (length < .02) continue;
            Vec3 axis = delta.scale(1 / length);
            Vec3 side = axis.cross(camera.subtract(muzzle));
            side = side.lengthSqr() < 1.0e-8 ? tangent(axis) : side.normalize();
            Direction face = boss.rayFace(i);
            Vec3 normal = face == null ? null : Vec3.atLowerCornerOf(face.getNormal());

            if (!firing) {
                float lock = (t - NineTails.RAY_AIM) / (NineTails.RAY_FIRE - NineTails.RAY_AIM);
                Vec3 sight = side.scale(.021 + .025 * lock);
                fx.quad(muzzle.subtract(sight), muzzle.add(sight), atSurface(end.add(sight), end, normal),
                        atSurface(end.subtract(sight), end, normal), RED, .37F + .45F * lock);
            }
            if (face != null) {
                // Several jets can strike the same tile; query its collision shape only once per draw.
                if (contactShapes == null) contactShapes = new HashMap<>();
                var surface = new ContactSurface(boss.level(), end.add(normal.scale(.018)), normal, contactShapes);
                contact(fx, surface, firing, t, firing ? plasma(flow + (float) length) : pulse, i, camera);
            }
        }
    }

    /** Advected plasma with the two interference scales of the forge's focused jet. */
    private static float plasma(float u) {
        float stream = Mth.sin(u + .38F * Mth.sin(.43F * u));
        float ripple = Mth.sin(2.6F * u) * Mth.sin(.7F * u);
        return .72F * stream + .28F * ripple;
    }

    private static float eyeFade(Vec3 camera, Vec3 center) {
        return (float) Mth.lerp(Mth.clamp((camera.distanceTo(center) - .35) / 1.7, 0, 1), .20, 1);
    }

    private static Vec3 tangent(Vec3 normal) {
        return normal.cross(Math.abs(normal.y) < .9 ? Y : X).normalize();
    }

    /** Keep the whole beam on the visible side of the blocking face, including its outer feather. */
    private static Vec3 atSurface(Vec3 point, Vec3 end, @Nullable Vec3 normal) {
        if (normal == null) return point;
        double depth = point.subtract(end).dot(normal);
        return depth < .008 ? point.add(normal.scale(.008 - depth)) : point;
    }

    private static Vec3 around(Vec3 u, Vec3 v, int step, int divisions) {
        float angle = Mth.TWO_PI * step / divisions;
        return u.scale(Mth.cos(angle)).add(v.scale(Mth.sin(angle)));
    }

    /** The sight and the impact share the clipped block face, including walls, slabs and ceilings. */
    private static void contact(NineTailsFx.Fx fx, ContactSurface surface, boolean firing, float t, float pulse,
                                int port, Vec3 camera) {
        Vec3 u = tangent(surface.normal), v = surface.normal.cross(u);
        float lock = Mth.clamp((t - NineTails.RAY_AIM) / (NineTails.RAY_FIRE - NineTails.RAY_AIM), 0, 1);
        double r = NineTails.RAY_WIDTH;
        float age = t - NineTails.RAY_FIRE;
        float wave = Mth.frac(age / (11.8F + .32F * port));
        double waveRadius = r * (.38 + 1.65 * wave);
        double hot = r * (.26 + .02 * pulse);
        for (int i = 0; i < 32; i++) {
            Vec3 a = around(u, v, i, 32), b = around(u, v, i + 1, 32);
            if (!firing) {
                float alpha = .75F + .2F * pulse;
                surface.band(fx, a, b, r * .91, r, RED, RED, alpha, alpha);
                if (i % 8 < 5) {
                    double innerRadius = r * (1 - .67 * lock);
                    alpha = .65F + .25F * lock;
                    surface.band(fx, a, b, Math.max(0, innerRadius - .07), innerRadius, AMBER, AMBER, alpha, alpha);
                }
                continue;
            }
            surface.band(fx, a, b, 0, hot, CORE_WHITE, SPARK, 1, .96F);
            surface.band(fx, a, b, hot, r * .86, SPARK, MOLTEN, .96F, .035F);
            if ((i + port * 3) % 8 < 7) {
                float light = .91F * (1 - wave);
                surface.band(fx, a, b, waveRadius - .105, waveRadius, CORONA, ICE, .02F, light);
            }
        }
        if (firing) impactSparks(fx, surface, u, v, age, port, camera);
    }

    /** Short-lived ejecta fan out from the face; the launch direction changes between bursts. */
    private static void impactSparks(NineTailsFx.Fx fx, ContactSurface surface, Vec3 u, Vec3 v,
                                     float age, int port, Vec3 camera) {
        for (int i = 0; i < 7; i++) {
            float clock = age / (9.5F + (i % 4) * 1.3F) - i * .064F;
            if (clock <= 0) continue;
            float k = Mth.frac(clock), previous = Math.max(0, k - .23F);
            float angle = 2.4F * i + .77F * port + 1.83F * Mth.floor(clock);
            Vec3 radial = u.scale(Mth.cos(angle)).add(v.scale(Mth.sin(angle)));
            double reach = .68 + .43 * Math.abs(Mth.sin(angle * 2.1F));
            double height = .40 + .48 * Math.abs(Mth.cos(angle * 1.3F + i));
            Vec3 foot = surface.center.add(radial.scale(reach * k));
            if (!surface.supports(foot)) continue;
            Vec3 head = foot.add(surface.normal.scale(4 * height * k * (1 - k)));
            Vec3 tail = surface.center.add(radial.scale(reach * previous))
                    .add(surface.normal.scale(4 * height * previous * (1 - previous)));
            Vec3 span = head.subtract(tail);
            Vec3 across = span.cross(camera.subtract(head)).normalize().scale(.033 * (1 - .45 * k));
            Vec3 shoulder = tail.lerp(head, .78);
            float light = Math.min(1, k * 10) * (1 - k * k) * eyeFade(camera, head);
            fx.v(tail, MOLTEN, .06F * light);
            fx.v(shoulder.add(across), SPARK, .84F * light);
            fx.v(head, WHITE, light);
            fx.v(shoulder.subtract(across), SPARK, .84F * light);
        }
    }

    private record ContactSurface(Level level, Vec3 center, Vec3 normal, Map<BlockPos, List<AABB>> shapes) {
        void band(NineTailsFx.Fx fx, Vec3 a, Vec3 b, double inner, double outer, int[] innerColor, int[] outerColor,
                  float innerAlpha, float outerAlpha) {
            Vec3 p = center.add(a.scale(outer)), q = center.add(b.scale(outer));
            Vec3 r = center.add(b.scale(inner)), s = center.add(a.scale(inner));
            if (supports(p) && supports(q) && supports(r) && supports(s)) {
                fx.v(p, outerColor, outerAlpha);
                fx.v(q, outerColor, outerAlpha);
                fx.v(r, innerColor, innerAlpha);
                fx.v(s, innerColor, innerAlpha);
            }
        }

        boolean supports(Vec3 point) {
            double x = point.x - normal.x * .030, y = point.y - normal.y * .030, z = point.z - normal.z * .030;
            BlockPos block = BlockPos.containing(x, y, z);
            List<AABB> boxes = shapes.computeIfAbsent(block, p -> level.getBlockState(p).getCollisionShape(level, p).toAabbs());
            for (AABB box : boxes) {
                if (box.contains(x - block.getX(), y - block.getY(), z - block.getZ())) return true;
            }
            return false;
        }
    }
}
