package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.ShiftAndroid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * 換装型「ルナール」の尾・道具・狐の耳と、技の光の描画。
 *
 * <ul>
 * <li>尾: 腰から巻き上がる薄緑の狐尾。白い毛束の先に小さな狐火が灯り、展開時は毛並みが締まる。</li>
 * <li>道具: 技を使う間だけ、尾の先に開く。刃（細い反りのない刃と光る刃先）・槍（長い穂先）・砲（短い砲身と光る砲口）。
 *     道具を変える間は、前の道具が縮んで新しい道具が伸びる。</li>
 * <li>形: 刃は腰の高さで右から前を回って左へ薙ぐ。槍は右肩越しに前へ伸びる。砲は腰の右側から前を向く。
 *     待機中の手入れでは、尾を体の前へ回して先を両手で持つ。</li>
 * <li>狐の耳: 頭の上の、白い外側に薄緑の内側のセンサー。先が光る。</li>
 * <li>技の光（世界の座標）: 刃の三日月の軌跡、槍の貫く光の筋、砲の光弾の筋。</li>
 * </ul>
 *
 * 画素の単位（1/16 ブロック）で組み、体の部品の変形に合わせて描く。尾の付け根の座標は +Y が下、+Z が後ろ、-X が体の右。
 */
final class ShiftGear {
    private static final int CERAMIC = 0xEEF1F5, CERAMIC_SH = 0xC9D0DA, SEAM = 0x9ED8AE, STEEL = 0xD6DCE4, DARK = 0x3A4050;
    private static final int SIDES = 10;
    // Radii in model pixels, sampled from the socket to the white tuft.
    private static final float[] COAT_RADIUS = {1.35F, 2.5F, 3.9F, 5.3F, 6.35F, 6.7F, 6.1F, 4.15F, 1.35F};
    private static final int FUR_SHADE = 0xAACCB8, FUR_MINT = 0xC9E6D2, FUR_CREAM = 0xFFF8E9;
    /** 刃で薙ぐ半径（画素）。 */
    private static final float SWEEP_R = 13;

    private ShiftGear() {}

    /** 尾の曲線（付け根・2つの制御点・先）と、先の道具の向き・見せ具合・伸び。 */
    record Shape(Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3, Vector3f toolDir, float tool, float extend) {}

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** 刃を薙ぐ角度（度。0 が前、+ が体の右、- が左）。hit の前後で右から左へ。 */
    static float sweepAngle(float t, int hit) {
        return Mth.lerp(ease((t - (hit - 2)) / 4), 110, -105);
    }

    private static Vector3f dir(float deg) {
        float a = deg * Mth.DEG_TO_RAD;
        return new Vector3f(-Mth.sin(a), 0, -Mth.cos(a));
    }

    private static Shape idle(double age, float stride, float walk) {
        float sway = (float) Math.sin(age * .07);
        // While walking the root follows the hips. The heavier tip lags a step behind.
        return new Shape(new Vector3f(), new Vector3f(.45F * Mth.sin(stride) * walk, 3, 6),
                new Vector3f(-2 + .7F * sway + 1.4F * Mth.sin(stride - .45F) * walk, -3, 12 + walk),
                new Vector3f(-3 + 1.6F * sway + 2.6F * Mth.sin(stride - .95F) * walk,
                        -10 + .6F * (float) Math.cos(age * .07) + 1.4F * walk * Mth.cos(stride * 2 - .5F),
                        10 + (float) Math.sin(age * .05) + 2 * walk), new Vector3f(0, -1, .2F).normalize(), 0, 0);
    }

    private static Shape blade(float deg, float tool) {
        Vector3f d = dir(deg);
        Vector3f p3 = new Vector3f(d).mul(SWEEP_R).add(0, -1, 0);
        // Lead the bend around the right hip, then carry it forward as the tip crosses the chest.
        // A straight rear handle here folds the middle plates back on themselves halfway through the cut.
        float sweep = ease((110 - deg) / 215);
        float hip = -5 - 7 * sweep;
        Vector3f p1 = new Vector3f(hip, 3, 7);
        Vector3f p2 = new Vector3f(p3).mul(.55F).add(hip, -13, 3 - 25 * sweep);
        return new Shape(new Vector3f(), p1, p2, p3, d, tool, 0);
    }

