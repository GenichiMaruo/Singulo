package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.reactor.BlackHoleBomb;
import io.github.genichimaruo.singulo.reactor.ChargeBlackHole;
import io.github.genichimaruo.singulo.reactor.ChargeYield;
import io.github.genichimaruo.singulo.reactor.MicroBlackHole;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import org.joml.Quaternionf;

/**
 * ブラックホール爆弾の演出（クライアント）。
 * 設置型の爆弾が開いた大きなブラックホール（{@link ChargeBlackHole}）では、同じ演出を {@link MicroBlackHole#scale} 倍にし、
 * 閉じたあとの殻は、爆発で地形が崩れる半径まで広げる。
 * <ul>
 *   <li>飛んでいる間: 放電の球と、短い光の尾（{@link BlackHoleBombRenderer}）</li>
 *   <li>開く瞬間: 閃光と、立体のプラズマの殻・衝撃波</li>
 *   <li>開いている間: 影を包む渦と両極のジェット、まわりの地形へ走る稲妻（{@link MicroBlackHoleRenderer}）</li>
 *   <li>閉じる前: 殻と光の輪が内へつぶれ、白く熱くなる</li>
 *   <li>閉じたあと: プラズマの殻が広がって消える。本体はもういないので、ここで持つ</li>
 * </ul>
 */
final class BlackHoleBombFx {
    static final int WHITE = 0xEAF6FF, CYAN = 0x7CD0FF, BLUE = 0x2E7DFF, DEEP = 0x2B45F5;
    /** 開く瞬間の殻と、閉じたあとの殻の長さ（tick）と大きさ（ブロック）。 */
    static final int OPEN = 18, BURST = 28;
    static final float OPEN_RADIUS = 4.5F, BURST_RADIUS = 7.0F;
    /** 閉じる前につぶれていく長さ（{@link MicroBlackHole#horizon} が縮む長さと同じ）。 */
    static final int COLLAPSE = 20;
    /** 稲妻と揺れの届く距離。 */
    private static final double DETAIL_RANGE = 72, SHAKE_RANGE = 28, ARC_REACH = 5.5;
    private static final int TRAIL = 5;

    /** 中心から to（中心からの位置）への稲妻。born は始まった年齢、life は続く長さ。 */
    record Arc(Vec3 to, boolean hit, int born, int life, long seed) {}

    private static final class Burst {
        final Vec3 at;
        final long seed;
        final List<Arc> arcs;
        final float scale, radius;
        final int life;
        int age;

        Burst(Vec3 at, long seed, List<Arc> arcs, float scale, float radius) {
            this.at = at;
            this.seed = seed;
            this.arcs = arcs;
            this.scale = scale;
            this.radius = radius;
            life = (int) (BURST * Mth.sqrt(scale));          // 大きいほど、ゆっくり広がって見える
        }
    }

    private static final Map<MicroBlackHole, List<Arc>> HOLES = new IdentityHashMap<>();
    private static final Map<BlackHoleBomb, Deque<Vec3>> BOMBS = new IdentityHashMap<>();
    private static final List<Burst> BURSTS = new ArrayList<>();
    private static float shake;

    private BlackHoleBombFx() {}

    static void clear() {
        HOLES.clear();
        BOMBS.clear();
        BURSTS.clear();
        shake = 0;
    }

    // ------------------------------------------------------------------ 出入りと毎 tick

