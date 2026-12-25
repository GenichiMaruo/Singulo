package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import org.joml.Vector3f;

/**
 * 粒子ビーム砲台と対空レーザー塔の動く部品と、撃ったときの光（0.27.0）。台座はブロックのモデルで、ここでは首を振る部品
 * （砲台の頭・塔の架台）と、上下に振る部品（砲台の砲身・塔の発振器と砲身）を、狙う敵へ少しずつ回して描く。
 * <ul>
 *   <li>砲の向きはサーバーと同じ決まり（{@link DefenseDeviceBlockEntity#turn}）で回す。サーバーは向きが敵に合ってから撃つ</li>
 *   <li>砲台: 撃つと2本の砲身から青白い粒子ビームが伸び、砲身が後ろへ跳ねる。着弾の所で光の玉と輪が広がる。狙っている間は
 *       砲口のレンズが脈打つ</li>
 *   <li>対空レーザー塔: 撃つと2本の砲身から赤いレーザーが伸びて敵で交わり、着弾の所で赤い光がはじける</li>
 *   <li>待ち伏せジャマー塔: 電力がある間は十字の放射腕がゆっくり回り、てっぺんの発信球が脈打って上下する。妨害の波を出すと
 *       （{@link DefenseDeviceBlockEntity#EVENT_PULSE}）、発信球が光り、腕が速く回ってから落ち着き、妨害の届く所まで
 *       紫の殻と地面の輪が広がる</li>
 * </ul>
 * ビームの芯は、ふつうの半透明（重ねて明るくしない）で描く。足し合わせの光だけだと、昼の明るい空の前では見えなくなる。
 */
public class DefenseDeviceRenderer extends SnapshotBlockRenderer<DefenseDeviceBlockEntity> {
    private static final int CYAN = 0x7FE8FF, WHITE = 0xFFFFFF, RED = 0xFF4A38, ORANGE = 0xFFA060, VIOLET = 0xBE78FF, MAGENTA = 0xFF6EC8;
    /** ジャマー塔の波が妨害の届く所まで広がる長さ（tick）。 */
    private static final float JAM_WAVE = 22;
    /** 撃った光の長さ（tick）。 */
    private static final float TURRET_SHOT = 7, AA_SHOT = 7;
    /** 部品のモデル（[0] = 電力なし、[1] = 電力あり）。 */
    private record Models(String path, StandaloneModelKey<QuadCollection> idle, StandaloneModelKey<QuadCollection> lit) {
        StandaloneModelKey<QuadCollection> get(int on) { return on == 1 ? lit : idle; }
    }
    private static final Models TURRET_HEAD = models("beam_turret_head"), TURRET_BARRELS = models("beam_turret_barrels"),
            AA_YOKE = models("anti_air_laser_tower_yoke"), AA_GUN = models("anti_air_laser_tower_gun"),
            JAM_CROSS = models("jammer_tower_cross"), JAM_ORB = models("jammer_tower_orb");

    private static Models models(String name) {
        String path = "block/" + name;
        return new Models(path, standalone(path), standalone(path + "_on"));
    }

    static void registerModels(ModelEvent.RegisterStandalone event) {
        for (Models model : new Models[]{TURRET_HEAD,TURRET_BARRELS,AA_YOKE,AA_GUN,JAM_CROSS,JAM_ORB}) {
            register(event, model.idle(), model.path());
            register(event, model.lit(), model.path() + "_on");
        }
    }

    private static StandaloneModelKey<QuadCollection> standalone(String path) {
        return new StandaloneModelKey<>(() -> Singulo.MODID + ":" + path);
    }

    private static void register(ModelEvent.RegisterStandalone event, StandaloneModelKey<QuadCollection> key, String path) {
        event.register(key, new SimpleUnbakedStandaloneModel<>(Singulo.id(path), (model, baker, name) ->
                model.bakeTopGeometry(model.getTopTextureSlots(), baker, BlockModelRotation.IDENTITY)));
    }