    private static Shape lance(float extend, float pitch) {
        Vector3f aim = new Vector3f(0, Mth.sin(pitch), -Mth.cos(pitch));
        return new Shape(new Vector3f(), new Vector3f(0, -2, 6), new Vector3f(-6, -20, 7),
                new Vector3f(-7, -23, -1).fma(9 * extend, aim), aim, 1, extend);
    }

    private static Shape cannon(float kick, float pitch) {
        Vector3f aim = new Vector3f(0, Mth.sin(pitch), -Mth.cos(pitch));
        return new Shape(new Vector3f(), new Vector3f(-2, 2, 6), new Vector3f(-10, -2 + kick, 5),
                new Vector3f(-8.5F, -5, -4).fma(-1.4F * kick, aim), aim, 1, 0);
    }

    private static Shape play(AndroidModel model, Shape rest, float t) {
        float hold = ShiftMotion.cradle(t);
        if (hold == 0) return rest;
        // The right palm supports the base of the tuft, even during a pose blend. The left palm brushes towards its tip.
        PoseStack hand = new PoseStack(), socket = new PoseStack();
        model.toRightForearm(hand);
        model.toShiftTail(socket);
        Vector3f palm = hand.last().pose().transformPosition(0, 4.2F / 16, 0, new Vector3f());
        new org.joml.Matrix4f(socket.last().pose()).invert().transformPosition(palm).mul(16);
        palm.add(.35F, .55F, 0);
        Shape held = new Shape(new Vector3f(), new Vector3f(-4, 2, 6),
                new Vector3f(palm).add(-5, 1, 2), palm, new Vector3f(1, -.2F, -.4F).normalize(), 0, 0);
        Shape shape = mix(rest, held, hold);
        // Bring the tuft around the hip on the way to the hand.
        shape.p3.x -= 6 * 4 * hold * (1 - hold);
        shape.p2.x -= 3 * 4 * hold * (1 - hold);
        return shape;
    }

    private static Shape mix(Shape a, Shape b, float k) {
        return new Shape(new Vector3f(a.p0).lerp(b.p0, k), new Vector3f(a.p1).lerp(b.p1, k), new Vector3f(a.p2).lerp(b.p2, k),
                new Vector3f(a.p3).lerp(b.p3, k), new Vector3f(a.toolDir).lerp(b.toolDir, k).normalize(),
                Mth.lerp(k, a.tool, b.tool), Mth.lerp(k, a.extend, b.extend));
    }

    private static Shape ready(int form, float pitch) {
        return switch (form) {
            case ShiftAndroid.FORM_LANCE -> lance(0, pitch);
            case ShiftAndroid.FORM_CANNON -> cannon(0, pitch);
            default -> blade(110, 1);
        };
    }

    private static final class TailBlend {
        Shape last, from;
        int state = Integer.MIN_VALUE;
        double lastAge = Double.NEGATIVE_INFINITY;
        boolean deployed;
    }
    private static final java.util.Map<ShiftAndroid, TailBlend> worldTails = new java.util.WeakHashMap<>();
    private static final java.util.Map<ShiftAndroid, TailBlend> menuTails = new java.util.WeakHashMap<>();

