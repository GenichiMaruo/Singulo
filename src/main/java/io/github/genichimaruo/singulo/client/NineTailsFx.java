package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.ruin.NineTails;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 九尾の技の予告と斬撃の形（粒ではなく、光る面で描く）。技の様子（技・始めてからの tick・狙い・始まり・床の高さ）から、
 * サーバーと同じ位置と時刻で発光面を描く。
 * <ul>
 *   <li>尾の薙ぎ: 床の扇と、刃の通る高さの光の帯（高い薙ぎは上、低い薙ぎは足もと）→ 尾が振れる三日月の軌跡</li>
 *   <li>突進: 床の帯と、前へ流れる矢じり → 通った跡の光</li>
 *   <li>叩きつけ: 落ちる所の円がだんだん満ちる → 光る円と、床を広がる衝撃の壁（跳べば越えられる低い壁）</li>
 *   <li>尾の槍: 狙う線（最後に止まると点滅）→ 貫く光の筋</li>
 *   <li>床を薙ぐ光線: 床の扇 → 床すれすれの光線と、焼けた跡</li>
 *   <li>重力井戸と二つの鈴: 引き込みの輪、順に発動する三本の道、外から内へ響く輪、真上へ浮かせる柱</li>
 * </ul>
 */
final class NineTailsFx {
    private static final int[] RED = {255, 70, 60}, ORANGE = {255, 150, 40}, CYAN = {90, 200, 255}, WHITE = {220, 240, 255};
    private static final int[] VIOLET = {178, 117, 243}, GOLD = {255, 192, 99};

    private NineTailsFx() {}

    /** Packs without the coverage shader use source-over blending for the firing jets. */
    static void draw(NineTails e, float pt, PoseStack pose, MultiBufferSource buffers) {
        Vec3 here = e.getPosition(pt);
        Matrix4f mat = pose.last().pose();
        if (e.fieldTicks() > 0) field(new Fx(buffers.getBuffer(JetForgeRenderTypes.GLOW), mat, here), e, pt);
        RenderType moveMaterial = NineTailsBeams.firing(e, pt) ? NineTailsLight.RAY_PLASMA : JetForgeRenderTypes.GLOW;
        drawMove(new Fx(buffers.getBuffer(moveMaterial), mat, here), e, pt);
    }

    /** pose はボスの描く位置（体の向きを回す前）。 */
    static void draw(NineTails e, float pt, PoseStack pose, VertexConsumer vc) {
        Fx fx = new Fx(vc, pose.last().pose(), e.getPosition(pt));
        if (e.fieldTicks() > 0) field(fx, e, pt);
        drawMove(fx, e, pt);
    }

