package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.ruin.NineTails;
import java.util.Arrays;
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

/** The tail cannons share the boss's depth-tested, terrain-aware light pass. */
final class NineTailsBeams {
    private static final int[] WHITE = {255, 249, 229}, ICE = {192, 242, 255};
    private static final int[] CORE_WHITE = {255, 255, 253};
    private static final int[] CORE_EDGE = {166, 207, 238};
    private static final int[][] CORE_LIGHT = coreLight();
    private static final int[] CYAN = {101, 216, 250};
    private static final int[] COPPER = {221, 145, 114}, PEARL = {249, 217, 183};
    private static final int[] STREAM = {207, 246, 255}, CORONA = {87, 205, 255};
    private static final int[] FLOW_COLOR = {174, 216, 248};
    private static final int[] MOLTEN = {255, 166, 78}, SPARK = {255, 222, 160};
    private static final int[] RED = {255, 84, 67}, AMBER = {255, 172, 96};
    private static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0);
    // The white spine broadens into icy plasma, with pale blue confined to the feather.
    private static final float SPINE_RADIUS = .212F;
    // Tuck the feather just under the solid surface. Its shorter quads rasterize differently
    // from the long faces of the core, which can otherwise leave a one-pixel seam on an incline.
    private static final float[] RADIUS = {1, .52F, .37F, .277F, .228F, SPINE_RADIUS * .90F};
    private static final int[][] COLOR = {{109, 147, 190}, {140, 177, 211}, {153, 189, 225},
            {160, 198, 233}, {157, 201, 235}, {175, 213, 241}};
    private static final float[] OPACITY = {0, .20F, .56F, .83F, 1, 1};
    private static final float[] SHIMMER = {0, .016F, .066F, .050F, 0, 0};
    private static final int CORE = RADIUS.length - 1;
    private static final int HOT_RIM = CORE - 1;
    private static final int LAST = RADIUS.length * 2 - 1;
    private static final int CAP_SIDES = 16;
    private static final float FLOW_SPEED = .5F; // blocks per tick, from muzzle to impact
    private enum Pass { EFFECTS, SPINE, PLASMA, FLOW, FLOW_FALLBACK, STREAMS }

    private NineTailsBeams() {}

    static void draw(NineTailsFx.Fx fx, NineTails boss, float t, float pt) {
        draw(fx, boss, t, pt, Pass.EFFECTS);
    }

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

    static void drawCores(NineTails boss, float pt, PoseStack pose, VertexConsumer vertices) {
        var fx = new NineTailsFx.Fx(vertices, pose.last().pose(), boss.getPosition(pt));
        draw(fx, boss, boss.moveTime(pt), pt, Pass.SPINE);
    }

    static void drawPlasma(NineTails boss, float pt, PoseStack pose, MultiBufferSource buffers) {
        if (!firing(boss, pt) || boss.rayCount() == 0) return;
        var layers = AndroidWeaponLight.worldBuffers(buffers);
        var mat = pose.last().pose();
        var here = boss.getPosition(pt);
        float t = boss.moveTime(pt);
        draw(new NineTailsFx.Fx(layers.getBuffer(NineTailsLight.RAY_PLASMA), mat, here), boss, t, pt, Pass.PLASMA);
        boolean shaderFlow = JetForgeRenderTypes.beam() != null;
        var flowLayer = shaderFlow ? JetForgeRenderTypes.FLOW : NineTailsLight.RAY_STREAM;
        draw(new NineTailsFx.Fx(layers.getBuffer(flowLayer), mat, here), boss, t, pt, shaderFlow ? Pass.FLOW : Pass.FLOW_FALLBACK);
        draw(new NineTailsFx.Fx(layers.getBuffer(NineTailsLight.RAY_STREAM), mat, here), boss, t, pt, Pass.STREAMS);
    }

    /** Packs and missing custom shaders use the same depth-writing vanilla material as an android's lights. */
    static void drawFallbackCore(NineTails boss, float pt, PoseStack pose, MultiBufferSource buffers) {
        if (firing(boss, pt)) drawCores(boss, pt, pose, buffers.getBuffer(AndroidRenderer.Shine.TYPE));
    }

    private static void draw(NineTailsFx.Fx fx, NineTails boss, float t, float pt, Pass pass) {
        if (t < 5 || t >= NineTails.RAY_FIRE + NineTails.RAY_TIME) return;
        var view = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 camera = view.getPosition();
        Vec3 forward = new Vec3(view.getLookVector());
        double referenceDepth = Math.max(6, camera.distanceTo(fx.origin()) * .8);
        float yaw = Mth.rotLerp(pt, boss.yRotO, boss.getYRot());
        Vec3 barrelRight = NineTails.direction(yaw + 90);
        float charge = Mth.clamp((t - 5) / (NineTails.RAY_FIRE - 5), 0, 1);
        boolean firing = t >= NineTails.RAY_FIRE;
        Map<BlockPos, List<AABB>> contactShapes = null;
        for (int i = 0; i < NineTails.MAX_RAYS; i++) {
            if (!boss.isRayActive(i)) continue;
            Vec3 muzzle = boss.rayOrigin(i, fx.origin(), yaw);
            float flow = 3.7F * i - (t - NineTails.RAY_FIRE) * FLOW_SPEED;
            float pulse = firing ? plasma(flow) : .5F + .5F * Mth.sin(t * .72F + i);
            double size = firing ? .174 + .005 * pulse : .055 + charge * (.22 + .055 * pulse);
            if (pass == Pass.EFFECTS) {
                fx.star(muzzle, size * 1.55, firing ? ICE : CYAN, firing ? .32F : .28F + .28F * charge);
                fx.star(muzzle, size, WHITE, firing ? .88F : .35F + .65F * charge);
            }
            if (t < NineTails.RAY_AIM) continue;

            Vec3 end = boss.rayPoint(i, pt);
            Vec3 delta = end.subtract(muzzle);
            double length = delta.length();
            if (length < .02) continue;
            Vec3 axis = delta.scale(1 / length);
            Vec3 side = axis.cross(camera.subtract(muzzle));
            side = side.lengthSqr() < 1.0e-8 ? tangent(axis) : side.normalize();
            double sideDepth = side.dot(forward);
            double projection = Math.sqrt(Math.max(0, 1 - sideDepth * sideDepth)) / referenceDepth;
            BeamWidth width = new BeamWidth(muzzle.subtract(camera).dot(forward) * projection, axis.dot(forward) * projection);
            Direction face = boss.rayFace(i);
            Vec3 normal = face == null ? null : Vec3.atLowerCornerOf(face.getNormal());

            if (pass == Pass.SPINE) {
                solidSpine(fx, muzzle, end, normal, axis, side, length, camera, width);
                continue;
            }
            if (pass == Pass.PLASMA) {
                shaft(fx, muzzle, end, normal, axis, side, length, camera, flow, width);
                continue;
            }
            if (pass == Pass.FLOW || pass == Pass.FLOW_FALLBACK) {
                flowingPlasma(fx, muzzle, end, normal, axis, side, length, width, camera, flow, pass == Pass.FLOW);
                continue;
            }
            if (firing && length > .65) {
                float age = t - NineTails.RAY_FIRE;
                Vec3 cross = axis.cross(barrelRight);
                Vec3 v = cross.lengthSqr() < 1.e-8 ? tangent(axis) : cross.normalize();
                Vec3 u = v.cross(axis);
                if (pass == Pass.STREAMS) {
                    exhaust(fx, muzzle, axis, side, u, v, end, normal, length, camera, age, i, width);
                } else {
                    infall(fx, muzzle, axis, u, v, end, normal, flow, Mth.clamp(age / 4, 0, 1) * eyeFade(camera, muzzle));
                }
            }
            if (pass == Pass.STREAMS) continue;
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

    // Two narrow ribbons sample the forge's plasma shader outside the depth-writing white spine.
    private static void flowingPlasma(NineTailsFx.Fx fx, Vec3 muzzle, Vec3 end, @Nullable Vec3 normal,
                                      Vec3 axis, Vec3 side, double length, BeamWidth width, Vec3 camera, float flow, boolean shaderFlow) {
        int sections = Mth.clamp((int) Math.ceil(length / 1.5), 2, 64);
        for (int flank = -1; flank <= 1; flank += 2) {
            Vec3 lastInner = muzzle, lastOuter = muzzle;
            float phase = flow + 1.8F * flank;
            float lastU = phase, lastAlpha = 0;
            for (int s = 0; s <= sections; s++) {
                double d = length * s / sections;
                Vec3 center = muzzle.add(axis.scale(d));
                double radius = width.radius(d) * flank;
                Vec3 inner = atSurface(center.add(side.scale(radius * .24)), end, normal);
                Vec3 outer = atSurface(center.add(side.scale(radius * .70)), end, normal);
                float u = (float) d + phase;
                float alpha = .62F * eyeFade(camera, center) * (float) Mth.clamp(Math.min(d, length - d), 0, 1);
                if (s > 0 && shaderFlow) {
                    flowVertex(fx, lastInner, lastU, -1, lastAlpha);
                    flowVertex(fx, lastOuter, lastU, 1, lastAlpha);
                    flowVertex(fx, outer, u, 1, alpha);
                    flowVertex(fx, inner, u, -1, alpha);
                } else if (s > 0) {
                    // In the shader-pack path, interpolate the flowing ridge between transparent edges.
                    Vec3 lastMid = lastInner.lerp(lastOuter, .5), mid = inner.lerp(outer, .5);
                    float lastLight = lastAlpha * (.65F + .14F * plasma(lastU));
                    float light = alpha * (.65F + .14F * plasma(u));
                    fx.v(lastInner, FLOW_COLOR, 0);
                    fx.v(lastMid, FLOW_COLOR, lastLight);
                    fx.v(mid, FLOW_COLOR, light);
                    fx.v(inner, FLOW_COLOR, 0);
                    fx.v(lastMid, FLOW_COLOR, lastLight);
                    fx.v(lastOuter, FLOW_COLOR, 0);
                    fx.v(outer, FLOW_COLOR, 0);
                    fx.v(mid, FLOW_COLOR, light);
                }
                lastInner = inner;
                lastOuter = outer;
                lastU = u;
                lastAlpha = alpha;
            }
        }
    }

    private static void flowVertex(NineTailsFx.Fx fx, Vec3 p, float u, float v, float alpha) {
        fx.vc().addVertex(fx.mat(), (float) (p.x - fx.origin().x), (float) (p.y - fx.origin().y),
                        (float) (p.z - fx.origin().z))
                .setColor(FLOW_COLOR[0], FLOW_COLOR[1], FLOW_COLOR[2], (int) (alpha * 255)).setUv(u, JetForgeRenderTypes.ADVECTED_PLASMA + v);
    }

    /** Advected plasma with the two interference scales of the forge's focused jet. */
    private static float plasma(float u) {
        float stream = Mth.sin(u + .38F * Mth.sin(.43F * u));
        float ripple = Mth.sin(2.6F * u) * Mth.sin(.7F * u);
        return .72F * stream + .28F * ripple;
    }

    /** Two short streams feed the jet from the rim of its nozzle, in the barrel's own frame. */
    private static void infall(NineTailsFx.Fx fx, Vec3 muzzle, Vec3 axis, Vec3 u, Vec3 v, Vec3 end,
                               @Nullable Vec3 normal, float flow, float strength) {
        for (int arm = 0; arm < 2; arm++) {
            Vec3 prevOuter = muzzle, prevInner = muzzle;
            float prevAlpha = 0;
            for (int step = 0; step <= 12; step++) {
                float k = step / 12F;
                float angle = arm * Mth.PI + 3.35F * k;
                Vec3 radial = u.scale(Mth.cos(angle)).add(v.scale(Mth.sin(angle)));
                double radius = Mth.lerp(k, .38, .09);
                double width = Mth.lerp(k, .043, .019);
                Vec3 center = muzzle.add(axis.scale(.045 + .16 * k));
                Vec3 outer = atSurface(center.add(radial.scale(radius + width)), end, normal);
                Vec3 inner = atSurface(center.add(radial.scale(radius - width)), end, normal);
                float fade = Mth.clamp(Math.min(k * 7, (1 - k) * 5), 0, 1);
                float alpha = strength * fade * (.25F + .065F * Mth.cos(6 * k + .65F * flow + arm));
                if (step > 0 && Math.max(prevAlpha, alpha) * 255 >= 1) {
                    fx.v(prevOuter, COPPER, .65F * prevAlpha);
                    fx.v(prevInner, PEARL, prevAlpha);
                    fx.v(inner, PEARL, alpha);
                    fx.v(outer, COPPER, .65F * alpha);
                }
                prevOuter = outer;
                prevInner = inner;
                prevAlpha = alpha;
            }
        }
    }

    /** Short streaks of plasma leave the nozzle and travel along opposite sides of the column. */
    private static void exhaust(NineTailsFx.Fx fx, Vec3 muzzle, Vec3 axis, Vec3 side, Vec3 u, Vec3 v,
                                Vec3 end, @Nullable Vec3 normal, double length, Vec3 camera, float age, int port, BeamWidth beamWidth) {
        for (int lane = 0; lane < 2; lane++) {
            double spacing = 5.4 + .7 * lane + .13 * (port % 3);
            double trail = 2.1 + .5 * lane;
            double first = (age - lane * 4 - .36 * port) * FLOW_SPEED;
            for (double head = first; head > 0; head -= spacing) {
                double start = Math.max(0, head - trail), stop = Math.min(head, length);
                if (start >= stop) continue;
                Vec3 left = muzzle, ridge = muzzle, right = muzzle;
                float oldLight = 0;
                for (int j = 0; j <= 5; j++) {
                    double d = Mth.lerp(j / 5.0, start, stop);
                    float k = Mth.clamp((float) ((d - head + trail) / trail), 0, 1);
                    float tip = Mth.sin(Mth.PI * k);
                    float angle = (float) (.53 * d + .16 * Math.sin(.72 * d + port)) + lane * Mth.PI + 2.4F * port;
                    Vec3 radial = u.scale(Mth.cos(angle)).add(v.scale(Mth.sin(angle)));
                    double column = beamWidth.radius(d);
                    double radius = column * (.42 + .10 * Math.max(0, 1 - d / 3));
                    Vec3 point = muzzle.add(axis.scale(d)).add(radial.scale(radius));
                    double halfWidth = (.030 + .048 * tip) * (.56 + .44 * k) * beamWidth.scale(d);
                    Vec3 width = side.scale(halfWidth);
                    Vec3 a = atSurface(point.subtract(width), end, normal);
                    Vec3 b = atSurface(point, end, normal);
                    Vec3 c = atSurface(point.add(width), end, normal);
                    // A filament crossing the hotter white axis disappears in its glare.
                    double clearance = Math.abs(radial.dot(side)) * radius - halfWidth;
                    float visible = column > 0 ? Mth.clamp((float) ((clearance / column - .095) / .125), 0, 1) : 0;
                    float light = (.40F + .59F * k) * tip * visible * eyeFade(camera, point);
                    if (j > 0 && Math.max(oldLight, light) * 255 >= 1) {
                        fx.v(left, CORONA, 0);
                        fx.v(ridge, STREAM, oldLight);
                        fx.v(b, STREAM, light);
                        fx.v(a, CORONA, 0);
                        fx.v(ridge, STREAM, oldLight);
                        fx.v(right, CORONA, 0);
                        fx.v(c, CORONA, 0);
                        fx.v(b, STREAM, light);
                    }
                    left = a;
                    ridge = b;
                    right = c;
                    oldLight = light;
                }
            }
        }
    }

    private static final class Section {
        final Vec3[] points = new Vec3[LAST + 1];
        final double[] radii = new double[RADIUS.length];
        final float[] opacity = new float[LAST + 1];
        float eyeAlpha;

        void sample(double width, double distance, double length, float flow, float eyeAlpha) {
            this.eyeAlpha = eyeAlpha;
            // The two flanks sample different strands inside the sheath. At either cap they join.
            float spread = (float) Math.min(1, Math.min(distance, length - distance)) * .86F;
            float u = flow + (float) distance;
            float left = plasma(u - spread), right = plasma(u + spread);
            // Plasma fans out immediately past the nozzle, then focuses around the fixed-width spine.
            double flare = 1 + .22 * (1 - Mth.clamp((distance - .65) / 1.45, 0, 1));
            for (int band = 0; band < radii.length; band++) {
                radii[band] = width * RADIUS[band] * (band > 0 && band < HOT_RIM ? flare : 1);
                opacity[band] = OPACITY[band] + SHIMMER[band] * left;
                opacity[LAST - band] = OPACITY[band] + SHIMMER[band] * right;
            }
        }

        void vertex(NineTailsFx.Fx fx, int j) {
            fx.v(points[j], COLOR[Math.min(j, LAST - j)], eyeAlpha * opacity[j]);
        }
    }

    // Opacity controls occlusion. Radiance has its own profile, peaked at the projected light axis.
    private static int[][] coreLight() {
        int[][] colors = new int[129][3];
        for (int i = 0; i < colors.length; i++) {
            double squaredRadius = (double) i / (colors.length - 1);
            double falloff = 2 * squaredRadius / (1 + squaredRadius);
            for (int channel = 0; channel < 3; channel++) {
                colors[i][channel] = (int) Math.round(Mth.lerp(falloff, CORE_WHITE[channel], CORE_EDGE[channel]));
            }
        }
        return colors;
    }

    private static int[] coreTint(double squaredRadius) {
        return CORE_LIGHT[(int) Math.round(Mth.clamp(squaredRadius, 0, 1) * (CORE_LIGHT.length - 1))];
    }

    /** The closed core writes real depth; the color at each vertex depends on its distance from the light axis. */
    private static void solidSpine(NineTailsFx.Fx fx, Vec3 muzzle, Vec3 end, @Nullable Vec3 normal,
                                   Vec3 axis, Vec3 side, double length, Vec3 camera, BeamWidth width) {
        Vec3 up = axis.cross(side);
        Vec3[] spokes = new Vec3[CAP_SIDES], previous = new Vec3[CAP_SIDES], current = new Vec3[CAP_SIDES];
        int[][] previousColor = new int[CAP_SIDES][], currentColor = new int[CAP_SIDES][];
        double[] radiusSquared = new double[CAP_SIDES];
        for (int i = 0; i < spokes.length; i++) spokes[i] = around(side, up, i, spokes.length);

        Vec3 toCamera = camera.subtract(muzzle);
        double nearest = Mth.clamp(toCamera.dot(axis), 0, length);
        // Only the very ends need longitudinal sampling for their rounded screen-space transitions.
        double lateral = Math.max(1.e-6, toCamera.cross(axis).length());
        double startSpan = width.radius(0) * SPINE_RADIUS * Math.abs(toCamera.dot(axis)) / lateral;
        double endSpan = width.radius(length) * SPINE_RADIUS * Math.abs(camera.subtract(end).dot(axis)) / lateral;
        double[] cuts = {0, .85, startSpan, length - endSpan, length};
        if (camera.distanceToSqr(muzzle.add(axis.scale(nearest))) < 1.7 * 1.7) {
            cuts = new double[]{0, .85, startSpan, length - endSpan, nearest - 1.7, nearest - .45,
                    nearest, nearest + .45, nearest + 1.7, length};
        }
        Arrays.sort(cuts);
        double last = -1;
        for (double cut : cuts) {
            double distance = Mth.clamp(cut, 0, length);
            if (distance == last) continue;
            Vec3 center = muzzle.add(axis.scale(distance));
            double r = width.radius(distance) * SPINE_RADIUS;
            double eyeDistance = Math.max(1.e-6, camera.distanceTo(center));
            double cosView = (toCamera.dot(axis) - distance) / eyeDistance;
            double projectedScale = lateral / (eyeDistance * Math.max(r, 1.e-6));
            for (int i = 0; i < spokes.length; i++) {
                current[i] = atSurface(center.add(spokes[i].scale(r)), end, normal);
                // Across the shaft only the transverse offset counts. Past a projected tip,
                // include the longitudinal offset too, so the cap and flank share the same light.
                double across = spokes[i].dot(side), along = spokes[i].dot(up) * cosView;
                double beyond = Math.max(0, Math.max(-along - distance * projectedScale,
                        along - (length - distance) * projectedScale));
                radiusSquared[i] = across * across + beyond * beyond;
                currentColor[i] = coreTint(radiusSquared[i]);
            }
            boolean capped = distance == 0 || distance == length;
            Vec3 capCenter = capped ? atSurface(center, end, normal) : center;
            for (int i = 0; i < spokes.length; i++) {
                int next = (i + 1) % spokes.length;
                if (last >= 0) {
                    fx.v(previous[i], previousColor[i], 1);
                    fx.v(previous[next], previousColor[next], 1);
                    fx.v(current[next], currentColor[next], 1);
                    fx.v(current[i], currentColor[i], 1);
                }
                if (capped) {
                    Vec3 mid = capCenter.lerp(current[i], .5), midNext = capCenter.lerp(current[next], .5);
                    int[] midColor = coreTint(radiusSquared[i] * .25), nextColor = coreTint(radiusSquared[next] * .25);
                    fx.v(capCenter, CORE_WHITE, 1);
                    fx.v(mid, midColor, 1);
                    fx.v(midNext, nextColor, 1);
                    fx.v(capCenter, CORE_WHITE, 1);
                    fx.v(mid, midColor, 1);
                    fx.v(current[i], currentColor[i], 1);
                    fx.v(current[next], currentColor[next], 1);
                    fx.v(midNext, nextColor, 1);
                }
            }
            Vec3[] reuse = previous;
            previous = current;
            current = reuse;
            int[][] reuseColors = previousColor;
            previousColor = currentColor;
            currentColor = reuseColors;
            last = distance;
        }
    }

    // Perspective divides by view depth. Use one reference distance for the entire salvo,
    // and measure width perpendicular to each projected jet, including off-centre rays.
    private record BeamWidth(double atMuzzle, double perBlock) {
        double scale(double distance) {
            return Math.max(0, atMuzzle + perBlock * distance);
        }
        double radius(double distance) {
            return NineTails.RAY_WIDTH * Mth.lerp(Math.min(distance / .85, 1), .28, 1) * scale(distance);
        }
    }

    /** The flanks share a continuous backing under the depth-writing core, including at oblique angles. */
    private static void shaft(NineTailsFx.Fx fx, Vec3 muzzle, Vec3 end, @Nullable Vec3 normal, Vec3 axis,
                              Vec3 side, double length, Vec3 camera, float flow, BeamWidth width) {
        int sections = Mth.clamp((int) Math.ceil(length / .5), 2, 96);
        Section previous = new Section(), current = new Section();
        Vec3 up = axis.cross(side);
        for (int s = 0; s <= sections; s++) {
            double distance = length * s / sections;
            Vec3 center = muzzle.add(axis.scale(distance));
            current.sample(width.radius(distance), distance, length, flow, eyeFade(camera, center));
            for (int j = 0; j <= LAST; j++) {
                double offset = j <= CORE ? -current.radii[j] : current.radii[LAST - j];
                current.points[j] = atSurface(center.add(side.scale(offset)), end, normal);
            }
            if (s > 0) {
                for (int j = 0; j < LAST; j++) {
                    previous.vertex(fx, j);
                    previous.vertex(fx, j + 1);
                    current.vertex(fx, j + 1);
                    current.vertex(fx, j);
                }
            }
            // Looking down a barrel exposes the strip's end. Match its actual width and output here.
            if (s == 0 || s == sections) cap(fx, center, axis, side, up, current, camera, end, normal);
            Section reuse = previous;
            previous = current;
            current = reuse;
        }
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

    private static void cap(NineTailsFx.Fx fx, Vec3 center, Vec3 axis, Vec3 side, Vec3 up, Section section,
                            Vec3 camera, Vec3 end, @Nullable Vec3 normal) {
        double onAxis = Math.abs(axis.dot(camera.subtract(center).normalize()));
        float alpha = (float) Mth.clamp((onAxis - .65) / .35, 0, 1) * eyeFade(camera, center);
        if (alpha < .04) return;
        for (int i = 0; i < CAP_SIDES; i++) {
            Vec3 a = around(side, up, i, CAP_SIDES);
            Vec3 b = around(side, up, i + 1, CAP_SIDES);
            for (int j = CORE - 1; j >= 0; j--) {
                int innerId = j + 1;
                double inner = section.radii[innerId], outer = section.radii[j];
                fx.v(atSurface(center.add(a.scale(inner)), end, normal), COLOR[innerId], alpha * section.opacity[innerId]);
                fx.v(atSurface(center.add(a.scale(outer)), end, normal), COLOR[j], alpha * section.opacity[j]);
                fx.v(atSurface(center.add(b.scale(outer)), end, normal), COLOR[j], alpha * section.opacity[j]);
                fx.v(atSurface(center.add(b.scale(inner)), end, normal), COLOR[innerId], alpha * section.opacity[innerId]);
            }
        }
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