    static Shape shape(AndroidModel model, ShiftAndroid a, float t, double age) {
        int state = a.state();
        float pt = Mth.clamp((float) (age - a.tickCount), 0, 1);
        float walk = Mth.clamp(a.walkAnimation.speed(pt), 0, 1);
        Shape rest = greetingTail(a, idle(age, a.walkAnimation.position(pt) * .6662F, walk), pt);
        float pitch = Mth.clamp(a.getViewXRot(pt) * Mth.DEG_TO_RAD, -.90F, .90F);
        TailBlend history = (AndroidRenderer.inGui ? menuTails : worldTails).computeIfAbsent(a, ignored -> new TailBlend());
        boolean stale = age < history.lastAge || age - history.lastAge > 4;
        if (stale) history.from = null;
        if (state != history.state) {
            history.from = stale ? null : history.last;
            history.deployed = history.state == ShiftAndroid.STATE_SHIFT && !stale;
            history.state = state;
        }
        // A weapon that has just finished deploying is already in the opening stance.
        float deploy = history.deployed ? 1 : ShiftMotion.rise(t, 0, 3);
        Shape next = switch (state) {
            case ShiftAndroid.STATE_SHIFT -> {
                float change = ShiftMotion.changeTime(a, t);
                Shape curl = new Shape(new Vector3f(), new Vector3f(0, 1, 5), new Vector3f(-4, -6, 9),
                        new Vector3f(-6, -12, 5), new Vector3f(0, -1, -.3F).normalize(), 1, 0);
                yield mix(mix(rest, curl, ShiftMotion.rise(change, 0, 3)), ready(a.nextForm(), pitch),
                        ShiftMotion.rise(change, ShiftAndroid.SHIFT_SWAP, ShiftAndroid.SHIFT));
            }
            case ShiftAndroid.STATE_SLASH -> mix(rest, blade(sweepAngle(t, ShiftAndroid.SLASH_HIT), 1),
                    deploy * (1 - ShiftMotion.rise(t, ShiftAndroid.SLASH_HIT + 3, ShiftAndroid.SLASH)));
            case ShiftAndroid.STATE_THRUST -> mix(rest, lance(thrust(t, ShiftAndroid.THRUST_HIT), pitch),
                    deploy * (1 - ShiftMotion.rise(t, ShiftAndroid.THRUST_HIT + 4, ShiftAndroid.THRUST)));
            case ShiftAndroid.STATE_SHOT -> mix(rest, cannon(ShiftMotion.volleyRecoil(t, a.lastShotTick()), pitch),
                    deploy * (1 - ShiftMotion.rise(a.cannonPoseTime(t, pt), a.lastShotTick() + ShiftAndroid.FLASH, a.shotTicks())));
            case ShiftAndroid.STATE_SANPEN -> sanpen(rest, a.cannonPoseTime(t, pt), deploy, pitch);
            case ShiftAndroid.STATE_PLAY -> play(model, rest, t);
            default -> rest;
        };
        // Normal releases are authored above. An interruption can occur anywhere, including mid-stroke.
        if (history.from != null && t < 3) next = mix(history.from, next, ShiftMotion.rise(t, 0, 3));
        else history.from = null;
        history.last = next;
        history.lastAge = age;
        return next;
    }

    private static float thrust(float t, int hit) {
        return ShiftMotion.hold(t, hit - 2, hit, hit + 2, hit + 6);
    }

    private static Shape sanpen(Shape rest, float t, float deploy, float pitch) {
        Shape cut = mix(rest, blade(sweepAngle(t, ShiftAndroid.SANPEN_SLASH), 1), deploy);
        float lift = ShiftMotion.rise(t, ShiftAndroid.SANPEN_SLASH + 2, ShiftAndroid.SANPEN_THRUST - 3);
        Shape spear = lance(thrust(t, ShiftAndroid.SANPEN_THRUST), pitch);
        Shape raised = mix(cut, spear, lift);
        // The blade finishes on the far hip; lift the attachment around the backpack to the firing shoulder.
        float arc = 4 * lift * (1 - lift);
        raised.p2.z += 4 * arc;
        raised.p3.z += 9 * arc;
        float lock = ShiftMotion.rise(t, ShiftAndroid.SANPEN_THRUST + 2, ShiftAndroid.SANPEN_SHOT - 5);
        Shape shot = cannon(ShiftMotion.recoil(t, ShiftAndroid.SANPEN_SHOT), pitch);
        return mix(mix(raised, shot, lock), rest, ShiftMotion.rise(t, ShiftAndroid.SANPEN_SHOT + ShiftAndroid.FLASH, ShiftAndroid.SANPEN));
    }

    // ------------------------------------------------------------------ 装備（体の座標）