    private static void drawMove(Fx fx, NineTails e, float pt) {
        NineTails.Move m = e.move();
        boolean unmasking = e.unmaskTicks() > 0;
        if (m == null && !unmasking) {
            return;
        }
        Vec3 here = fx.origin();
        float t = e.moveTime(pt);
        float yaw = Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot);
        double floor = e.floorY();
        if (unmasking) {
            float k = 1 - (e.unmaskTicks() - pt) / NineTails.UNMASK_TICKS;
            fx.wallRing(here, 0.8 + k * 6, here.y, here.y + 1.6 * (1 - k), WHITE, 0.7F * (1 - k));
            return;
        }
        switch (m) {
            case GRAVITY_WELL -> well(fx, e.aim(), t);
            case BELL_GATE -> gate(fx, e, t);
            case BELL_PEAL -> peal(fx, e.origin(), t);
            case BELL_SUSPEND -> suspend(fx, e.aim(), t);
            case BELL_CASCADE -> cascade(fx, e.aim(), NineTails.cascadeBeat(e.moveTicks()), t);
            case BELL_BREAKER -> breaker(fx, e, t);
            case SWEEP_HIGH, SWEEP_LOW -> sweep(fx, e, t, yaw, floor, m == NineTails.Move.SWEEP_HIGH);
            case TAIL_DASH -> dash(fx, e, t, floor);
            case TAIL_WHIRL -> whirl(fx, e, t, yaw, floor);
            case TAIL_SLAM -> slam(fx, e, t);
            case THRUST -> lance(fx, e.origin(pt), e.aim(pt), t, NineTails.THRUST_WINDUP, NineTails.THRUST_LOCK);
            case TRIPLE_THRUST -> {
                float c = (t - 1) % NineTails.TRIPLE_CYCLE + 1;
                if (t < NineTails.TRIPLE_CYCLE * 3) {
                    lance(fx, e.origin(pt), e.aim(pt), c, NineTails.TRIPLE_WINDUP, 3);
                }
            }
            case BEAM -> beam(fx, e, t, floor);
            case TAIL_SHIELD -> shield(fx, e, t, yaw);
            case STAGGER -> {
                float k = Mth.clamp(t / 14, 0, 1);
                fx.wallRing(here, 0.8 + k * 5, here.y, here.y + 2.2, WHITE, 0.6F * (1 - k));
            }
            case RAYS -> NineTailsBeams.draw(fx, e, t, pt);
            case FOXFIRE -> {
                // 尾の先に火を灯す間: 足もとに淡い狐火の輪
                float k = Mth.clamp(t / 10, 0, 1);
                fx.groundRing(here, 1.2, 1.5 + k, floor + 0.03, CYAN, 0.35F * (1 - Mth.clamp((t - 30) / 20, 0, 1)));
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ 力場（円筒の壁）

    /**
     * 戦いの間の力場: 床から立ち上がる淡い水色の円筒。床と天井の縁は明るく、縦の筋が等間隔に並び、横の走査線が下から上へ流れる。
     * 張ったときは床から上へ伸び、触れた所は白く光る。
     */
    private static void field(Fx fx, NineTails e, float pt) {
        Vec3 c = e.fieldBase();
        double r = NineTails.FIELD_RADIUS;
        float age = e.tickCount + pt;
        float rise = NineTailsRig.ramp(e.fieldTicks() + pt, 0, NineTails.FIELD_RISE);
        double y0 = c.y, top = c.y + NineTails.FIELD_HEIGHT * rise;
        float flash = 1 - rise;                                         // 張った瞬間は明るい
        fx.wallRing(c, r, y0, top, CYAN, 0.045F + 0.12F * flash);
        fx.wallRing(c, r, y0, y0 + 0.35, CYAN, 0.55F);                 // 床の縁
        fx.wallRing(c, r, y0, y0 + 0.08, WHITE, 0.8F);
        fx.wallRing(c, r, top - 0.25, top, CYAN, 0.45F + 0.4F * flash); // 上の縁（立ち上がる間は、伸びていく先）
        for (int i = 0; i < 48; i++) {
            float yaw = i * 7.5F + age * 0.15F;
            fx.wallArcRange(c, yaw, 0, 0.35, r, y0, top, CYAN, i % 4 == 0 ? 0.28F : 0.12F);
        }
        for (int k = 0; k < 3 && rise >= 1; k++) {
            double h = (age * 0.09 + k * NineTails.FIELD_HEIGHT / 3) % NineTails.FIELD_HEIGHT;
            fx.wallRing(c, r, y0 + h, y0 + h + 0.12, CYAN, 0.3F * (float) Math.sin(Math.PI * h / NineTails.FIELD_HEIGHT));
        }
        int hit = e.fieldHit();
        if (hit > 0) {
            float k = (hit - pt) / 10F;
            float yaw = e.fieldHitYaw();
            fx.wallArcRange(c, yaw, 14, -14, r - 0.02, y0, y0 + 3.2, WHITE, 0.55F * k);
            fx.wallArcRange(c, yaw, 7, -7, r - 0.03, y0, y0 + 2.4, CYAN, 0.6F * k);
        }
    }

    // ------------------------------------------------------------------ 技ごとの形

    private static void well(Fx fx, Vec3 mark, float t) {
        double y = mark.y + 0.045;
        double radius = NineTails.WELL_RADIUS;
        if (t <= NineTails.WELL_HIT) {
            float armed = Mth.clamp(t / NineTails.GRAVITY_PULL_START, 0, 1);
            fx.groundRing(mark, radius - 0.11, radius, y, VIOLET, 0.38F + 0.45F * armed);
            fx.groundRing(mark, NineTails.WELL_CORE - 0.10, NineTails.WELL_CORE, y, GOLD, 0.84F);
            double span = radius - NineTails.WELL_CORE;
            double rr = radius - span * ((t % 11) / 11);
            for (int arm = 0; arm < 4; arm++) {
                fx.crescent(mark, arm * 90 + t * 2, 0, 58, rr - 0.12, rr, y + 0.01, CYAN, 0.65F * armed);
            }
        } else {
            float k = Mth.clamp((t - NineTails.WELL_HIT) / 10, 0, 1);
            fx.groundRing(mark, 0, NineTails.WELL_CORE, y, WHITE, 0.8F * (1 - k));
            fx.wallRing(mark, NineTails.WELL_CORE * (1 - 0.8F * k), y, y + NineTails.GRAVITY_HEIGHT * k, VIOLET, 0.65F * (1 - k));
        }
    }

    private static void gate(Fx fx, NineTails e, float t) {
        for (int side = -1; side <= 1; side++) {
            double offset = side * NineTails.GATE_OFFSET;
            int hit = side == 0 ? NineTails.GATE_FIRST : NineTails.GATE_SECOND;
            float since = t - hit;
            if (since > 7) continue;
            Vec3 from = e.gateStart(offset).add(0, 0.045, 0);
            Vec3 forward = e.gateForward();
            Vec3 to = from.add(forward.scale(e.gateReach(offset)));
            Vec3 edge = new Vec3(-forward.z, 0, forward.x).scale(NineTails.GATE_HALF_WIDTH);
            int[] colour = side == 0 ? GOLD : VIOLET;
            float alpha = since < 0 ? 0.15F + 0.38F * Mth.clamp((t - hit + 20) / 20, 0, 1) : (1 - since / 7) * 0.9F;
            fx.groundStrip(from, to, NineTails.GATE_HALF_WIDTH * 2, since < 0 ? colour : WHITE, alpha * 0.55F);
            for (int sign : new int[]{-1, 1}) {
                Vec3 off = edge.scale(sign);
                Vec3 a = from.add(off), b = to.add(off);
                fx.groundStrip(a, b, 0.10, colour, Math.min(alpha + 0.25F, 1));
                if (since >= 0) fx.quad(a, b, b.add(0, 0.70, 0), a.add(0, 0.70, 0), colour, alpha * 0.65F);
            }
        }
    }

    private static void peal(Fx fx, Vec3 mark, float t) {
        double y = mark.y + 0.045;
        double inner = NineTails.PEAL_INNER, outer = NineTails.PEAL_OUTER;
        if (t < NineTails.PEAL_FIRST + 5) {
            float d = t - NineTails.PEAL_FIRST;
            float alpha = d < 0 ? 0.22F + 0.25F * t / NineTails.PEAL_FIRST : 0.85F * (1 - d / 5);
            fx.groundRing(mark, inner, outer, y, d < 0 ? GOLD : WHITE, alpha);
            fx.groundRing(mark, outer - 0.12, outer, y + 0.01, GOLD, Math.min(1, alpha + 0.3F));
        }
        if (t >= NineTails.PEAL_FIRST && t < NineTails.PEAL_SECOND + 7) {
            float d = t - NineTails.PEAL_SECOND;
            float alpha = d < 0 ? 0.18F + 0.32F * (t - NineTails.PEAL_FIRST) / (NineTails.PEAL_SECOND - NineTails.PEAL_FIRST)
                    : 0.88F * (1 - d / 7);
            fx.groundRing(mark, 0, inner, y, d < 0 ? VIOLET : WHITE, alpha);
        }
        if (t < NineTails.PEAL_SECOND + 5) fx.groundRing(mark, inner - 0.06, inner + 0.06, y + 0.01, VIOLET, 0.8F);
    }

    private static void suspend(Fx fx, Vec3 mark, float t) {
        double y = mark.y + 0.045, r = NineTails.SUSPEND_RADIUS;
        float since = t - NineTails.SUSPEND_HIT;
        if (since > 10) return;
        float fade = since < 0 ? 1 : 1 - since / 10;
        fx.groundRing(mark, r - 0.14, r, y, VIOLET, 0.88F * fade);
        fx.groundRing(mark, 0, r, y, since < 0 ? CYAN : WHITE, (since < 0 ? 0.16F : 0.52F) * fade);
        double height = since < 0 ? 0.2 + 0.7 * (t % 9) / 9 : 0.8 + since * 0.16;
        for (int i = 0; i < 6; i++) {
            Vec3 point = Fx.at(mark, i * 60, r - 0.06, y);
            fx.ribbon(point, point.add(0, height, 0), 0.09, false, WHITE, fade * 0.80F);
        }
    }

    private static void cascade(Fx fx, Vec3 mark, int beat, float t) {
        int impact = NineTails.CASCADE_FIRST + beat * NineTails.CASCADE_GAP;
        float since = t - impact;
        if (since > 7) return;
        double y = mark.y + 0.05;
        double radius = beat == 2 ? NineTails.CASCADE_FINISH_RADIUS : NineTails.CASCADE_RADIUS;
        int[] color = beat == 0 ? GOLD : beat == 1 ? CYAN : VIOLET;
        if (since < 0) {
            float charge = Mth.clamp(1 + since / (beat == 0 ? NineTails.CASCADE_FIRST : NineTails.CASCADE_LOCK), 0, 1);
            fx.groundRing(mark, 0, radius, y, color, 0.12F + 0.12F * charge);
            fx.groundRing(mark, radius - 0.12, radius, y + 0.012, color, 0.88F);
            for (int j = 0; j <= beat; j++) {
                double r = radius * (1 - 0.72 * charge);
                fx.crescent(mark, j * 360F / (beat + 1) + 90 * charge, -28, 28, r - 0.11, r, y + 0.025, WHITE, 0.82F);
            }
        } else {
            float fade = 1 - since / 7;
            fx.groundRing(mark, 0, radius, y, WHITE, 0.70F * fade);
            fx.wallRing(mark, radius, y, y + 0.3 + 0.6 * (1 - fade), color, 0.85F * fade);
        }
    }

    private static void breaker(Fx fx, NineTails e, float t) {
        Vec3 base = e.origin();
        Vec3 dir = e.gateForward();
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        double y = base.y + 0.05, width = NineTails.BREAKER_HALF_WIDTH;
        float half = NineTails.BREAKER_HALF_ARC;
        if (t < NineTails.BREAKER_HIT) {
            float ready = t / NineTails.BREAKER_HIT;
            double inner = NineTails.BREAKER_START - width, outer = NineTails.BREAKER_END + width;
            fx.groundFan(base, yaw, half, inner, outer, y, GOLD, 0.08F + 0.12F * ready);
            fx.groundFan(base, yaw, half, inner, inner + 0.11, y + 0.008, GOLD, 0.83F);
            fx.groundFan(base, yaw, half, outer - 0.13, outer, y + 0.008, GOLD, 0.83F);
            for (int sign = -1; sign <= 1; sign += 2) {
                fx.groundStrip(Fx.at(base, yaw + sign * half, inner, y), Fx.at(base, yaw + sign * half, outer, y),
                        0.14, CYAN, 0.80F);
            }
            return;
        }
        float fade = 1 - Mth.clamp((t - NineTails.BREAKER_HIT - NineTails.BREAKER_TRAVEL) / 5, 0, 1);
        if (fade <= 0) return;
        double r = NineTails.breakerRadius(t);
        fx.groundFan(base, yaw, half, r - width, r + width, y, GOLD, 0.78F * fade);
        fx.wallArc(base, yaw, half, r + width, y, base.y + NineTails.GRAVITY_HEIGHT, CYAN, 0.31F * fade);
        fx.groundFan(base, yaw, half, r - 0.10, r + 0.10, base.y + NineTails.GRAVITY_HEIGHT, WHITE, 0.74F * fade);
    }

    private static void sweep(Fx fx, NineTails e, float t, float yaw, double floor, boolean high) {
        Vec3 c = new Vec3(e.getX(), floor, e.getZ());
        double r = NineTails.SWEEP_RADIUS;
        if (t < NineTails.SWEEP_HIT) {
            float k = t / NineTails.SWEEP_HIT;
            float pulse = 0.5F + 0.5F * Mth.sin(t * 0.9F);
            fx.groundFan(c, yaw, 85, 0.8, r, floor + 0.03, RED, 0.12F + 0.18F * k);
            fx.groundFan(c, yaw, 85, r - 0.25, r, floor + 0.04, RED, 0.35F + 0.3F * pulse * k);
            // 刃の通る高さの光の帯（扇の縁に立つ低い壁）
            double y0 = high ? floor + NineTails.HIGH_SWEEP : floor;
            double y1 = high ? floor + NineTails.HIGH_SWEEP + 0.6 : floor + NineTails.LOW_SWEEP;
            fx.wallArc(c, yaw, 85, r, y0, y1, RED, 0.18F + 0.35F * k);
            fx.wallArc(c, yaw, 85, r * 0.6, y0, y1, RED, 0.1F + 0.2F * k);
            return;
        }
        float since = t - NineTails.SWEEP_HIT;
        if (since > 8) {
            return;
        }
        // 尾が振れる三日月: 右から左へ 3 tick で走り、消えていく
        float sweepK = Mth.clamp(since / 3, 0, 1);
        float fade = 1 - Mth.clamp((since - 3) / 5, 0, 1);
        double h = high ? floor + NineTails.HIGH_SWEEP + 0.25 : floor + 0.3;
        for (int i = 0; i < 3; i++) {
            double rr = r - i * 0.9;
            fx.crescent(c, yaw, 85, 85 - 170 * sweepK, rr - 0.7, rr, h + i * 0.05, WHITE, 0.8F * fade);
            fx.crescent(c, yaw, 85, 85 - 170 * sweepK, rr - 1.4, rr - 0.7, h + i * 0.05, RED, 0.5F * fade);
        }
        fx.wallArcRange(c, yaw, 85, 85 - 170 * sweepK, r, h - 0.15, h + 0.15, WHITE, 0.7F * fade);
    }

    /**
     * 尾の旋回: 構えの間は足もとの円が満ち、縁に低い壁が立ち上がる（円の外へ出ればかわせる）→ 全方位を走る三日月が2回まわり、
     * 白い輪が外へ広がって消える。
     */
    private static void whirl(Fx fx, NineTails e, float t, float yaw, double floor) {
        Vec3 c = new Vec3(e.getX(), floor, e.getZ());
        double r = NineTails.WHIRL_RADIUS;
        double y = floor + 0.03;
        if (t < NineTails.WHIRL_WINDUP) {
            float k = t / NineTails.WHIRL_WINDUP;
            fx.groundRing(c, 0, r * k, y, RED, 0.16F + 0.2F * k);
            fx.groundRing(c, r - 0.22, r, y + 0.01, RED, 0.5F + 0.35F * (Mth.sin(t * 1.4F) * 0.5F + 0.5F));
            fx.wallRing(c, r, floor, floor + 1.4 * k, RED, 0.18F + 0.3F * k);
            return;
        }
        for (int spin = 0; spin < 2; spin++) {
            float start = spin == 0 ? NineTails.WHIRL_WINDUP : NineTails.WHIRL_SECOND;
            float since = t - start;
            if (since < 0 || since > NineTails.WHIRL_SPIN + 6) {
                continue;
            }
            float k = Mth.clamp(since / NineTails.WHIRL_SPIN, 0, 1);
            float fade = 1 - Mth.clamp((since - NineTails.WHIRL_SPIN) / 6, 0, 1);
            float head = 360 * k * (spin == 0 ? 1 : -1);                    // 2回目は逆向き
            float tail = head - 140 * (spin == 0 ? 1 : -1);
            double h = floor + 0.6 + spin * 0.5;
            for (int i = 0; i < 3; i++) {
                double rr = r - i * 0.8;
                fx.crescent(c, yaw, tail, head, rr - 0.6, rr, h + i * 0.06, WHITE, 0.85F * fade);
                fx.crescent(c, yaw, tail, head, rr - 1.3, rr - 0.6, h + i * 0.06, RED, 0.5F * fade);
            }
            if (k >= 1) {
                fx.wallRing(c, r + (since - NineTails.WHIRL_SPIN) * 0.25, floor, floor + 0.6, WHITE, 0.6F * fade);
            }
        }
        if (t < NineTails.WHIRL_SECOND) {
            fx.groundRing(c, r - 0.22, r, y + 0.01, RED, 0.35F);           // 2回目の前も、届く円を残す
        }
    }

    /**
     * 盾の尾: 組んだ尾の内側に張る淡い水色の膜（正面の弧）。縁が明るく、縦の筋がゆっくり流れる。
     * はね返した瞬間は白く光る。
     */
    private static void shield(Fx fx, NineTails e, float t, float yaw) {
        float hold = NineTailsRig.phrase(t, NineTails.SHIELD_UP - 3, NineTails.SHIELD_UP, NineTails.SHIELD_DOWN, NineTails.SHIELD_DOWN + 5);
        if (hold <= 0) {
            return;
        }
        Vec3 c = fx.origin();
        double r = NineTails.SHIELD_RADIUS, half = NineTails.SHIELD_ARC / 2;
        double y0 = c.y - 0.1, y1 = c.y + 2.9;
        float flash = e.shieldHit() > 0 ? e.shieldHit() / (float) NineTails.SHIELD_FLASH : 0;
        float pulse = 0.85F + 0.15F * Mth.sin(t * 0.5F);
        fx.wallArc(c, yaw, half, r, y0, y1, CYAN, (0.08F + 0.05F * pulse) * hold + 0.3F * flash);
        fx.wallArc(c, yaw, half, r + 0.02, y0, y0 + 0.12, CYAN, 0.55F * hold);
        fx.wallArc(c, yaw, half, r + 0.02, y1 - 0.12, y1, CYAN, 0.55F * hold);
        for (int k = -4; k <= 4; k++) {
            double a = k * half / 4.5 + 6 * Mth.sin(t * 0.08F + k);
            fx.wallArcRange(c, yaw, a - 1.5, a + 1.5, r + 0.01, y0, y1, CYAN, 0.18F * hold);
        }
        if (flash > 0) {
            fx.wallArc(c, yaw, half, r - 0.03, y0, y1, WHITE, 0.45F * flash);
        }
    }

    private static void dash(Fx fx, NineTails e, float t, double floor) {
        int windup = NineTails.DASH_WINDUP, travel = NineTails.DASH_TRAVEL;
        double width = NineTails.DASH_RADIUS * 2;
        Vec3 from = e.origin(), to = e.aim();
        Vec3 a = new Vec3(from.x, floor + 0.03, from.z), b = new Vec3(to.x, floor + 0.03, to.z);
        if (t < windup) {
            float k = t / windup;
            float alpha = 0.12F + 0.2F * k;
            fx.groundStrip(a, b, width, RED, alpha);
            float yaw = (float) Math.toDegrees(Math.atan2(a.x - b.x, b.z - a.z));
            fx.groundFan(b, yaw, 90, 0, NineTails.DASH_RADIUS, b.y, RED, alpha);
            // 前へ流れる矢じり
            double len = a.distanceTo(b);
            for (double s = (t * 0.25) % 1.5; s < len; s += 1.5) {
                fx.chevron(a, b, s / len, width * 0.5, RED, 0.25F + 0.35F * k);
            }
            return;
        }
        float since = t - windup;
        float fade = 1 - Mth.clamp((since - travel) / 8, 0, 1);
        double k = Mth.clamp(since / travel, 0, 1);
        Vec3 now = a.lerp(b, k);
        fx.groundStrip(a, now, width * 0.6, WHITE, 0.45F * fade);
        fx.ribbon(a.add(0, 1.0, 0), now.add(0, 1.0, 0), 1.6, true, RED, 0.35F * fade);
    }

    private static void slam(Fx fx, NineTails e, float t) {
        Vec3 at = e.slamPoint();
        double y = at.y + 0.03;
        double r = NineTails.SLAM_RADIUS;
        if (t < NineTails.SLAM_HIT) {
            float k = t / NineTails.SLAM_HIT;
            fx.groundRing(at, r - 0.2, r, y + 0.01, RED, 0.5F + 0.3F * Mth.sin(t * 1.2F));
            fx.groundRing(at, 0, r * k, y, RED, 0.18F + 0.2F * k);
            return;
        }
        float since = t - NineTails.SLAM_HIT;
        if (since < 4) {
            fx.groundRing(at, 0, r, y, WHITE, 0.8F * (1 - since / 4));
        }
        if (since <= NineTails.SLAM_WAVE) {
            double wr = NineTails.shockwaveRadius(t);
            float fade = 1 - since / NineTails.SLAM_WAVE;
            fx.wallRing(at, wr, at.y, at.y + 0.5, WHITE, 0.75F * fade);
            fx.groundRing(at, wr - 0.7, wr + 0.1, y, RED, 0.45F * fade);
        }
    }

    private static void lance(Fx fx, Vec3 from, Vec3 to, float t, int windup, int lock) {
        if (t < windup) {
            boolean locked = t > windup - lock;
            float blink = locked ? (Mth.sin(t * 2.4F) > 0 ? 0.75F : 0.3F) : 0.25F + 0.15F * Mth.sin(t * 0.8F);
            fx.ribbon(from, to, locked ? 0.5 : 0.35, false, ORANGE, blink);
            return;
        }
        float since = t - windup;
        if (since < 7) {
            float fade = 1 - since / 7;
            fx.ribbon(from, to, 0.6, false, WHITE, 0.9F * fade);
            fx.ribbon(from, to, 1.1, false, ORANGE, 0.45F * fade);
        }
    }

    private static void beam(Fx fx, NineTails e, float t, double floor) {
        Vec3 base = new Vec3(e.origin().x, floor, e.origin().z);
        if (t < NineTails.BEAM_WINDUP) {
            float k = t / NineTails.BEAM_WINDUP;
            float start = e.beamAngle(NineTails.BEAM_WINDUP);
            fx.groundFanReach(e, base, start, start + NineTails.BEAM_ARC, floor + 0.03, CYAN, 0.1F + 0.2F * k);
            Vec3 first = NineTails.beamEnd(e.level(), base, NineTails.direction(start), e);
            fx.groundStrip(base.add(0, 0.04, 0), new Vec3(first.x, floor + 0.04, first.z), 0.5, CYAN, 0.3F + 0.4F * k * (0.5F + 0.5F * Mth.sin(t)));
            return;
        }
        if (t >= NineTails.BEAM_WINDUP + NineTails.BEAM_SWEEP + 6) {
            return;
        }
        float start = e.beamAngle(NineTails.BEAM_WINDUP);
        float now = e.beamAngle(Math.min(t, NineTails.BEAM_WINDUP + NineTails.BEAM_SWEEP));
        float fade = t > NineTails.BEAM_WINDUP + NineTails.BEAM_SWEEP ? 1 - (t - NineTails.BEAM_WINDUP - NineTails.BEAM_SWEEP) / 6 : 1;
        fx.groundFanReach(e, base, start, now, floor + 0.03, ORANGE, 0.2F * fade);       // 焼けた跡
        Vec3 end = NineTails.beamEnd(e.level(), base, NineTails.direction(now), e);
        Vec3 from = base.add(0, 0.5, 0), to = new Vec3(end.x, floor + 0.5, end.z);
        fx.ribbon(from, to, 0.35, false, WHITE, 0.95F * fade);
        fx.ribbon(from, to, 0.9, false, CYAN, 0.55F * fade);
        fx.ribbon(from, to, 1.6, false, CYAN, 0.2F * fade);
    }

    // ------------------------------------------------------------------ 光る面

    /** 世界座標の点をボスの描画原点に合わせる。 */
    record Fx(VertexConsumer vc, Matrix4f mat, Vec3 origin) {
        void v(Vec3 p, int[] c, float a) {
            vc.addVertex(mat, (float) (p.x - origin.x), (float) (p.y - origin.y), (float) (p.z - origin.z))
                    .setColor(c[0], c[1], c[2], Mth.clamp((int) (a * 255), 0, 255));
        }

        /** 3枚を直交させた光の点（どの向きから見ても光って見える）。 */
        void star(Vec3 c, double r, int[] col, float alpha) {
            quad(c.add(-r, 0, 0), c.add(0, r, 0), c.add(r, 0, 0), c.add(0, -r, 0), col, alpha);
            quad(c.add(0, 0, -r), c.add(0, r, 0), c.add(0, 0, r), c.add(0, -r, 0), col, alpha);
            quad(c.add(-r, 0, 0), c.add(0, 0, r), c.add(r, 0, 0), c.add(0, 0, -r), col, alpha);
        }

        /** 四角（両面）。 */
        void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int[] col, float alpha) {
            if (alpha <= 0.01F) {
                return;
            }
            v(a, col, alpha);
            v(b, col, alpha);
            v(c, col, alpha);
            v(d, col, alpha);
        }

        private static Vec3 at(Vec3 c, double yawDeg, double r, double y) {
            Vec3 d = NineTails.direction((float) yawDeg);
            return new Vec3(c.x + d.x * r, y, c.z + d.z * r);
        }

        /** 床の扇（向きの左右 half 度、半径 r0〜r1）。 */
        void groundFan(Vec3 c, float yaw, double half, double r0, double r1, double y, int[] col, float alpha) {
            crescent(c, yaw, half, -half, r0, r1, y, col, alpha);
        }

        /** 床の扇の一部（向きから from° 〜 to° の帯。三日月の軌跡にも使う）。 */
        void crescent(Vec3 c, float yaw, double from, double to, double r0, double r1, double y, int[] col, float alpha) {
            int n = Math.max(2, (int) (Math.abs(to - from) / 8));
            for (int i = 0; i < n; i++) {
                double a = yaw + from + (to - from) * i / n, b = yaw + from + (to - from) * (i + 1) / n;
                // 帯の端ほど淡く（三日月の先がとがって見える）
                float edge = (float) Math.sin(Math.PI * (i + 0.5) / n);
                quad(at(c, a, r0, y), at(c, a, r1, y), at(c, b, r1, y), at(c, b, r0, y), col, alpha * (0.4F + 0.6F * edge));
            }
        }

        /** 床の輪（r0 = 0 なら円）。 */
        void groundRing(Vec3 c, double r0, double r1, double y, int[] col, float alpha) {
            int n = 32;
            for (int i = 0; i < n; i++) {
                double a = 360.0 * i / n, b = 360.0 * (i + 1) / n;
                quad(at(c, a, r0, y), at(c, a, r1, y), at(c, b, r1, y), at(c, b, r0, y), col, alpha);
            }
        }

        /** 立った輪の壁（衝撃の輪・光の輪）。 */
        void wallRing(Vec3 c, double r, double y0, double y1, int[] col, float alpha) {
            int n = 40;
            for (int i = 0; i < n; i++) {
                double a = 360.0 * i / n, b = 360.0 * (i + 1) / n;
                quad(at(c, a, r, y0), at(c, b, r, y0), at(c, b, r, y1), at(c, a, r, y1), col, alpha);
            }
        }

        /** 扇の縁に立つ帯（向きの左右 half 度）。 */
        void wallArc(Vec3 c, float yaw, double half, double r, double y0, double y1, int[] col, float alpha) {
            wallArcRange(c, yaw, half, -half, r, y0, y1, col, alpha);
        }

        void wallArcRange(Vec3 c, float yaw, double from, double to, double r, double y0, double y1, int[] col, float alpha) {
            int n = Math.max(2, (int) (Math.abs(to - from) / 8));
            for (int i = 0; i < n; i++) {
                double a = yaw + from + (to - from) * i / n, b = yaw + from + (to - from) * (i + 1) / n;
                quad(at(c, a, r, y0), at(c, b, r, y0), at(c, b, r, y1), at(c, a, r, y1), col, alpha);
            }
        }

        /** 床の帯（a から b、幅 width）。 */
        void groundStrip(Vec3 a, Vec3 b, double width, int[] col, float alpha) {
            Vec3 d = b.subtract(a).multiply(1, 0, 1);
            if (d.lengthSqr() < 1e-6) {
                return;
            }
            Vec3 s = new Vec3(-d.z, 0, d.x).normalize().scale(width / 2);
            quad(a.add(s), b.add(s), b.subtract(s), a.subtract(s), col, alpha);
        }

        /** 帯の上の矢じり（k は帯の上の位置 0〜1）。 */
        void chevron(Vec3 a, Vec3 b, double k, double width, int[] col, float alpha) {
            Vec3 d = b.subtract(a).multiply(1, 0, 1);
            double len = d.length();
            if (len < 1e-3) {
                return;
            }
            Vec3 u = d.scale(1 / len), s = new Vec3(-u.z, 0, u.x);
            Vec3 tip = a.add(u.scale(len * k)).add(0, 0.01, 0);
            Vec3 back = tip.subtract(u.scale(0.6));
            double w = width / 2;
            quad(back.add(s.scale(w)), tip, tip.subtract(u.scale(0.25)), back.add(s.scale(w)).add(u.scale(0.25)), col, alpha);
            quad(back.subtract(s.scale(w)), tip, tip.subtract(u.scale(0.25)), back.subtract(s.scale(w)).add(u.scale(0.25)), col, alpha);
        }

        /** 宙の光の帯（十字に組んだ2枚。tall なら縦の1枚だけ高く）。 */
        void ribbon(Vec3 a, Vec3 b, double width, boolean tall, int[] col, float alpha) {
            Vec3 d = b.subtract(a);
            if (d.lengthSqr() < 1e-6) {
                return;
            }
            Vec3 u = d.normalize();
            Vec3 side = u.cross(new Vec3(0, 1, 0));
            side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
            Vec3 up = side.cross(u).normalize();
            Vec3 s = side.scale(width / 2), w = up.scale(tall ? width : width / 2);
            quad(a.add(s), b.add(s), b.subtract(s), a.subtract(s), col, alpha);
            quad(a.add(w), b.add(w), b.subtract(w), a.subtract(w), col, alpha);
        }

        /** 床の扇（光線の予告・焼けた跡）。向きごとに壁までの長さで止める。 */
        void groundFanReach(NineTails e, Vec3 base, float from, float to, double y, int[] col, float alpha) {
            int n = Math.max(2, (int) (Math.abs(to - from) / 6));
            Vec3 prev = null;
            for (int i = 0; i <= n; i++) {
                float a = from + (to - from) * i / n;
                Vec3 end = NineTails.beamEnd(e.level(), base, NineTails.direction(a), e);
                Vec3 p = new Vec3(end.x, y, end.z);
                if (prev != null) {
                    quad(new Vec3(base.x, y, base.z), prev, p, new Vec3(base.x, y, base.z), col, alpha);
                }
                prev = p;
            }
        }
    }
}
