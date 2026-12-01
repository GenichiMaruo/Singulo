package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.ruin.NineTails;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 九尾の見た目: 光刃型の素体（白い髪・水色の光）を少し大きくし、膝の上まで広がる1段の裾の装甲と、浮かんで垂らした脚（足の裏に推進器の光）、
 * 狐の耳のセンサー、背中へ流れる長い白い髪、頭の横に斜めにかけた小さな割れた狐面（顔は隠さない）。着物のような装い（毛の襟巻き・胸の光る核・帯と結び・肘から垂れる筒の袖。袖口から手が見える）。腰の後ろの輪から、9本の機械の尾が上へ弧を描いて広がり、先が狐火のように光る。尾は断面が八角形の太い節を7つ重ねた、ふくらんだ形。
 * 尾の道具（刃・槍・砲）は、技を使う尾の先だけ開く。尾は毎フレーム曲線を計算し、節を並べて描く。
 * <p>
 * 段階2では尾が減る（外の尾から）。段階3では尾と裾の装甲が落ち、面が割れて素顔になり、着地して両手の重力鈴を鳴らす。
 * 模型の座標は、ふつうのモブと同じ反転した空間（ピクセル、Y が下、−Z が前、足の裏が Y=24）。
 */
public class NineTailsRenderer extends EntityRenderer<NineTails> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Singulo.id("nine_tails"), "main");
    private static final ResourceLocation TEXTURE = Singulo.id("textures/entity/nine_tails.png");
    private static final ResourceLocation GLOW = Singulo.id("textures/entity/nine_tails_glow.png");
    /** 素体の絵（光刃型の絵をそのまま使う）。 */
    private static final ResourceLocation BODY = Singulo.id("textures/entity/blade_android.png");
    private static final ResourceLocation BODY_GLOW = Singulo.id("textures/entity/blade_android_glow.png");
    /** 素体の大きさ（素体の約1.9ブロックを、約2.2ブロックに）。 */
    static final float BODY_SCALE = 1.15F;
    private static final float CANNON_LENGTH = 11.6F; // +Y tip of the muzzle cap in tool_cannon
    /** 絵の区画（左上）。 */
    static final int[] ARMOR = {0, 0}, SHADE = {32, 0}, DARK = {64, 0}, GLOW_TILE = {96, 0}, MASK = {0, 32}, RED = {32, 32},
            CORE = {64, 32}, METAL = {96, 32};
    /** 1本の尾の節の数と、節ごとの太さ（根元は細く、中ほどで一番太く、先へ細く）。 */
    static final float[] WIDTH = {0.7F, 1.15F, 1.55F, 1.75F, 1.62F, 1.25F, 0.78F};
    /** 尾の付け根（腰の後ろの輪）と、尾の長さ（模型のピクセル）。 */
    static final Vector3f HUB = new Vector3f(0, 11, 2.6F);
    static final float TAIL_LENGTH = 44;

    private final ModelPart body;
    private final NineTailsRig rig;
    private final Map<NineTails, NineTailsHandoff> poses = new WeakHashMap<>();
    private final ModelPart sole, seg, segGlow, tip, toolBlade, toolLance, toolCannon, hub, skirt, ears, mask, bellL, bellR, outfit, sleeveL, sleeveR, hair;

    public NineTailsRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.body = context.bakeLayer(AndroidModel.BLADE_LAYER);
        ModelPart parts = context.bakeLayer(LAYER);
        seg = parts.getChild("seg");
        sole = parts.getChild("sole");
        segGlow = parts.getChild("seg_glow");
        tip = parts.getChild("tip");
        toolBlade = parts.getChild("tool_blade");
        toolLance = parts.getChild("tool_lance");
        toolCannon = parts.getChild("tool_cannon");
        hub = parts.getChild("hub");
        skirt = parts.getChild("skirt");
        ears = parts.getChild("ears");
        mask = parts.getChild("mask");
        outfit = parts.getChild("outfit");
        sleeveL = parts.getChild("sleeve_l");
        sleeveR = parts.getChild("sleeve_r");
        hair = parts.getChild("hair");
        bellL = parts.getChild("bell_l");
        bellR = parts.getChild("bell_r");
        rig = new NineTailsRig(body, parts);
        shadowRadius = 0.8F;
    }

    private static CubeListBuilder box(int[] tile) {
        return CubeListBuilder.create().texOffs(tile[0], tile[1]);
    }

    private static void fin(PartDefinition parent, String name, int[] tile, float x, float y, float z, float w, float h, float d,
                            float px, float py, float pz, float rx, float ry, float rz) {
        parent.addOrReplaceChild(name, box(tile).addBox(x, y, z, w, h, d), PartPose.offsetAndRotation(px, py, pz, rx, ry, rz));
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        // 尾の節: 十字に重ねた2つの箱で、断面が八角形の太い束（中心が 0。+Y が尾の先）。7つを4割ずつ重ねて1本にする
        root.addOrReplaceChild("seg", box(ARMOR).addBox(-3, -4.5F, -1.9F, 6, 9, 3.8F)
                .texOffs(SHADE[0], SHADE[1]).addBox(-1.9F, -4.5F, -3, 3.8F, 9, 6), PartPose.ZERO);
        root.addOrReplaceChild("seg_glow", box(GLOW_TILE).addBox(-0.5F, -3, -3.15F, 1, 6, 0.3F), PartPose.ZERO);
        // 毛先: 尾の細まりにつながる小さなとがりと、狐火
        PartDefinition tipDef = root.addOrReplaceChild("tip", box(ARMOR).addBox(-1.3F, -1, -1.3F, 2.6F, 3, 2.6F), PartPose.ZERO);
        tipDef.addOrReplaceChild("flame", box(GLOW_TILE).addBox(-0.9F, 1.5F, -0.9F, 1.8F, 2.5F, 1.8F)
                .texOffs(CORE[0], CORE[1]).addBox(-0.5F, 3.5F, -0.5F, 1, 1.5F, 1), PartPose.ZERO);
        // 尾の先の道具（+Y が先）
        PartDefinition blade = root.addOrReplaceChild("tool_blade", box(ARMOR).addBox(-1, 0, -3, 2, 16, 6)
                .texOffs(DARK[0], DARK[1]).addBox(-1.5F, -1, -2, 3, 3, 4), PartPose.ZERO);
        blade.addOrReplaceChild("edge", box(GLOW_TILE).addBox(-0.5F, 1, -3.6F, 1, 14, 1), PartPose.ZERO);
        PartDefinition lance = root.addOrReplaceChild("tool_lance", box(METAL).addBox(-1, 0, -1, 2, 18, 2)
                .texOffs(DARK[0], DARK[1]).addBox(-2, -1, -2, 4, 4, 4), PartPose.ZERO);
        lance.addOrReplaceChild("point", box(CORE).addBox(-0.5F, 17, -0.5F, 1, 4, 1), PartPose.ZERO);
        PartDefinition cannon = root.addOrReplaceChild("tool_cannon", box(DARK).addBox(-2.5F, 0, -2.5F, 5, 8, 5)
                .texOffs(METAL[0], METAL[1]).addBox(-1.5F, 8, -1.5F, 3, 3, 3), PartPose.ZERO);
        cannon.addOrReplaceChild("muzzle", box(CORE).addBox(-1, 10.6F, -1, 2, 1, 2), PartPose.ZERO);
        for (int s : new int[] {1, -1}) {                  // 開いた毛先の板
            fin(cannon, "petal_" + (s > 0 ? "l" : "r"), ARMOR, -0.5F, 0, -2, 1, 6, 4, s * 2.8F, 1, 0, 0, 0, s * -0.5F);
        }
        // 腰の後ろの輪（尾の付け根）
        root.addOrReplaceChild("hub", box(DARK).addBox(-3, -3, -1, 6, 6, 2)
                .texOffs(METAL[0], METAL[1]).addBox(-4, -1, -1.5F, 8, 2, 3)
                .texOffs(GLOW_TILE[0], GLOW_TILE[1]).addBox(-1, -1, 0.8F, 2, 2, 1), PartPose.ZERO);
        // 裾の広がる装甲（脚の代わり。腰から下）と、裾の下の推進器の光
        PartDefinition skirtDef = root.addOrReplaceChild("skirt", box(DARK).addBox(-3.5F, -1, -2.5F, 7, 3, 5), PartPose.ZERO);
        for (int i = 0; i < 8; i++) {
            float a = (float) (Math.PI * 2 * (i + 0.5F) / 8);
            PartDefinition axis = skirtDef.addOrReplaceChild("upper_axis_" + i, CubeListBuilder.create(), PartPose.rotation(0, a, 0));
            fin(axis, "upper_" + i, i % 2 == 0 ? SHADE : ARMOR, -2.8F, 0, -0.5F, 5.6F, 8.5F, 1, 0, -1.2F, -3.4F, -0.72F, 0, 0);
            fin(axis, "upper_trim_" + i, GLOW_TILE, -2.9F, 7.95F, -0.75F, 5.8F, 0.65F, 0.4F, 0, -1.2F, -3.4F, -0.72F, 0, 0);
        }
        // 足の裏の推進器（すねの先に付ける。浮いている間だけ）
        PartDefinition sole = root.addOrReplaceChild("sole", box(METAL).addBox(-1.6F, 5.6F, -1.6F, 3.2F, 0.8F, 3.2F), PartPose.ZERO);
        sole.addOrReplaceChild("flame", box(GLOW_TILE).addBox(-1.1F, 6.4F, -1.1F, 2.2F, 0.6F, 2.2F)
                .texOffs(CORE[0], CORE[1]).addBox(-0.6F, 7, -0.6F, 1.2F, 1.4F, 1.2F), PartPose.ZERO);
        // 狐の耳（頭の上の左右。根元が広く先がとがる三角を3段の箱で。内側は淡い色、先がわずかに光る）
        PartDefinition earsDef = root.addOrReplaceChild("ears", CubeListBuilder.create(), PartPose.ZERO);
        for (int s : new int[] {1, -1}) {
            String n = s > 0 ? "l" : "r";
            PartDefinition ear = earsDef.addOrReplaceChild("ear_" + n, box(ARMOR).addBox(-1.8F, -1.6F, -0.6F, 3.6F, 1.6F, 1.2F)
                    .addBox(-1.3F, -3.2F, -0.55F, 2.6F, 1.6F, 1.1F).addBox(-0.7F, -4.6F, -0.5F, 1.4F, 1.4F, 1),
                    PartPose.offsetAndRotation(s * 2.4F, -7.8F, 0.2F, -0.12F, 0, s * 0.28F));
            ear.addOrReplaceChild("inner", box(SHADE).addBox(-1.1F, -2.8F, -0.75F, 2.2F, 2.6F, 0.2F), PartPose.ZERO);
            ear.addOrReplaceChild("tip", box(GLOW_TILE).addBox(-0.35F, -5.1F, -0.3F, 0.7F, 0.6F, 0.6F), PartPose.ZERO);
        }
        // 狐面: 顔は隠さず、お祭りの面のように頭の左上に斜めにかける（小さな耳・赤い隈取り・右上が欠けて光るひび）。
        // 段階3で割れて落ちる
        PartDefinition maskAxis = root.addOrReplaceChild("mask", CubeListBuilder.create(), PartPose.offsetAndRotation(3.9F, -6.4F, -1.2F, -0.1F, 1.05F, -0.32F));
        maskAxis.addOrReplaceChild("face", box(MASK).addBox(-2.2F, -2.4F, -0.5F, 4.4F, 4.4F, 0.8F)
                .addBox(-1.4F, 2, -0.5F, 2.8F, 0.9F, 0.8F)
                .addBox(-0.7F, -0.2F, -1.2F, 1.4F, 1.4F, 0.8F)
                .addBox(-2.2F, -3.6F, -0.5F, 1.2F, 1.2F, 0.6F).addBox(1, -3.6F, -0.5F, 1.2F, 1.2F, 0.6F), PartPose.ZERO);
        maskAxis.addOrReplaceChild("marks", box(RED).addBox(-1.9F, -1.1F, -0.65F, 1.3F, 0.35F, 0.2F)
                .addBox(0.6F, -1.1F, -0.65F, 1.3F, 0.35F, 0.2F).addBox(-0.3F, -2.2F, -0.65F, 0.6F, 0.6F, 0.2F)
                .addBox(-0.3F, 0.3F, -1.25F, 0.6F, 0.4F, 0.2F), PartPose.ZERO);
        maskAxis.addOrReplaceChild("crack", box(GLOW_TILE).addBox(0.9F, -2.3F, -0.7F, 0.3F, 2, 0.2F)
                .addBox(1.2F, -0.6F, -0.7F, 0.9F, 0.3F, 0.2F), PartPose.ZERO);
        maskAxis.addOrReplaceChild("string", box(DARK).addBox(-2.6F, -0.4F, -0.2F, 0.4F, 0.4F, 3.5F), PartPose.ZERO);
        // 着物のような装い（胴に付ける）: ふわふわした毛の襟巻き、胸当てと光る核、帯と背中の結び
        PartDefinition outfitDef = root.addOrReplaceChild("outfit", box(ARMOR).addBox(-4.2F, -7.9F, -2.6F, 8.4F, 1.6F, 5.2F)
                .texOffs(SHADE[0], SHADE[1]).addBox(-3.1F, -7.95F, -3.3F, 6.2F, 1.6F, 6.6F)
                .texOffs(ARMOR[0], ARMOR[1]).addBox(-2.6F, -6.6F, -2.7F, 5.2F, 3, 0.8F)
                .texOffs(DARK[0], DARK[1]).addBox(-3.4F, -1.8F, -2.5F, 6.8F, 1.8F, 5), PartPose.ZERO);
        fin(outfitDef, "ruff", ARMOR, -1.3F, 0, -0.6F, 2.6F, 1.8F, 1.2F, 0, -6.5F, -3, 0.25F, 0, 0);
        outfitDef.addOrReplaceChild("core", box(CORE).addBox(-0.8F, -5.8F, -3.05F, 1.6F, 1.6F, 0.4F)
                .texOffs(GLOW_TILE[0], GLOW_TILE[1]).addBox(-3.5F, -1.1F, -2.6F, 7, 0.35F, 5.2F), PartPose.ZERO);
        for (int s : new int[] {1, -1}) {
            String n = s > 0 ? "l" : "r";
            fin(outfitDef, "bow_" + n, ARMOR, s > 0 ? -0.3F : -3.9F, -1, -0.3F, 4.2F, 2, 0.6F, s * 0.4F, -1, 2.7F, 0, 0, s * -0.5F);
        }
        outfitDef.addOrReplaceChild("knot", box(SHADE).addBox(-1, -1.9F, 2.4F, 2, 2, 1.2F), PartPose.ZERO);
        // 振袖のように肘から垂れる広い袖（腕に付ける）。中が空いた筒（前後左右の4枚の壁）で、袖口から手が見える。袖口の縁が光る
        for (String n : new String[] {"l", "r"}) {
            PartDefinition sleeve = root.addOrReplaceChild("sleeve_" + n, box(ARMOR).addBox(-1.9F, 2.5F, -2.4F, 3.8F, 5.5F, 0.5F)
                    .addBox(-1.9F, 2.5F, 1.9F, 3.8F, 5.5F, 0.5F)
                    .texOffs(SHADE[0], SHADE[1]).addBox(1.4F, 2.5F, -1.85F, 0.5F, 5.5F, 3.7F).addBox(-1.9F, 2.5F, -1.85F, 0.5F, 5.5F, 3.7F)
                    .addBox(-1.4F, 2, -1.6F, 2.8F, 1, 3.2F), PartPose.ZERO);
            sleeve.addOrReplaceChild("trim", box(GLOW_TILE).addBox(-2.05F, 7.55F, -2.5F, 4.1F, 0.6F, 0.7F)
                    .addBox(-2.05F, 7.55F, 1.8F, 4.1F, 0.6F, 0.7F)
                    .addBox(1.35F, 7.55F, -1.75F, 0.7F, 0.6F, 3.5F).addBox(-2.05F, 7.55F, -1.75F, 0.7F, 0.6F, 3.5F), PartPose.ZERO);
        }
        // 長い白い髪: 背中へ流れる後ろ髪（毛先が光る。頭に付ける）
        PartDefinition hairDef = root.addOrReplaceChild("hair", CubeListBuilder.create(), PartPose.ZERO);
        fin(hairDef, "back", ARMOR, -3.3F, 0, -0.6F, 6.6F, 13, 1.2F, 0, -6, 3.7F, 0.22F, 0, 0);
        fin(hairDef, "back_tip", GLOW_TILE, -3, 12.6F, -0.7F, 6, 0.6F, 1.4F, 0, -6, 3.7F, 0.22F, 0, 0);
        NineTailsBells.add(root, "bell_l");
        NineTailsBells.add(root, "bell_r");
        return LayerDefinition.create(mesh, 128, 64);
    }

    @Override
    public ResourceLocation getTextureLocation(NineTails entity) {
        return TEXTURE;
    }

    @Override
    public void render(NineTails e, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        super.render(e, entityYaw, partialTick, pose, buffers, light);
        if (NineTailsLight.drawWithEntity()) {
            NineTailsBeams.drawFallbackCore(e, partialTick, pose, buffers);
            NineTailsFx.draw(e, partialTick, pose, buffers);
        }
        NineTailsBeams.drawPlasma(e, partialTick, pose, buffers);
        float bodyYaw = Mth.rotLerp(partialTick, e.yBodyRotO, e.yBodyRot);
        float age = e.tickCount + partialTick;
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        float emerge = e.emergeProgress(partialTick);
        float dying = e.deathProgress(partialTick);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.501F, 0);
        float k = BODY_SCALE * (1 - 0.3F * dying);
        pose.translate(0, 1.5F, 0);                      // 足の裏を中心に大きくする
        pose.scale(k, k, k);
        pose.translate(0, -1.5F, 0);
        boolean unmasked = e.phase() >= 3;
        // 素体
        float purge = NineTailsRig.purge(e, partialTick);
        NineTailsHandoff flow = poses.computeIfAbsent(e, key -> new NineTailsHandoff(rig.joints.length));
        flow.begin(age, e.move(), e.moveTicks(), e.phase(), e.tails(), e.move() == NineTails.Move.RAYS ? tailMask(e.rayCount()) : 0);
        rig.pose(e, partialTick, age, purge);
        flow.pose(rig.joints);
        body.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(BODY)), light, overlay);
        body.render(pose, buffers.getBuffer(RenderType.eyes(BODY_GLOW)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        ModelPart hips = body.getChild("hips");
        ModelPart torso = hips.getChild("torso");
        float thrust = 1 - NineTailsRig.ramp(purge, 0.05F, 0.48F);
        if (thrust > 0) {
            for (String n : new String[] {"l", "r"}) {
                pose.pushPose();
                ModelPart leg = body.getChild("leg_" + n);
                leg.translateAndRotate(pose);
                leg.getChild("shin_" + n).translateAndRotate(pose);
                pose.translate(0, 0.35F, 0);
                pose.scale(thrust, thrust, thrust);
                pose.translate(0, -0.35F, 0);
                renderBoth(sole, pose, buffers, light, overlay);
                pose.popPose();
            }
        }
        // 胴の装い（襟巻き・胸当てと核・帯）と、腕の袖
        pose.pushPose();
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        renderBoth(outfit, pose, buffers, light, overlay);
        for (String n : new String[] {"l", "r"}) {
            pose.pushPose();
            ModelPart arm = torso.getChild("arm_" + n);
            arm.translateAndRotate(pose);
            arm.getChild("forearm_" + n).translateAndRotate(pose);
            pose.translate(0, -4.5F / 16, 0);
            renderBoth(n.equals("l") ? sleeveL : sleeveR, pose, buffers, light, overlay);
            pose.popPose();
        }
        pose.popPose();
        // 頭の耳・髪・面
        pose.pushPose();
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        torso.getChild("head").translateAndRotate(pose);
        renderBoth(ears, pose, buffers, light, overlay);
        renderBoth(hair, pose, buffers, light, overlay);
        float maskDrop = NineTailsRig.ramp(purge, 0.20F, 0.75F);
        if (maskDrop < 1) {
            pose.translate(0.36F * maskDrop, 1.1F * maskDrop * maskDrop, -0.12F * maskDrop);
            pose.mulPose(Axis.ZP.rotation(-1.1F * maskDrop));
            float maskSize = 1 - NineTailsRig.ramp(purge, 0.54F, 0.75F);
            pose.scale(maskSize, maskSize, maskSize);
            renderBoth(mask, pose, buffers, light, overlay);
        }
        pose.popPose();
        if (!unmasked || purge < 1) {
            pose.pushPose();
            hips.translateAndRotate(pose);
            float fall = NineTailsRig.ramp(purge, 0.03F, 0.78F);
            pose.translate(0, 0.64F * fall, 0.14F * fall);
            pose.mulPose(Axis.XP.rotation(fall * 0.32F));
            float armor = 1 - NineTailsRig.ramp(purge, 0.64F, 0.97F);
            if (armor > 0) {
                pose.scale(armor, armor, armor);
                renderBoth(skirt, pose, buffers, light, overlay);
            }
            pose.popPose();
            renderTails(e, partialTick, age, emerge, purge, flow, pose, buffers, light, overlay);
        }
        float drawn = NineTailsRig.ramp(purge, 0.39F, 0.79F);
        if (drawn > 0) {
            renderBell("l", bellL, 0.91F * drawn, pose, buffers, light, overlay);
            renderBell("r", bellR, 1.05F * drawn, pose, buffers, light, overlay);
        }
        pose.popPose();
    }

    /** 本体の色の部分と、光る部分（光の絵は光る区画だけ不透明）を描く。 */
    private void renderBoth(ModelPart part, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        // 描くたびに取り直す（別の描き方の束を取ると、前の束は閉じる）
        part.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, overlay);
        part.render(pose, buffers.getBuffer(RenderType.eyes(GLOW)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
    }

    private void renderBell(String side, ModelPart bell, float size, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        ModelPart hips = body.getChild("hips");
        ModelPart torso = hips.getChild("torso");
        ModelPart arm = torso.getChild("arm_" + side);
        pose.pushPose();
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        arm.translateAndRotate(pose);
        arm.getChild("forearm_" + side).translateAndRotate(pose);
        pose.translate(0, 4.45F / 16, -0.2F / 16);
        pose.scale(size, size, size);
        renderBoth(bell, pose, buffers, light, overlay);
        pose.popPose();
    }

    // ------------------------------------------------------------------ 尾

    private static int tailMask(int count) {
        int mask = 0;
        for (int rank = 0; rank < Mth.clamp(count, 0, 9); rank++) mask |= 1 << NineTails.tailSlot(rank);
        return mask;
    }

    /**
     * 9本の尾。尾 i は正面から見た角度（右下から左下まで、上へ扇）で広がり、後ろへ少し流れて、先が外へ巻く。
     * 技によって曲線を変える（薙ぎは全部を横に振る、叩きつけは束ねて前へ、槍は伸ばして狙う所へ、砲は肩越しに前へ向ける）。
     */
    private void renderTails(NineTails e, float partialTick, float age, float emerge, float purge, NineTailsHandoff flow,
                             PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        int shown = tailMask(e.phase() < 3 ? e.tails() : e.purgeTails());
        float detached = NineTailsRig.ramp(purge, 0.04F, 0.89F);
        float tailSize = 1 - NineTailsRig.ramp(purge, 0.67F, 0.96F);
        pose.pushPose();
        pose.translate(HUB.x / 16, HUB.y / 16 + 0.87F * detached, HUB.z / 16 + 0.29F * detached);
        if (tailSize > 0) {
            pose.scale(tailSize, tailSize, tailSize);
            renderBoth(hub, pose, buffers, light, overlay);
        }
        pose.popPose();
        NineTails.Move m = e.move();
        float t = e.moveTime(partialTick);
        float hot = m == NineTails.Move.RAYS
                ? NineTailsRig.phrase(t, 1, NineTails.RAY_AIM, NineTails.RAY_FIRE + NineTails.RAY_TIME,
                        NineTails.RAY_FIRE + NineTails.RAY_TIME + 10) * (5 + 6 * NineTailsRig.ramp(t, NineTails.RAY_AIM, NineTails.RAY_FIRE))
                : 0;
        Vector3f localAim = local(e, e.aim(partialTick), partialTick);
        Vector3f localOrigin = local(e, e.origin(partialTick), partialTick);
        for (int i = 0; i < 9; i++) {
            float present = flow.presence(i, (shown & (1 << i)) != 0 ? tailSize : 0);
            if (present < 0.002F) continue;
            float open = m == null ? 0 : NineTailsRig.ramp(t, 0, 5);
            if (m == NineTails.Move.RAYS) {
                float cease = NineTails.RAY_FIRE + NineTails.RAY_TIME;
                open *= 1 - NineTailsRig.ramp(t, cease, cease + 15);
            } else if (m != null && !(m == NineTails.Move.THRUST && e.stuck())) {
                open *= 1 - NineTailsRig.ramp(t, m.length - 8, m.length);
            }
            Vector3f[] ctrl = curve(e, i, m, t, age, emerge, purge, localAim, localOrigin, partialTick);
            if (m != null && open < 1) {
                Vector3f[] idle = curve(e, i, null, 0, age, emerge, purge, localAim, localOrigin, partialTick);
                for (int p = 1; p < 4; p++) ctrl[p].lerp(idle[p], 1 - open);
            }
            for (int p = 1; p < 4; p++) ctrl[p].lerp(ctrl[0], 1 - present);
            for (Vector3f point : ctrl) point.add((i - 4) * 0.7F * detached, 14 * detached, 4.6F * detached);
            flow.tail(i, ctrl);
            int tool = toolFor(e, m, i);
            drawTail(ctrl, i, tool, open, present, tool == NineTails.TOOL_CANNON ? hot : 0, flow, pose, buffers, light, overlay, age);
        }
    }

    /** 尾 i の曲線（付け根・2つの制御点・先。模型のピクセル）。 */
    static Vector3f[] curve(NineTails e, int i, NineTails.Move m, float t, float age, float emerge, float unmask, Vector3f localAim,
                            Vector3f localOrigin, float partialTick) {
        float spread = (i - 4) / 4F;                                       // −1（右）〜 +1（左）
        double angle = Math.toRadians(90 + spread * 98 + Mth.sin(age * 0.05F + i * 0.7F) * 4);
        double lift = 0;                                                   // 上へ（+）・前へ（−）倒す
        double yaw = 0;                                                    // 体のまわりに振る
        float len = TAIL_LENGTH * (0.25F + 0.75F * emerge);
        float back = 9;
        if (m != null) {
            switch (m) {
                case SWEEP_HIGH, SWEEP_LOW -> {
                    // 尾を横へ寝かせ（顔より低く）、体のまわりを振る
                    float wind = NineTailsRig.ramp(t, 1, NineTails.SWEEP_HIT - 5);
                    float strike = NineTailsRig.ramp(t, NineTails.SWEEP_HIT - 3 + spread * 0.6F, NineTails.SWEEP_HIT + 3 + spread * 0.6F);
                    yaw = Math.toRadians(70 * wind - 153 * strike + 12 * NineTailsRig.ramp(t, NineTails.SWEEP_HIT + 3, NineTails.SWEEP_HIT + 8));
                    double rise = m == NineTails.Move.SWEEP_HIGH ? 28 : 6;
                    angle = Math.toRadians(spread >= 0 ? rise + 14 * spread : 180 - rise + 14 * spread);
                    lift = -0.25;
                }
                case TAIL_DASH -> {
                    yaw = Math.toRadians(40 - 103 * NineTailsRig.ramp(t, NineTails.DASH_WINDUP - 3, NineTails.DASH_WINDUP + 2));
                    angle = Math.toRadians(spread >= 0 ? 18 + 14 * spread : 162 + 14 * spread);
                    lift = -0.3;
                }
                case TAIL_SLAM -> {
                    // 左右の2束にまとめ、肩の横を通して前へ叩きつける
                    float strike = NineTailsRig.ramp(t, NineTails.SLAM_HIT - 5, NineTails.SLAM_HIT);
                    angle = Math.toRadians(spread >= 0 ? 58 + 8 * spread : 122 + 8 * spread);
                    lift = 0.3 - 1.9 * strike;
                }
                case TAIL_WHIRL -> {
                    // 尾を腰の高さへ水平に寝かせて広げ、体のまわりを2回まわす（1回目と2回目は逆向き。顔にはかからない）
                    float gather = NineTailsRig.ramp(t, 0, NineTails.WHIRL_WINDUP - 1);
                    float spin1 = NineTailsRig.ramp(t, NineTails.WHIRL_WINDUP, NineTails.WHIRL_WINDUP + NineTails.WHIRL_SPIN);
                    float spin2 = NineTailsRig.ramp(t, NineTails.WHIRL_SECOND, NineTails.WHIRL_SECOND + NineTails.WHIRL_SPIN);
                    float rest = NineTailsRig.ramp(t, NineTails.WHIRL_SECOND + NineTails.WHIRL_SPIN + 2, m.length);
                    float hold = gather * (1 - rest);
                    double flat = Math.toRadians(spread >= 0 ? 8 + 10 * spread : 172 + 10 * spread);
                    angle += (flat - angle) * hold;
                    yaw = Math.toRadians(30 * gather + 360 * spin1 - 360 * spin2) * (1 - rest);
                    lift = -0.2 * hold;
                }
                case STAGGER -> {
                    angle = Math.toRadians(90 + spread * 112);
                    lift = 0.2;
                    len *= 0.9F;
                }
                case FOXFIRE -> {
                    angle = Math.toRadians(90 + spread * 112);
                    lift = 0.35;
                }
                case RAYS -> {
                    // Tails not assigned to a cannon sweep back between the deployed barrels.
                    float open = NineTailsRig.ramp(t, 0, NineTails.RAY_AIM);
                    angle = Math.toRadians(90 + spread * (98 + 26 * open));
                    lift = 0.6 * open;
                }
                case GRAVITY_WELL -> {
                    angle = Math.toRadians(90 + spread * 117);
                }
                default -> {
                }
            }
        }
        if (unmask > 0) {
            angle = Math.toRadians(90 + spread * (98 + 50 * unmask));     // 垂れ下がって落ちる
            lift = 0.4 * unmask;
            len *= 1 - 0.5F * unmask;
        }
        // 正面から見た向き（反転した空間なので、上は −Y）と、後ろ（+Z）
        Vector3f dir = new Vector3f((float) Math.cos(angle), (float) -Math.sin(angle), 0);
        Vector3f backDir = new Vector3f(0, 0, 1);
        // lift: 尾を前（−Z）へ倒す（負）・後ろへ反らす（正）
        Vector3f p0 = new Vector3f(HUB);
        Vector3f p1 = new Vector3f(dir).mul(len * 0.3F).add(new Vector3f(backDir).mul(back * 0.6F)).add(p0);
        Vector3f p2 = new Vector3f(dir).mul(len * 0.72F).add(new Vector3f(backDir).mul(back)).add(p0);
        // 先は外へ巻く
        Vector3f outward = new Vector3f(dir.x, dir.y, 0).rotateZ((float) (spread >= 0 ? -1.0 : 1.0));
        Vector3f p3 = new Vector3f(dir).mul(len).add(new Vector3f(outward).mul(len * 0.22F)).add(new Vector3f(backDir).mul(back * 0.6F)).add(p0);
        p2.z += 1.7F * Mth.sin(age * 0.072F + i * 0.75F - 0.55F);
        p3.z += 3.6F * Mth.sin(age * 0.072F + i * 0.75F - 1.1F);
        Vector3f[] c = {p0, p1, p2, p3};
        if (lift != 0 || yaw != 0) {
            for (int j = 1; j < 4; j++) {
                Vector3f rel = new Vector3f(c[j]).sub(p0);
                rel.rotateX((float) (-lift * j / 3.0));
                rel.rotateY((float) yaw);
                c[j] = rel.add(p0);
            }
        }
        if (m == NineTails.Move.GRAVITY_WELL) {
            float gather = NineTailsRig.phrase(t, NineTails.GRAVITY_PULL_START - 2, NineTails.WELL_HIT - 2, NineTails.WELL_HIT,
                    NineTails.WELL_HIT + 12);
            // Four tails rise on each flank to frame the mask. The ninth counterbalances behind the waist.
            if (i == 4) {
                c[1].lerp(new Vector3f(0, 14, 11), gather);
                c[2].lerp(new Vector3f(0, 12, 26), gather);
                c[3].lerp(new Vector3f(0, 4, 35), gather);
            } else {
                float side = -Math.signum(spread);
                float rank = Math.abs(i - 4) - 1;
                c[1].lerp(new Vector3f(side * (11 + rank * 2), 9, 9), gather);
                c[2].lerp(new Vector3f(side * (22 + rank * 3), -10 + rank * 1.6F, 13 + rank), gather);
                c[3].lerp(new Vector3f(side * (17 + rank * 5.3F), -33 + rank * 7, 8 + rank * 1.9F), gather);
            }
        }
        if (m == NineTails.Move.TAIL_SHIELD) {
            // 盾の尾: 尾を肩越しに前へ回し、体の前で扇の形に組む（まん中は頭の上、両わきは膝の高さ、体を囲むように反る）。
            // はね返した瞬間は、盾全体が少し押し込まれて震える。
            float hold = NineTailsRig.phrase(t, 0, NineTails.SHIELD_UP, NineTails.SHIELD_DOWN, m.length);
            float shake = e.shieldHit() > 0 ? (e.shieldHit() - partialTick) / NineTails.SHIELD_FLASH : 0;
            float give = 2.5F * shake * shake;
            float s2 = spread * spread;
            float jitter = 0.6F * shake * Mth.sin(age * 2.7F + i * 1.3F);
            c[1].lerp(new Vector3f(spread * 8, HUB.y - 18, HUB.z + 9), hold);
            c[2].lerp(new Vector3f(spread * 21, HUB.y - 36 + 18 * s2, -5 + give), hold);
            c[3].lerp(new Vector3f(spread * 23 + jitter, HUB.y - 31 + 40 * s2, -22 + 8 * s2 + give), hold);
        }
        if (m == NineTails.Move.TAIL_SLAM) {
            float hit = NineTailsRig.phrase(t, NineTails.SLAM_HIT - 5, NineTails.SLAM_HIT, NineTails.SLAM_HIT + 3, NineTails.SLAM_HIT + 14);
            Vector3f floor = local(e, e.slamPoint(), partialTick).add(spread * 7, -1, 1.5F * Math.abs(spread));
            c[2].lerp(new Vector3f(floor).add(spread * 4, -15, 6), hit);
            c[3].lerp(floor, hit);
        }
        int beam = m == NineTails.Move.RAYS ? e.rayForTail(i) : -1;
        if (beam >= 0) {
            float yawAtCast = Mth.rotLerp(partialTick, e.yRotO, e.getYRot());
            Vector3f muzzle = local(e, e.rayOrigin(beam, e.getPosition(partialTick), yawAtCast), partialTick);
            Vector3f target = new Vector3f(localAim);
            if (t >= NineTails.RAY_AIM) {
                target.lerp(local(e, e.rayPoint(beam, partialTick), partialTick),
                        NineTailsRig.ramp(t, NineTails.RAY_AIM, NineTails.RAY_AIM + 6));
            }
            Vector3f heading = target.sub(muzzle);
            if (heading.lengthSquared() < 1e-6F) heading.set(0, 1, 0);
            else heading.normalize();
            // Lift the tail behind the head before turning over either shoulder into its forward socket.
            c[1].set(muzzle.x * 0.78F, HUB.y - 29, HUB.z + 14);
            // The final Bézier tangent aims down the shaft. Its endpoint carries the barrel base.
            c[3].set(muzzle).fma(-CANNON_LENGTH, heading);
            c[2].set(c[3]).fma(-11, heading);
        }
        // Build back from the actual physical tip; the deployed tool extends beyond its final tail segment.
        if (m != null && (m.tool == NineTails.TOOL_LANCE || m.tool == NineTails.TOOL_CANNON) && toolFor(e, m, i) != NineTails.TOOL_NONE) {
            // 顔にかからないよう、肩の横（槍はサーバーの決めた付け根、砲は尾の側の肩）へ持ち上げてから伸ばす
            Vector3f over = m.tool == NineTails.TOOL_LANCE ? new Vector3f(localOrigin)
                    : new Vector3f(p0).add((spread >= 0 ? 1 : -1) * 14, -len * 0.38F, back * 0.2F);
            Vector3f muzzle = m.tool == NineTails.TOOL_CANNON && m != NineTails.Move.MORTAR
                    ? local(e, e.cannonMuzzle(i, e.getPosition(partialTick), Mth.rotLerp(partialTick, e.yRotO, e.getYRot())), partialTick) : new Vector3f(localOrigin);
            Vector3f u = new Vector3f(localAim).sub(muzzle);
            float dist = u.length();
            u = dist < 1e-3 ? new Vector3f(0, 0, -1) : u.div(dist);
            float reach = 0;
            if (m == NineTails.Move.THRUST) {
                float out = Mth.clamp((t - NineTails.THRUST_WINDUP) / 4F, 0, 1);
                if (!e.stuck()) out *= 1 - NineTailsRig.ramp(t, NineTails.THRUST_WINDUP + 10, m.length - 5);
                reach = dist * out;
            } else if (m == NineTails.Move.TRIPLE_THRUST) {
                float beat = t - ((i - 2) / 2) * NineTails.TRIPLE_CYCLE;
                float strike = NineTailsRig.phrase(beat, NineTails.TRIPLE_WINDUP - 4, NineTails.TRIPLE_WINDUP,
                        NineTails.TRIPLE_WINDUP + 1, NineTails.TRIPLE_CYCLE);
                reach = dist * strike;
                if (strike < 1) muzzle.add((i - 4) * 3.8F * (1 - strike), -2 * (1 - strike), 0);
            } else if (m == NineTails.Move.MORTAR) {
                u.set(spread * 0.18F, -1, -0.22F).normalize();
                muzzle.set((i - 4) * 7, -22, 4);
            } else if (m == NineTails.Move.BEAM) {
                Vec3 target = e.origin().add(NineTails.direction(e.beamAngle(t)).scale(NineTails.BEAM_LENGTH));
                u.set(local(e, target, partialTick)).sub(muzzle).normalize();
            }
            c[1] = new Vector3f(p0).lerp(over, 0.7F).add(0, -6, back * 0.3F);
            float toolLength = m.tool == NineTails.TOOL_LANCE ? 21 : CANNON_LENGTH;
            c[3] = new Vector3f(muzzle).fma(reach - toolLength, u);
            c[2] = new Vector3f(c[3]).fma(-Math.max(5, reach * 0.47F), u);
        }
        return c;
    }

    /** 技で道具を開く尾（刃は上の両わき、槍はまん中と両わき、砲は3本）。 */
    private static int toolFor(NineTails boss, NineTails.Move m, int i) {
        if (m == null) {
            return NineTails.TOOL_NONE;
        }
        if (m == NineTails.Move.RAYS) return boss.rayForTail(i) >= 0 ? NineTails.TOOL_CANNON : NineTails.TOOL_NONE;
        return switch (m.tool) {
            case NineTails.TOOL_BLADE -> i == 3 || i == 5 || i == 2 || i == 6 ? NineTails.TOOL_BLADE : NineTails.TOOL_NONE;
            case NineTails.TOOL_LANCE -> m == NineTails.Move.THRUST ? (i == 4 ? NineTails.TOOL_LANCE : NineTails.TOOL_NONE)
                    : (i == 2 || i == 4 || i == 6 ? NineTails.TOOL_LANCE : NineTails.TOOL_NONE);
            case NineTails.TOOL_CANNON -> i == 2 || i == 4 || i == 6 ? NineTails.TOOL_CANNON : NineTails.TOOL_NONE;
            default -> NineTails.TOOL_NONE;
        };
    }

    /** 世界の位置を、模型の空間（反転・体の向き・素体の大きさ）へ。 */
    private static Vector3f local(NineTails e, Vec3 world, float partialTick) {
        Vec3 rel = world.subtract(e.getPosition(partialTick));
        float yaw = Mth.rotLerp(partialTick, e.yBodyRotO, e.yBodyRot);
        Vector3f v = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z);
        v.rotateY((float) Math.toRadians(-(180 - yaw)));              // 体の向きを戻す
        v.mul(-1, -1, 1);                                              // 反転した空間へ
        v.y += 0.001F; // inverse of the renderer's -1.501 translation about the feet
        v.mul(16 / (BODY_SCALE * (1 - 0.3F * e.deathProgress(partialTick))));
        v.add(0, 24, 0);
        return v;
    }

    /** 曲線に沿って節を並べる（付け根は細く、中ほどで太く、先へ細く）。先は光る毛先か、開いた道具。 */
    private void drawTail(Vector3f[] c, int index, int tool, float extension, float presence, float muzzleLight, NineTailsHandoff flow,
                          PoseStack pose, MultiBufferSource buffers, int light, int overlay, float age) {
        int n = WIDTH.length;
        Vector3f last = c[0];
        for (int s = 0; s < n; s++) {
            Vector3f next = bezier(c, (s + 1F) / n);
            Vector3f p = new Vector3f(last).lerp(next, 0.5F);
            Vector3f tangent = new Vector3f(next).sub(last);
            last = next;
            float span = tangent.length();
            if (span < 1e-4F) continue;
            tangent.div(span);
            float w = WIDTH[s] * presence;
            pose.pushPose();
            pose.translate(p.x / 16, p.y / 16, p.z / 16);
            pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, tangent.x, tangent.y, tangent.z));
            pose.scale(w, span * 1.4F / 9, w);                             // 長さは受け持ちの1.4倍（となりと4割重ねて、つなぎ目を隠す）
            // Light cast by a charged barrel reaches the nearby scales, fading towards the waist.
            int segmentLight = nearMuzzle(light, muzzleLight * NineTailsRig.ramp(s, 1, n - 1));
            seg.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), segmentLight, overlay);
            if ((s + index) % 3 == 0 && s > 0 && s < n - 1) {
                segGlow.render(pose, buffers.getBuffer(RenderType.eyes(GLOW)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
            pose.popPose();
        }
        Vector3f end = c[3];
        Vector3f tangent = new Vector3f(end).sub(c[2]);
        if (tangent.lengthSquared() < 1e-8F) tangent.set(0, 1, 0);
        else tangent.normalize();
        pose.pushPose();
        pose.translate(end.x / 16, end.y / 16, end.z / 16);
        pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, tangent.x, tangent.y, tangent.z));
        for (int form = NineTails.TOOL_NONE; form <= NineTails.TOOL_CANNON; form++) {
            float target = form == NineTails.TOOL_NONE ? (tool == NineTails.TOOL_NONE ? 1 : 1 - extension)
                    : form == tool ? extension : 0;
            float size = flow.tool(index, form, target) * presence;
            if (size < 0.002F) continue;
            ModelPart part = switch (form) {
                case NineTails.TOOL_BLADE -> toolBlade;
                case NineTails.TOOL_LANCE -> toolLance;
                case NineTails.TOOL_CANNON -> toolCannon;
                default -> tip;
            };
            pose.pushPose();
            float flicker = form == NineTails.TOOL_NONE ? 1 + Mth.sin(age * 0.4F + index) * 0.08F : 1;
            pose.scale(size * flicker, size * flicker, size * flicker);
            renderBoth(part, pose, buffers, nearMuzzle(light, muzzleLight), overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    private static int nearMuzzle(int light, float level) {
        int minimum = Math.round(level);
        return minimum <= LightTexture.block(light) ? light : LightTexture.pack(minimum, LightTexture.sky(light));
    }

    private static Vector3f bezier(Vector3f[] c, float t) {
        float a = (1 - t) * (1 - t) * (1 - t), b = 3 * (1 - t) * (1 - t) * t, d = 3 * (1 - t) * t * t, f = t * t * t;
        return new Vector3f(c[0]).mul(a).add(new Vector3f(c[1]).mul(b)).add(new Vector3f(c[2]).mul(d)).add(new Vector3f(c[3]).mul(f));
    }
}