    private static void drawModel(PoseStack pose, MultiBufferSource buffers, StandaloneModelKey<QuadCollection> key, int light, int overlay) {
        var geometry = Minecraft.getInstance().getModelManager().getStandaloneModel(key);
        if (geometry == null) return;
        var vc = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(
                net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
        var quad = new com.mojang.blaze3d.vertex.QuadInstance();
        quad.setColor(-1);
        quad.setLightCoords(light);
        quad.setOverlayCoords(overlay);
        for (var face : geometry.getAll()) vc.putBakedQuad(pose.last(), face, quad);
    }
    public DefenseDeviceRenderer(BlockEntityRendererProvider.Context context) {}

    // ------------------------------------------------------------------ 形の決まり（モデルの画素。raid_models.py と同じ）

    /** 砲台の砲身の軸と砲口（2本）。 */
    private static final Vector3f TURRET_PIVOT = new Vector3f(8, 9.5F, 4.5F);
    private static final Vector3f[] TURRET_MUZZLES = {new Vector3f(6, 9.5F, 0), new Vector3f(10, 9.5F, 0)};
    /** 塔の発振器の軸と砲口（2本）。 */
    private static final Vector3f AA_PIVOT = new Vector3f(8, 8, 8);
    private static final Vector3f[] AA_MUZZLES = {new Vector3f(6.5F, 16, 8), new Vector3f(9.5F, 16, 8)};

    @Override
    public void render(DefenseDeviceBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) {
            return;
        }
        if (be.kind() == DefenseDeviceBlockEntity.Kind.JAMMER) {
            jammer(be, partialTick, pose, buffers, light, overlay);
            return;
        }
        boolean turret = be.kind() == DefenseDeviceBlockEntity.Kind.TURRET;
        boolean lit = be.getBlockState().hasProperty(AbstractMachineBlock.LIT) && be.getBlockState().getValue(AbstractMachineBlock.LIT);
        double time = level.getGameTime() + (double) partialTick;
        Entity target = be.clientTarget() >= 0 ? level.getEntity(be.clientTarget()) : null;
        if (target != null && !target.isAlive()) {
            target = null;
        }
        float dt = Float.isNaN(be.clientAim[0]) ? 0 : (float) Mth.clamp(time - be.clientTurnedAt, 0, 5);
        be.clientTurnedAt = time;
        DefenseDeviceBlockEntity.turn(be.clientAim, be.kind(), be.getBlockPos(), be.getBlockState(),
                target == null ? null : target.getPosition(partialTick).add(0, target.getBbHeight() * 0.5, 0), lit, dt);
        float yaw = be.clientAim[0], pitch = be.clientAim[1];
        float shotAge = be.clientShotAt() == Long.MIN_VALUE ? Float.MAX_VALUE : (float) (time - be.clientShotAt());
        float shotLength = turret ? TURRET_SHOT : AA_SHOT;
        float kick = shotAge < shotLength ? (1 - shotAge / shotLength) * (1 - shotAge / shotLength) : 0;
        int on = lit ? 1 : 0;

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-0.5, 0, -0.5);
        model(pose, buffers, turret ? TURRET_HEAD.get(on) : AA_YOKE.get(on), light, overlay);
        Vector3f pivot = turret ? TURRET_PIVOT : AA_PIVOT;   // y は DefenseDeviceBlockEntity の TURRET_PIVOT_Y・AA_PIVOT_Y と同じ
        pose.translate(pivot.x / 16, pivot.y / 16, pivot.z / 16);
        pose.mulPose(Axis.XP.rotationDegrees(turret ? pitch : pitch - 90));
        if (turret) {
            pose.translate(0, 0, kick * 1.4F / 16);                // 撃つと砲身が後ろへ跳ねる
        } else {
            pose.translate(0, -kick * 0.8F / 16, 0);
        }
        pose.translate(-pivot.x / 16, -pivot.y / 16, -pivot.z / 16);
        model(pose, buffers, turret ? TURRET_BARRELS.get(on) : AA_GUN.get(on), light, overlay);
        pose.popPose();