    static void join(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof MicroBlackHole hole) HOLES.put(hole, new ArrayList<>());
        if (event.getEntity() instanceof BlackHoleBomb bomb) BOMBS.put(bomb, new ArrayDeque<>());
    }

    static void leave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof BlackHoleBomb bomb) BOMBS.remove(bomb);
        if (event.getEntity() instanceof MicroBlackHole hole && HOLES.remove(hole) != null && hole.age() >= MicroBlackHole.LIFE - COLLAPSE / 2
                && event.getLevel() instanceof ClientLevel level) {
            // 寿命で閉じた（遠ざかって見えなくなったのではない）
            var arcs = new ArrayList<Arc>();
            for (int i = 0; i < 24 && arcs.size() < 9; i++) {
                Arc arc = arc(level, hole, 0, 6 + level.random.nextInt(6));
                if (arc != null) arcs.add(arc);
            }
            float radius = BURST_RADIUS * hole.scale();
            if (hole instanceof ChargeBlackHole charge) {
                radius = Math.max(radius, (float) ChargeYield.blastRadius(charge.pellets()));
                smoke(level, hole.position(), radius / BURST_RADIUS);
            }
            BURSTS.add(new Burst(hole.position(), hole.getId() * 7919L, arcs, hole.scale(), radius));
        }
    }

    /** 大きな爆発の煙と火花。衝撃波を追って外へ広がる。 */
    private static void smoke(ClientLevel level, Vec3 c, float scale) {
        RandomSource random = level.random;
        for (int i = 0; i < 90 * scale; i++) {
            Vec3 dir = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
            Vec3 p = c.add(dir.scale(scale * (1 + 2.5 * random.nextFloat()))), v = dir.scale(0.12 * scale * (0.4 + random.nextFloat()));
            level.addAlwaysVisibleParticle(i % 4 == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : i % 4 == 1 ? ParticleTypes.LARGE_SMOKE
                    : i % 4 == 2 ? ParticleTypes.POOF : ParticleTypes.ELECTRIC_SPARK, true, p.x, p.y, p.z, v.x, v.y, v.z);
        }
    }

    static void onClientTick(ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        HOLES.keySet().removeIf(hole -> hole.isRemoved() || hole.level() != mc.level);
        BOMBS.keySet().removeIf(bomb -> bomb.isRemoved() || bomb.level() != mc.level);
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        float shakeNow = 0;
        for (var entry : HOLES.entrySet()) {
            MicroBlackHole hole = entry.getKey();
            int age = hole.age();
            if (age <= 0) continue;                         // 飛ばされている途中（まだ開いていない）
            double away = hole.position().distanceTo(eye);
            if (away < DETAIL_RANGE) tickHole(mc.level, hole, entry.getValue(), age);
            float near = (float) Mth.clamp(1 - away / (SHAKE_RANGE * hole.scale()), 0, 1);
            shakeNow = Math.max(shakeNow, near * Math.max(0.4F * (1 - age / 14F), 0.22F * collapse(age)));
        }
        for (var entry : BOMBS.entrySet()) {
            Deque<Vec3> trail = entry.getValue();
            trail.addFirst(entry.getKey().getPosition(0));      // 1 tick 前の位置（描く位置は、ここから今の位置への途中）
            while (trail.size() > TRAIL) trail.removeLast();
        }
        for (Burst burst : BURSTS) {
            burst.age++;
            float near = (float) Mth.clamp(1 - burst.at.distanceTo(eye) / (SHAKE_RANGE * burst.scale), 0, 1);
            shakeNow = Math.max(shakeNow, near * 0.9F * Mth.sqrt(burst.scale) * (1 - burst.age / (float) (burst.life - 8)));
        }
        BURSTS.removeIf(burst -> burst.age >= burst.life);
        shake = Math.max(shakeNow, shake * 0.8F);
    }

    private static void tickHole(ClientLevel level, MicroBlackHole hole, List<Arc> arcs, int age) {
        arcs.removeIf(arc -> age >= arc.born + arc.life);
        RandomSource random = level.random;
        float c = collapse(age);
        int wanted = age < 10 ? 6 : c > 0 ? 7 : 4;
        for (int i = 0; i < 3 && arcs.size() < wanted && age > 1; i++) {
            Arc arc = arc(level, hole, age, 3 + random.nextInt(5));
            if (arc == null) continue;
            arcs.add(arc);
            if (arc.hit) {
                Vec3 at = hole.position().add(arc.to), back = arc.to.normalize().scale(-0.12);
                for (int k = 0; k < 3; k++) {
                    level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, back.x + random.nextGaussian() * 0.14,
                            back.y + random.nextGaussian() * 0.14, back.z + random.nextGaussian() * 0.14);
                }
            }
        }
        // 渦に乗って落ちていく火花（円盤の面のまわりから、回りながら内へ）
        if (age > 4) {
            float a = random.nextFloat() * Mth.TWO_PI;
            Vec3 out = new Vec3(Mth.cos(a), random.nextGaussian() * 0.12, Mth.sin(a));
            float scale = hole.scale();
            Vec3 p = hole.position().add(out.scale(scale * (2.6 + random.nextFloat())));
            Vec3 v = new Vec3(out.z, 0, -out.x).scale(0.22).subtract(out.scale(0.24)).scale(scale);
            level.addParticle(random.nextInt(8) == 0 ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, v.x, v.y, v.z);
        }
    }

    /** 中心からでたらめな向きへの稲妻。地形に当たればそこまで、当たらなければ途中で切れる（切れるものは間引く）。 */
    @Nullable
    private static Arc arc(ClientLevel level, MicroBlackHole hole, int age, int life) {
        RandomSource random = level.random;
        Vec3 dir = new Vec3(random.nextGaussian(), random.nextGaussian() - 0.25, random.nextGaussian());
        if (dir.lengthSqr() < 1.0E-4) return null;
        dir = dir.normalize();
        Vec3 c = hole.position();
        float scale = hole.scale();
        var found = level.clip(new ClipContext(c.add(dir.scale(0.8)), c.add(dir.scale(ARC_REACH * scale)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, hole));
        if (found.getType() == HitResult.Type.BLOCK) {
            Vec3 to = found.getLocation().subtract(c);
            return to.lengthSqr() < 1.96 * scale * scale ? null : new Arc(to, true, age, life, random.nextLong());
        }
        return random.nextInt(3) != 0 ? null : new Arc(dir.scale(scale * (2.2 + 1.4 * random.nextFloat())), false, age, life, random.nextLong());
    }

    /** 閉じる前のつぶれ具合（0〜1）。 */
    static float collapse(float age) {
        return Mth.clamp((age - (MicroBlackHole.LIFE - COLLAPSE)) / COLLAPSE, 0, 1);
    }

    static List<Arc> arcs(MicroBlackHole hole) {
        return HOLES.getOrDefault(hole, List.of());
    }

    /** 爆弾が通ってきた位置（新しい順）。 */
    static Iterable<Vec3> trail(BlackHoleBomb bomb) {
        Deque<Vec3> trail = BOMBS.get(bomb);
        return trail == null ? List.of() : trail;
    }

    // ------------------------------------------------------------------ 描画

    /**
     * 光の尾の1区切り。f0 と f1 は from と to での残り（1 が先頭、0 が末端）で、細さも濃さもなめらかに変わる。
     * 中心線だけが明るい板を、向きを変えて重ねる。
     */
    static void tail(PoseStack.Pose last, VertexConsumer vc, Vec3 from, Vec3 to, float f0, float f1, float width, float power) {
        Vec3 dir = to.subtract(from).normalize();
        Vec3 side = dir.cross(Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), side2 = dir.cross(side);
        for (int k = 0; k < 3; k++) {
            double a = Math.PI / 3 * k;
            Vec3 out = side.scale(Math.cos(a)).add(side2.scale(Math.sin(a)));
            for (int layer = 0; layer < 2; layer++) {
                double w = layer == 0 ? width : 0.3 * width;
                int rgb = layer == 0 ? BLUE : CYAN, alpha = (int) ((layer == 0 ? 150 : 200) * power);
                int a0 = (int) (alpha * f0 * f0), a1 = (int) (alpha * f1 * f1);
                for (int s = -1; s <= 1; s += 2) {
                    Vec3 o0 = from.add(out.scale(s * w * f0)), o1 = to.add(out.scale(s * w * f1));
                    FxVolume.v(vc, last, (float) from.x, (float) from.y, (float) from.z, rgb, a0);
                    FxVolume.v(vc, last, (float) o0.x, (float) o0.y, (float) o0.z, rgb, 0);
                    FxVolume.v(vc, last, (float) o1.x, (float) o1.y, (float) o1.z, rgb, 0);
                    FxVolume.v(vc, last, (float) to.x, (float) to.y, (float) to.z, rgb, a1);
                }
            }
        }
    }

    /** 稲妻（pose の原点が中心）。影の縁から出る。奥のものはレンズの前に描き、ブラックホールのまわりで曲がって見える。 */
    static void drawArcs(PoseStack pose, MultiBufferSource buffers, @Nullable GlowDepth.JetGroup group, List<Arc> arcs, Vec3 center, float age,
                         float from, float power, float scale) {
        if (arcs.isEmpty()) return;
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Quaternionf facing = Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation();
        Vec3 toCamera = camera.subtract(center), view = toCamera.normalize();
        if (toCamera.lengthSqr() > DETAIL_RANGE * DETAIL_RANGE) return;
        for (int side = 0; side < 2; side++) {
            boolean near = side == 1;
            VertexConsumer vc = null;
            for (Arc arc : arcs) {
                float t = (age - arc.born) / arc.life;
                if (t < 0 || t >= 1 || arc.to.dot(toCamera) > 0 != near) continue;
                if (vc == null) vc = GlowDepth.additive(buffers, group, near).getBuffer(JetForgeRenderTypes.GLOW);
                // 走り始めは一気に伸び、ちらつきながら細くなる
                float grow = Math.min(1, t * arc.life / 1.5F), fade = (1 - t * t) * power;
                // 視線に沿った稲妻は、縮まって毛玉のように見えるので薄くする
                fade *= (float) Mth.clamp(4 - 4.4 * Math.abs(arc.to.normalize().dot(view)), 0, 1);
                if (fade <= 0.02F) continue;
                long flicker = arc.seed + (long) (age / 1.5F) * 104729L;
                float bright = fade * (0.6F + 0.4F * FxVolume.hash(flicker));
                Vec3 a = arc.to.normalize().scale(from), b = a.lerp(arc.to, grow);
                int steps = 6 + (int) (arc.to.length() * 2);
                float w = Math.min(1, fade) * scale;
                FxVolume.arc(pose.last(), vc, a, b, steps, 0.30F, flicker, 0.11F * w, BLUE, (int) (60 * bright));
                FxVolume.arc(pose.last(), vc, a, b, steps, 0.30F, flicker, 0.04F * w, CYAN, (int) (130 * bright));
                FxVolume.arc(pose.last(), vc, a, b, steps, 0.30F, flicker, 0.018F * w, WHITE, (int) (255 * bright));
                // 途中からの枝
                Vec3 fork = a.lerp(b, 0.45 + 0.2 * FxVolume.hash(arc.seed));
                Vec3 tip = fork.add(b.subtract(a).scale(0.35)).add(new Vec3(FxVolume.hash(arc.seed + 1) - 0.5, FxVolume.hash(arc.seed + 2) - 0.5,
                        FxVolume.hash(arc.seed + 3) - 0.5).scale(1.6 * scale));
                FxVolume.arc(pose.last(), vc, fork, tip, 4, 0.2F, flicker + 7, 0.05F * w, BLUE, (int) (120 * bright));
                FxVolume.arc(pose.last(), vc, fork, tip, 4, 0.2F, flicker + 7, 0.013F * w, WHITE, (int) (200 * bright));
                if (arc.hit && grow >= 1) {
                    pose.pushPose();
                    pose.translate(arc.to.x * 0.985, arc.to.y * 0.985, arc.to.z * 0.985);
                    FxDraw.billboard(pose, vc, facing, 1.1F * scale, BLUE, (int) (120 * bright));
                    FxDraw.billboard(pose, vc, facing, 0.4F * scale, WHITE, (int) (230 * bright));
                    pose.popPose();
                }
            }
        }
    }

    /**
     * 弾けて広がる光（pose の原点が中心）: 閃光・立体のプラズマの殻・衝撃波の球と輪・景色の歪みの波。
     * k は進み具合（0〜1）、radius は殻の広がり（ブロック）、power は明るさ。
     */
    static void blast(PoseStack pose, MultiBufferSource buffers, @Nullable GlowDepth.JetGroup group, Vec3 center, float k, float radius,
                      float power, long seed) {
        if (k < 0 || k >= 1) return;
        float left = 1 - k, spread = 1 - left * left * left;
        GravitationalLensing.addDistortion(group == null ? null : group.lensGroup, center, 0.25F + 0.14F * radius * spread,
                0.7F * left * Math.min(1, power), 1 + radius * spread);
        boolean solid = group != null && PlasmaVolume.available();
        if (solid) {
            // 開いた直後のまぶしさは、閃光を弱める設定に合わせる
            float glare = Mth.lerp(FxSettings.flash(), 0.45F, 1);
            group.volume(PlasmaVolume.Cloud.nova(center, radius, k * 1.4F, seed % 97, 1.7F * glare * power * (float) Math.pow(left, 1.3),
                    0.10F + 0.64F * spread, 0.06F + 0.07F * k, FxSettings.flash() * (float) Math.pow(left, 6)));
        }
        Quaternionf facing = Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation();
        VertexConsumer vc = GlowDepth.additive(buffers, group, true).getBuffer(JetForgeRenderTypes.GLOW);
        float flash = Math.max(0, 1 - k * 3.2F);
        if (flash > 0) {
            FxDraw.billboard(pose, vc, facing, radius * (0.5F + 1.1F * k), WHITE, FxSettings.flash((int) (255 * flash * Math.min(1, power))));
            FxDraw.billboard(pose, vc, facing, radius * (1.2F + 2.2F * k), BLUE, FxSettings.flash((int) (150 * flash * Math.min(1, power))));
            FxDraw.flare(pose, vc, facing, radius * (2.2F + 2 * k), 0.16F * radius * flash, 8, CYAN, FxSettings.flash((int) (200 * flash)));
            FxDraw.flare(pose, vc, facing, radius * (1.2F + 1.2F * k), 0.10F * radius * flash, 98, WHITE, FxSettings.flash((int) (150 * flash)));
        }
        float wave = radius * (0.2F + 1.15F * spread);
        FxVolume.sphere(pose.last(), vc, wave, 20, 44, CYAN, 0, (int) (110 * left * left * power), 3.4F, null);
        if (!solid) {
            // 立体のプラズマを描けないとき: 殻を2枚重ねて代える
            FxVolume.sphere(pose.last(), vc, wave * 0.8F, 20, 44, BLUE, (int) (40 * left), (int) (190 * left), 1.6F,
                    (a, y) -> 0.6F + 0.4F * Mth.sin(a * 5 + y * 17 + seed));
            FxVolume.sphere(pose.last(), vc, wave * 0.6F, 20, 44, DEEP, (int) (25 * left), (int) (120 * left), 1.4F,
                    (a, y) -> 0.6F + 0.4F * Mth.sin(a * 4 - y * 13 + seed));
        }
        pose.pushPose();
        pose.mulPose(new Quaternionf().rotationTo(new org.joml.Vector3f(0, 1, 0), PenroseReactorRenderer.DISK_NORMAL.toVector3f()));
        FxDraw.ring(pose.last(), vc, wave * 0.95F, wave * 1.10F, BLUE, 0, (int) (130 * left * left * left * power));
        FxDraw.ring(pose.last(), vc, wave * 1.10F, wave * 1.14F, WHITE, (int) (210 * left * left * left * power), 0);
        pose.popPose();
    }

    /** 3本の光の輪が、それぞれ別の軸で回りながら縮む（閉じる前）。 */
    static void collapsingRings(PoseStack pose, VertexConsumer vc, float c, float time, float reach) {
        float r = 0.25F + reach * (1 - c) * (1 - c);
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(time * (9 + i * 4) + i * 120));
            pose.mulPose(Axis.XP.rotationDegrees(35 + i * 50 + 60 * c));
            int rgb = i == 0 ? CYAN : i == 1 ? BLUE : DEEP;
            float phase = time * 0.3F + i;
            FxVolume.torus(pose.last(), vc, r, 0.045F + 0.02F * i, 48, 6, rgb, (int) (60 * c), (int) (230 * Math.min(1, c * 2)), 1.2F,
                    (a, y) -> 0.45F + 0.55F * Mth.sin(a * 2 + phase));
            pose.popPose();
        }
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || BURSTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();
        for (Burst burst : BURSTS) {
            float age = burst.age + partial;
            var group = GlowDepth.group(burst.at);
            pose.pushPose();
            pose.translate(burst.at.x - camera.x, burst.at.y - camera.y, burst.at.z - camera.z);
            drawArcs(pose, buffers, group, burst.arcs, burst.at, age, 0.2F, 1.4F, burst.scale);
            blast(pose, buffers, group, burst.at, age / burst.life, burst.radius, 1.25F, burst.seed);
            pose.popPose();
        }
        if (!GlowDepth.inWorld() || GravitationalLensing.shaderPackInUse()) buffers.endBatch(JetForgeRenderTypes.GLOW);
    }

    static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        float s = shake * FxSettings.shake();
        if (s <= 0.002F || Minecraft.getInstance().level == null) return;
        double t = event.getPartialTick() + Minecraft.getInstance().level.getGameTime();
        float k = s * 1.5F;
        event.setYaw(event.getYaw() + (float) (Math.sin(t * 2.1) * Math.sin(t * 0.8)) * k);
        event.setPitch(event.getPitch() + (float) (Math.sin(t * 2.6 + 1.0) * Math.cos(t * 1.1)) * k);
        event.setRoll(event.getRoll() + (float) Math.sin(t * 1.5 + 2.0) * k * 0.6F);
    }
}