    static void renderGear(AndroidRenderer renderer, AndroidModel m, PoseStack pose, MultiBufferSource buffers, int light,
                           ShiftAndroid a, float partialTick, double age) {
        if (m.shiftTail == null || a.isInvisible()) return;
        float t = a.stateTime(partialTick);
        Shape sh = shape(m, a, t, age);
        float[] blend = a.formBlend(age);
        int prevForm = (int) blend[0];
        float morph = blend[1];

        // Complete the entire opaque model before acquiring an effect buffer. In a portrait or
        // a shader-pack render the source can own just one active BufferBuilder at a time.
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
        // カチューシャの耳やヘルメットを着けている間は、自分の耳をしまう（耳が4つにならないように）
        if (!AndroidDecorations.hidesFoxEars(a.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD))) {
            ears(m, pose, body, light, a, partialTick, age, AndroidDecorations.foxEarLift(a.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD)));
        }
        pose.pushPose();
        m.toShiftTail(pose);
        pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
        Quaternionf tuftFrame = coatMesh(pose.last(), body, sh, light);
        Vector3f tip = sh.p3;
        float toolShow = sh.tool;
        if (toolShow > 0.01F) {
            boolean old = morph < 0.5F;
            float size = toolShow * ease(old ? 1 - morph * 2 : morph * 2 - 1);
            int form = old ? prevForm : a.form();
            pose.pushPose();
            pose.translate(tip.x, tip.y, tip.z);
            // Mount the tool on its own swivel. The wide face of the blade stays in the cutting
            // plane even as the plates twist around the hip. Forward (-Z) lies inside every weapon's aim arc.
            pose.mulPose(new Quaternionf().rotationTo(0, 0, -1, sh.toolDir.x, sh.toolDir.y, sh.toolDir.z)
                    .rotateZ(-Mth.HALF_PI).rotateX(-Mth.HALF_PI));
            // The socket stays on the tail while the two implements telescope into it.
            pose.scale(toolShow, toolShow, toolShow);
            FxDraw.box(pose, body, -1.3F, -0.6F, -1.3F, 1.3F, 0.8F, 1.3F, light, DARK);
            if (size > 0.01F) {
                float slide = size / toolShow;
                pose.translate(0, 0.6F, 0);
                pose.scale(1, slide, 1);
                pose.translate(0, -0.6F, 0);
                tool(pose, body, form, sh.extend, light, age);
                if (a.lineFlash() > 0 && form == (a.lineLance() ? ShiftAndroid.FORM_LANCE : ShiftAndroid.FORM_CANNON)) {
                    renderer.rememberMuzzle(pose, a, 0, a.lineLance() ? 15.9F : 5.7F, 0);
                }
            }
            pose.popPose();
        }
        if (toolShow < 0.99F) {
            tuft(pose, body, buffers, tip, tuftFrame, 1 - toolShow, light, age);
        }
        slashTrail(pose, buffers, a, t);
        pose.popPose();
    }

    private static Vector3f bezier(Shape c, float t) {
        float a = (1 - t) * (1 - t) * (1 - t), b = 3 * (1 - t) * (1 - t) * t, d = 3 * (1 - t) * t * t, f = t * t * t;
        return new Vector3f(c.p0).mul(a).add(new Vector3f(c.p1).mul(b)).add(new Vector3f(c.p2).mul(d)).add(new Vector3f(c.p3).mul(f));
    }

    private static Vector3f bezierTangent(Shape c, float t) {
        Vector3f a = bezier(c, Math.max(0, t - .025F)), b = bezier(c, Math.min(1, t + .025F));
        Vector3f d = b.sub(a);
        return d.lengthSquared() < 1e-6 ? new Vector3f(0, -1, 0) : d.normalize();
    }

    /** Carry the plated side of the tail along the bend, even when a section points straight up. */
    private static Quaternionf frame(Vector3f axis, Vector3f side) {
        side.fma(-side.dot(axis), axis);
        if (side.lengthSquared() < 1.e-6F) {
            if (Math.abs(axis.y) < .85F) side.set(0, 1, 0);
            else side.set(0, 0, 1);
            side.fma(-side.dot(axis), axis);
        }
        side.normalize();
        return new Quaternionf().setFromNormalized(new Matrix3f(side, axis, side.cross(axis, new Vector3f())));
    }

    /** Sweep one closed coat along the animated spine. Adjacent faces share the same ring positions. */
    private static Quaternionf coatMesh(PoseStack.Pose pose, VertexConsumer body, Shape shape, int light) {
        Vector3f[] previous = new Vector3f[SIDES], ring = new Vector3f[SIDES];
        for (int j = 0; j < SIDES; j++) {
            previous[j] = new Vector3f();
            ring[j] = new Vector3f();
        }
        Vector3f side = new Vector3f(1, 0, 0);
        Vector3f normal = new Vector3f(), diagonal = new Vector3f();
        Quaternionf orientation = new Quaternionf();
        int last = COAT_RADIUS.length - 1;
        for (int i = 0; i <= last; i++) {
            float t = (float) i / last;
            Vector3f center = bezier(shape, t);
            orientation = frame(bezierTangent(shape, t), side);
            float radius = Mth.lerp(shape.tool, COAT_RADIUS[i], 1.35F + .65F * (COAT_RADIUS[i] - 1.35F));
            for (int j = 0; j < SIDES; j++) {
                float angle = (j + .5F) * Mth.TWO_PI / SIDES;
                ring[j].set(radius * Mth.cos(angle), 0, radius * .86F * Mth.sin(angle)).rotate(orientation).add(center);
            }
            for (int j = 0; j < SIDES; j++) {
                int next = (j + 1) % SIDES;
                if (i == 0) {
                    coatFace(pose, body, center, ring[j], ring[next], center, light, FUR_SHADE, normal, diagonal);
                } else {
                    // Vary the cream boundary around the coat to avoid a straight stripe around the tip.
                    int creamStart = j % 3 == 1 ? last - 2 : last - 1;
                    int color = i < 2 ? FUR_SHADE : i >= creamStart ? FUR_CREAM : FUR_MINT;
                    coatFace(pose, body, previous[j], ring[j], ring[next], previous[next], light, color, normal, diagonal);
                    if (i == last) coatFace(pose, body, center, ring[next], ring[j], center, light, FUR_CREAM, normal, diagonal);
                }
            }
            Vector3f[] swap = previous;
            previous = ring;
            ring = swap;
        }
        return orientation;
    }

    private static void coatFace(PoseStack.Pose pose, VertexConsumer body, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                                 int light, int color, Vector3f normal, Vector3f diagonal) {
        c.sub(a, normal).cross(d.sub(b, diagonal));
        if (normal.lengthSquared() < 1e-12F) return;
        normal.normalize();
        FxDraw.uvVertex(body, pose, a.x, a.y, a.z, 0, 0, light, color, 255, normal.x, normal.y, normal.z);
        FxDraw.uvVertex(body, pose, b.x, b.y, b.z, 1, 0, light, color, 255, normal.x, normal.y, normal.z);
        FxDraw.uvVertex(body, pose, c.x, c.y, c.z, 1, 1, light, color, 255, normal.x, normal.y, normal.z);
        FxDraw.uvVertex(body, pose, d.x, d.y, d.z, 0, 1, light, color, 255, normal.x, normal.y, normal.z);
    }

    /** 尾の先の房（道具をしまっている間）: 白い毛先と、青白い狐火。 */
    private static void tuft(PoseStack pose, VertexConsumer body, MultiBufferSource buffers, Vector3f tip,
                             Quaternionf orientation, float show, int light, double age) {
        if (show < 0.02F) return;
        pose.pushPose();
        pose.translate(tip.x, tip.y, tip.z);
        pose.mulPose(orientation);
        pose.scale(show, show, show);
        pose.mulPose(Axis.ZP.rotationDegrees(8 + 5 * (float) Math.sin(age * .13 - 5)));
        FxDraw.box(pose, body, -1.65F, -1.2F, -1.35F, 1.65F, 1.25F, 1.35F, light, FUR_CREAM);
        FxDraw.box(pose, body, -1.05F, 1.25F, -.92F, 1.2F, 2.7F, .92F, light, FUR_CREAM);
        FxDraw.box(pose, body, -.28F, 2.7F, -.42F, .62F, 3.85F, .42F, light, 0xFFFFF6);
        float breath = 0.5F + 0.5F * (float) Math.sin(age * .19);
        AndroidRenderer.glowBox(pose, AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW), -.34F, 2.95F, -.52F,
                .69F, 3.95F + .18F * breath, .52F, ShiftAndroid.ACCENT, (int) (42 + 15 * breath));
        pose.popPose();
    }

    /** 尾の先の道具（+Y が道具の先の向き）。 */
    private static void tool(PoseStack pose, VertexConsumer body, int form, float extend, int light, double age) {
        switch (form) {
            case ShiftAndroid.FORM_LANCE -> {
                FxDraw.box(pose, body, -0.45F, 0.6F, -0.45F, 0.45F, 10, 0.45F, light, CERAMIC);
                FxDraw.box(pose, body, -0.9F, 9.6F, -0.9F, 0.9F, 11.6F, 0.9F, light, STEEL);
                FxDraw.box(pose, body, -0.55F, 11.6F, -0.55F, 0.55F, 13.6F, 0.55F, light, STEEL);
                FxDraw.box(pose, body, -0.25F, 13.6F, -0.25F, 0.25F, 15.6F, 0.25F, light, STEEL);
                FxDraw.box(pose, body, -0.18F, 1.5F, -0.6F, 0.18F, 9.45F, 0.6F, FxDraw.FULL_BRIGHT,
                        FastColor.ARGB32.lerp(extend, SEAM, ShiftAndroid.ACCENT));
                FxDraw.box(pose, body, -0.18F, 15.5F, -0.18F, 0.18F, 15.9F, 0.18F, FxDraw.FULL_BRIGHT, 0xEEFFF5);
            }
            case ShiftAndroid.FORM_CANNON -> {
                FxDraw.box(pose, body, -1.5F, 0.6F, -1.5F, 1.5F, 5.4F, 1.5F, light, DARK);
                FxDraw.box(pose, body, -1.8F, 1.4F, -1.8F, 1.8F, 2.3F, 1.8F, light, CERAMIC);
                FxDraw.box(pose, body, -1.75F, 4.2F, -1.75F, 1.75F, 5.0F, 1.75F, light, CERAMIC);
                float pulse = 0.5F + 0.5F * (float) Math.sin(age * .25);
                FxDraw.box(pose, body, -1.0F, 5.3F, -1.0F, 1.0F, 5.56F, 1.0F, FxDraw.FULL_BRIGHT,
                        FastColor.ARGB32.lerp(pulse, SEAM, ShiftAndroid.ACCENT));
                FxDraw.box(pose, body, -0.45F, 5.5F, -0.45F, 0.45F, 5.7F, 0.45F, FxDraw.FULL_BRIGHT, 0xFFFFFF);
            }
            default -> {
                // 刃: 薄く、根元の少し広い片刃。刃先が光る
                FxDraw.box(pose, body, -0.25F, 0.6F, -1.3F, 0.25F, 8.6F, 0.9F, light, STEEL);
                FxDraw.box(pose, body, -0.3F, 0.6F, 0.7F, 0.3F, 7.8F, 1.2F, light, DARK);
                FxDraw.box(pose, body, -0.2F, 8.6F, -0.9F, 0.2F, 10.2F, 0.4F, light, STEEL);
                FxDraw.box(pose, body, -0.15F, 0.9F, -1.45F, 0.15F, 8.55F, -1.23F, FxDraw.FULL_BRIGHT, ShiftAndroid.ACCENT);
                FxDraw.box(pose, body, -0.12F, 8.55F, -1.06F, 0.12F, 10.14F, -0.84F, FxDraw.FULL_BRIGHT, 0xE5FFF3);
            }
        }
    }

    /** 狐の耳の形のセンサー（頭の上の左右。lift は、帽子の上に出すために持ち上げる量）。白い外側、前に薄緑の内側、先が光る。 */
    private static void ears(AndroidModel m, PoseStack pose, VertexConsumer body, int light, ShiftAndroid a, float pt, double age, float lift) {
        pose.pushPose();
        m.toHead(pose);
        pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(side * 2.6F, -8.6F - lift, 0.2F);
            float attention = greetingAttention(a, pt, side);
            pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(side * (14 - 6 * attention)));
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-8 - 13 * attention + 3 * (float) Math.sin(age * .09 + side)));
            FxDraw.box(pose, body, -1.6F, -1.0F, -0.6F, 1.6F, 0.2F, 0.6F, light, CERAMIC);
            FxDraw.box(pose, body, -1.1F, -2.2F, -0.55F, 1.1F, -1.0F, 0.55F, light, CERAMIC);
            FxDraw.box(pose, body, -0.6F, -3.4F, -0.5F, 0.6F, -2.2F, 0.5F, light, CERAMIC);
            FxDraw.box(pose, body, -1.0F, -1.9F, -0.75F, 1.0F, 0.0F, -0.55F, light, SEAM);
            FxDraw.box(pose, body, -0.5F, -2.9F, -0.7F, 0.5F, -1.9F, -0.5F, light, SEAM);
            float pulse = 0.5F + 0.5F * (float) Math.sin(age * .12 + side);
            FxDraw.box(pose, body, -0.36F, -3.8F, -0.36F, 0.36F, -3.34F, 0.36F, FxDraw.FULL_BRIGHT,
                    FastColor.ARGB32.lerp(pulse, SEAM, ShiftAndroid.ACCENT));
            pose.popPose();
        }
        pose.popPose();
    }

    /** Trace the blade from its actual mount so the light follows the hips and meets the moving edge. */
    private static void slashTrail(PoseStack pose, MultiBufferSource buffers, ShiftAndroid a, float t) {
        int s = a.state();
        if (s != ShiftAndroid.STATE_SLASH && s != ShiftAndroid.STATE_SANPEN) return;
        int hit = s == ShiftAndroid.STATE_SLASH ? ShiftAndroid.SLASH_HIT : ShiftAndroid.SANPEN_SLASH;
        float start = Math.max(hit - 2, t - 2.75F), end = Math.min(t, hit + 2);
        if (start >= end) return;
        VertexConsumer glow = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        Vector3f prevInner = null, prevOuter = null;
        int prevAlpha = 0;
        for (int i = 0; i <= 12; i++) {
            float sample = Mth.lerp(i / 12F, start, end);
            // The deployed blade follows this curve throughout the cutting interval.
            // Sampling it directly keeps these historic times out of the live pose handoff.
            Vector3f dir = dir(sweepAngle(sample, hit));
            Vector3f inner = new Vector3f(dir).mul(SWEEP_R + 4.8F).add(0, -1, 0);
            Vector3f outer = new Vector3f(dir).mul(SWEEP_R + 10.2F).add(0, -1, 0);
            int alpha = (int) (188 * ease(1 - (t - sample) / 2.75F));
            if (i > 0) {
                // A tapered cross section keeps the wake visible from above, below and edge-on.
                trailVertex(pose, glow, prevInner, 0, 0);
                trailVertex(pose, glow, prevOuter, -.28F, prevAlpha);
                trailVertex(pose, glow, outer, -.28F, alpha);
                trailVertex(pose, glow, inner, 0, 0);
                trailVertex(pose, glow, prevInner, 0, 0);
                trailVertex(pose, glow, inner, 0, 0);
                trailVertex(pose, glow, outer, .28F, alpha);
                trailVertex(pose, glow, prevOuter, .28F, prevAlpha);
                trailVertex(pose, glow, prevOuter, -.28F, prevAlpha);
                trailVertex(pose, glow, prevOuter, .28F, prevAlpha);
                trailVertex(pose, glow, outer, .28F, alpha);
                trailVertex(pose, glow, outer, -.28F, alpha);
            }
            prevInner = inner;
            prevOuter = outer;
            prevAlpha = alpha;
        }
    }

    private static void trailVertex(PoseStack pose, VertexConsumer glow, Vector3f point, float dy, int alpha) {
        int rgb = dy == 0 ? ShiftAndroid.ACCENT : 0xE1FFF4;
        glow.vertex(pose.last().pose(), point.x, point.y + dy, point.z).color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha).endVertex();
    }

    /** The synced endpoint stays on the obstruction or target the server actually hit. */
    static void renderFx(ShiftAndroid a, float partialTick, PoseStack pose, MultiBufferSource buffers, Vec3 muzzle) {
        int flash = a.lineFlash();
        if (flash <= 0 || a.isInvisible()) return;
        float k = ease((flash - partialTick) / ShiftAndroid.FLASH);
        Vec3 to = a.lineTo().subtract(a.getPosition(partialTick));
        boolean lance = a.lineLance();
        float coreWidth = lance ? 0.05F * k : 0.05F + 0.08F * k;
        float haloWidth = lance ? 0.18F * k : 0.12F + 0.22F * k;
        Vec3 path = to.subtract(muzzle);
        if (k <= 0 || path.lengthSqr() < 1e-8) return;
        Vec3 eye = AndroidRenderer.inGui ? new Vec3(pose.last().pose().positiveZ(new Vector3f()))
                : Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(a.getPosition(partialTick)).subtract(muzzle);
        Vec3 axis = path.normalize(), side = axis.cross(eye);
        if (side.lengthSqr() < 1e-12) side = axis.cross(Math.abs(axis.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
        side = side.normalize();
        Vec3 front = side.cross(axis);
        float radius = haloWidth * .5F, core = coreWidth / haloWidth;
        VertexConsumer light = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        // One convex skin: at any view angle the visible core and halo share a single depth surface.
        // The projected distance across the ray sets the color. No planes cross down its bright center.
        Vec3 previous = front.scale(radius);
        int previousColor = tracerColor(0, core, k), center = previousColor;
        int clear = ShiftAndroid.ACCENT & 0xFFFFFF;
        final int sides = 24;
        for (int i = 1; i <= sides; i++) {
            double angle = i % sides * Math.PI * 2 / sides;
            double sine = Math.sin(angle);
            Vec3 next = front.scale(radius * Math.cos(angle)).add(side.scale(radius * sine));
            int color = tracerColor((float) Math.abs(sine), core, k);
            tracerVertex(pose.last(), light, muzzle.add(previous), previousColor);
            tracerVertex(pose.last(), light, muzzle.add(next), color);
            tracerVertex(pose.last(), light, to.add(next), color);
            tracerVertex(pose.last(), light, to.add(previous), previousColor);
            // Closed ends keep the light visible even looking straight into the muzzle.
            tracerCap(pose.last(), light, muzzle, next, previous, core, center, clear);
            tracerCap(pose.last(), light, to, previous, next, core, center, clear);
            previous = next;
            previousColor = color;
        }
    }

    private static int tracerColor(float distance, float core, float intensity) {
        float white = 1 - ease((distance - .65F * core) / (.8F * core));
        float glow = (1 - distance) * (1 - distance) * .70F;
        int rgb = FastColor.ARGB32.lerp(white, ShiftAndroid.ACCENT, 0xFFFFFF) & 0xFFFFFF;
        return ((int) (255 * intensity * (white + (1 - white) * glow)) << 24) | rgb;
    }

    private static void tracerCap(PoseStack.Pose pose, VertexConsumer light, Vec3 origin, Vec3 a, Vec3 b,
                                  float core, int center, int clear) {
        Vec3 innerA = origin.add(a.scale(core)), innerB = origin.add(b.scale(core));
        tracerVertex(pose, light, origin, center);
        tracerVertex(pose, light, innerA, center);
        tracerVertex(pose, light, innerB, center);
        tracerVertex(pose, light, origin, center);
        tracerVertex(pose, light, innerA, center);
        tracerVertex(pose, light, origin.add(a), clear);
        tracerVertex(pose, light, origin.add(b), clear);
        tracerVertex(pose, light, innerB, center);
    }

    private static void tracerVertex(PoseStack.Pose pose, VertexConsumer light, Vec3 point, int color) {
        light.vertex(pose.pose(), (float) point.x, (float) point.y, (float) point.z).color(color).endVertex();
    }

    private static float greetingEnvelope(float t, float delay, float rise) {
        return ease((t - delay) / rise) * ease((RuinAndroid.GESTURE_TICKS - t) / 8);
    }

    /** One ear catches the greeting first, then both relax with the hand. */
    static float greetingAttention(ShiftAndroid android, float pt, int side) {
        int gesture = android.gesture();
        if (gesture != RuinAndroid.GESTURE_WAVE && gesture != RuinAndroid.GESTURE_HELLO && gesture != RuinAndroid.GESTURE_NOD) return 0;
        float perk = greetingEnvelope(android.gestureTime(pt), side < 0 ? 0 : 2.5F, 5);
        return gesture == RuinAndroid.GESTURE_WAVE ? perk : .55F * perk;
    }

    /** Lift the plume to greet a returning owner. The tip follows the base and settles in a smaller arc. */
    static Shape greetingTail(ShiftAndroid android, Shape rest, float pt) {
        int gesture = android.gesture();
        if (gesture != RuinAndroid.GESTURE_WAVE && gesture != RuinAndroid.GESTURE_HELLO && gesture != RuinAndroid.GESTURE_NOD) return rest;
        float t = android.gestureTime(pt);
        float lift = greetingEnvelope(t, 2, 7);
        if (lift <= 0) return rest;
        float flick = gesture == RuinAndroid.GESTURE_WAVE
                ? Mth.sin((t - 5) * .44F) * (1 - ease((t - 8) / 17)) : 0;
        if (gesture != RuinAndroid.GESTURE_WAVE) lift *= .45F;
        Vector3f bend = new Vector3f(rest.p2()).add(lift * (-1.8F + flick), -2.8F * lift, 0);
        Vector3f tip = new Vector3f(rest.p3()).add(lift * (-3.8F + 3.2F * flick), -4.5F * lift, -1.5F * lift);
        return new Shape(rest.p0(), rest.p1(), bend, tip, rest.toolDir(), rest.tool(), rest.extend());
    }

}