        if (!lit && shotAge >= shotLength) {
            return;
        }
        Vector3f[] muzzles = turret ? TURRET_MUZZLES : AA_MUZZLES;
        Vec3[] from = new Vec3[muzzles.length];
        for (int i = 0; i < muzzles.length; i++) {
            from[i] = muzzle(muzzles[i], pivot, yaw, turret ? pitch : pitch - 90);
        }
        BlockPos origin = be.getBlockPos();
        if (shotAge < shotLength && be.clientShotTo() != null) {
            Vec3 to = be.clientShotTo().subtract(origin.getX(), origin.getY(), origin.getZ());
            float k = shotAge / shotLength;
            if (turret) {
                particleBeam(pose, buffers, from, to, k);
            } else {
                laser(pose, buffers, from, to, k);
            }
        } else if (turret && target != null && lit) {
            // 狙っている間: 砲口のレンズが脈打つ
            float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.9);
            VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
            for (Vec3 m : from) {
                glowBall(pose, vc, m, 0.07F + 0.03F * pulse, CYAN, (int) (60 + 80 * pulse));
            }
        }
    }

    /** ジャマー塔: 回る放射腕・脈打つ発信球と、波を出したときの衝撃波。 */
    private static void jammer(DefenseDeviceBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        boolean lit = be.getBlockState().hasProperty(AbstractMachineBlock.LIT) && be.getBlockState().getValue(AbstractMachineBlock.LIT);
        double time = be.getLevel().getGameTime() + (double) partialTick;
        float age = be.clientPulseAt == Long.MIN_VALUE ? Float.MAX_VALUE : (float) (time - be.clientPulseAt);
        float burst = age < 60 ? (float) Math.exp(-age / 12) : 0;         // 波のあと、腕が速く回ってから落ち着く
        float flash = age < 30 ? (float) Math.exp(-age / 4) : 0;
        float dt = Double.isNaN(be.clientSpunAt) ? 0 : (float) Mth.clamp(time - be.clientSpunAt, 0, 5);
        be.clientSpunAt = time;
        if (lit || burst > 0) {
            be.clientSpin = (be.clientSpin + dt * ((lit ? 2.5F : 0) + 40 * burst)) % 360;
        }
        int on = lit ? 1 : 0;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(be.clientSpin));
        pose.translate(-0.5, 0, -0.5);
        model(pose, buffers, JAM_CROSS.get(on), light, overlay);
        pose.popPose();

        float bob = lit ? (float) Math.sin(time * 0.12) * 0.45F / 16 : 0;
        float swell = 1 + 0.3F * flash;
        pose.pushPose();
        pose.translate(0.5, 15.5F / 16 + bob, 0.5);
        pose.scale(swell, swell, swell);
        pose.translate(-0.5, -15.5F / 16, -0.5);
        model(pose, buffers, JAM_ORB.get(on), light, overlay);
        pose.popPose();
        if (!lit && age >= JAM_WAVE) {
            return;
        }
        VertexConsumer glow = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        Vec3 orb = new Vec3(0.5, 15.5F / 16 + bob, 0.5);
        float hum = 0.5F + 0.5F * (float) Math.sin(time * 0.3);
        glowBall(pose, glow, orb, 0.14F + 0.05F * hum + 0.35F * flash, VIOLET, (int) (lit ? 70 + 50 * hum + 160 * flash : 160 * flash));
        if (age >= JAM_WAVE) {
            return;
        }
        float k = age / JAM_WAVE, fade = 1 - k;
        float ease = 1 - (1 - k) * (1 - k) * (1 - k);
        float r = 0.6F + ((float) DefenseDeviceBlockEntity.JAMMER_RADIUS - 0.6F) * ease;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        // 妨害の届く所まで広がる殻（縁ほど濃い）と、塔の高さで先に広がって消える輪
        FxVolume.sphere(pose.last(), glow, r, 14, 28, VIOLET, (int) (14 * fade), (int) (170 * fade), 2.4F, null);
        pose.translate(0, 0.3, 0);
        FxVolume.torus(pose.last(), glow, Math.min(r * 1.6F, 4.5F), 0.08F + 0.1F * k, 32, 6, MAGENTA, (int) (60 * fade), (int) (220 * fade * fade), 1.6F, null);
        pose.popPose();
        pose.pushPose();
        pose.translate(0.5, 0.04, 0.5);
        VertexConsumer late = FxDraw.lateGlow(buffers);                   // 地面の輪: 雲と天気のあとで描く（空の前でも雲が貫通しない）
        FxDraw.ring(pose.last(), late, Math.max(0, r - 1.4F), r, VIOLET, 0, (int) (200 * fade));
        FxDraw.ring(pose.last(), late, Math.max(0, r - 0.25F), r + 0.1F, WHITE, (int) (150 * fade), (int) (60 * fade));
        pose.popPose();
    }

    /** 部品の画素の点を、今の向きでブロックの中の座標に（ビームの出どころ）。 */
    private static Vec3 muzzle(Vector3f point, Vector3f pivot, float yaw, float tilt) {
        Vector3f v = new Vector3f(point).sub(pivot).rotateX((float) Math.toRadians(tilt)).add(pivot).div(16);
        v.sub(0.5F, 0, 0.5F).rotateY((float) Math.toRadians(yaw)).add(0.5F, 0, 0.5F);
        return new Vec3(v.x, v.y, v.z);
    }

    private static void model(PoseStack pose, MultiBufferSource buffers, StandaloneModelKey<QuadCollection> id, int light, int overlay) {
        drawModel(pose, buffers, id, light, overlay);
    }

    /** 粒子ビーム: 太い青白い光と白い芯が、細りながら消える。砲口の光と、着弾の光の玉と輪。 */
    private static void particleBeam(PoseStack pose, MultiBufferSource buffers, Vec3[] from, Vec3 to, float k) {
        float fade = 1 - k;
        VertexConsumer core = FxDraw.lateGlow(buffers);   // 雲と天気のあとで描く（雲が貫通しない）
        for (Vec3 m : from) {
            FxDraw.beam(pose.last(), core, m, to, 0.1F * fade + 0.03F, 0x9AF4FF, (int) (235 * fade));
        }
        for (Vec3 m : from) {
            FxDraw.beam(pose.last(), core, m, to, 0.3F * fade + 0.08F, CYAN, (int) (200 * fade));
            FxDraw.beam(pose.last(), core, m, to, 0.06F * fade + 0.02F, WHITE, (int) (240 * fade));
        }
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        for (Vec3 m : from) {
            glowBall(pose, vc, m, 0.2F * fade + 0.04F, CYAN, (int) (220 * fade));
        }
        glowBall(pose, vc, to, 0.25F + 0.35F * k, CYAN, (int) (230 * fade));
        glowBall(pose, vc, to, 0.12F + 0.1F * k, WHITE, (int) (255 * fade));
        pose.pushPose();
        pose.translate(to.x, to.y, to.z);
        FxVolume.torus(pose.last(), vc, 0.25F + 1.1F * k, 0.05F, 32, 6, CYAN, (int) (40 * fade), (int) (220 * fade), 1.5F, null);
        pose.popPose();
    }

    /** 対空レーザー: 2本の細い赤い光が敵で交わり、着弾の所で赤と橙の光がはじける。 */
    private static void laser(PoseStack pose, MultiBufferSource buffers, Vec3[] from, Vec3 to, float k) {
        float fade = 1 - k;
        VertexConsumer core = FxDraw.lateGlow(buffers);   // 雲と天気のあとで描く（雲が貫通しない）
        for (Vec3 m : from) {
            FxDraw.beam(pose.last(), core, m, to, 0.08F * fade + 0.03F, 0xFF2A18, (int) (245 * fade));
        }
        for (Vec3 m : from) {
            FxDraw.beam(pose.last(), core, m, to, 0.24F * fade + 0.06F, RED, (int) (220 * fade));
            FxDraw.beam(pose.last(), core, m, to, 0.04F, WHITE, (int) (220 * fade));
        }
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        for (Vec3 m : from) {
            glowBall(pose, vc, m, 0.12F * fade + 0.03F, RED, (int) (230 * fade));
        }
        glowBall(pose, vc, to, 0.2F + 0.3F * k, ORANGE, (int) (220 * fade));
        glowBall(pose, vc, to, 0.1F, WHITE, (int) (240 * fade));
    }

    private static void glowBall(PoseStack pose, VertexConsumer vc, Vec3 at, float r, int rgb, int alpha) {
        if (alpha <= 0) return;
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        FxVolume.sphere(pose.last(), vc, r, 6, 12, rgb, alpha / 3, alpha, 1.6F, null);
        pose.popPose();
    }

    /** 撃った光は遠くまで伸びるので、射程の分だけ広く描く。 */
    @Override
    public AABB getRenderBoundingBox(DefenseDeviceBlockEntity be) {
        double range = switch (be.kind()) {
            case ANTI_AIR -> DefenseDeviceBlockEntity.AA_RANGE;
            case JAMMER -> DefenseDeviceBlockEntity.JAMMER_RADIUS;
            default -> DefenseDeviceBlockEntity.TURRET_RANGE;
        };
        return new AABB(be.getBlockPos()).inflate(range + 1);
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }
}
