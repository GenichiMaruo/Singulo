package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.BitAndroid;
import io.github.genichimaruo.singulo.android.GunnerAndroid;
import io.github.genichimaruo.singulo.android.KatanaAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.SparkAndroid;
import io.github.genichimaruo.singulo.android.ShiftAndroid;
import io.github.genichimaruo.singulo.android.ScytheAndroid;
import io.github.genichimaruo.singulo.android.SaberAndroid;
import io.github.genichimaruo.singulo.android.WhipAndroid;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * 遺構のアンドロイドの体（3体で共通。武器だけ型ごとに違う）。プレイヤーより少し小さい女の子の形。
 *
 * <p>頭は大きめ（幅8・高さ8）、髪は頭を包む殻（前髪・横・後ろ）と、背中まで伸びる後ろ髪、長さの違う左右のひと房（左が長い）、
 * 左上のサイドテール、アホ毛。右のこめかみには共通の目印のセンサーの羽。胴は細く、胸に陶磁の板、腰にスカート
 * （前後左右の4枚と、右だけ長い垂れ）。背中に小さなスラスター2つ。右腕は肩当てと太い籠手（光刃型は刃が付く）。
 *
 * <p>テクスチャは 128×64。配置は tools/gen_data.py の ANDROID_PARTS と同じ。
 */
public class AndroidModel extends HierarchicalModel<RuinAndroid> {
    public static final ModelLayerLocation BLADE_LAYER = new ModelLayerLocation(Singulo.id("blade_android"), "main");
    public static final ModelLayerLocation WHIP_LAYER = new ModelLayerLocation(Singulo.id("whip_android"), "main");
    public static final ModelLayerLocation SABER_LAYER = new ModelLayerLocation(Singulo.id("saber_android"), "main");
    public static final ModelLayerLocation AXE_LAYER = new ModelLayerLocation(Singulo.id("axe_android"), "main");
    public static final ModelLayerLocation BIT_LAYER = new ModelLayerLocation(Singulo.id("bit_android"), "main");
    public static final ModelLayerLocation GUNNER_LAYER = new ModelLayerLocation(Singulo.id("gunner_android"), "main");
    public static final ModelLayerLocation KATANA_LAYER = new ModelLayerLocation(Singulo.id("katana_android"), "main");
    public static final ModelLayerLocation SPARK_LAYER = new ModelLayerLocation(Singulo.id("spark_android"), "main");
    public static final ModelLayerLocation SHIFT_LAYER = new ModelLayerLocation(Singulo.id("shift_android"), "main");
    public static final ModelLayerLocation SCYTHE_LAYER = new ModelLayerLocation(Singulo.id("scythe_android"), "main");
    public static final ModelLayerLocation MEDIC_LAYER = new ModelLayerLocation(Singulo.id("medic_android"), "main");

    final ModelPart root;
    final ModelPart hips;
    final ModelPart torso;
    final ModelPart head;
    final ModelPart backHair;
    final ModelPart sideLockL;
    final ModelPart sideLockR;
    final ModelPart ponytail;
    final ModelPart ahoge;
    final ModelPart skirtFront;
    final ModelPart skirtBack;
    final ModelPart skirtLeft;
    final ModelPart skirtRight;
    final ModelPart skirtTail;
    final ModelPart armL;
    final ModelPart forearmL;
    final ModelPart armR;
    final ModelPart forearmR;
    final ModelPart legL;
    final ModelPart shinL;
    final ModelPart legR;
    final ModelPart shinR;
    /** 光刃型の刃（なければ null）。半透明で光るので、本体とは別に描く。 */
    final ModelPart blade;
    /** 鞭型の柄（なければ null）。鞭そのものは描画で伸ばす。 */
    final ModelPart whipHandle;
    /** 光剣型の柄（なければ null）。光の刀身は描画で出す（柄の +Y の向き）。 */
    final ModelPart hilt;
    /** 斧型の握り（なければ null。箱は持たない）。+Y が柄の先（斧頭）の向き。斧そのものは描画で出す。 */
    final ModelPart axeGrip;
    /** 大鎌型の握り（なければ null。箱は持たない）。+Y が柄の先、+X が刃の先の向き。大鎌は描画で出す（{@link ScytheGear}）。 */
    final ModelPart scytheGrip;
    /** 今の絵の大鎌の向き（胴の座標）と、左手が柄を握る所・その強さ（{@link ScytheRig.Grasp}）。 */
    private final org.joml.Quaternionf scytheAim = new org.joml.Quaternionf();
    private float scytheLeftAt, scytheLeftHold;
    /** ビット型の短剣の握り（なければ null。箱は持たない）。+Y が刃の向き。 */
    final ModelPart daggerGrip;
    /** 射撃型の銃の握り（なければ null。箱は持たない）。+Y が銃身の向き、+Z が握りの下の向き。銃は描画で出す。 */
    final ModelPart gunGrip;
    /** 刀型の刀の握り（なければ null。箱は持たない）。+Y が刀身の向き、+Z が刃の向き。刀は描画で出す。 */
    final ModelPart katanaGrip;
    /** 刀型の左手の握り（紅一閃で、背中の紅い刀を持つ）。 */
    final ModelPart katanaGripL;
    static final float KATANA_GRIP_TO_GUARD = 0.14F;
    private final KatanaRig katanaRig;
    /** サイドテールと長い房のある側（+1 は体の左、-1 は右）。髪の揺れの向きに使う。 */
    final float hairSide;
    /** 装甲板を積んだときだけ見える、胸の銀の板と左肩の小さな肩当て（さりげなく）。 */
    final ModelPart armorChest;
    final ModelPart armorPad;
    /** 胸の陶磁の板（胴まで覆う服の間は隠す）。 */
    final ModelPart chest;
    /** 右の肩当て（改良の段数の印を描く場所）。 */
    final ModelPart padR;
    /** バックパックアップグレードを積んだときの、背中のバックパックと肩ひも（背中のスラスターの代わりに付く）。 */
    final ModelPart backpack;
    final ModelPart strapL;
    final ModelPart strapR;
    final ModelPart thrusterL;
    final ModelPart thrusterR;
    /** バッテリーアップグレードの数だけ、腰の後ろ（スカートの上）に付くバッテリーパック。 */
    /** 放電型の腰の機械の取り付け位置（腰の後ろ。ほかの型は null）。機械・籠手・ケーブルは描画で出す。 */
    final ModelPart sparkUnit;
    /** 換装型の尾の付け根（腰の後ろ。ほかの型は null）。尾・道具・狐の耳は描画で出す（{@link ShiftGear}）。 */
    final ModelPart shiftTail;
    final ModelPart batteryL;
    final ModelPart batteryR;

    public AndroidModel(ModelPart root) {
        this.root = root;
        this.hips = root.getChild("hips");
        this.torso = hips.getChild("torso");
        this.head = torso.getChild("head");
        this.backHair = head.getChild("back_hair");
        this.sideLockL = head.getChild("side_lock_l");
        this.sideLockR = head.getChild("side_lock_r");
        this.ponytail = head.getChild("ponytail");
        this.ahoge = head.getChild("ahoge");
        this.skirtFront = hips.getChild("skirt_front");
        this.skirtBack = hips.getChild("skirt_back");
        this.skirtLeft = hips.getChild("skirt_left");
        this.skirtRight = hips.getChild("skirt_right");
        this.skirtTail = hips.getChild("skirt_tail");
        this.armL = torso.getChild("arm_l");
        this.forearmL = armL.getChild("forearm_l");
        this.armR = torso.getChild("arm_r");
        this.forearmR = armR.getChild("forearm_r");
        this.legL = root.getChild("leg_l");
        this.shinL = legL.getChild("shin_l");
        this.legR = root.getChild("leg_r");
        this.shinR = legR.getChild("shin_r");
        this.blade = forearmR.hasChild("blade") ? forearmR.getChild("blade") : null;
        this.whipHandle = forearmR.hasChild("whip_handle") ? forearmR.getChild("whip_handle") : null;
        this.hilt = forearmR.hasChild("hilt") ? forearmR.getChild("hilt") : null;
        this.axeGrip = forearmR.hasChild("axe_grip") ? forearmR.getChild("axe_grip") : null;
        this.scytheGrip = forearmR.hasChild("scythe_grip") ? forearmR.getChild("scythe_grip") : null;
        this.daggerGrip = forearmR.hasChild("dagger_grip") ? forearmR.getChild("dagger_grip") : null;
        this.gunGrip = forearmR.hasChild("gun_grip") ? forearmR.getChild("gun_grip") : null;
        this.katanaGrip = forearmR.hasChild("katana_grip") ? forearmR.getChild("katana_grip") : null;
        this.katanaGripL = forearmL.hasChild("katana_grip_l") ? forearmL.getChild("katana_grip_l") : null;
        this.katanaRig = katanaGrip == null ? null : new KatanaRig(this, hips.getChild("hip_saya"), torso.getChild("back_saya"));
        this.hairSide = ponytail.getInitialPose().x > 0 ? 1 : -1;
        this.chest = torso.getChild("chest");
        this.armorChest = torso.getChild("armor_chest");
        this.armorPad = armL.getChild("armor_pad");
        this.padR = armR.getChild("pad_r");
        this.backpack = torso.getChild("backpack");
        this.strapL = torso.getChild("strap_l");
        this.strapR = torso.getChild("strap_r");
        this.thrusterL = torso.getChild("thruster_l");
        this.thrusterR = torso.getChild("thruster_r");
        this.sparkUnit = hips.hasChild("spark_unit") ? hips.getChild("spark_unit") : null;
        this.shiftTail = hips.hasChild("shift_tail") ? hips.getChild("shift_tail") : null;
        this.batteryL = skirtBack.getChild("battery_l");
        this.batteryR = skirtBack.getChild("battery_r");
    }

    private static CubeListBuilder cube(int u, int v, float x, float y, float z, int w, int h, int d, CubeDeformation def) {
        return CubeListBuilder.create().texOffs(u, v).addBox(x, y, z, w, h, d, def);
    }

    private static CubeListBuilder cube(int u, int v, float x, float y, float z, int w, int h, int d) {
        return cube(u, v, x, y, z, w, h, d, CubeDeformation.NONE);
    }

    private static CubeDeformation def(float g) {
        return new CubeDeformation(g);
    }

    private static CubeDeformation def(float x, float y, float z) {
        return new CubeDeformation(x, y, z);
    }

    public static LayerDefinition createLayer(AndroidRenderer.Variant variant) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition hips = root.addOrReplaceChild("hips", cube(32, 16, -3.5F, -3, -2, 7, 3, 4), PartPose.offset(0, 12, 0));
        // スカート（前・後ろ・左右と、右だけ長い垂れ）
        hips.addOrReplaceChild("skirt_front", cube(54, 16, -4, 0, -0.5F, 8, 5, 1, def(0, 0, -0.2F)),
                PartPose.offsetAndRotation(0, -2, -2.0F, -0.22F, 0, 0));
        PartDefinition skirtBack = hips.addOrReplaceChild("skirt_back", cube(72, 16, -4, 0, -0.5F, 8, 6, 1, def(0, 0, -0.2F)),
                PartPose.offsetAndRotation(0, -2, 2.0F, 0.28F, 0, 0));
        // バッテリーパック（スカートの後ろの面に、左右1つずつ。スカートと一緒に揺れる）
        skirtBack.addOrReplaceChild("battery_l", cube(16, 54, -1, -0.2F, 0.35F, 2, 3, 2, def(-0.05F)), PartPose.offset(2.3F, 0, 0));
        skirtBack.addOrReplaceChild("battery_r", CubeListBuilder.create().texOffs(16, 54).mirror()
                .addBox(-1, -0.2F, 0.35F, 2, 3, 2, def(-0.05F)), PartPose.offset(-2.3F, 0, 0));
        hips.addOrReplaceChild("skirt_left", cube(90, 16, -0.5F, 0, -2.5F, 1, 5, 5, def(-0.2F, 0, 0)),
                PartPose.offsetAndRotation(3.5F, -2, 0, 0, 0, -0.28F));
        hips.addOrReplaceChild("skirt_right", CubeListBuilder.create().texOffs(90, 16).mirror().addBox(-0.5F, 0, -2.5F, 1, 5, 5, def(-0.2F, 0, 0)),
                PartPose.offsetAndRotation(-3.5F, -2, 0, 0, 0, 0.28F));
        hips.addOrReplaceChild("skirt_tail", cube(102, 16, -0.5F, 0, -1.5F, 1, 8, 3, def(-0.25F, 0, 0)),
                PartPose.offsetAndRotation(-3.3F, -2, 1.2F, 0.25F, 0, 0.22F));

        PartDefinition torso = hips.addOrReplaceChild("torso", cube(0, 16, -3, -8, -1.5F, 6, 8, 3), PartPose.offset(0, -3, 0));
        torso.addOrReplaceChild("chest", cube(18, 16, -3, -7, -2.3F, 6, 3, 1, def(-0.3F, 0, -0.15F)), PartPose.ZERO);
        // 装甲板: 胸の板にかぶせる薄い銀の板（胸の板より少しだけ大きい）
        torso.addOrReplaceChild("armor_chest", cube(110, 40, -3, -7, -2.3F, 6, 3, 1, def(-0.12F, 0.12F, 0.06F)), PartPose.ZERO);
        torso.addOrReplaceChild("neck", cube(114, 0, -1, -1, -1, 2, 2, 2, def(-0.15F)), PartPose.offset(0, -8, 0));
        // バックパック（背中から少し離して背負う）と、背中の小物入れ、肩ひも
        PartDefinition backpack = torso.addOrReplaceChild("backpack", cube(16, 44, -3, -7, 0, 6, 6, 3), PartPose.offset(0, 0, 1.6F));
        backpack.addOrReplaceChild("pocket", cube(36, 44, -2, -4, 2.9F, 4, 3, 1, def(-0.05F)), PartPose.ZERO);
        torso.addOrReplaceChild("strap_l", cube(48, 44, -0.5F, -8.5F, -2, 1, 1, 4, def(-0.1F)), PartPose.offset(2.1F, 0, 0));
        torso.addOrReplaceChild("strap_r", CubeListBuilder.create().texOffs(48, 44).mirror()
                .addBox(-0.5F, -8.5F, -2, 1, 1, 4, def(-0.1F)), PartPose.offset(-2.1F, 0, 0));
        for (int side = 0; side < 2; side++) {
            float x = side == 0 ? 1.6F : -1.6F;
            CubeListBuilder b = CubeListBuilder.create().texOffs(0, 48);
            if (side == 1) {
                b.mirror();
            }
            torso.addOrReplaceChild(side == 0 ? "thruster_l" : "thruster_r", b.addBox(-1, 0, 0, 2, 3, 2, def(-0.1F)),
                    PartPose.offsetAndRotation(x, -6.5F, 1.3F, 0.3F, 0, side == 0 ? -0.12F : 0.12F));
        }

        // 頭と髪
        PartDefinition head = torso.addOrReplaceChild("head", cube(0, 0, -4, -8, -3.5F, 8, 8, 7), PartPose.offset(0, -8, 0));
        head.addOrReplaceChild("hair", cube(30, 0, -4, -8, -3.5F, 8, 8, 7, def(0.45F)), PartPose.ZERO);
        head.addOrReplaceChild("back_hair", cube(60, 0, -4.5F, 0, -1, 9, 9, 2, def(0, 0, -0.3F)),
                PartPose.offsetAndRotation(0, -6.5F, 3.4F, 0.12F, 0, 0));
        // 長い房とサイドテールの側（光刃型などは左、鞭型・ビット型は右。side_lock_l は長い房、side_lock_r は短い房）
        float m = variant.mirror ? -1 : 1;
        head.addOrReplaceChild("side_lock_l", cube(82, 0, -0.5F, 0, -1, 1, 8, 2, def(-0.1F)),
                PartPose.offsetAndRotation(4.4F * m, -5, -2, 0, 0, -0.05F * m));
        head.addOrReplaceChild("side_lock_r", cube(88, 0, -0.5F, 0, -1, 1, 4, 2, def(-0.1F)),
                PartPose.offsetAndRotation(-4.4F * m, -5, -2, 0, 0, 0.05F * m));
        head.addOrReplaceChild("ponytail", cube(94, 0, -1, 0, -1, 2, 7, 2, def(-0.1F)),
                PartPose.offsetAndRotation(4.1F * m, -7, 2, 0.25F, 0, -0.45F * m));
        // アホ毛（横から見てコの字。薄い板だが厚みを持たせ、表裏が重ならないように）
        head.addOrReplaceChild("ahoge", cube(10, 48, -0.5F, -3, -1, 1, 3, 2, def(-0.35F, 0, 0)),
                PartPose.offsetAndRotation(0.5F, -8.2F, -0.5F, 0, 0.5F, 0.15F));
        head.addOrReplaceChild("fin", cube(106, 0, -0.5F, -1.5F, -1.5F, 1, 3, 3, def(-0.2F, 0, 0)),
                PartPose.offsetAndRotation(-4.45F, -5.5F, 0.5F, -0.45F, 0, 0));

        // 腕（左はふつう、右は肩当てと籠手）
        PartDefinition armL = torso.addOrReplaceChild("arm_l", cube(48, 32, -1, -0.5F, -1, 2, 5, 2, def(-0.05F)),
                PartPose.offsetAndRotation(4, -7.5F, 0, 0, 0, -0.08F));
        // 前腕は上腕より少し細く: 同じ太さだと、肘を曲げたとき両方の横の面が同じ平面で重なり、肘の光る線がちらつく
        armL.addOrReplaceChild("forearm_l", cube(64, 32, -1, 0, -1, 2, 5, 2, def(-0.1F)), PartPose.offset(0, 4.5F, 0));
        // 装甲板: 左肩の小さな肩当て（右の肩当てより薄い）
        armL.addOrReplaceChild("armor_pad", cube(110, 46, -1, -1.2F, -2, 3, 1, 4, def(0.02F, -0.1F, -0.1F)),
                PartPose.rotation(0, 0, -0.15F));
        PartDefinition armR = torso.addOrReplaceChild("arm_r", cube(56, 32, -1, -0.5F, -1, 2, 5, 2, def(-0.05F)),
                PartPose.offsetAndRotation(-4, -7.5F, 0, 0, 0, 0.12F));
        armR.addOrReplaceChild("pad_r", cube(84, 32, -2, -1.5F, -2, 3, 2, 4, def(0.05F)), PartPose.rotation(0, 0, 0.15F));
        PartDefinition forearmR = armR.addOrReplaceChild("forearm_r", cube(72, 32, -1.5F, 0, -1.5F, 3, 5, 3, def(-0.1F)),
                PartPose.offset(0, 4.5F, 0));
        if (variant == AndroidRenderer.Variant.BLADE) {
            PartDefinition blade = forearmR.addOrReplaceChild("blade", cube(98, 32, -0.5F, 0, -1, 1, 13, 2, def(-0.3F, 0, -0.15F)),
                    PartPose.offset(-1.55F, -1, 0)); // 籠手の面と重ならないよう、わずかに食い込ませる
            // 先端は刃の中へ少し食い込ませ、細くする（刃の面と同じ所に面が重なると、ちらつくので）
            blade.addOrReplaceChild("blade_tip", cube(104, 32, -0.5F, 12.5F, -0.5F, 1, 2, 1, def(-0.32F, 0, -0.1F)), PartPose.ZERO);
        }
        if (variant == AndroidRenderer.Variant.SABER) {
            // 光剣の柄（握った手から前へ。+Y が刀身の向き）と、鍔
            PartDefinition hilt = forearmR.addOrReplaceChild("hilt", cube(114, 32, -0.5F, -1.5F, -0.5F, 1, 4, 1, def(-0.05F)),
                    PartPose.offsetAndRotation(0, 4.4F, -0.2F, -Mth.HALF_PI, 0, 0));
            hilt.addOrReplaceChild("guard", cube(118, 32, -1.5F, 2.5F, -0.5F, 3, 1, 1, def(-0.1F)), PartPose.ZERO);
        }
        if (variant == AndroidRenderer.Variant.AXE) {
            // 両手斧の握り（手の中。柄は前上がりに傾けて持つ）
            forearmR.addOrReplaceChild("axe_grip", CubeListBuilder.create(), PartPose.offsetAndRotation(0, 4.4F, -0.2F, -2.3F, 0, 0));
        }
        if (variant == AndroidRenderer.Variant.SCYTHE) {
            // 大鎌の握り（手の中。向きは持ち方から毎フレーム決める: ScytheRig）
            forearmR.addOrReplaceChild("scythe_grip", CubeListBuilder.create(), PartPose.offset(0, 4.4F, -0.2F));
        }
        if (variant == AndroidRenderer.Variant.GUNNER) {
            // 銃の握り（手の中。構えていないときは、銃口を足元へ向けて下げて持つ。人や前の物に向けない）
            forearmR.addOrReplaceChild("gun_grip", CubeListBuilder.create(), PartPose.offsetAndRotation(0, 4.4F, -0.2F, 0.15F, 0, 0));
        }
        if (variant == AndroidRenderer.Variant.KATANA) {
            // 刀の握り（手から前へ。刃は下向き）。右手は腰の刀、左手は紅一閃で背中の紅い刀。刀身と鞘は描画で出す
            forearmR.addOrReplaceChild("katana_grip", CubeListBuilder.create(), PartPose.offsetAndRotation(0, 4.4F, 0, -Mth.HALF_PI, 0, 0));
            armL.getChild("forearm_l").addOrReplaceChild("katana_grip_l", CubeListBuilder.create(),
                    PartPose.offsetAndRotation(0, 4.4F, 0, -Mth.HALF_PI, 0, 0));
            hips.addOrReplaceChild("hip_saya", CubeListBuilder.create(),
                    PartPose.offsetAndRotation(4.55F, -3.35F, -1.1F, 73 * Mth.DEG_TO_RAD, 34 * Mth.DEG_TO_RAD, 0));
            torso.addOrReplaceChild("back_saya", CubeListBuilder.create(),
                    PartPose.offsetAndRotation(3.8F, -8.2F, 4.5F, 3 * Mth.DEG_TO_RAD, 0, 42 * Mth.DEG_TO_RAD));
        }
        if (variant == AndroidRenderer.Variant.SPARK) {
            // 腰の機械（背中の腰に背負う蓄電・発電の機械）の取り付け位置。+Z が外側（後ろ）
            hips.addOrReplaceChild("spark_unit", CubeListBuilder.create(), PartPose.offset(0, -2.6F, 2.15F));
        }
        if (variant == AndroidRenderer.Variant.SHIFT) {
            // 尾の付け根（腰の後ろ、スカートの上）。+Z が外側（後ろ）
            hips.addOrReplaceChild("shift_tail", CubeListBuilder.create(), PartPose.offset(0, -1.6F, 2.4F));
        }
        if (variant == AndroidRenderer.Variant.BIT) {
            // 短剣の握り（手から前へ）
            forearmR.addOrReplaceChild("dagger_grip", CubeListBuilder.create(), PartPose.offsetAndRotation(0, 4.4F, -0.2F, -Mth.HALF_PI, 0, 0));
        }
        if (variant == AndroidRenderer.Variant.WHIP) {
            // 鞭の柄（握った手から下へ）
            forearmR.addOrReplaceChild("whip_handle", cube(110, 32, -0.5F, 0, -0.5F, 1, 4, 1, def(-0.05F)),
                    PartPose.offsetAndRotation(0, 4.2F, -0.6F, -0.35F, 0, 0));
        }

        // 脚（太ももは左右で違う絵。左は黒いニーハイ、右は素肌にガーター）
        PartDefinition legL = root.addOrReplaceChild("leg_l", cube(0, 32, -1.5F, 0, -1.5F, 3, 6, 3, def(-0.1F, 0, -0.1F)),
                PartPose.offset(1.6F, 12, 0));
        legL.addOrReplaceChild("shin_l", cube(24, 32, -1.5F, 0, -1.5F, 3, 6, 3, def(-0.05F)), PartPose.offset(0, 6, 0));
        PartDefinition legR = root.addOrReplaceChild("leg_r", cube(12, 32, -1.5F, 0, -1.5F, 3, 6, 3, def(-0.1F, 0, -0.1F)),
                PartPose.offset(-1.6F, 12, 0));
        legR.addOrReplaceChild("shin_r", cube(36, 32, -1.5F, 0, -1.5F, 3, 6, 3, def(-0.05F)), PartPose.offset(0, 6, 0));
        return LayerDefinition.create(mesh, 128, 64);
    }

    @Override
    public ModelPart root() {
        return root;
    }

    /** 装甲の部品を、親の変形をたどって描く（エンチャントの光沢を重ねるため）。 */
    void renderArmor(PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc, int light, int overlay) {
        pose.pushPose();
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        armorChest.render(pose, vc, light, overlay);
        armL.translateAndRotate(pose);
        armorPad.render(pose, vc, light, overlay);
        pose.popPose();
    }

    /** 頭までの変形を pose に積む（頭の装飾）。 */
    void toHead(PoseStack pose) {
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        head.translateAndRotate(pose);
    }

    /** 後ろ髪までの変形（リボンの垂れを、髪の角度に合わせて髪の外側に沿わせる）。 */
    void toBackHair(PoseStack pose) {
        toHead(pose);
        backHair.translateAndRotate(pose);
    }

    /** スカートの後ろの面までの変形（腰リボンの垂れを、スカートの角度に合わせて沿わせる）。 */
    void toSkirtBack(PoseStack pose) {
        toHips(pose);
        skirtBack.translateAndRotate(pose);
        pose.translate(0, -room.lift() / 16, room.bow() / 16);
    }

    /** 着ている服のぶん、腰の装飾を外へずらす量。 */
    AndroidOutfit.Room room = AndroidOutfit.Room.NONE;
    /** 腰にベルトを巻く装飾を着けている（服の腰のリボンをしまう）。 */
    boolean belted;
    /** 首に巻く装飾を着けているか（服の襟は、その場所を空ける）。 */
    boolean collared;

    /** スカートの前の面までの変形（エプロンを、スカートの角度に合わせて沿わせる。服を着ていれば、その布の外）。 */
    void toSkirtFront(PoseStack pose) {
        toHips(pose);
        skirtFront.translateAndRotate(pose);
        pose.translate(0, -room.lift() / 16, -room.front() / 16);
    }

    /** 胴までの変形（背中の装飾）。 */
    void toTorso(PoseStack pose) {
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
    }

    /** 背負ったバックパックまでの変形（スラスターのノズルを付けるため）。 */
    void toBackpack(PoseStack pose) {
        toTorso(pose);
        backpack.translateAndRotate(pose);
    }

    /** すねまでの変形（かかとのスラスターを付けるため）。 */
    void toShin(PoseStack pose, boolean left) {
        root.translateAndRotate(pose);
        (left ? legL : legR).translateAndRotate(pose);
        (left ? shinL : shinR).translateAndRotate(pose);
    }

    /** 腰までの変形（腰の装飾）。 */
    void toHips(PoseStack pose) {
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
    }

    /** 腰の横（スカートの左右の面）までの変形を pose に積む（タンクを描くため）。 */
    void toHipSide(PoseStack pose, boolean left) {
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
        hips.getChild(left ? "skirt_left" : "skirt_right").translateAndRotate(pose);
    }

    /** 左手の先までの変形を pose に積む（ソーラーパネルを出すため）。 */
    void toLeftHand(PoseStack pose) {
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        armL.translateAndRotate(pose);
        forearmL.translateAndRotate(pose);
        pose.translate(0, 5 / 16F, 0);
    }

    /** 上腕までの変形を pose に積む（装甲板のエネルギーシールドを描くため）。 */
    void toArm(PoseStack pose, boolean left) {
        toTorso(pose);
        (left ? armL : armR).translateAndRotate(pose);
    }

    /** 右の肩当てまでの変形を pose に積む（改良の段数の印を描くため）。 */
    void toRightPad(PoseStack pose) {
        toArm(pose, false);
        padR.translateAndRotate(pose);
    }

    /** 太ももまでの変形を pose に積む（装甲板のエネルギーシールドを描くため）。 */
    void toLeg(PoseStack pose, boolean left) {
        root.translateAndRotate(pose);
        (left ? legL : legR).translateAndRotate(pose);
    }

    /** 右の前腕までの変形を pose に積む（放電型の右の籠手を描くため）。 */
    void toRightForearm(PoseStack pose) {
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        armR.translateAndRotate(pose);
        forearmR.translateAndRotate(pose);
    }

    /** 換装型の尾の付け根までの変形を pose に積む（+Z が外側＝後ろ、+Y が下、-X が体の右）。 */
    void toShiftTail(PoseStack pose) {
        toHips(pose);
        shiftTail.translateAndRotate(pose);
    }

    /** 放電型の腰の機械までの変形を pose に積む（+Z が外側）。 */
    void toSparkUnit(PoseStack pose) {
        toHips(pose);
        sparkUnit.translateAndRotate(pose);
    }

    /** 左の前腕までの変形を pose に積む（刀型が左手に持つ、背中の紅い刀を描くため）。 */
    void toLeftForearm(PoseStack pose) {
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        armL.translateAndRotate(pose);
        forearmL.translateAndRotate(pose);
    }

    /** 鯉口（+Yが鞘の奥）と、刀を引く手の柄の中心。鞘引きも腕の動きも同じ座標で描画する。 */
    void toKatanaMouth(PoseStack pose, boolean crimson) {
        if (crimson) {
            toTorso(pose);
        } else {
            toHips(pose);
        }
        katanaRig.mouth(crimson).translateAndRotate(pose);
    }

    void toKatanaHand(PoseStack pose, boolean crimson) {
        if (crimson) {
            toLeftForearm(pose);
            katanaGripL.translateAndRotate(pose);
        } else {
            toBlade(pose);
            katanaGrip.translateAndRotate(pose);
        }
    }

    /** 柄の先（鞭の付け根）までの変形を pose に積む。 */
    void toWhip(PoseStack pose) {
        toBlade(pose);
        whipHandle.translateAndRotate(pose);
        pose.translate(0, 4 / 16F, 0);
    }

    /** 刃までの親の変形を pose に積む（刃を別に描くため）。 */
    void toBlade(PoseStack pose) {
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        armR.translateAndRotate(pose);
        forearmR.translateAndRotate(pose);
    }

    // ------------------------------------------------------------------ 動き

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float easeOut(float x) {
        x = Mth.clamp(x, 0, 1);
        return 1 - (1 - x) * (1 - x) * (1 - x);
    }

    // LivingEntityRenderer gives prepareMobModel the exact fraction. Its subsequent setupAnim call
    // supplies age as a single float, which can no longer carry that fraction in a long-lived world.
    private RuinAndroid preparedEntity;
    private float preparedPartialTick;

    @Override
    public void prepareMobModel(RuinAndroid android, float limbSwing, float limbSwingAmount, float partialTick) {
        super.prepareMobModel(android, limbSwing, limbSwingAmount, partialTick);
        preparedEntity = android;
        preparedPartialTick = partialTick;
    }

    @Override
    public void setupAnim(RuinAndroid android, float limbSwing, float limbSwingAmount, float age, float netHeadYaw, float headPitch) {
        float pt = preparedEntity == android && age == android.tickCount + preparedPartialTick
                ? preparedPartialTick : age - android.tickCount;
        preparedEntity = null;
        if (parts == null) parts = root.getAllParts().toArray(ModelPart[]::new);
        float t = android.stateTime(pt);
        pose(android, limbSwing, limbSwingAmount, age, netHeadYaw, headPitch, t, pt);
        int contact = switch (android.state()) {
            case BitAndroid.STATE_STAB, SaberAndroid.STATE_WAVE -> 6;
            case WhipAndroid.STATE_BIND -> WhipAndroid.BIND_THROW;
            case KatanaAndroid.STATE_STEP -> 3;
            default -> -1;
        };
        // Cross the authored cuts during anticipation. Both poses use this frame's walk, look and secondary motion.
        if (contact >= 0 && t > contact - 2 && t < contact) {
            anticipation = storePose(anticipation);
            pose(android, limbSwing, limbSwingAmount, age, netHeadYaw, headPitch, contact, pt);
            blendFrom(anticipation, ease((t - contact + 2) / 2));
        }
        blend(android, limbSwingAmount, pt, t);
        holdSideLocks(android);
        clearShoulders(android);
        if (wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "space_helmet")) {
            tuckHair();
        }
    }

    /** ヘルメットの丸い窓の中に髪を収める: サイドテールは頭の横へ短くたたみ、横の房は首の輪の上で終える。大きな動きでも窓を突き抜けない。 */
    private void tuckHair() {
        ponytail.x = 4.0F * hairSide;
        ponytail.y = -6.9F;
        ponytail.z = 1.6F;
        ponytail.xRot = 0.06F;
        ponytail.zRot = -0.05F * hairSide;
        ponytail.yScale = 0.72F;
        for (ModelPart lock : new ModelPart[] {sideLockL, sideLockR}) {
            lock.xRot = 0;
            lock.zRot = lock.getInitialPose().zRot;
        }
        sideLockL.yScale = 0.62F;
        ahoge.yScale = 0.75F;
    }

    /** バイザーやヘッドホンが横の髪を押さえる: 髪が大きくなびく動きでも、こめかみの機械や耳当てを突き抜けない。 */
    private void holdSideLocks(RuinAndroid android) {
        if (!wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE, "visor")
                && !wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "headphones")) {
            return;
        }
        for (ModelPart lock : new ModelPart[] {sideLockL, sideLockR}) {
            float rest = lock.getInitialPose().zRot;
            lock.xRot = Mth.clamp(lock.xRot, -0.12F, 0.1F);
            lock.zRot = Mth.clamp(lock.zRot, rest - 0.04F, rest + 0.04F);
        }
    }

    /**
     * 着けた物が、体とぶつからない姿勢にそろえる: 顔の装飾は、肩越しに見下ろすと肩当てに刺さるので、横を向くほど見下ろす角度を抑えて
     * 肩を下げる。肩を覆う布の下では、角の張った肩当てを小さくする。すその広い服では、力なく垂らした腕を少し開く。
     */
    private void clearShoulders(RuinAndroid android) {
        room = AndroidOutfit.Room.of(android);
        belted = switch (android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST)) {
            case "tool_pouch", "test_tube_belt", "strawberry_pochette", "apron" -> true;
            default -> false;
        };
        String back = android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK);
        boolean collar = back.equals("ruffle_collar") || back.equals("scarf");
        collared = collar || switch (back) {
            case "starry_capelet", "necktie", "diamond_necklace", "bell_choker" -> true;
            default -> false;
        };
        String hat = android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD);
        padR.skipDraw = back.equals("starry_capelet");                     // 布の下に隠れる（改良の印も、布の中へ収める）
        if (padR.skipDraw) {
            padR.xScale = padR.yScale = padR.zScale = 0.5F;
        } else if (collar || hat.equals("twin_tails")) {
            padR.xScale = padR.zScale = 0.78F;
            padR.yScale = 0.9F;
            padR.y += collar ? 1.5F : 0.8F;
        }
        AndroidOutfit outfit = AndroidOutfit.of(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT));
        boolean dressed = outfit != null;
        if (dressed) {
            legL.x += outfit.stance;
            legR.x -= outfit.stance;
        }
        if (dressed || collar || padR.skipDraw) {
            restOnShoulder(sideLockL, 8);
            restOnShoulder(sideLockR, 4);
        }
        // 右肩のひよこと同じ側のサイドテールは、ひよこの後ろへ流す
        if (back.equals("shoulder_chick") && hairSide < 0) {
            ponytail.z = Math.max(ponytail.z, 3);
            ponytail.xRot = Math.max(ponytail.xRot, 0.25F + Math.max(0, head.xRot));
        }
        // 斧は、広いつばに柄が当たらないよう、右の外へ傾けて持つ（構えている間はそのまま）
        int state = android.state();
        if (axeGrip != null && AndroidDecorations.wideOnHead(hat) && (state == RuinAndroid.STATE_LOW_POWER || state == RuinAndroid.STATE_RESTING
                || state == RuinAndroid.STATE_SIT || state == RuinAndroid.STATE_SIT_GROUND || state == RuinAndroid.STATE_MINING)) {
            ScytheRig.point(armR, forearmR, axeGrip, new org.joml.Vector3f(-0.75F, -0.5F, -0.45F).normalize());
        }
        if (AndroidDecorations.coversEyes(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE))) {
            float over = Mth.clamp(Math.abs(Mth.sin(head.yRot)) * 1.5F, 0, 1);
            if (head.xRot > 0.02F) head.xRot = Mth.lerp(over, head.xRot, 0.02F);
            padR.y += 0.9F * over * (collar ? 0 : 1);
            padR.x -= 0.5F * over;
        }
        if (state == RuinAndroid.STATE_LOW_POWER && dressed) {
            armL.zRot = Math.min(armL.zRot, -0.2F);
            armR.zRot = Math.max(armR.zRot, 0.2F);
        }
    }

    /** 長さ length の横の髪を、先が同じ側の腕や袖に刺さらない長さに縮める（腕を上げた動きでは、髪は肩に載って止まる）。 */
    private void restOnShoulder(ModelPart lock, float length) {
        ModelPart arm = lock.x > 0 ? armL : armR;
        org.joml.Vector3f from = new org.joml.Vector3f(lock.x, lock.y, lock.z), way = new org.joml.Vector3f(0, 1, 0).rotateX(lock.xRot).rotateY(lock.yRot).rotateZ(lock.zRot);
        org.joml.Vector3f axis = new org.joml.Vector3f(0, 1, 0).rotateX(arm.xRot).rotateY(arm.yRot).rotateZ(arm.zRot);
        from.rotateX(head.xRot).rotateY(head.yRot).rotateZ(head.zRot).add(head.x, head.y, head.z);
        way.rotateX(head.xRot).rotateY(head.yRot).rotateZ(head.zRot);
        float free = length;
        for (float at = 0.35F * length; at <= length; at += 0.25F) {
            float x = from.x + way.x * at - arm.x, y = from.y + way.y * at - arm.y, z = from.z + way.z * at - arm.z;
            float along = Mth.clamp(x * axis.x + y * axis.y + z * axis.z, 0, 4.5F);
            x -= axis.x * along;
            y -= axis.y * along;
            z -= axis.z * along;
            if (x * x + y * y + z * z < 1.95F * 1.95F) {
                free = at;
                break;
            }
        }
        lock.yScale = free / length;
    }

    private static boolean wears(RuinAndroid android, int part, String style) {
        return android.decor(part).getItem() instanceof io.github.genichimaruo.singulo.android.AndroidAccessoryItem acc
                && acc.style().equals(style);
    }

    // ------------------------------------------------------------------ 動きのつなぎ

    /** 個体ごとの、動きのつなぎの記録（前の絵の姿勢と、つなぎ始めの姿勢）。 */
    private static final class Blend {
        float[] last;
        float[] from;
        int key = Integer.MIN_VALUE;
        double start;
        float duration;
        /** 大鎌の向き（胴の座標）。角度ごとではなく、向きのままつなぐ。 */
        org.joml.Quaternionf lastAim, fromAim;
        double lastAge = Double.NEGATIVE_INFINITY;
        /** 足を床へ合わせている割合（{@link #plantFeet}）。 */
        float footing;
    }

    private final java.util.Map<RuinAndroid, Blend> blends = new java.util.WeakHashMap<>();
    private final java.util.Map<RuinAndroid, Blend> menuBlends = new java.util.WeakHashMap<>();
    private ModelPart[] parts;
    private float[] anticipation;

    /** 姿勢を決める区切り（行動の状態と、状態を変えずに姿勢だけ変わる条件）。これが変わったらつなぐ。 */
    private int poseKey(RuinAndroid android) {
        int flags = (!android.printed() ? 1 : 0) | (android.dozing() ? 2 : 0) | (android.showsHeldDecor() ? 4 : 0)
                | (android instanceof io.github.genichimaruo.singulo.android.BitAndroid bit && bit.deployed() > 0 ? 8 : 0)
                | (axeGrip != null && axeOneHanded(android) ? 16 : 0)
                | (android.state() == RuinAndroid.STATE_IDLE && android instanceof KatanaAndroid katana && katana.drawn() ? 32 : 0);
        return android.state() << 6 | flags;
    }

    /** 区切り from から to へ移るときのつなぎの長さ（tick）。 */
    private static int blendTicks(int from, int to) {
        int a = from >> 6, b = to >> 6;
        if (a == SparkAndroid.STATE_TENRAI_CHARGE && b == SparkAndroid.STATE_TENRAI_STRIKE) {
            return 0;               // 振り下ろしは溜めの最終姿勢から始まり、2 tick 目に落雷する
        }
        if (a != b && (b == SparkAndroid.STATE_ARC || b == SparkAndroid.STATE_PALM || b == SparkAndroid.STATE_FIELD)) {
            return 3;               // 放電遊びの中断もつなぎ、接触の時刻より前に技の姿勢へ移る
        }
        if (a == KatanaAndroid.STATE_MAINTENANCE && b == KatanaAndroid.STATE_DRAW) {
            return 3;               // 手入れの途中で接敵したら、腰に寄せていた上体から抜刀につなぐ
        }
        if (a == ScytheAndroid.STATE_REAP_WINDUP && b == ScytheAndroid.STATE_REAP
                || a == ScytheAndroid.STATE_TOTALITY && b == ScytheAndroid.STATE_TOTALITY_CUT
                || a == ScytheAndroid.STATE_GRAND_CALL && b == ScytheAndroid.STATE_GRAND
                || a == ScytheAndroid.STATE_GRAND && b == ScytheAndroid.STATE_GRAND_CUT
                || a == ScytheAndroid.STATE_SHADOW && b == ScytheAndroid.STATE_SHADOW_CUT) {
            return 0;               // 引ききった構えから、そのまま振り抜く
        }
        if (ScytheAndroid.combat(b)) return 4;
        if (ShiftAndroid.combat(b)) return 3; // Become fully committed before the first contact, even from grooming.
        if (b == KatanaAndroid.STATE_DRAW || b == KatanaAndroid.STATE_SHEATHE
                || a == KatanaAndroid.STATE_IAI_ZANSHIN && b == KatanaAndroid.STATE_IAI_VICTORY) {
            return 0;               // 手が鯉口に届く時刻は抜納刀のキーフレームで決める
        }
        // 構え → 本打ちは、構えの終わりの姿勢から本打ちが始まるよう作ってあるので、つながずに振り抜く
        if (b == a + 1 && (a == BladeAndroid.STATE_DASH_WINDUP || a == BladeAndroid.STATE_SPIN_WINDUP
                || a == io.github.genichimaruo.singulo.android.WhipAndroid.STATE_LASH_WINDUP
                || a == io.github.genichimaruo.singulo.android.WhipAndroid.STATE_SLAM_WINDUP
                || a == io.github.genichimaruo.singulo.android.SaberAndroid.STATE_THRUST_WINDUP
                || a == io.github.genichimaruo.singulo.android.SaberAndroid.STATE_SWEEP_WINDUP
                || a == io.github.genichimaruo.singulo.android.AxeAndroid.STATE_CLEAVE_WINDUP
                || a == io.github.genichimaruo.singulo.android.AxeAndroid.STATE_SLAM_WINDUP
                || a == io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_IAI_STANCE || a == io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_IAI_FLASH
                || a == io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_RAIL_ASSEMBLE || a == io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_RAIL_CHARGE || a == io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_RAIL_FIRE)) {
            return 0;
        }
        if (a != b && strike(b)) {
            return 2;               // 構えなしの素早い打ち込みは、遅れて見えないよう短く
        }
        if (calm(a) || calm(b)) {
            return 8;               // 座る・休む・作業に入る／抜けるときは、ゆっくり
        }
        if (a == b) {
            return 10;              // 行動はそのままで持ち方などだけ変わるとき（片手持ち・ビットの出し入れ）
        }
        return 5;
    }

    /** 構えなしで出る、素早い打ち込み。 */
    private static boolean strike(int state) {
        return state == BladeAndroid.STATE_DASH || state == BladeAndroid.STATE_SLASH || state == BladeAndroid.STATE_SPIN
                || state == BladeAndroid.STATE_SWING || state == io.github.genichimaruo.singulo.android.WhipAndroid.STATE_LASH
                || state == io.github.genichimaruo.singulo.android.WhipAndroid.STATE_SLAM
                || state == io.github.genichimaruo.singulo.android.WhipAndroid.STATE_CRACK
                || state == io.github.genichimaruo.singulo.android.SaberAndroid.STATE_THRUST
                || state == io.github.genichimaruo.singulo.android.SaberAndroid.STATE_SWEEP
                || state == io.github.genichimaruo.singulo.android.SaberAndroid.STATE_RIPOSTE
                || state == io.github.genichimaruo.singulo.android.SaberAndroid.STATE_CUT
                || state == io.github.genichimaruo.singulo.android.AxeAndroid.STATE_CLEAVE
                || state == io.github.genichimaruo.singulo.android.AxeAndroid.STATE_SLAM
                || state == io.github.genichimaruo.singulo.android.AxeAndroid.STATE_LEAP
                || state == io.github.genichimaruo.singulo.android.AxeAndroid.STATE_CHOP
                || state == io.github.genichimaruo.singulo.android.BitAndroid.STATE_STAB
                || state == io.github.genichimaruo.singulo.android.BitAndroid.STATE_BACKSTEP
                || state == io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_HOP
                || state == io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_CUT || state == io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_RETURN_CUT
                || state == io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_STEP;
    }

    /** 座る・休む・充電・作業など、落ち着いた行動。 */
    private static boolean calm(int state) {
        return state == RuinAndroid.STATE_LOW_POWER || state == RuinAndroid.STATE_CHARGING || state == RuinAndroid.STATE_SOLAR
                || state == RuinAndroid.STATE_SOLAR_FOLD || state == RuinAndroid.STATE_RESTING || state == RuinAndroid.STATE_CRAFTING
                || state == RuinAndroid.STATE_MINING || state == RuinAndroid.STATE_SIT || state == RuinAndroid.STATE_SIT_GROUND
                || state == RuinAndroid.STATE_TEND || state == RuinAndroid.STATE_SWEEP || state == RuinAndroid.STATE_FLOAT_REST
                || state == RuinAndroid.STATE_SEABED_REST || RuinAndroid.lifeState(state);
    }

    /** 区切りが変わったら、前の絵の姿勢から新しい姿勢へ、なめらかに寄せる（どの型・どの行動の組み合わせでも）。 */
    private void blend(RuinAndroid android, float limbSwingAmount, float partialTick, float stateTime) {
        double age = android.animationAge(partialTick);
        Blend b = (AndroidRenderer.inGui ? menuBlends : blends).computeIfAbsent(android, a -> new Blend());
        int key = poseKey(android);
        boolean stale = age < b.lastAge || age - b.lastAge > 4;
        double since = b.lastAge;
        if (stale) b.from = null;
        float joined = 1;
        if (key != b.key) {
            if (b.last != null && !stale) {
                b.from = b.last.clone();
                b.fromAim = b.lastAim == null ? null : new org.joml.Quaternionf(b.lastAim);
                b.start = (key >> 6) == (b.key >> 6) ? android.tickCount : age - stateTime;
                b.duration = blendTicks(b.key, key);
            }
            b.key = key;
        }
        b.lastAge = age;
        if (b.from != null) {
            float u = b.duration <= 0 ? 1 : Mth.clamp((float) ((age - b.start) / b.duration), 0, 1);
            if (u >= 1) {
                b.from = null;
            } else {
                joined = ease(u);
                blendFrom(b.from, joined);
            }
        }
        if (katanaRig != null && android instanceof KatanaAndroid katana) {
            // 鯉口は補間後の胴に付いている。手を合わせてから、次の動きの開始姿勢を記録する。
            katanaRig.update(katana, partialTick);
        }
        if (scytheGrip != null) {
            // 腕をつないだあとで、大鎌の向きを合わせ、左手を柄に添える
            if (joined < 1 && b.fromAim != null) scytheAim.set(new org.joml.Quaternionf(b.fromAim).slerp(scytheAim, joined));
            b.lastAim = b.lastAim == null ? new org.joml.Quaternionf(scytheAim) : b.lastAim.set(scytheAim);
            ScytheRig.settle(armR, forearmR, scytheGrip, armL, forearmL, scytheAim, scytheLeftAt, scytheLeftHold * joined);
        }
        if (shiftTail != null && android.state() == ShiftAndroid.STATE_PLAY && !android.showsHeldDecor()) {
            shiftBrushHand(stateTime);
        }
        b.last = storePose(b.last);
        float target = footing(android, limbSwingAmount), step = (float) (age - since) / 4;
        b.footing = stale ? target : Mth.clamp(target, b.footing - step, b.footing + step);
        plantFeet(b.footing);
    }

    /** 足を床へ合わせる割合。宙にいる・物に乗っている間と、足を交互に出して歩いている間は合わせない。 */
    private static float footing(RuinAndroid android, float limbSwingAmount) {
        if (android.isPassenger() || !android.onGround() && !AndroidRenderer.inGui) return 0;
        return switch (android.state()) {
            case RuinAndroid.STATE_SIT, RuinAndroid.STATE_FLOAT_REST, BitAndroid.STATE_BACKSTEP, GunnerAndroid.STATE_HOP,
                    io.github.genichimaruo.singulo.android.AxeAndroid.STATE_LEAP -> 0;
            case RuinAndroid.STATE_IDLE, RuinAndroid.STATE_ASSIST, BladeAndroid.STATE_SWING, SaberAndroid.STATE_CUT, WhipAndroid.STATE_CRACK,
                    io.github.genichimaruo.singulo.android.AxeAndroid.STATE_CHOP -> 1 - ease(limbSwingAmount * 2.5F);   // 脚は歩みのまま
            default -> 1;
        };
    }

    /**
     * いちばん低い足（座っていれば腰）の角が床に着くように、体を上げ下げする。踏み込みやひざ立ちで足が浮いたり、座る・立つ途中で脚が床に
     * 埋まったりしない。腰と脚は別々の親を持つので、姿勢の側で先に腰を落としてあれば、足が着くまで脚だけを下ろす。
     */
    private void plantFeet(float weight) {
        if (weight <= 0) return;
        float gap = 24 - Math.max(hips.y, Math.max(lowest(legL, shinL), lowest(legR, shinR)));
        float drop = gap > 0 ? Math.max(0, gap - Math.max(0, hips.y - 12)) : gap;
        hips.y += drop * weight;
        legL.y += gap * weight;
        legR.y += gap * weight;
    }

    /** ももとすねの箱（±1.5・0〜6・±1.5）の、いちばん低い角の高さ。 */
    private static float lowest(ModelPart thigh, ModelPart shin) {
        var turn = new org.joml.Matrix3f().rotationZYX(thigh.zRot, thigh.yRot, thigh.xRot);
        float knee = thigh.y + turn.m01 * shin.x + turn.m11 * shin.y + turn.m21 * shin.z, upper = thigh.y + boxDepth(turn);
        return Math.max(upper, knee + boxDepth(turn.rotateZYX(shin.zRot, shin.yRot, shin.xRot)));
    }

    private static float boxDepth(org.joml.Matrix3f turn) {
        return Math.max(0, 6 * turn.m11) + 1.5F * (Math.abs(turn.m01) + Math.abs(turn.m21));
    }

    /** 握った武器 grip の先（+Y）を、体の正面を基準にした向き dir へ向ける。腰と胴の傾きや、腕の角度によらない。 */
    private void aimGrip(ModelPart grip, org.joml.Vector3f dir, float weight) {
        var held = KatanaRig.rotation(hips).mul(KatanaRig.rotation(torso)).mul(KatanaRig.rotation(armR)).mul(KatanaRig.rotation(forearmR));
        var want = new org.joml.Vector3f(dir).normalize().rotate(held.conjugate());
        var rest = KatanaRig.rotation(grip);
        var now = new org.joml.Vector3f(0, 1, 0).rotate(rest);
        KatanaRig.apply(grip, new org.joml.Quaternionf().rotationTo(now, want).mul(rest), weight);
    }

    private void blendFrom(float[] from, float weight) {
        float r = 1 - weight;
        for (int i = 0; i < parts.length; i++) {
            ModelPart part = parts[i];
            int o = i * 6;
            part.x += (from[o] - part.x) * r;
            part.y += (from[o + 1] - part.y) * r;
            part.z += (from[o + 2] - part.z) * r;
            part.xRot += Mth.wrapDegrees((from[o + 3] - part.xRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * r;
            part.yRot += Mth.wrapDegrees((from[o + 4] - part.yRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * r;
            part.zRot += Mth.wrapDegrees((from[o + 5] - part.zRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * r;
        }
    }

    private float[] storePose(float[] reuse) {
        float[] last = reuse != null ? reuse : new float[parts.length * 6];
        for (int i = 0; i < parts.length; i++) {
            ModelPart part = parts[i];
            int o = i * 6;
            last[o] = part.x;
            last[o + 1] = part.y;
            last[o + 2] = part.z;
            last[o + 3] = part.xRot;
            last[o + 4] = part.yRot;
            last[o + 5] = part.zRot;
        }
        return last;
    }

    /**
     * 斧型の待機の持ち方。ふだんは両手で斧の先を下ろして持ち、ときどき（個体ごとにずらして、30秒のうち12秒）
     * 右手だけで斧を前上がりに担ぐ。左手に装飾を持っている間は、いつも片手持ち。
     */
    private static boolean axeOneHanded(RuinAndroid android) {
        // 広いつばの帽子では、柄を頭の横に立てず、いつも両手で低く持つ
        if (AndroidDecorations.wideOnHead(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD)) && !android.showsHeldDecor()) return false;
        return android.showsHeldDecor() || Math.floorMod(android.tickCount + android.getId() * 977, 600) < 240;
    }

    /** 服を着ている間、服に覆われる制服の部品を描かない（子のバッテリーや、描画の側が使う位置はそのまま）。 */
    private void dress(RuinAndroid android) {
        AndroidOutfit outfit = android.printed() ? AndroidOutfit.of(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT)) : null;
        boolean skirt = outfit != null && outfit.hide().contains("skirt");
        for (ModelPart panel : new ModelPart[]{skirtFront, skirtBack, skirtLeft, skirtRight, skirtTail}) {
            panel.skipDraw = skirt;
        }
        if (outfit != null && outfit.hide().contains("skirt_tail")) skirtTail.skipDraw = true;
        chest.skipDraw = outfit != null && outfit.hide().contains("chest");
        shinL.skipDraw = shinR.skipDraw = outfit != null && outfit.hide().contains("shins");
    }

    private void pose(RuinAndroid android, float limbSwing, float limbSwingAmount, float age, float netHeadYaw, float headPitch, float t, float pt) {
        for (ModelPart part : parts) part.resetPose();
        boolean crowded = !android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD).isEmpty()
                || wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "umbrella");
        ScytheRig.Grasp upright = crowded ? ScytheRig.CLEAR : ScytheRig.REST;
        scytheAim.set(upright.aim());
        scytheLeftHold = 0;
        boolean armored = !android.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty();
        armorChest.visible = armored;
        armorPad.visible = armored;
        boolean pack = android.hasBackpack();
        backpack.visible = pack;
        strapL.visible = pack;
        strapR.visible = pack;
        // 背中の噴射口は、背中を覆う布（マント・厚いパーカー）の下にしまう
        thrusterL.visible = thrusterR.visible = !pack && !wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "cape")
                && !wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT, "hoodie_outfit");
        // ツインテールに結い直している間は、もとのサイドテールをほどく
        ponytail.visible = !wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "twin_tails");
        // 帽子（ベレー帽・魔女の帽子・麦わら帽子・キャスケット）をかぶっている間は、アホ毛を帽子の中にしまう（突き抜けないように）
        ahoge.visible = !AndroidDecorations.hidesAhoge(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD))
                && !(wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, "headphones") && wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, "shoulder_chick"));      // 頭に乗ったひよこの下
        dress(android);
        int batteries = android.batteries();
        // 放電型は、追加のバッテリーを腰の機械に収める（機械の蓄電セルが灯る: 描画の側）
        batteryL.visible = batteries >= 1 && sparkUnit == null;
        batteryR.visible = batteries >= 2 && sparkUnit == null;
        // 物を作っている間は、手の武器をしまう（両手を使う。射撃型の小型銃は腰に差す: 描画の側）
        boolean armed = !android.weaponStowed();
        for (ModelPart grip : new ModelPart[]{whipHandle, hilt, axeGrip, daggerGrip, gunGrip, katanaGrip, katanaGripL}) {
            if (grip != null) {
                grip.visible = armed;
            }
        }
        int state = android.state();
        // Keep sub-tick precision in fast windup and charge oscillations over long sessions.
        double frameAge = android.animationAge(pt);
        boolean printing = !android.printed();
        float walk = printing ? 0 : Math.min(1, limbSwingAmount);
        float w = limbSwing * 0.6662F;

        // 歩き・立ち姿
        legL.xRot = Mth.cos(w) * 0.9F * walk;
        legR.xRot = Mth.cos(w + Mth.PI) * 0.9F * walk;
        shinL.xRot = Math.max(0, Mth.sin(w + 0.6F)) * 0.8F * walk;
        shinR.xRot = Math.max(0, Mth.sin(w + Mth.PI + 0.6F)) * 0.8F * walk;
        armL.xRot = Mth.cos(w + Mth.PI) * 0.55F * walk;
        armR.xRot = Mth.cos(w) * 0.25F * walk;
        forearmL.xRot = -0.15F - 0.2F * walk;
        forearmR.xRot = -0.3F;
        hips.y += Math.abs(Mth.sin(w)) * -0.4F * walk;
        torso.xRot = 0.04F * walk + Mth.sin(age * 0.08F) * 0.02F;
        head.yRot = netHeadYaw * Mth.DEG_TO_RAD;
        head.xRot = headPitch * Mth.DEG_TO_RAD;
        head.zRot = 0.06F + Mth.sin(age * 0.05F) * 0.03F;
        float breeze = Mth.sin(age * 0.2F);
        skirtFront.xRot += -0.22F * walk - 0.03F * breeze;
        skirtBack.xRot += 0.3F * walk + 0.03F * breeze;
        skirtLeft.zRot += -0.08F * walk;
        skirtRight.zRot += 0.08F * walk;
        skirtTail.xRot += 0.35F * walk + 0.04F * breeze;
        ponytail.zRot += (Mth.sin(age * 0.09F) * 0.07F - 0.1F * walk) * hairSide;
        ponytail.xRot += 0.4F * walk + Mth.sin(age * 0.07F) * 0.05F;
        backHair.xRot += 0.25F * walk;
        sideLockL.xRot += -0.1F * walk;
        sideLockR.xRot += -0.1F * walk;
        ahoge.zRot += Mth.sin(age * 0.15F) * 0.08F;

        if (printing) {
            head.xRot = 0.25F;
            armL.zRot = -0.2F;
            armR.zRot = 0.25F;
            return;
        }
        if (shiftTail != null && state == RuinAndroid.STATE_IDLE) {
            // The pelvis answers the swinging tail. The shoulders turn back toward the path.
            float step = Mth.sin(w) * walk;
            hips.x += .32F * step;
            hips.yRot += .12F * step + .025F * Mth.sin(age * .07F);
            torso.yRot -= .18F * step + .03F * Mth.sin(age * .07F);
            head.yRot += .055F * step;
            armR.xRot += .22F * Mth.cos(w) * walk;
            forearmR.xRot -= .14F * walk;
            ponytail.zRot -= .08F * Mth.sin(w - .6F) * walk;
        }
        switch (state) {
            case RuinAndroid.STATE_LOW_POWER -> lowPower();
            case RuinAndroid.STATE_CRAFTING -> crafting(age);
            case RuinAndroid.STATE_MINING -> {
                mining(age);
                // つばの広い帽子やヘルメットでは、ひじを外へ張って、振りかぶったツルハシを頭から離す
                if (AndroidDecorations.wideOnHead(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD))) {
                    armL.yRot = -0.6F;
                    armL.zRot = 0.28F;                                      // 上げた腕は、正の向きで外へ開く
                }
                if (scytheGrip != null && crowded) {
                    hold(upright, 0, ScytheGear.Drawn.at(((ScytheAndroid) android).scytheOut(pt)).arm());
                }
            }
            case RuinAndroid.STATE_CHARGING -> charging(t, age);
            case RuinAndroid.STATE_SOLAR -> solar(t, age);
            case RuinAndroid.STATE_SOLAR_FOLD -> solarFold(t, age);
            case RuinAndroid.STATE_RESTING, RuinAndroid.STATE_SIT_GROUND -> resting(t, age);
            case RuinAndroid.STATE_FLOAT_REST -> floatingRest(t, age);
            case RuinAndroid.STATE_SEABED_REST -> seabedRest(t, age);
            case RuinAndroid.STATE_SIT -> sittingOnChair(t, age);
            case RuinAndroid.STATE_TEND -> tending(t, age);
            case RuinAndroid.STATE_SWEEP -> sweeping(age);
            case RuinAndroid.STATE_DANCE -> AndroidPastimes.dance(this, t);
            case RuinAndroid.STATE_PET -> AndroidPastimes.pet(this, t, age);
            case RuinAndroid.STATE_READ -> AndroidPastimes.read(this, t);
            case RuinAndroid.STATE_JANKEN -> AndroidPastimes.janken(this, android, t);
            case RuinAndroid.STATE_SNOWPLAY -> AndroidPastimes.snow(this, t);
            case BladeAndroid.STATE_DASH_WINDUP -> dashWindup(t, frameAge);
            case BladeAndroid.STATE_DASH -> dash();
            case BladeAndroid.STATE_SLASH -> slash(t, 4, 1F);
            case BladeAndroid.STATE_SWING -> slash(t, 3, 0.6F);
            case BladeAndroid.STATE_SPIN_WINDUP -> spinWindup(t);
            case BladeAndroid.STATE_SPIN -> spin(t);
            case BladeAndroid.STATE_CAST -> cast(t);
            case io.github.genichimaruo.singulo.android.WhipAndroid.STATE_LASH_WINDUP -> lashWindup(t);
            case io.github.genichimaruo.singulo.android.WhipAndroid.STATE_LASH -> lash(t, 1F);
            case io.github.genichimaruo.singulo.android.WhipAndroid.STATE_CRACK -> crack(t);
            case io.github.genichimaruo.singulo.android.WhipAndroid.STATE_BIND -> bind(t);
            case io.github.genichimaruo.singulo.android.WhipAndroid.STATE_SLAM_WINDUP -> slamWindup(t, frameAge);
            case io.github.genichimaruo.singulo.android.WhipAndroid.STATE_SLAM -> slam(t);
            case io.github.genichimaruo.singulo.android.SaberAndroid.STATE_THRUST_WINDUP -> thrustWindup(t);
            case io.github.genichimaruo.singulo.android.SaberAndroid.STATE_THRUST -> thrust(t);
            case io.github.genichimaruo.singulo.android.SaberAndroid.STATE_SWEEP_WINDUP -> sweepWindup(t);
            case io.github.genichimaruo.singulo.android.SaberAndroid.STATE_SWEEP -> sweep(t, 2F);
            case io.github.genichimaruo.singulo.android.SaberAndroid.STATE_RIPOSTE -> sweep(t, 1.5F);
            case io.github.genichimaruo.singulo.android.SaberAndroid.STATE_CUT -> slash(t, 3, 0.6F);
            case io.github.genichimaruo.singulo.android.SaberAndroid.STATE_GUARD -> guard(t, age);
            case io.github.genichimaruo.singulo.android.SaberAndroid.STATE_WAVE -> wave(t);
            case io.github.genichimaruo.singulo.android.AxeAndroid.STATE_CLEAVE_WINDUP -> cleaveWindup(t);
            case io.github.genichimaruo.singulo.android.AxeAndroid.STATE_CLEAVE -> cleave(t);
            case io.github.genichimaruo.singulo.android.AxeAndroid.STATE_SLAM_WINDUP -> axeRaise(ease(t / 8), frameAge);
            case io.github.genichimaruo.singulo.android.AxeAndroid.STATE_SLAM -> axeSlam(t);
            case io.github.genichimaruo.singulo.android.AxeAndroid.STATE_LEAP_WINDUP -> leapWindup(t, frameAge);
            case io.github.genichimaruo.singulo.android.AxeAndroid.STATE_LEAP -> leap(t, frameAge);
            case io.github.genichimaruo.singulo.android.AxeAndroid.STATE_CHOP -> {
                slash(t, 3, 0.75F);
                grip(1 - ease((t - 3) / 4), -0.5F);
                chokeDown(1 - ease((t - 3) / 4));
            }
            case io.github.genichimaruo.singulo.android.BitAndroid.STATE_DEPLOY -> deploy(t);
            case io.github.genichimaruo.singulo.android.BitAndroid.STATE_STAB -> stab(t);
            case io.github.genichimaruo.singulo.android.BitAndroid.STATE_BACKSTEP -> backstep(t);
            case io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_SHOT -> pistolAim(t, android instanceof io.github.genichimaruo.singulo.android.GunnerAndroid gun ? Mth.clamp((gun.shotFlash() - pt) / io.github.genichimaruo.singulo.android.GunnerAndroid.FLASH, 0, 1) : 0);
            case io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_RAIL_ASSEMBLE -> railHold(ease(t / 8), frameAge, 0);
            case io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_RAIL_CHARGE -> railHold(1, frameAge, Mth.clamp(t / io.github.genichimaruo.singulo.android.GunnerAndroid.RAIL_CHARGE, 0, 1));
            case io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_RAIL_FIRE -> railFire(t, frameAge);
            case io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_RAIL_STOW -> railHold(1 - ease((t - 7.5F) / 4.5F), frameAge, 0);   // 部品が背中へ戻り終わってから腕を下ろす（銃が体に刺さらない）
            case io.github.genichimaruo.singulo.android.GunnerAndroid.STATE_HOP -> backstep(t);
            case io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_DRAW -> katanaDraw(t);
            case io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_SHEATHE -> katanaSheathe(t);
            case io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_CUT -> katanaCut(t);
            case io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_RETURN_CUT -> katanaReturnCut(t);
            case io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_STEP -> katanaStep(t);
            case io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_IAI_STANCE -> iaiStance(t, frameAge);
            case KatanaAndroid.STATE_IAI_FLASH -> iaiFlash(t, frameAge);
            case io.github.genichimaruo.singulo.android.KatanaAndroid.STATE_IAI_ZANSHIN -> zanshin(t, age);
            case KatanaAndroid.STATE_IAI_VICTORY -> iaiVictory(t, age);
            case KatanaAndroid.STATE_MAINTENANCE -> maintainKatana(t);
            case KatanaAndroid.STATE_VICTORY -> victoryStance(t);
            case SparkAndroid.STATE_ARC -> sparkArc(t);
            case SparkAndroid.STATE_PALM -> sparkPalm(t);
            case SparkAndroid.STATE_FIELD -> sparkField(t);
            case SparkAndroid.STATE_TENRAI_CHARGE -> tenraiCharge(t, frameAge);
            case SparkAndroid.STATE_TENRAI_STRIKE -> tenraiStrike(t, frameAge);
            case SparkAndroid.STATE_PLAY -> sparkPlay(t, age);
            case ShiftAndroid.STATE_SHIFT -> {
                if (android instanceof ShiftAndroid shift) shiftChange(ShiftMotion.changeTime(shift, t));
            }
            case ShiftAndroid.STATE_SLASH -> shiftSlash(t, ShiftAndroid.SLASH_HIT, ShiftAndroid.SLASH);
            case ShiftAndroid.STATE_THRUST -> shiftThrust(t, 0, ShiftAndroid.THRUST_HIT, ShiftAndroid.THRUST);
            case ShiftAndroid.STATE_SHOT -> {
                if (android instanceof ShiftAndroid shift) {
                    int last = shift.lastShotTick();
                    shiftShot(shift.cannonPoseTime(t, pt), 0, ShiftAndroid.SHOT_FIRE - 1, last, shift.shotTicks(), ShiftMotion.volleyRecoil(t, last));
                }
            }
            case ShiftAndroid.STATE_SANPEN -> {
                if (android instanceof ShiftAndroid shift) sanpen(shift.cannonPoseTime(t, pt));
            }
            case ShiftAndroid.STATE_PLAY -> shiftPlay(t, age);
            case ScytheAndroid.STATE_REAP_WINDUP -> scytheWindup(ease(t / (ScytheAndroid.REAP_WINDUP - 1)), ScytheRig.REST);
            case ScytheAndroid.STATE_REAP -> scytheSweep(t, 2.6F, 5, ScytheAndroid.REAP - 5, 60);
            case ScytheAndroid.STATE_HOOK -> scytheHook(t);
            case ScytheAndroid.STATE_TOTALITY -> {
                if (android instanceof ScytheAndroid scythe) scytheChannel(t, scythe.totalityTicks(), frameAge);
            }
            case ScytheAndroid.STATE_TOTALITY_CUT -> scytheSweep(t, 2.2F, 10, ScytheAndroid.CUT - 10, 78);
            case ScytheAndroid.STATE_PLAY -> scythePlay(t, age);
            case ScytheAndroid.STATE_RISE -> scytheRise(t);
            case ScytheAndroid.STATE_RINGS -> scytheRings(t);
            case ScytheAndroid.STATE_SHADOW -> scytheSink(ease(t / 5));
            case ScytheAndroid.STATE_SHADOW_CUT -> {
                float swing = t - ScytheAndroid.SHADOW_HIT + 2;
                if (swing < 0) scytheWindup(1, ScytheRig.REST);
                else scytheSweep(swing, 2.4F, 7, ScytheAndroid.SHADOW_CUT - ScytheAndroid.SHADOW_HIT - 5, 70);
            }
            // 呼びかけから黒い太陽が閉じるまで、皆既と同じ構えを切れ目なく続ける
            case ScytheAndroid.STATE_GRAND_CALL -> scytheChannel(t, 10000, frameAge);
            case ScytheAndroid.STATE_GRAND -> scytheChannel(t + 10, ScytheAndroid.GRAND + 10, frameAge);
            case ScytheAndroid.STATE_GRAND_CUT -> scytheSweep(t, 2.2F, 15, ScytheAndroid.GRAND_CUT - 15, 78);
            case io.github.genichimaruo.singulo.android.MedicAndroid.STATE_PROD -> medicProd(t);
            case io.github.genichimaruo.singulo.android.MedicAndroid.STATE_REPAIR -> medicRepair(t);
            case io.github.genichimaruo.singulo.android.MedicAndroid.STATE_BARRIER -> medicBarrier(t);
            case io.github.genichimaruo.singulo.android.MedicAndroid.STATE_RALLY -> medicRally(t);
            default -> {
                if (scytheGrip != null) {
                    // 大鎌を体の右に立てて持ち、歩みに合わせて小さく上下させる。しまうと腕を下ろし、出し入れの間は手元を見る
                    var drawn = ScytheGear.Drawn.at(((ScytheAndroid) android).scytheOut(pt));
                    hold(upright, 0.35F * Mth.sin(w) * walk, drawn.arm());
                    head.xRot = Mth.lerp(0.8F * drawn.gaze(), head.xRot, 0.3F);
                    head.yRot = Mth.lerp(0.8F * drawn.gaze(), head.yRot, 0.42F);
                }
                if (axeGrip != null && axeOneHanded(android)) {
                    // 片手持ち: 右手だけで柄を握り、斧を前上がりに担ぐ。左手は歩きに合わせて楽に振る
                    armR.xRot -= 0.15F;
                } else if (axeGrip != null) {
                    // 両手斧の先を右前の床近くへ下ろし、体の前で斜めに両手で持つ。
                    // 柄頭は胸より下に収め、左手は右手から柄頭の側へ3.5ピクセルの所を握る（角度は柄の線に左手が乗るよう逆算した値）
                    armR.xRot = -0.5F;
                    forearmR.xRot = -0.5F;
                    axeGrip.setRotation(-0.626F, 2.449F, 0.33F);
                    armL.setRotation(-0.658F, 0.723F, 0.392F);
                    forearmL.xRot = -0.351F;
                }
                if (android instanceof io.github.genichimaruo.singulo.android.BitAndroid bit && bit.deployed() > 0) {
                    // ビットを浮かべている間: 左手を相手の方へ差し向けて指揮する
                    armL.xRot = Mth.lerp(0.8F, armL.xRot, -1.35F);
                    armL.zRot = -0.25F;
                    forearmL.xRot = -0.1F;
                    head.zRot -= 0.04F;
                }
                if (katanaGrip != null && android instanceof io.github.genichimaruo.singulo.android.KatanaAndroid katana && katana.drawn() && !android.weaponStowed()) {
                    katanaGuard(1);
                }
                if (hilt != null) {
                    // 剣を低く前へ向けて構える
                    armR.xRot -= 0.3F;
                    forearmR.xRot = -0.5F;
                }
                if (whipHandle != null) {
                    // 鞭を持つ右手は少し前に出して構える
                    armR.xRot -= 0.35F;
                    forearmR.xRot = -0.45F;
                }
            }
        }
        if (android instanceof GunnerAndroid gun && GunnerAndroid.railOut(state)) {
            // Move both shoulders with the barrel when tracking a target above or below the gunner.
            var ray = gun.railTo(pt).subtract(gun.railFrom(pt));
            float aimWeight = switch (state) {
                case GunnerAndroid.STATE_RAIL_ASSEMBLE -> ease((t - 8) / 8);
                case GunnerAndroid.STATE_RAIL_STOW -> 1 - ease((t - 7) / 3);
                default -> 1;
            };
            float pitch = (float) -Math.atan2(ray.y, ray.horizontalDistance());
            float tilt = Mth.clamp(pitch, -0.85F, 0.85F) * aimWeight;
            torso.xRot += tilt;
            head.xRot -= tilt;
        }
        if (state != KatanaAndroid.STATE_VICTORY && state != KatanaAndroid.STATE_IAI_VICTORY && state != KatanaAndroid.STATE_MAINTENANCE
                && !(android instanceof GunnerAndroid && GunnerAndroid.combat(state))
                && !SparkAndroid.combat(state) && !ShiftAndroid.combat(state) && !ScytheAndroid.combat(state)) {
            gestureOverlay(android, pt);
        }
        if (state == RuinAndroid.STATE_ASSIST) {
            // 大鎌型の合技に力を貸す: 左手を、頭上の黒い太陽へ高くかざす
            float k = ease(t / 6), tremble = Mth.sin(age * 1.5F) * 0.025F;
            armL.xRot = Mth.lerp(k, armL.xRot, -2.45F + tremble);
            armL.yRot = Mth.lerp(k, armL.yRot, 0);
            armL.zRot = Mth.lerp(k, armL.zRot, 0.24F);              // 上げた腕は、正の向きで外へ開く
            forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.12F);
            torso.xRot -= 0.08F * k;
            head.xRot -= 0.25F * k;
            legL.xRot = Mth.lerp(k, legL.xRot, -0.22F);
            legR.xRot = Mth.lerp(k, legR.xRot, 0.22F);
        }
        if (android.dozing()) {
            // 昼寝: 頭を前へ垂らして、ゆっくり息をする
            float breath = Mth.sin(age * 0.06F);
            head.xRot = 0.6F + breath * 0.04F;
            head.zRot = 0.25F;
            head.yRot = 0;
            torso.xRot += 0.08F + breath * 0.02F;
        }
        if (android.showsHeldDecor()) {
            // 手に持つ装飾: 左の前腕を前へ水平に出して持つ
            armL.xRot = Mth.lerp(0.8F, armL.xRot, -0.35F);
            armL.zRot = -0.1F;
            forearmL.xRot = -1.2F;
            if (wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "teddy_bear")) {
                // ぬいぐるみは胸の左に抱き寄せる: ひじを外へ開いた左腕で、横からふんわり支え、頭を少しぬいぐるみの方へ傾ける
                armL.xRot = -0.60F;
                armL.zRot = -0.55F;
                forearmL.xRot = -1.157F;
                forearmL.yRot = 1.051F;
                head.zRot += 0.09F;
            } else if (wears(android, io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND, "sheep_pillow")) {
                // 抱き枕は両腕で抱える: 両ひじを少し開き、前腕を枕の前へ回して、頭をうずめるように少しうつむく
                armL.xRot = armR.xRot = -0.70F;
                armL.zRot = -0.42F;
                armR.zRot = 0.42F;
                armL.yRot = armR.yRot = 0;
                forearmL.xRot = forearmR.xRot = -1.05F;
                forearmL.yRot = 0.85F;
                forearmR.yRot = -0.85F;
                head.xRot += 0.10F;
            }
        }
    }

    /**
     * 仕草: 手を振る（持ち主へ）・小さく手を上げる（仲間へ）・うなずく・話す身ぶり。始めと終わりはなめらかに。
     *
     * <p>上体は倒さない。頭と体を一緒に下げると、小さな角度でもお辞儀に見える。
     */
    private void gestureOverlay(RuinAndroid android, float pt) {
        int g = android.gesture();
        if (g == RuinAndroid.GESTURE_NONE) {
            return;
        }
        float t = android.gestureTime(pt);
        float k = Mth.clamp(Math.min(t / 5, (RuinAndroid.GESTURE_TICKS - t) / 5), 0, 1);
        k = k * k * (3 - 2 * k);
        if (g == RuinAndroid.GESTURE_WAVE) {
            // ひじを横へ張って手を上げ、ひじから先だけで軽やかに振る
            float swing = Mth.sin(t * 0.9F);
            armL.xRot = Mth.lerp(k, armL.xRot, -0.25F);
            armL.zRot = Mth.lerp(k, armL.zRot, -2.0F - 0.06F * swing);
            forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.3F);
            forearmL.zRot = Mth.lerp(k, forearmL.zRot, -0.5F + 0.45F * swing);
            head.zRot += 0.12F * k;
            torso.zRot -= 0.03F * k;
            ahoge.zRot += 0.2F * Mth.sin(t * 0.9F - 0.8F) * k;
        } else if (g == RuinAndroid.GESTURE_HELLO) {
            hello(Math.floorMod(android.getId(), 3), t);
        } else if (g == RuinAndroid.GESTURE_NOD) {
            // 「うん、うん」: 頭だけを、短く2回
            float nod = beat(t, 1, 8) + 0.6F * beat(t, 8, 14);
            head.xRot += 0.2F * nod;
            ahoge.xRot += 0.25F * (beat(t, 3, 10) + 0.6F * beat(t, 10, 16));
        } else if (g == RuinAndroid.GESTURE_TALK) {
            // 話す身ぶり: 右手を胸の前へ出して、手のひらを返しながら小さく動かす。頭も少し傾ける
            armR.xRot = Mth.lerp(k, armR.xRot, -0.7F + Mth.sin(t * 0.5F) * 0.15F);
            armR.zRot = Mth.lerp(k, armR.zRot, 0.35F);
            forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.9F + Mth.sin(t * 0.8F) * 0.2F);
            head.zRot += 0.1F * k * Mth.sin(t * 0.3F);
        } else if (RuinAndroid.fidgeting(g) || g >= RuinAndroid.GESTURE_ROCK) {
            AndroidPastimes.gesture(this, android, g, t);
        } else if (android.state() == RuinAndroid.STATE_IDLE) {
            // 射撃型の仕草は、構えていない間だけ（次の構えが始まったら、そちらを優先）
            if (g == GunnerAndroid.GESTURE_INSPECT && android instanceof GunnerAndroid) {
                float inspecting = inspectionPose(t);
                reload(11, inspecting);
                head.zRot += 0.14F * magazineOut(t);
                forearmL.xRot += 0.18F * magazineOut(t);
            } else if (g == io.github.genichimaruo.singulo.android.GunnerAndroid.GESTURE_RELOAD) {
                reload(t, k);
            } else if (g == io.github.genichimaruo.singulo.android.GunnerAndroid.GESTURE_TWIRL) {
                twirl(t, k);
            }
        }
    }

    /** from から to までの間に、0 から 1 へ上がって 0 へ戻る山。 */
    private static float beat(float t, float from, float to) {
        return Mth.sin(Mth.clamp((t - from) / (to - from), 0, 1) * Mth.PI);
    }

    /** 仲間への挨拶。個体ごとに、手を小さく振る・手を上げるだけ・首をかしげるのどれか。始まりも少しずらす。 */
    private void hello(int manner, float t) {
        float u = t - 2 * manner;
        float k = ease(u / 6) * ease((RuinAndroid.GESTURE_TICKS - t) / 7);
        float hop = u > 0 ? Mth.sin(u * 0.8F) * Math.max(0, 1 - u / 14) : 0;
        ahoge.zRot += 0.35F * hop;
        if (manner == 2) {
            head.zRot += 0.24F * k;
            head.xRot -= 0.06F * k;
            torso.zRot += 0.04F * k;
            return;
        }
        // 左手を、肩の横へちょこんと上げる
        armL.xRot = Mth.lerp(k, armL.xRot, -0.45F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.45F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -2.45F);
        forearmL.zRot = Mth.lerp(k, forearmL.zRot, manner == 0 ? 0.35F + 0.3F * Mth.sin(u * 0.95F) : 0.3F);     // 正の向きで外へ開く
        head.zRot += (manner == 0 ? 0.12F : -0.14F) * k;
        head.xRot -= 0.04F * k;
    }

    static float inspectionPose(float t) {
        return ease((t - 6) / 9) * (1 - ease((t - 50) / 12));
    }

    static float magazineOut(float t) {
        return ease((t - 17) / 9) * (1 - ease((t - 40) / 9));
    }

    /**
     * リロード: 小型銃を胸の前へ引き寄せて見下ろし、左手で新しいエネルギーカートリッジを握りの下へ運んで、ぐっと押し込む
     * （カートリッジの出し入れと、握りの窓が満ちていくのは描画の側）。
     */
    private void reload(float t, float k) {
        float slap = Math.max(0, Mth.sin(Mth.clamp((t - io.github.genichimaruo.singulo.android.GunnerAndroid.RELOAD_INSERT + 2) / 4, 0, 1) * Mth.PI));
        armR.xRot = Mth.lerp(k, armR.xRot, -0.5F);
        armR.yRot = Mth.lerp(k, armR.yRot, -0.1F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.05F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -1.1F);
        float reach = k * ease((t - 4) / 5) * (1 - ease((t - 16) / 5));
        armL.xRot = Mth.lerp(reach, armL.xRot, -0.75F + 0.2F * slap);
        armL.yRot = Mth.lerp(reach, armL.yRot, 0.55F);
        armL.zRot = Mth.lerp(reach, armL.zRot, 0.05F);
        forearmL.xRot = Mth.lerp(reach, forearmL.xRot, -0.95F + 0.15F * slap);
        head.xRot += 0.35F * k;
        head.yRot -= 0.2F * k;
    }

    /**
     * 相手を倒したあと: 小型銃を指で2回転させてから、銃口を上へ立てて顔の横に構え、首をかしげる（回すのは描画の側）。
     * アホ毛も小さく跳ねる。
     */
    private void twirl(float t, float k) {
        float pose = ease((t - 13) / 5);
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(pose, -0.7F, -0.15F));
        armR.yRot = Mth.lerp(k, armR.yRot, Mth.lerp(pose, -0.2F, 0.15F));
        armR.zRot = Mth.lerp(k, armR.zRot, Mth.lerp(pose, 0.3F, 0.55F));
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, Mth.lerp(pose, -0.55F, -1.6F));
        float tilt = k * pose;
        head.zRot += 0.22F * tilt;
        head.xRot -= 0.05F * tilt;
        torso.zRot += 0.04F * tilt;
        float hop = t > 13 ? Mth.sin((t - 13) * 0.9F) * Math.max(0, 1 - (t - 13) / 10) : 0;
        ahoge.zRot += 0.35F * hop * k;
        ahoge.xRot -= 0.15F * Math.abs(hop) * k;
    }

    // ------------------------------------------------------------------ 光剣型の動き

    /** 溜め突きの前触れ: 剣を腰だめに引き、左手を相手へ向ける。腰を落とす。 */
    private void thrustWindup(float t) {
        float k = ease(t / 6);
        armR.xRot = Mth.lerp(k, armR.xRot, 0.55F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.2F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -1.45F);
        torso.yRot += 0.5F * k;
        hips.y += 1.6F * k;
        legL.xRot = -0.6F * k;
        shinL.xRot = 0.8F * k;
        legR.xRot = 0.4F * k;
        shinR.xRot = 0.7F * k;
        armL.xRot = -1.35F * k;
        armL.zRot = -0.08F + 0.25F * k;
        forearmL.xRot = -0.1F * k;
        head.yRot -= 0.3F * k;
        levelPoint(k);
    }

    /** 横に薙ぐ間は、手首を伸ばして、光剣・刀を腕の延長へ寝かせる（刃が立ったままだと、振った跡と合わない）。 */
    private void layBlade(float weight, float target) {
        ModelPart grip = hilt != null ? hilt : katanaGrip;
        if (grip != null) grip.xRot = Mth.lerp(weight, grip.xRot, target);
    }

    /** 突き: 腕の角度によらず、切っ先を前へまっすぐ向ける（光剣とビット型の短剣）。 */
    private void levelPoint(float weight) {
        ModelPart grip = hilt != null ? hilt : daggerGrip;
        if (grip != null) aimGrip(grip, new org.joml.Vector3f(0, 0.04F, -1), weight);
    }

    /** 突き: 腕をまっすぐ前へ伸ばして深く踏み込む。 */
    private void thrust(float t) {
        float u = easeOut(t / 2);
        float k = 1 - ease((t - 4) / 4);
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, 0.55F, -1.5F));
        armR.zRot = Mth.lerp(k, armR.zRot, 0.05F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, Mth.lerp(u, -1.45F, -0.05F));
        torso.yRot += Mth.lerp(u, 0.5F, -0.35F) * k;
        torso.xRot += 0.4F * u * k;
        hips.y += 2.0F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -1.05F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.7F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.85F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.3F);
        armL.xRot = Mth.lerp(k, armL.xRot, 0.5F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.6F);
        backHair.xRot += 0.5F * u * k;
        ponytail.xRot += 0.6F * u * k;
        skirtBack.xRot += 0.5F * u * k;
        skirtTail.xRot += 0.5F * u * k;
        levelPoint(k);
    }

    /** 横薙ぎの前触れ: 剣を右へ高く引き、体をひねる。 */
    private void sweepWindup(float t) {
        float k = ease(t / 6);
        armR.xRot = Mth.lerp(k, armR.xRot, -1.45F);
        armR.yRot = 1.3F * k;
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.2F);
        layBlade(k, -0.2F);
        torso.yRot += 0.6F * k;
        hips.y += 1.0F * k;
        armL.zRot = -0.08F - 0.6F * k;
        legL.xRot = -0.4F * k;
        legR.xRot = 0.35F * k;
    }

    /** 横薙ぎ（と斬り返し）: 腕を水平に大きく振り抜く。 */
    private void sweep(float t, float fast) {
        float u = easeOut(t / fast);
        float k = 1 - ease((t - fast - 2) / 4);
        armR.xRot = Mth.lerp(k, armR.xRot, -1.45F);
        armR.yRot = Mth.lerp(u, 1.3F, -1.15F) * k;
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.1F);
        layBlade(k, -0.2F);
        torso.yRot += Mth.lerp(u, 0.6F, -0.75F) * k;
        hips.yRot += Mth.lerp(u, 0.2F, -0.25F) * k;
        hips.y += 1.2F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.55F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.5F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.5F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.8F);
        ponytail.zRot -= 0.6F * u * k * hairSide;
        skirtTail.zRot += 0.5F * u * k;
        skirtLeft.zRot -= 0.3F * u * k;
    }

    /** 構え: 剣を体の前に立て、左手を添える。腰を落として小さく揺れる。 */
    private void guard(float t, float age) {
        float k = ease(t / 4);
        armR.xRot = Mth.lerp(k, armR.xRot, -0.6F);
        armR.zRot = Mth.lerp(k, armR.zRot, -0.35F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.97F);
        armL.xRot = Mth.lerp(k, armL.xRot, -0.95F);
        armL.zRot = Mth.lerp(k, armL.zRot, 0.45F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.7F);
        hips.y += 1.3F * k + Mth.sin(age * 0.3F) * 0.15F * k;
        legL.xRot = -0.35F * k;
        shinL.xRot = 0.6F * k;
        legR.xRot = 0.3F * k;
        shinR.xRot = 0.6F * k;
        torso.xRot += 0.1F * k;
    }

    /** 斬撃波: 剣を頭上へ振りかぶり、斜めに振り下ろして光を飛ばす。 */
    private void wave(float t) {
        if (t < 6) {
            float k = ease(t / 5);
            armR.xRot = Mth.lerp(k, armR.xRot, -2.8F);
            armR.zRot = Mth.lerp(k, armR.zRot, -0.45F);
            forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.3F);
            torso.xRot -= 0.15F * k;
            armL.xRot = -0.6F * k;
            return;
        }
        float u = easeOut((t - 6) / 2);
        float k = 1 - ease((t - 10) / 4);
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, -2.8F, -0.6F));
        armR.zRot = Mth.lerp(k, armR.zRot, Mth.lerp(u, -0.45F, -0.3F));
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.2F);
        torso.xRot += 0.35F * u * k;
        torso.yRot -= 0.3F * u * k;
        hips.y += 1.5F * u * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.7F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.7F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.5F);
        backHair.xRot += 0.3F * u * k;
    }

    // ------------------------------------------------------------------ 斧型の動き

    /** 斧の握りの角度（柄の向き）を target へ寄せる。 */
    private void grip(float k, float target) {
        if (axeGrip != null) {
            axeGrip.xRot = Mth.lerp(k, axeGrip.xRot, target);
        }
    }

    /** 頭の前上へ振りかぶる → 前の床へ叩きつける、両手の持ち方。柄は頭の前を通し、頭や帽子に当てない。 */
    private static final ScytheRig.Grasp AXE_RAISED = ScytheRig.Grasp.of(-1.2F, -12.2F, -6.2F, new org.joml.Vector3f(-0.15F, -0.95F, 0.28F),
            new org.joml.Vector3f(0, 0, -1), -3.5F, 1);
    private static final ScytheRig.Grasp AXE_LANDED = ScytheRig.Grasp.of(-1.2F, -3.3F, -7.2F, new org.joml.Vector3f(0, -0.18F, -1),
            new org.joml.Vector3f(0, 1, 0), -3.5F, 1);

    /** 両手で斧を持つ: 右手を grasp の位置へ運び、柄をその向きへ合わせて、左手を柄に添える。 */
    private void axeHold(ScytheRig.Grasp grasp, float k) {
        if (axeGrip == null || k <= 0) return;
        float hold = ScytheRig.grab(k) * grasp.leftHold();
        var palm = new org.joml.Vector3f(grasp.hand()).sub(armR.x, armR.y, armR.z);
        KatanaRig.fitLimb(armR, forearmR, axeGrip.y, palm, new org.joml.Vector3f(-1, 0.35F, 0), k);
        var held = KatanaRig.rotation(armR).mul(KatanaRig.rotation(forearmR));
        // 斧の刃は握りの±Zにあり、大鎌の刃（+X）とは柄まわりに直角だけ違う
        KatanaRig.apply(axeGrip, new org.joml.Quaternionf(held).conjugate().mul(grasp.aim()).rotateY(Mth.HALF_PI), k);
        var along = new org.joml.Vector3f(0, 1, 0).rotate(KatanaRig.rotation(axeGrip));
        var shaft = new org.joml.Vector3f(axeGrip.x, axeGrip.y, axeGrip.z).fma(grasp.leftAt(), along).rotate(held);
        var elbow = new org.joml.Vector3f(forearmR.x, forearmR.y, forearmR.z).rotate(KatanaRig.rotation(armR));
        var other = shaft.add(elbow).add(armR.x, armR.y, armR.z).sub(armL.x, armL.y, armL.z);
        KatanaRig.fitLimb(armL, forearmL, 4.4F, other, new org.joml.Vector3f(1, 0.35F, -0.6F), hold);
        armL.zRot -= 1.4F * hold * (1 - hold);              // 手を添える・離す間は、ひじを外へ回して胴をよける
        chokeDown(Math.min(1, 1.6F * k));
    }

    /** 斧を柄の端に寄せて握る: 振ったときに石突きが体に当たらない。 */
    private void chokeDown(float k) {
        if (axeGrip == null) return;
        var along = new org.joml.Vector3f(0, 3.5F * k, 0).rotate(KatanaRig.rotation(axeGrip));
        axeGrip.x += along.x;
        axeGrip.y += along.y;
        axeGrip.z += along.z;
    }

    /** 薙ぎ払いの前触れ: 斧を右後ろへ大きく引き、両手で握って腰を落とす。 */
    private void cleaveWindup(float t) {
        float k = ease(t / 8);
        axeHold(ScytheRig.swing(-80, 0.05F), k);
        torso.yRot += 0.8F * k;
        hips.y += 1.6F * k;
        legL.xRot = -0.55F * k;
        shinL.xRot = 0.6F * k;
        legR.xRot = 0.45F * k;
        shinR.xRot = 0.5F * k;
        head.yRot -= 0.5F * k;
    }

    /** 薙ぎ払い: 両手で水平に大きく振り抜き、体ごと左へ回る。 */
    private void cleave(float t) {
        float u = easeOut(t / 2.5F);
        float k = 1 - ease((t - 5) / 4);
        axeHold(ScytheRig.swing(Mth.lerp(u, -80, 60), 0.05F - 0.12F * Mth.sin(Mth.PI * u)), k);
        torso.yRot += Mth.lerp(u, 0.8F, -0.9F) * k;
        hips.yRot += Mth.lerp(u, 0.25F, -0.35F) * k;
        hips.y += 1.6F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.65F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.6F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.55F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.4F);
        ponytail.zRot -= 0.8F * u * k * hairSide;
        backHair.xRot += 0.3F * u * k;
        skirtTail.zRot += 0.6F * u * k;
        skirtLeft.zRot -= 0.35F * u * k;
    }

    /** 斧を両手で頭上へ振り上げる（k: 0〜1）。体を少し反らして伸び上がる。 */
    private void axeRaise(float k, double age) {
        float tremble = (float) Math.sin(age * 1.9) * 0.02F * k;
        axeHold(AXE_RAISED, k);
        torso.xRot -= 0.2F * k - tremble;
        head.xRot -= 0.15F * k;
        legL.xRot = -0.3F * k;
        legR.xRot = 0.3F * k;
    }

    /** 叩きつけ: 両手の斧を床まで振り下ろし、深くかがみ込む。 */
    private void axeSlam(float t) {
        float u = easeOut(t / 2.5F);
        float k = 1 - ease((t - 8) / 4);
        axeHold(AXE_RAISED.mix(AXE_LANDED, u), k);
        torso.xRot += 0.65F * u * k;
        hips.y += 2.8F * u * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -1.0F * u);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 1.2F * u);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.45F * u);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 1.1F * u);
        backHair.xRot -= 0.3F * u * k;
        ponytail.xRot -= 0.6F * u * k;
        skirtBack.xRot += 0.4F * u * k;
        skirtFront.xRot -= 0.3F * u * k;
    }

    /** 踏み込み斬りの前触れ: 低くかがみ、斧を右下へ引いて構える。小さく震える。 */
    private void leapWindup(float t, double age) {
        float k = ease(t / 6);
        grip(k, 0.65F - Mth.TWO_PI);                        // 斧は肩の外を越えて後ろへ回す（足元を通すと床に刺さる）
        if (axeGrip != null) axeGrip.zRot = -0.6F * Mth.sin(Mth.PI * k);
        hips.y += 2.6F * k;
        torso.xRot += 0.45F * k;
        torso.zRot += (float) Math.sin(age * 2.2) * 0.02F * k;
        head.xRot -= 0.4F * k;
        legL.xRot = -0.8F * k;
        shinL.xRot = 1.2F * k;
        legR.xRot = 0.3F * k;
        shinR.xRot = 1.1F * k;
        armR.xRot = 0.9F * k;
        armR.zRot = 0.12F + 0.42F * k;
        forearmR.xRot = -0.6F * k;
        armL.xRot = 0.5F * k;
        armL.zRot = -0.08F - 0.3F * k;
        skirtBack.xRot += 0.3F * k;
    }

    /** 踏み込み斬り（宙）: 斧を頭上へ振り上げ、ひざを曲げて飛び込む。 */
    private void leap(float t, double age) {
        axeRaise(ease(t / 3), age);
        legL.xRot = -0.9F;
        shinL.xRot = 1.1F;
        legR.xRot = 0.2F;
        shinR.xRot = 1.3F;
        backHair.xRot += 0.6F;
        ponytail.xRot += 0.7F;
        skirtBack.xRot += 0.5F;
        skirtFront.xRot -= 0.3F;
    }

    // ------------------------------------------------------------------ ビット型の動き

    /** ビットの展開: 左手を前へ差し出して指を開き、背中のビットを送り出す。顔を上げる。 */
    private void deploy(float t) {
        float k = ease(t / 5) * (1 - ease((t - 10) / 3));
        armL.xRot = Mth.lerp(k, armL.xRot, -1.65F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.45F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, 0);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.45F);
        torso.xRot -= 0.12F * k;
        head.xRot -= 0.2F * k;
        backHair.xRot += 0.25F * k;
        ponytail.xRot += 0.3F * k;
    }

    /** 短剣の二連撃: 踏み込んで突き、手首を返して斬り上げる。 */
    private void stab(float t) {
        if (t < 6) {
            thrust(t * 0.9F + 0.3F);
            return;
        }
        float u = easeOut((t - 6) / 2.5F);
        float k = 1 - ease((t - 9) / 3);
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, -1.4F, -2.2F));
        armR.yRot = Mth.lerp(u, -0.6F, 0.7F) * k;
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.15F);
        torso.yRot += Mth.lerp(u, -0.35F, 0.4F) * k;
        torso.xRot += 0.15F * k;
        hips.y += 1.2F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.7F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.6F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.6F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.6F);
        ponytail.zRot += 0.5F * u * k * hairSide;
    }

    /** 後ろ跳び: 体を少し反らし、両腕を広げて着地に備える。脚はそろえて曲げる。 */
    private void backstep(float t) {
        float k = ease(t / 3) * (1 - ease((t - 8) / 4));
        torso.xRot -= 0.25F * k;
        head.xRot += 0.2F * k;
        armL.zRot = Mth.lerp(k, armL.zRot, -0.9F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.9F);
        armL.xRot = Mth.lerp(k, armL.xRot, -0.3F);
        armR.xRot = Mth.lerp(k, armR.xRot, -0.3F);
        legL.xRot = -0.5F * k;
        legR.xRot = -0.3F * k;
        shinL.xRot = 0.9F * k;
        shinR.xRot = 0.8F * k;
        skirtFront.xRot -= 0.5F * k;
        backHair.xRot -= 0.3F * k;
        ponytail.xRot -= 0.4F * k;
    }

    // ------------------------------------------------------------------ 射撃型の動き

    /**
     * 小型銃の3連射: 実銃のように両手で構える。両腕を前へ伸ばして銃を目の高さ・体の中心線に置き、左手で右手を下から包む
     * （角度は、銃身が正面・握りが真下になり、左手が右手に重なるよう逆算した値）。上体を少し前へ倒し、足を前後に開いて腰を落とす。
     * 頭の上下の向きに合わせて両腕ごと狙いを上下させ、撃つたびに反動で手元が小さく跳ね上がる（kick: 撃った直後ほど 1）。
     */
    private void pistolAim(float t, float kick) {
        float k = ease(t / 5);                          // 下ろすときは、行動のつなぎで滑らかに戻る
        float pitch = head.xRot;
        armR.xRot = Mth.lerp(k, armR.xRot, -1.642F + pitch - 0.1F * kick);
        armR.yRot = Mth.lerp(k, armR.yRot, -0.362F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.155F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.273F - 0.12F * kick);
        if (gunGrip != null) {
            gunGrip.xRot = Mth.lerp(k, gunGrip.xRot, 0.321F);
            gunGrip.yRot = Mth.lerp(k, gunGrip.yRot, 0.027F);
            gunGrip.zRot = Mth.lerp(k, gunGrip.zRot, 0.391F);
        }
        armL.xRot = Mth.lerp(k, armL.xRot, -1.381F + pitch - 0.1F * kick);
        armL.yRot = Mth.lerp(k, armL.yRot, 0.426F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.086F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.59F - 0.12F * kick);
        torso.xRot += 0.07F * k;
        hips.y += 0.4F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.3F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.25F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.22F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.15F);
    }

    /**
     * レールガンを肩に当てて両手で構える（k: 0〜1）。右手は握り、左手は銃身の下に添える（角度は手が銃身に乗るよう逆算した値）。
     * 構えると銃身が体の左へ少し傾くので、上体を右へひねって、銃身を正面へ向ける。charge: 溜めの進み（体が少し震える）。
     */
    private void railHold(float k, double age, float charge) {
        float tremble = (float) Math.sin(age * 2.3) * 0.012F * charge;
        armR.xRot = Mth.lerp(k, armR.xRot, 0.051F);
        armR.yRot = Mth.lerp(k, armR.yRot, -0.372F);
        armR.zRot = Mth.lerp(k, armR.zRot, -0.397F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -1.955F + tremble);
        if (gunGrip != null) {
            gunGrip.xRot = Mth.lerp(k, gunGrip.xRot, 0.494F);
            gunGrip.yRot = Mth.lerp(k, gunGrip.yRot, -0.408F);
            gunGrip.zRot = Mth.lerp(k, gunGrip.zRot, -0.006F);
        }
        armL.xRot = Mth.lerp(k, armL.xRot, -0.94F);
        armL.yRot = Mth.lerp(k, armL.yRot, 0.372F);
        armL.zRot = Mth.lerp(k, armL.zRot, 0.568F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.203F + tremble);
        torso.yRot += 0.219F * k;
        head.yRot -= 0.219F * k;
        hips.y += 0.6F * k;
        hairFlare(charge, age);
        legL.xRot = Mth.lerp(k, legL.xRot, -0.35F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.3F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.3F);
    }

    // ------------------------------------------------------------------ 大鎌型の動き（持ち方と腕の逆算は ScytheRig）

    private void hold(ScytheRig.Grasp grasp, float dy) {
        hold(grasp, dy, 1);
    }

    /** weight は、右腕を今の姿勢から持ち方へ寄せる割合。 */
    private void hold(ScytheRig.Grasp grasp, float dy, float weight) {
        ScytheRig.reach(armR, forearmR, new org.joml.Vector3f(grasp.hand()).add(0, dy, 0), weight);
        scytheAim.set(grasp.aim());
        scytheLeftAt = grasp.leftAt();
        scytheLeftHold = grasp.leftHold();
    }

    /** 右後ろへ大きく引き、腰を落とす（k: 0〜1）。from はその前の持ち方。 */
    private void scytheWindup(float k, ScytheRig.Grasp from) {
        hold(from.mix(ScytheRig.swing(-80, 0.05F), k), 0);
        torso.yRot += 0.75F * k;
        torso.xRot += 0.12F * k;
        hips.y += 1.5F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.6F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.6F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.45F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.5F);
        head.yRot -= 0.5F * k;
    }

    /** 右から左へ、体ごと水平に刈る。fast までに振り抜き、rest から back tick かけて立て直す。 */
    private void scytheSweep(float t, float fast, float rest, float back, float end) {
        float u = easeOut(t / fast), k = 1 - ease((t - rest) / back);
        hold(ScytheRig.REST.mix(ScytheRig.swing(Mth.lerp(u, -80, end), 0.05F - 0.12F * Mth.sin(Mth.PI * u)), k), 0);
        torso.yRot += Mth.lerp(u, 0.75F, -0.85F) * k;
        torso.xRot += 0.12F * k;
        hips.yRot += Mth.lerp(u, 0, -0.3F) * k;
        hips.y += 1.5F * k;
        head.yRot += Mth.lerp(u, -0.5F, 0.5F) * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.6F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.6F);
        legR.xRot = Mth.lerp(k, legR.xRot, Mth.lerp(u, 0.45F, 0.6F));
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.45F);
        ponytail.zRot -= 0.8F * u * k * hairSide;
        backHair.xRot += 0.3F * u * k;
        skirtTail.zRot += 0.6F * u * k;
        skirtLeft.zRot -= 0.35F * u * k;
    }

    /** 返し刃: 刃を返して左下へ沈め、右上へ斬り上げる。体は逆へねじれ、伸び上がる。 */
    private void scytheRise(float t) {
        float in = ease(t / 3.2F), u = easeOut((t - 3.6F) / 2.4F), k = 1 - ease((t - 9) / 5);
        var grasp = ScytheRig.REST.mix(ScytheRig.back(Mth.lerp(u, 78, -78), Mth.lerp(u, -0.45F, 0.75F)), in * k);
        grasp.hand().z -= 2.6F * Mth.sin(Mth.PI * in);         // 立てた柄を左下へ回す間は、顔の前へ離して通す
        hold(grasp, 0);
        torso.yRot += Mth.lerp(u, -0.85F * in, 0.8F) * k;
        torso.xRot += Mth.lerp(u, 0.3F * in, -0.12F) * k;
        head.yRot -= Mth.lerp(u, -0.55F * in, 0.5F) * k;
        hips.y += Mth.lerp(u, 2.2F * in, 0.2F) * k;
        hips.yRot += 0.3F * u * k;
        legR.xRot = Mth.lerp(k, legR.xRot, -0.55F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, Mth.lerp(u, 0.8F, 0.25F));
        legL.xRot = Mth.lerp(k, legL.xRot, 0.45F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, Mth.lerp(u, 0.7F, 0.2F));
        ponytail.zRot += 0.8F * u * k * hairSide;
        backHair.xRot -= 0.15F * u * k;
        skirtTail.zRot -= 0.5F * u * k;
        skirtRight.zRot += 0.35F * u * k;
    }

    /** 月輪: 左手を腰の後ろへ回して円刃を取り、前へ投げる。戻ってきたら受けて、腰へ戻す。大鎌は右手に立てたまま。 */
    private void scytheRings(float t) {
        hold(ScytheRig.REST, 0);
        float take = ease(t / 4.2F), cast = easeOut((t - 4.8F) / 2.6F), caught = t - ScytheAndroid.RINGS_CATCH;
        float stow = ease((caught - 1.5F) / 4.5F), out = cast * (1 - stow);
        var hand = new org.joml.Vector3f(ScytheRig.RING_DOCK).lerp(ScytheRig.RING_THROW, out);
        hand.x += 3 * Mth.sin(Mth.PI * out);                    // 体の外側を回す
        if (caught > 0) hand.z += 1.6F * Mth.sin(Mth.PI * Mth.clamp(caught / 3, 0, 1));
        ScytheRig.reach(armL, forearmL, hand, take);
        float wind = take * (1 - cast), lean = cast * (1 - stow);
        torso.yRot += -0.5F * wind + 0.45F * lean - 0.3F * stow * (1 - ease((caught - 5) / 2));
        torso.xRot += 0.18F * lean;
        head.yRot += 0.4F * wind - 0.4F * lean;
        hips.y += 0.7F * Math.max(wind, lean);
        legL.xRot = Mth.lerp(lean, legL.xRot, 0.3F);
        legR.xRot = Mth.lerp(lean, legR.xRot, -0.4F);
        shinR.xRot = Mth.lerp(lean, shinR.xRot, 0.4F);
        ponytail.xRot += 0.25F * lean;
    }

    /** 影渡り: 大鎌を抱えるように身をかがめる（体を黒い円へ縮めるのは AndroidRenderer）。 */
    private void scytheSink(float k) {
        hold(ScytheRig.REST, 0);
        torso.xRot += 0.45F * k;
        head.xRot += 0.3F * k;
        hips.y += 3 * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.9F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 1.3F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.1F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.9F);
        ponytail.xRot -= 0.5F * k;
    }

    /** 引き寄せ: 刃を下へ向けて遠くへ伸ばし、引っ掛けるように手前へ引く。 */
    private void scytheHook(float t) {
        float out = ease(t / 6), draw = easeOut((t - ScytheAndroid.HOOK_PULL + 1.5F) / 4), back = ease((t - 13) / 5);
        hold(ScytheRig.REST.mix(ScytheRig.HOOK_REACH, out).mix(ScytheRig.HOOK_DRAW, draw).mix(ScytheRig.REST, back), 0);
        float k = 1 - back, lean = (out - 1.7F * draw) * k;
        torso.xRot += 0.35F * lean;
        torso.yRot += (-0.25F * out + 0.6F * draw) * k;
        head.xRot -= 0.25F * lean;
        head.yRot -= (-0.25F * out + 0.6F * draw) * k;
        hips.z += 1.2F * draw * k;
        hips.y += (0.5F * out + 0.9F * draw) * k;
        legL.xRot = Mth.lerp(out * k, legL.xRot, -0.55F);
        shinL.xRot = Mth.lerp(out * k, shinL.xRot, 0.35F + 0.4F * draw);
        legR.xRot = Mth.lerp(out * k, legR.xRot, 0.35F);
        shinR.xRot = Mth.lerp(out * k, shinR.xRot, 0.4F);
        ponytail.xRot += 0.5F * draw * k;
        skirtBack.xRot += 0.3F * draw * k;
    }

    /** 皆既の間: 大鎌を右後ろに掲げ、左手を黒い太陽へ差し向ける。閉じる前に両手で引いて構える。 */
    private void scytheChannel(float t, int length, double age) {
        float k = ease(t / 7), ready = ease((t - length + ScytheAndroid.TOTALITY_READY) / (ScytheAndroid.TOTALITY_READY - 1));
        float tremble = (float) Math.sin(age * 1.6) * 0.12F * k;
        scytheWindup(ready, ScytheRig.REST.mix(ScytheRig.CHANNEL, k));
        float open = k * (1 - ready);
        torso.yRot += 0.28F * open;
        torso.xRot -= 0.08F * open;
        head.yRot -= 0.24F * open;
        head.xRot -= 0.06F * open;
        ScytheRig.reach(armL, forearmL, new org.joml.Vector3f(1.6F + tremble, -8.2F, -8.2F), open);
        legL.xRot = Mth.lerp(open, legL.xRot, -0.32F);
        legR.xRot = Mth.lerp(open, legR.xRot, 0.32F);
        // 黒い太陽へ吸われるように、髪とスカートが前へなびく
        float pull = open * (0.8F + 0.2F * (float) Math.sin(age * 0.5));
        sideLockL.xRot -= 0.5F * pull;
        sideLockR.xRot -= 0.5F * pull;
        ponytail.xRot -= 0.35F * pull;
        skirtFront.xRot -= 0.35F * pull;
    }

    /** 待機中: 左の手のひらに小さな日食を浮かべて、首をかしげて眺める。 */
    private void scythePlay(float t, float age) {
        float k = ease((t - 2) / 12) * (1 - ease((t - ScytheAndroid.PLAY + 12) / 11));
        hold(ScytheRig.REST, 0);
        ScytheRig.reach(armL, forearmL, new org.joml.Vector3f(ScytheGear.PALM).add(0, 0.2F * Mth.sin(age * 0.12F), 0), k);
        head.xRot = Mth.lerp(k, head.xRot, 0.24F);
        head.yRot = Mth.lerp(k, head.yRot, -0.36F);
        head.zRot += 0.04F * Mth.sin(age * 0.06F) * k;
    }

    // ------------------------------------------------------------------ 換装型の動き（尾の形は ShiftGear が同じ時刻から決める）

    /** 右手を尾のラッチへ回す。目線が先に向き、切り替わると手を離す。 */
    private void shiftChange(float t) {
        float reach = ShiftMotion.hold(t, 0, 3.5F, ShiftAndroid.SHIFT_SWAP + .5F, ShiftAndroid.SHIFT);
        float glance = ShiftMotion.hold(t, 0, 2.2F, ShiftAndroid.SHIFT_SWAP, ShiftAndroid.SHIFT - 1);
        armR.xRot = Mth.lerp(reach, armR.xRot, .65F);
        armR.zRot = Mth.lerp(reach, armR.zRot, .33F);
        forearmR.xRot = Mth.lerp(reach, forearmR.xRot, -.85F);
        torso.yRot -= .26F * reach;
        head.yRot += .46F * glance;
        head.zRot += .12F * glance;
        hips.x += .36F * reach;
    }

    /** 刃の重さを軸足で受ける。腰が切り返し、肩と髪が遅れて追い付く。 */
    private void shiftSlash(float t, int hit, float end) {
        float stance = ShiftMotion.hold(t, 0, hit - 2, hit + 2, end);
        float coil = ShiftMotion.hold(t, 0, hit - 2, hit - 2, hit + 1);
        float cut = ShiftMotion.hold(t, hit - 2, hit + 1, hit + 2, end);
        float trail = ShiftMotion.hold(t, hit - 1, hit + 2.5F, hit + 3, end);
        hips.x += -.65F * coil + .7F * cut;
        hips.z += .38F * coil - .48F * cut;
        hips.y += .62F * stance;
        hips.yRot += .28F * coil - .34F * cut;
        torso.yRot += .30F * coil - .33F * trail;
        head.yRot -= .42F * coil - .45F * cut;
        armR.zRot = Mth.lerp(stance, armR.zRot, .48F + .25F * cut);
        armL.zRot = Mth.lerp(stance, armL.zRot, -.52F - .21F * coil);
        armL.xRot = Mth.lerp(stance, armL.xRot, -.38F + .28F * trail);
        forearmR.xRot = Mth.lerp(stance, forearmR.xRot, -.56F + .28F * cut);
        legL.xRot = Mth.lerp(stance, legL.xRot, -.32F);
        legR.xRot = Mth.lerp(stance, legR.xRot, .24F);
        shinL.xRot += .30F * cut;
        shinR.xRot += .30F * coil;
        skirtLeft.zRot -= .13F * trail;
        ponytail.zRot += .19F * (trail - coil) * hairSide;
    }

    /** 左手で射線を示して重心を前に送り、貫いた直後に少し沈む。 */
    private void shiftThrust(float t, float start, int hit, float end) {
        float set = ShiftMotion.hold(t, start, hit - 2, hit + 2, end);
        float load = ShiftMotion.hold(t, start, hit - 2, hit - 2, hit);
        float push = ShiftMotion.hold(t, hit - 2, hit, hit + 1, end);
        armL.xRot = Mth.lerp(set, armL.xRot, -1.15F - .39F * push + .4F * head.xRot);
        armL.yRot = Mth.lerp(set, armL.yRot, .19F);
        forearmL.xRot = Mth.lerp(set, forearmL.xRot, -.43F + .35F * push);
        armR.xRot = Mth.lerp(set, armR.xRot, .39F + .16F * push);
        forearmR.xRot = Mth.lerp(set, forearmR.xRot, -.78F);
        torso.xRot += .20F * push - .08F * load;
        torso.yRot -= .17F * set;
        hips.x -= .23F * load;
        hips.y += .55F * push;
        hips.z += .7F * load - .95F * push;
        legL.xRot = Mth.lerp(set, legL.xRot, -.29F - .28F * push);
        shinL.xRot += .37F * push;
        legR.xRot = Mth.lerp(set, legR.xRot, .28F);
        skirtBack.xRot += .17F * push;
    }

    /** 砲に右手を添え、発射してから肩・上体・膝へ順番に反動を逃がす。 */
    private void shiftShot(float t, float start, float ready, int fire, float end, float kick) {
        float brace = ShiftMotion.hold(t, start, ready, fire + ShiftAndroid.FLASH, end);
        float settle = ShiftMotion.hold(t, fire + 1, fire + 3.5F, fire + 3.5F, end);
        armR.xRot = Mth.lerp(brace, armR.xRot, -.20F + .10F * head.xRot - .10F * kick);
        armR.zRot = Mth.lerp(brace, armR.zRot, .38F);
        forearmR.xRot = Mth.lerp(brace, forearmR.xRot, -.88F - .18F * kick);
        armL.xRot = Mth.lerp(brace, armL.xRot, -.82F);
        armL.yRot = Mth.lerp(brace, armL.yRot, .34F);
        torso.xRot += .07F * brace - .23F * kick + .06F * settle;
        head.xRot -= .09F * kick;
        hips.z += .8F * kick;
        hips.y += .51F * settle;
        legL.xRot = Mth.lerp(brace, legL.xRot, -.22F);
        legR.xRot = Mth.lerp(brace, legR.xRot, .25F);
        legL.zRot -= .12F * brace;
        legR.zRot += .12F * brace;
        shinR.xRot += .19F * settle;
        ponytail.xRot -= .17F * settle;
    }

    /** 三変では前の技の足運びを残したまま次の技へ重心を移す。 */
    private void sanpen(float t) {
        shiftSlash(t, ShiftAndroid.SANPEN_SLASH, ShiftAndroid.SANPEN_THRUST - 3);
        shiftThrust(t, ShiftAndroid.SANPEN_SLASH + 2, ShiftAndroid.SANPEN_THRUST, ShiftAndroid.SANPEN_SHOT - 4);
        shiftShot(t, ShiftAndroid.SANPEN_THRUST + 2, ShiftAndroid.SANPEN_SHOT - 3, ShiftAndroid.SANPEN_SHOT, ShiftAndroid.SANPEN,
                ShiftMotion.recoil(t, ShiftAndroid.SANPEN_SHOT));
        float airborne = ShiftMotion.hold(t, ShiftAndroid.SANPEN_TO_LANCE - 1, ShiftAndroid.SANPEN_TO_LANCE + 2.5F,
                ShiftAndroid.SANPEN_TO_LANCE + 3, ShiftAndroid.SANPEN_THRUST);
        legR.xRot -= .46F * airborne;
        shinR.xRot += .88F * airborne;
        shinL.xRot += .44F * airborne;
        skirtFront.xRot -= .17F * airborne;
    }

    /** 尾を迎えて右の手のひらに乗せ、二度整えてから房の仕上がりを見る。 */
    private void shiftPlay(float t, float age) {
        float hold = ShiftMotion.cradle(t), brush = ShiftMotion.brush(t);
        float inspect = ShiftMotion.hold(t, 58, 64, 68, 76);
        armR.xRot = Mth.lerp(hold, armR.xRot, -.62F - .10F * inspect);
        armR.yRot = Mth.lerp(hold, armR.yRot, -.45F);
        armR.zRot = Mth.lerp(hold, armR.zRot, .035F);
        forearmR.xRot = Mth.lerp(hold, forearmR.xRot, -1.03F - .13F * inspect);
        armL.xRot = Mth.lerp(hold, armL.xRot, -.71F);
        armL.yRot = Mth.lerp(hold, armL.yRot, .48F);
        forearmL.xRot = Mth.lerp(hold, forearmL.xRot, -.8F);
        torso.yRot -= .12F * hold;
        head.xRot = Mth.lerp(hold, head.xRot, .37F + .05F * brush - .13F * inspect);
        head.yRot += (.17F - .11F * brush) * hold;
        head.zRot += .13F * inspect;
        hips.x -= .31F * hold;
        armR.xRot += .018F * Mth.sin(age * .11F) * hold;
    }

    private void shiftBrushHand(float t) {
        float contact = ShiftMotion.hold(t, 10, 19, 60, 68);
        if (contact <= 0) return;
        float stroke = ShiftMotion.brush(t);
        // Both shoulders share the torso frame. Place the brushing palm along the tuft supported by the other hand.
        var support = new org.joml.Vector3f(0, 4.2F, 0).rotate(KatanaRig.rotation(forearmR))
                .add(forearmR.x, forearmR.y, forearmR.z).rotate(KatanaRig.rotation(armR)).add(armR.x, armR.y, armR.z);
        var offset = new org.joml.Vector3f(1.35F + 2.45F * stroke, -.55F - .48F * stroke, -.50F - .98F * stroke)
                .rotate(KatanaRig.rotation(torso).conjugate());
        var target = support.add(offset).sub(armL.x, armL.y, armL.z);
        KatanaRig.fitLimb(armL, forearmL, 4.2F, target, new org.joml.Vector3f(1, .75F, -.1F), contact);
    }

    // ------------------------------------------------------------------ 放電型の動き

    /** アーク: 右腕を相手へまっすぐ伸ばし、指先から放つ。左手は腰の機械の方へ引く。 */
    /** 支援型の護身: 右足を踏み込み、照射器の付いた右腕を前へ突き出す。 */
    private void medicProd(float t) {
        int prod = io.github.genichimaruo.singulo.android.MedicAndroid.PROD;
        float k = ease(t / io.github.genichimaruo.singulo.android.MedicAndroid.PROD_HIT) * (1 - ease((t - (prod - 4)) / 4));
        armR.xRot = Mth.lerp(k, armR.xRot, -1.45F);
        armR.yRot = Mth.lerp(k, armR.yRot, -0.1F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.05F);
        armL.xRot = Mth.lerp(k, armL.xRot, 0.3F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.7F);
        torso.yRot += 0.22F * k;
        head.yRot -= 0.22F * k;
        legR.xRot = Mth.lerp(k, legR.xRot, -0.45F);
        legL.xRot = Mth.lerp(k, legL.xRot, 0.3F);
    }

    /** 支援型の鼓舞: 右手の癒しの立方体を高く掲げ、左手を胸に当てる。 */
    private void medicRally(float t) {
        int pose = io.github.genichimaruo.singulo.android.MedicAndroid.RALLY_POSE;
        float k = ease(t / 5) * (1 - ease((t - (pose - 5)) / 5));
        armR.xRot = Mth.lerp(k, armR.xRot, -2.75F);
        // 振り上げた腕ではZ回転の向きが逆になる。立方体を額に埋めず、頭の右外側に掲げる。
        armR.zRot = Mth.lerp(k, armR.zRot, -0.9F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.05F);
        armL.xRot = Mth.lerp(k, armL.xRot, -0.7F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.3F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -1.2F);
        head.xRot -= 0.2F * k;
    }

    /** 支援型のドローンの送り出し: 右手の立方体を仲間へ向け、左手を胸の前に添える。 */
    private void medicRepair(float t) {
        int pose = io.github.genichimaruo.singulo.android.MedicAndroid.REPAIR_POSE;
        float k = ease(t / 4) * (1 - ease((t - (pose - 4)) / 4));
        armR.xRot = Mth.lerp(k, armR.xRot, -1.3F + head.xRot);
        armR.yRot = Mth.lerp(k, armR.yRot, -0.2F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.1F);
        armL.xRot = Mth.lerp(k, armL.xRot, -0.6F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.35F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -1.1F);
    }

    /** 支援型の障壁: 両腕を前へ広げて掲げ、障壁を押し出す。 */
    private void medicBarrier(float t) {
        int pose = io.github.genichimaruo.singulo.android.MedicAndroid.BARRIER_POSE;
        float k = ease(t / 6) * (1 - ease((t - (pose - 5)) / 5));
        armR.xRot = Mth.lerp(k, armR.xRot, -1.9F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.45F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.15F);
        armL.xRot = Mth.lerp(k, armL.xRot, -1.9F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.45F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.15F);
        torso.xRot -= 0.08F * k;
        head.xRot -= 0.15F * k;
    }

    private void sparkArc(float t) {
        int arc = SparkAndroid.ARC;
        float k = ease(t / 3) * (1 - ease((t - (arc - 4)) / 4));
        float kick = Mth.clamp(1 - Math.abs(t - SparkAndroid.ARC_FIRE) / 2, 0, 1);
        float pitch = head.xRot;
        armR.xRot = Mth.lerp(k, armR.xRot, -1.55F + pitch - 0.15F * kick);
        armR.yRot = Mth.lerp(k, armR.yRot, -0.12F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.05F);
        armL.xRot = Mth.lerp(k, armL.xRot, 0.35F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.25F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.6F);
        torso.yRot += 0.18F * k;
        head.yRot -= 0.18F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.25F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.2F);
    }

    /** 掌底放電: 左足を踏み込み、左の掌を前へ突き出す。 */
    private void sparkPalm(float t) {
        int hit = SparkAndroid.PALM_HIT;
        float k = ease(t / hit) * (1 - ease((t - 8) / 4));
        armL.xRot = Mth.lerp(k, armL.xRot, -1.5F);
        armL.yRot = Mth.lerp(k, armL.yRot, 0.15F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, 0);
        armR.xRot = Mth.lerp(k, armR.xRot, 0.4F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.9F);
        torso.yRot -= 0.3F * k;
        torso.xRot += 0.12F * k;
        head.yRot += 0.3F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.55F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.3F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.35F);
        hips.y += 0.6F * k;
    }

    /** 電場: 片膝を落とし、右の掌を床へ当てる。 */
    private void sparkField(float t) {
        int field = SparkAndroid.FIELD;
        float k = ease(t / 5) * (1 - ease((t - (field - 4)) / 4));
        torso.xRot = Mth.lerp(k, torso.xRot, 1.29F);
        head.xRot -= 0.88F * k;
        armR.xRot = Mth.lerp(k, armR.xRot, -1.24F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.07F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.08F);
        armL.xRot = Mth.lerp(k, armL.xRot, 0.2F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.35F);
        float standingDepth = Math.max(soleDepth(legL, shinL), soleDepth(legR, shinR));
        legL.xRot = Mth.lerp(k, legL.xRot, -1.64F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 2.42F);
        legR.xRot = Mth.lerp(k, legR.xRot, -1.03F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 2.59F);
        // 太腿と脛は各6画素。床に近い方の足を支点に、別々の親を持つ腰と脚を一緒に下ろす。
        float drop = Mth.lerp(k, standingDepth, 12) - Math.max(soleDepth(legL, shinL), soleDepth(legR, shinR));
        hips.y += drop;
        legL.y += drop;
        legR.y += drop;
        skirtFront.xRot -= 0.95F * k;
        skirtBack.xRot += 0.55F * k;
        skirtTail.xRot += 1.0F * k;
    }

    private static float soleDepth(ModelPart thigh, ModelPart shin) {
        float angle = thigh.xRot + shin.xRot;
        return 6 * Mth.cos(thigh.xRot) + 6 * Math.max(0, Mth.cos(angle)) + 1.45F * Math.abs(Mth.sin(angle));
    }

    /** 天雷の溜め: 両腕を頭上へ掲げ、上を見上げる。溜まるほど髪が逆立ち、腕が小さく震える。 */
    private void tenraiCharge(float t, double age) {
        int charge = SparkAndroid.TENRAI_CHARGE;
        float k = ease(t / 8);
        float c = Mth.clamp(t / charge, 0, 1);
        tenraiPose(k, 0, c, age);
    }

    private void tenraiPose(float k, float down, float c, double age) {
        float tremble = (float) Math.sin(age * 2.7) * 0.03F * c;
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(down, -2.85F + tremble, -1.35F));
        armL.xRot = Mth.lerp(k, armL.xRot, Mth.lerp(down, -2.85F - tremble, -1.35F));
        // 掲げたときも両方の電極を髪の外に出す。
        armR.zRot = Mth.lerp(k, armR.zRot, Mth.lerp(down, -0.27F, -0.1F));
        armL.zRot = Mth.lerp(k, armL.zRot, Mth.lerp(down, 0.27F, 0.1F));
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, Mth.lerp(down, -0.15F, -0.1F));
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, Mth.lerp(down, -0.15F, -0.1F));
        torso.xRot += Mth.lerp(down, -0.12F, 0.15F) * k;
        head.xRot = Mth.lerp(k * (1 - down), head.xRot, -0.55F);
        hips.y += Mth.lerp(down, 0.4F, 0.8F) * k;
        hairFlare(c * 1.3F, age);
        backHair.xRot += 0.25F * c;
        skirtFront.xRot -= 0.15F * c;
        skirtBack.xRot += 0.2F * c;
    }

    /** 天雷を落とす: 掲げた両腕を前へ振り下ろして相手を指し、髪が落ち着くまで構えを残す。 */
    private void tenraiStrike(float t, double age) {
        float down = ease(t / SparkAndroid.STRIKE_HIT);
        float hold = 1 - ease((t - (SparkAndroid.TENRAI_STRIKE - 6)) / 6);
        // 振り下ろしは、頭・髪・腰と腕の震えまで溜めの最終姿勢から引き継ぐ。
        tenraiPose(hold, down, 1 - ease(t / 10), age);
    }

    /** 待機中の放電遊び: 右手を顔の前へ上げ、指先の間ではじける火花を眺める。 */
    private void sparkPlay(float t, float age) {
        float k = ease(t / 8) * (1 - ease((t - (SparkAndroid.PLAY - 10)) / 10));
        float flick = Mth.sin(age * 0.9F) * 0.04F;
        armR.xRot = Mth.lerp(k, armR.xRot, -1.0F);
        armR.yRot = Mth.lerp(k, armR.yRot, 0.35F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -1.55F + flick);
        head.yRot = Mth.lerp(k, head.yRot, -0.25F);
        head.xRot = Mth.lerp(k, head.xRot, 0.12F);
        head.zRot += 0.08F * k;
    }

    /** レールガンを溜めている間、髪がふわっと浮いて広がる（c: 0〜1）。毛先は小さく揺れる。 */
    private void hairFlare(float c, double age) {
        if (c <= 0) {
            return;
        }
        float sway = (float) Math.sin(age * 0.35) * 0.05F * c;
        backHair.xRot += 0.3F * c + sway;
        sideLockL.zRot -= (0.3F * c + sway) * hairSide;
        sideLockR.zRot += (0.3F * c - sway) * hairSide;
        sideLockL.xRot -= 0.1F * c;
        sideLockR.xRot -= 0.1F * c;
        ponytail.zRot -= (0.35F * c + sway) * hairSide;
        ponytail.xRot += 0.15F * c;
        ahoge.xRot -= 0.2F * c;
    }

    /** レールガンの発射: 構えたまま、反動で上体と銃が跳ね上がり、少しのけぞってから戻る。 */
    private void railFire(float t, double age) {
        railHold(1, age, 0);
        hairFlare(1 - ease(t / 8), age);           // 溜めで広がった髪は、撃ったあと落ち着く
        float kick = (1 - ease(t / 6)) * ease(t * 2);
        torso.xRot -= 0.3F * kick;
        forearmR.xRot -= 0.25F * kick;
        forearmL.xRot -= 0.25F * kick;
        head.xRot -= 0.15F * kick;
        backHair.xRot += 0.4F * kick;
        ponytail.xRot += 0.5F * kick;
        skirtBack.xRot += 0.3F * kick;
    }

    // ------------------------------------------------------------------ 鞭型の動き

    /** 鞭打ちの前触れ: 右腕を頭の上・後ろへ高く上げ、体を少し反らす。左腕は前へ。 */
    private void lashWindup(float t) {
        float k = ease(t / 6);
        armR.xRot = Mth.lerp(k, armR.xRot, -2.75F);
        armR.zRot = Mth.lerp(k, armR.zRot, -0.45F);        // 上げた右腕は、負の向きで頭の外へ開く
        forearmR.xRot = -0.5F * k;
        torso.xRot -= 0.18F * k;
        torso.yRot += 0.35F * k;
        armL.xRot = -0.8F * k;
        armL.zRot = -0.08F - 0.3F * k;
        legL.xRot = -0.35F * k;
        legR.xRot = 0.3F * k;
        ponytail.xRot -= 0.2F * k;
        head.xRot -= 0.1F * k;
    }

    /** 打ち込み: 腕を一気に前へ振り下ろす（2 tick）。体を前へ倒し、髪とスカートが遅れてついてくる。 */
    private void lash(float t, float amount) {
        float u = easeOut(t / 2);
        float k = (1 - ease((t - 3) / 5)) * amount;
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, -2.75F, -1.15F));
        armR.zRot = Mth.lerp(k, armR.zRot, Mth.lerp(u, -0.45F, 0.15F));
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.1F);
        torso.xRot += 0.3F * u * k;
        torso.yRot += Mth.lerp(u, 0.35F, -0.25F) * k;
        hips.y += 0.8F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.55F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.5F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.45F);
        armL.xRot = Mth.lerp(k, armL.xRot, 0.3F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.5F);
        backHair.xRot += 0.35F * u * k;
        ponytail.xRot += 0.5F * u * k;
        skirtBack.xRot += 0.3F * u * k;
    }

    /** 近くへの横払い: 手首を返して横に鋭く払う。 */
    private void crack(float t) {
        float u = easeOut(t / 2);
        float k = 1 - ease((t - 3) / 4);
        armR.xRot = Mth.lerp(k, armR.xRot, -1.35F);
        armR.yRot = Mth.lerp(u, 0.9F, -0.8F) * k;
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.2F);
        torso.yRot += Mth.lerp(u, 0.35F, -0.4F) * k;
        hips.y += 0.5F * k;
    }

    /** 絡め取り: 投げてから、腕を後ろへ引き、体を反らして引き寄せる。 */
    private void bind(float t) {
        if (t < io.github.genichimaruo.singulo.android.WhipAndroid.BIND_THROW) {
            lash(t * 0.6F, 1F);
            return;
        }
        float k = ease((t - io.github.genichimaruo.singulo.android.WhipAndroid.BIND_THROW) / 4) * (1 - ease((t - io.github.genichimaruo.singulo.android.WhipAndroid.BIND + 4) / 4));
        float tug = Mth.sin(t * 0.9F) * 0.08F;
        armR.xRot = Mth.lerp(k, -1.15F, 0.45F + tug);
        armR.zRot = 0.2F;
        forearmR.xRot = -0.9F * k;
        armL.xRot = Mth.lerp(k, 0.2F, -0.7F);
        forearmL.xRot = -0.8F * k;
        armL.zRot = -0.3F;
        torso.xRot -= 0.25F * k;
        hips.y += 1.4F * k;
        legL.xRot = -0.6F * k;
        shinL.xRot = 0.5F * k;
        legR.xRot = 0.5F * k;
        shinR.xRot = 0.6F * k;
        ponytail.xRot -= 0.2F * k;
        skirtFront.xRot -= 0.2F * k;
    }

    /** 叩きつけの前触れ: 右腕を頭上に掲げて鞭を回す（腕が小さく円を描く）。体は伸び上がる。 */
    private void slamWindup(float t, double age) {
        float k = ease(t / 5);
        double spin = age * 1.4;
        armR.xRot = Mth.lerp(k, armR.xRot, -2.9F + (float) Math.sin(spin) * 0.15F);
        armR.zRot = Mth.lerp(k, armR.zRot, -0.45F + (float) Math.cos(spin) * 0.13F);
        forearmR.xRot = -0.2F * k;
        torso.xRot -= 0.12F * k;
        hips.y -= 0.6F * k;
        armL.zRot = -0.08F - 0.5F * k;
        armL.xRot = -0.3F * k;
        head.xRot -= 0.25F * k;
        skirtLeft.zRot -= 0.15F * k;
        skirtRight.zRot += 0.15F * k;
    }

    /** 叩きつけ: 深くかがみ込みながら、腕を床まで振り下ろす。 */
    private void slam(float t) {
        float u = easeOut(t / 2);
        float k = 1 - ease((t - 8) / 5);
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, -2.9F, -0.55F));
        armR.zRot = Mth.lerp(k, armR.zRot, Mth.lerp(u, -0.45F, 0.1F));
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.2F);
        torso.xRot += 0.6F * u * k;
        hips.y += 2.6F * u * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.9F * u);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 1.2F * u);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.4F * u);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 1.1F * u);
        armL.xRot = Mth.lerp(k, armL.xRot, 0.4F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.7F);
        backHair.xRot -= 0.3F * u * k;
        ponytail.xRot -= 0.6F * u * k;
        skirtBack.xRot += 0.4F * u * k;
        skirtFront.xRot -= 0.3F * u * k;
    }

    /** 作業台で作る: 少し前かがみで、両手を前に出し、交互にとんとんと手を動かす。 */
    private void crafting(float age) {
        float beat = age * 0.45F;
        // 上体を少し前へ。頭は軽くうつむく程度（作業台を見下ろして首が折れないように、見る向きは使わない）
        torso.xRot += 0.12F;
        head.xRot = 0.2F;
        armL.xRot = -0.9F + Mth.sin(beat) * 0.25F;
        armR.xRot = -0.9F - Mth.sin(beat) * 0.25F;
        armL.zRot = -0.18F;
        armR.zRot = 0.18F;
        forearmL.xRot = -0.6F - Math.max(0, Mth.sin(beat)) * 0.4F;
        forearmR.xRot = -0.6F - Math.max(0, -Mth.sin(beat)) * 0.4F;
    }

    /** 採掘: 左手のツルハシを振りかぶって、振り下ろす。 */
    private void mining(float age) {
        float beat = age * 0.32F;
        float s = Mth.sin(beat);
        float down = s > 0 ? s * s : s * 0.6F;          // 振り下ろしは速く、振りかぶりはゆっくり
        torso.xRot += 0.1F;
        head.xRot = 0.25F;
        armL.xRot = -1.5F + down * 1.0F;
        armL.zRot = 0.1F - 0.22F * Math.max(0, down);      // 上げたひじは頭の外へ
        forearmL.xRot = -0.45F;
        armR.xRot = -0.25F;
        armR.zRot = 0.18F;
        forearmR.xRot = -0.3F;
    }

    private void lowPower() {
        torso.xRot += 0.3F;
        head.xRot += 0.55F;
        armL.zRot = -0.02F;
        armR.zRot = 0.05F;
        forearmL.xRot = 0;
        forearmR.xRot = 0;
        ponytail.xRot -= 0.15F;
    }

    /** 正座して、うつむいて充電する。 */
    /**
     * ソーラー充電: 左手を体の左外へ開きながら空へ掲げる（少し後ろへ反らして、手とパネルが顔にかからないように）。
     * 顔はパネルの方を見上げる。
     */
    private void solar(float t, float age) {
        float k = ease(t / 8);
        armL.xRot = Mth.lerp(k, armL.xRot, -3.3F);
        // 頭上に掲げた腕は、z の回転の向きが下ろしたときと逆になる（正で体の左外へ開く）
        armL.zRot = Mth.lerp(k, armL.zRot, 0.48F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, 0.1F);
        head.xRot -= 0.3F * k;
        head.yRot += 0.25F * k;
        head.zRot -= 0.06F * k;
        torso.xRot -= 0.06F * k + Mth.sin(age * 0.06F) * 0.01F;
        armR.zRot = Mth.lerp(k, armR.zRot, 0.18F);
    }

    /** ソーラーをたたむ: パネルがたたまれるあいだは腕を掲げたまま、そのあと腕を下ろす。 */
    private void solarFold(float t, float age) {
        float down = ease((t - 9) / 10);
        float keep = 1 - down;
        solar(8 * keep, age);
    }

    /**
     * 座って充電（女の子座り）: ひざを前でそろえて床につき、すねを左右の外へ折り返して、その間に腰を下ろす。
     * 両手はひざの間の床に軽くつく。少しうつむいて首をかしげる。
     */
    private void resting(float t, float age) {
        float k = ease(t / 12);
        hips.y += 10.5F * k;
        legL.y += 10.5F * k;
        legR.y += 10.5F * k;
        // 太ももは前へ水平に、少し内向き（ひざが寄る）
        legL.xRot = -1.5F * k;
        legR.xRot = -1.5F * k;
        legL.yRot = 0.2F * k;
        legR.yRot = -0.2F * k;
        // すねは後ろへ折り返し、外へ開く
        shinL.xRot = 2.9F * k;
        shinR.xRot = 2.9F * k;
        shinL.zRot = 0.6F * k;
        shinR.zRot = -0.6F * k;
        torso.xRot += 0.15F * k;
        head.xRot = Mth.lerp(k, head.xRot, 0.25F + Mth.sin(age * 0.05F) * 0.03F);
        head.zRot += 0.14F * k;
        // 両手はひざの間の床へ
        armL.xRot = Mth.lerp(k, armL.xRot, -0.45F);
        armL.zRot = Mth.lerp(k, armL.zRot, 0.22F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.2F);
        armR.xRot = Mth.lerp(k, armR.xRot, -0.45F);
        armR.zRot = Mth.lerp(k, armR.zRot, -0.22F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.2F);
        skirtFront.xRot -= 1.0F * k;
        skirtLeft.zRot -= 0.6F * k;
        skirtRight.zRot += 0.6F * k;
        skirtBack.xRot += 0.35F * k;
        skirtTail.xRot += 0.4F * k;
        skirtTail.zRot += 0.3F * k;
    }

    /**
     * 水上であお向けに浮かんで休む（体を寝かせるのは描画のほう）: 両腕を横へ大きく広げ、脚はそろえて少しだけ開き、頭は少し後ろへ。
     * 手足が波にゆられて、ゆっくり漂う。
     */
    private void floatingRest(float t, float age) {
        float k = ease(t / 14);
        float drift = Mth.sin(age * 0.06F);
        armL.zRot = Mth.lerp(k, armL.zRot, -1.25F - 0.08F * drift);
        armR.zRot = Mth.lerp(k, armR.zRot, 1.25F + 0.08F * drift);
        armL.xRot = Mth.lerp(k, armL.xRot, 0.1F);
        armR.xRot = Mth.lerp(k, armR.xRot, 0.1F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.25F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.25F);
        legL.xRot = Mth.lerp(k, legL.xRot, 0.05F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.05F);
        legL.zRot = -(0.12F + 0.03F * drift) * k;
        legR.zRot = (0.12F + 0.03F * drift) * k;
        shinL.xRot = 0.15F * k;
        shinR.xRot = 0.15F * k;
        head.xRot = Mth.lerp(k, head.xRot, -0.35F + 0.04F * drift);
        skirtFront.xRot -= 0.15F * k;
    }

    /**
     * 水の底でひざを抱えて座って休む: 腰を底まで下げ、ひざを胸の前に立て、両腕でひざを抱える。頭はひざにのせるように少し下げ、
     * 水にゆられて、体がゆっくり前後に揺れる。
     */
    private void seabedRest(float t, float age) {
        float k = ease(t / 14);
        float sway = Mth.sin(age * 0.05F);
        hips.y += 10.5F * k;
        legL.y += 10.5F * k;
        legR.y += 10.5F * k;
        // 太ももは前へ高く上げ（ひざを立てる）、すねは下へ折り返す
        legL.xRot = -2.2F * k;
        legR.xRot = -2.2F * k;
        legL.yRot = 0.08F * k;
        legR.yRot = -0.08F * k;
        shinL.xRot = 2.3F * k;
        shinR.xRot = 2.3F * k;
        torso.xRot += (0.35F + 0.04F * sway) * k;
        // 両腕は前へのばして、すねのまわりを抱える
        armL.xRot = Mth.lerp(k, armL.xRot, -1.1F);
        armR.xRot = Mth.lerp(k, armR.xRot, -1.1F);
        armL.zRot = Mth.lerp(k, armL.zRot, 0.35F);
        armR.zRot = Mth.lerp(k, armR.zRot, -0.35F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.5F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.5F);
        head.xRot = Mth.lerp(k, head.xRot, 0.3F + 0.03F * sway);
        skirtFront.xRot -= 1.2F * k;
        skirtLeft.zRot -= 0.5F * k;
        skirtRight.zRot += 0.5F * k;
        skirtBack.xRot += 0.3F * k;
    }

    /** 椅子・階段に座る: 腰を座面まで下げ、太ももを前へ水平に、すねは下へ垂らす。両手はひざの上。 */
    private void sittingOnChair(float t, float age) {
        float k = ease(t / 10);
        hips.y += 11.5F * k;
        legL.y += 11.5F * k;
        legR.y += 11.5F * k;
        legL.xRot = -1.5F * k;
        legR.xRot = -1.5F * k;
        legL.yRot = -0.025F * k;
        legR.yRot = 0.025F * k;
        shinL.xRot = 1.45F * k + Mth.sin(age * 0.05F) * 0.05F * k;      // 足をすこしぶらぶら
        shinR.xRot = 1.45F * k - Mth.sin(age * 0.05F) * 0.05F * k;
        torso.xRot -= 0.05F * k;
        armL.xRot = Mth.lerp(k, armL.xRot, -0.55F);
        armL.zRot = Mth.lerp(k, armL.zRot, 0.12F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.35F);
        armR.xRot = Mth.lerp(k, armR.xRot, -0.55F);
        armR.zRot = Mth.lerp(k, armR.zRot, -0.12F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.35F);
        skirtFront.xRot -= 1.2F * k;
        skirtLeft.zRot -= 0.3F * k;
        skirtRight.zRot += 0.3F * k;
        skirtBack.xRot += 0.2F * k;
    }

    /** 植木鉢・作物に手をかざす: 少しかがんで、右手を前へ下向きに出し、ゆっくり左右に動かす。 */
    private void tending(float t, float age) {
        float k = ease(t / 8);
        torso.xRot += 0.35F * k;
        hips.y += 1.2F * k;
        legL.xRot = -0.35F * k;
        legR.xRot = -0.35F * k;
        shinL.xRot = 0.6F * k;
        shinR.xRot = 0.6F * k;
        head.xRot = Mth.lerp(k, head.xRot, 0.5F);
        armR.xRot = Mth.lerp(k, armR.xRot, -1.1F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.1F + Mth.sin(age * 0.12F) * 0.15F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.2F);
    }

    /** 床を掃く: ほうきを持つように両手を体の前で下げ、左右に掃く。 */
    private void sweeping(float age) {
        float s = Mth.sin(age * 0.35F);
        torso.xRot += 0.2F;
        torso.yRot += s * 0.25F;
        head.xRot = 0.35F;
        armL.xRot = -0.6F;
        armL.zRot = -0.25F + s * 0.25F;
        forearmL.xRot = -0.3F;
        armR.xRot = -0.45F;
        armR.zRot = 0.35F + s * 0.25F;
        forearmR.xRot = -0.25F;
    }

    private void charging(float t, float age) {
        float k = ease(t / 10);
        // 脚は腰とは別の部品なので、腰と一緒に下げる（下げないと、立ったときの高さから脚が前へ突き出る）
        hips.y += 8.5F * k;
        legL.y += 8.5F * k;
        legR.y += 8.5F * k;
        legL.xRot = -1.5F * k;
        legR.xRot = -1.5F * k;
        shinL.xRot = 2.95F * k;
        shinR.xRot = 2.95F * k;
        legL.zRot = -0.08F * k;
        legR.zRot = 0.08F * k;
        torso.xRot += 0.1F * k;
        head.xRot = 0.15F * k + Mth.sin(age * 0.06F) * 0.03F;
        armL.xRot = -0.55F * k;
        forearmL.xRot = -0.65F * k;
        armL.zRot = 0.15F * k;
        armR.xRot = -0.45F * k;
        forearmR.xRot = -0.55F * k;
        armR.zRot = -0.1F * k;
        skirtFront.xRot -= 1.0F * k;
        skirtLeft.zRot -= 0.5F * k;
        skirtRight.zRot += 0.5F * k;
        skirtBack.xRot += 0.3F * k;
    }

    /** 瞬歩斬りの前触れ: 身をかがめ、刃を後ろへ引く。小さく震える。 */
    private void dashWindup(float t, double age) {
        float k = ease(t / 6);
        hips.y += 2.2F * k;
        torso.xRot += 0.45F * k;
        torso.zRot += (float) Math.sin(age * 2.2) * 0.02F * k;
        head.xRot -= 0.35F * k;
        legL.xRot = -0.7F * k;
        shinL.xRot = 1.1F * k;
        legR.xRot = 0.35F * k;
        shinR.xRot = 1.0F * k;
        armR.xRot = 1.1F * k;
        armR.zRot = 0.12F + 0.4F * k;
        forearmR.xRot = -0.3F - 0.5F * k;
        armL.xRot = -0.9F * k;
        armL.zRot = -0.08F - 0.2F * k;
        forearmL.xRot = -0.15F - 0.5F * k;
        skirtBack.xRot += 0.35F * k;
        skirtTail.xRot += 0.3F * k;
        ponytail.xRot += 0.2F * k;
    }

    /** 突進: 深く前へ傾き、刃を後ろにたなびかせる。髪とスカートは後ろへ流れる。 */
    private void dash() {
        hips.y += 1.5F;
        torso.xRot += 0.75F;
        head.xRot -= 0.6F;
        legL.xRot = -1.0F;
        shinL.xRot = 0.5F;
        legR.xRot = 0.9F;
        shinR.xRot = 0.9F;
        armR.xRot = 1.4F;
        armR.zRot = 0.6F;
        forearmR.xRot = 0;
        armL.xRot = -0.4F;
        armL.zRot = -0.5F;
        backHair.xRot += 0.9F;
        ponytail.xRot += 1.1F;
        sideLockL.xRot += 0.6F;
        sideLockR.xRot += 0.6F;
        skirtBack.xRot += 0.8F;
        skirtTail.xRot += 0.9F;
        skirtFront.xRot += 0.1F;
        skirtLeft.zRot -= 0.2F;
        skirtRight.zRot += 0.2F;
    }

    /** 腕ごと振り抜く横薙ぎ（右後ろから左前へ）。fast tick で振り切り、残りで戻す。 */
    private void slash(float t, float fast, float amount) {
        float u = easeOut(t / fast);
        float back = 1 - ease((t - fast) / 4);
        float k = back * amount;
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, -1.9F, -1.15F));
        armR.yRot = Mth.lerp(u, 1.25F, -0.95F) * k;
        armR.zRot = Mth.lerp(k, armR.zRot, 0.2F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.15F);
        layBlade(back, -0.35F);
        torso.yRot += Mth.lerp(u, 0.5F, -0.6F) * k;
        torso.xRot += 0.15F * k;
        hips.yRot += Mth.lerp(u, 0.15F, -0.2F) * k;
        hips.y += 1.0F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.6F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.6F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.5F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.3F);
        armL.xRot = Mth.lerp(k, armL.xRot, -0.3F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.6F);
        ponytail.zRot -= 0.5F * u * k * hairSide;
        backHair.xRot += 0.3F * k;
        skirtTail.zRot += 0.4F * u * k;
        skirtLeft.zRot -= 0.25F * u * k;
    }

    private void spinWindup(float t) {
        float k = ease(t / 5);
        hips.y += 1.2F * k;
        torso.yRot += 0.6F * k;
        armR.zRot = 0.12F + 1.25F * k;
        forearmR.xRot = -0.3F * (1 - k);
        armL.zRot = -0.08F - 0.7F * k;
        legL.xRot = -0.3F * k;
        legR.xRot = 0.3F * k;
        shinL.xRot = 0.4F * k;
        shinR.xRot = 0.4F * k;
    }

    /** その場で一回転。刃を水平に広げ、スカートと髪が遠心力で広がる。 */
    private void spin(float t) {
        float u = ease(t / 7);
        float k = 1 - ease((t - 7) / 3);
        root.yRot = -Mth.TWO_PI * u;
        hips.y += 1.2F * k;
        armR.zRot = 0.12F + 1.33F * k;
        forearmR.xRot = 0;
        armL.zRot = -0.08F - 0.9F * k;
        float fling = Mth.sin(Mth.PI * Mth.clamp(t / 8, 0, 1)) * k;
        skirtFront.xRot -= 0.6F * fling;
        skirtBack.xRot += 0.6F * fling;
        skirtLeft.zRot -= 0.7F * fling;
        skirtRight.zRot += 0.7F * fling;
        skirtTail.zRot += 0.9F * fling;
        ponytail.zRot -= 1.1F * fling * hairSide;
        backHair.xRot += 0.6F * fling;
        sideLockL.zRot -= 0.5F * fling * hairSide;
        sideLockR.zRot += 0.5F * fling * hairSide;
    }

    /** 光柱: 片膝をついて左手を床に当てる。撃つ瞬間に顔を上げる。 */
    private void cast(float t) {
        float k = ease(t / 5) * (1 - ease((t - 14) / 4));
        hips.y += 5.0F * k;
        legL.xRot = -1.45F * k;
        shinL.xRot = 1.45F * k;
        legR.xRot = -0.1F * k;
        shinR.xRot = 1.57F * k;
        torso.xRot += 0.4F * k;
        armL.xRot = -0.35F * k;
        armL.zRot = -0.08F - 0.25F * k;
        forearmL.xRot = -0.25F * k;
        armR.xRot = 0.5F * k;
        armR.zRot = 0.12F + 0.35F * k;
        float look = Mth.lerp(ease((t - 6) / 2), 0.35F, -0.15F);
        head.xRot += look * k;
        skirtFront.xRot -= 0.5F * k;
        skirtBack.xRot += 0.2F * k;
    }

    // ------------------------------------------------------------------ 刀型の動き

    /** 箱を振り返って布を取り、目で布を追いながら打刀を拭く。手先は刀身と箱を基準に rig で合わせる。 */
    private void maintainKatana(float t) {
        float active = KatanaMotion.ease(t, 0, 10) * (1 - KatanaMotion.ease(t, KatanaAndroid.MAINTENANCE_STOW, KatanaAndroid.MAINTENANCE));
        float free = KatanaMotion.handBlend(KatanaAndroid.STATE_MAINTENANCE, t, false, false);
        float grip = KatanaMotion.ease(t, 8, KatanaAndroid.MAINTENANCE_DRAW)
                * (1 - KatanaMotion.ease(t, KatanaAndroid.MAINTENANCE_SEAT, KatanaAndroid.MAINTENANCE_STOW));
        float lookBack = active * (1 - KatanaMotion.clothUnfold(t));
        reachHip(grip * (1 - free));
        head.yRot = Mth.lerp(active, head.yRot, -0.58F * lookBack + (0.15F - 0.43F * KatanaMotion.wipePosition(t)) * free);
        head.xRot = Mth.lerp(active, head.xRot, 0.12F + 0.27F * free);
        head.zRot -= 0.07F * active;
        torso.xRot += 0.10F * free;
        legL.xRot -= 0.15F * active;
        shinL.xRot += 0.15F * active;
        ponytail.zRot -= 0.10F * lookBack * hairSide;
    }

    /** 刀を抜いて構える（k: 0〜1）: 右手で柄を握り、刀を体の右前へ低く向ける（下段寄りの中段）。左手は柄頭の側へ添える。 */
    private void katanaGuard(float k) {
        armR.xRot = Mth.lerp(k, armR.xRot, -0.55F);
        armR.yRot = Mth.lerp(k, armR.yRot, -0.15F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.1F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.55F);
        katanaGrip.xRot = Mth.lerp(k, katanaGrip.xRot, 0.04F);
        katanaGrip.zRot = Mth.lerp(k, katanaGrip.zRot, 0.72F);
        armL.xRot = Mth.lerp(k, armL.xRot, -0.75F);
        armL.yRot = Mth.lerp(k, armL.yRot, 0.55F);
        armL.zRot = Mth.lerp(k, armL.zRot, 0.15F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.8F);
        legL.xRot = Mth.lerp(k * 0.5F, legL.xRot, -0.25F);
        legR.xRot = Mth.lerp(k * 0.5F, legR.xRot, 0.2F);
        hips.y += 0.4F * k;
    }

    /** 左腰へ身を寄せ、右肩を柄に近づける。柄を引く腕の角度は鞘引き後の位置で決める。 */
    private void reachHip(float k) {
        armL.xRot = Mth.lerp(k, armL.xRot, -0.35F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.55F);
        torso.yRot -= 0.57F * k;
        torso.xRot += 0.18F * k;
        torso.zRot += 0.14F * k;
        head.xRot -= 0.08F * k;
        head.zRot -= 0.12F * k;
    }

    /** 抜刀: 右手で左の腰の柄を握り、鞘から引き抜きざまに右前へ払って（抜き付け）、前へ構える。 */
    private void katanaDraw(float t) {
        float free = KatanaMotion.handBlend(KatanaAndroid.STATE_DRAW, t, false, false);
        reachHip(ease(t / 2) * (1 - free));
        katanaGuard(free);
        float swing = free * (1 - ease((t - 8) / (KatanaAndroid.DRAW - 8)));
        armR.yRot += 0.65F * swing;
        armR.zRot += 0.55F * swing;
        ponytail.zRot -= 0.3F * swing * hairSide;
    }

    /** 納刀: 刀を体の前で左の腰へ回し、鯉口へ差し込んで手を離す。 */
    private void katanaSheathe(float t) {
        float free = KatanaMotion.handBlend(KatanaAndroid.STATE_SHEATHE, t, false, true);
        float release = ease((t - KatanaAndroid.SHEATHE_SEAT) / (KatanaAndroid.SHEATHE - KatanaAndroid.SHEATHE_SEAT));
        katanaGuard(free);
        reachHip((1 - free) * (1 - release));
    }

    /** 袈裟斬り: 刀を右上へ振りかぶり、左下へ斜めに斬り下ろす。左足を踏み込む。 */
    private void katanaCut(float t) {
        float raise = ease(t / 2);
        float u = easeOut((t - 1.5F) / 2.5F);
        float k = 1 - ease((t - 5) / 3);
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, Mth.lerp(raise, -0.55F, -2.7F), -0.75F));
        armR.yRot = Mth.lerp(k, armR.yRot, Mth.lerp(u, 0.35F, -0.85F));
        armR.zRot = Mth.lerp(k, armR.zRot, Mth.lerp(u, Mth.lerp(raise, 0.1F, -0.4F), -0.15F));
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, Mth.lerp(u, -0.7F, -0.15F));
        armL.xRot = Mth.lerp(k, armL.xRot, Mth.lerp(u, -2.3F, -0.6F));
        armL.yRot = Mth.lerp(k, armL.yRot, Mth.lerp(u, -0.1F, 0.7F));
        armL.zRot = Mth.lerp(k, armL.zRot, Mth.lerp(u, 0.25F, 0));
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.6F);
        torso.yRot += Mth.lerp(u, 0.35F, -0.45F) * k;
        torso.xRot += 0.2F * u * k;
        hips.y += 1.0F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.6F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.55F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.45F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.3F);
        ponytail.zRot -= 0.45F * u * k * hairSide;
        skirtTail.zRot += 0.35F * u * k;
        aimGrip(katanaGrip, CUT_END, u * k);
    }

    /** 袈裟斬りの終わり（左下）と、返し斬りの終わり（右上）の切っ先の向き。 */
    private static final org.joml.Vector3f CUT_END = new org.joml.Vector3f(0.6F, 0.35F, -0.72F), RETURN_END = new org.joml.Vector3f(-0.6F, -0.75F, -0.25F);

    /** 返し斬り: 袈裟斬りで振り下ろした左下から、右上へ斬り上げる。 */
    private void katanaReturnCut(float t) {
        float u = easeOut(t / 3);
        float k = 1 - ease((t - 4) / 4);
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, -0.75F, -2.35F));
        armR.yRot = Mth.lerp(k, armR.yRot, Mth.lerp(u, -0.85F, 0.55F));
        armR.zRot = Mth.lerp(k, armR.zRot, Mth.lerp(u, -0.15F, -0.4F));
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, Mth.lerp(u, -0.15F, -0.35F));
        armL.xRot = Mth.lerp(k, armL.xRot, -0.5F);
        armL.zRot = Mth.lerp(k, armL.zRot, -0.55F);
        torso.yRot += Mth.lerp(u, -0.45F, 0.4F) * k;
        torso.xRot -= 0.12F * u * k;
        hips.y += 0.8F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.5F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.4F);
        ponytail.zRot += 0.45F * u * k * hairSide;
        skirtTail.zRot -= 0.3F * u * k;
        aimGrip(katanaGrip, new org.joml.Vector3f(CUT_END).lerp(RETURN_END, u), k);
    }

    /** 踏み込み斬り: 低く前へ飛び込み（刀は後ろへ流す）、間合いに入ると横一文字に振り抜く。 */
    private void katanaStep(float t) {
        if (t < 3) {
            float k = ease(t / 1.5F);
            hips.y += 1.8F * k;
            torso.xRot += 0.6F * k;
            head.xRot -= 0.45F * k;
            legL.xRot = -0.95F * k;
            shinL.xRot = 0.6F * k;
            legR.xRot = 0.85F * k;
            shinR.xRot = 0.8F * k;
            armR.xRot = Mth.lerp(k, armR.xRot, 1.1F);
            armR.zRot = Mth.lerp(k, armR.zRot, 0.55F);
            forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.2F);
            layBlade(k, 0.15F);
            armL.xRot = Mth.lerp(k, armL.xRot, -0.6F);
            backHair.xRot += 0.7F * k;
            ponytail.xRot += 0.9F * k;
            skirtBack.xRot += 0.6F * k;
            return;
        }
        slash(t - 3, 2, 1F);
    }

    /**
     * 居合の構え（二刀）: 右手の刀を低く右後ろへ流し（脇構え）、左手は左肩の上の背中の紅い刀の柄を握って、深く腰を落として前へ身を沈める。
     * 光が満ちるにつれて、髪とスカートが下から吹き上がるように浮き、体が小さく震える。
     */
    private void iaiStance(float t, double age) {
        iaiCoil(ease(t / 6), Mth.clamp((t - 3) / (KatanaAndroid.IAI_STANCE - 3F), 0, 1), age);
    }

    private void iaiCoil(float k, float c, double age) {
        float tremble = (float) Math.sin(age * 2.6) * 0.018F * c;
        wakigamae(k);
        head.zRot += 0.06F * k;
        hips.y += 2.6F * k;
        torso.xRot += 0.42F * k + tremble;
        torso.yRot += 0.3F * k;
        head.xRot -= 0.4F * k;
        head.yRot -= 0.25F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.95F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 1.15F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.6F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.95F);
        updraft(c, age);
    }

    /** 右手の刀を低く右後ろへ流す（脇構え。切っ先は後ろ下）。 */
    private void wakigamae(float k) {
        armR.xRot = Mth.lerp(k, armR.xRot, 0.75F);
        armR.yRot = Mth.lerp(k, armR.yRot, 0.2F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.5F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.35F);
    }

    /** 体に光が満ちる間、髪とスカートが下から吹き上がるように浮いて揺れる（c: 0〜1）。 */
    private void updraft(float c, double age) {
        if (c <= 0) {
            return;
        }
        float sway = (float) Math.sin(age * 0.5) * 0.06F * c;
        backHair.xRot += 0.45F * c + sway;
        ponytail.xRot += 0.7F * c + sway;
        ponytail.zRot -= 0.2F * c * hairSide;
        sideLockL.xRot -= 0.35F * c;
        sideLockR.xRot -= 0.35F * c;
        sideLockL.zRot -= (0.2F * c + sway) * hairSide;
        sideLockR.zRot += (0.2F * c - sway) * hairSide;
        skirtFront.xRot -= 0.35F * c;
        skirtBack.xRot += 0.35F * c;
        skirtLeft.zRot -= 0.3F * c;
        skirtRight.zRot += 0.3F * c;
        skirtTail.xRot += 0.5F * c + sway;
        ahoge.xRot -= 0.25F * c;
    }

    /**
     * 駆け抜け（二刀）: 右手の刀を右後ろから左前へ横一文字に、左手で背中の紅い刀を抜きざまに左上から右下へ斬り下ろし、
     * 二刀を体の前で交差させた姿勢のまま、深く前へ傾いて走り抜ける。髪とスカートは後ろへ流れる。
     */
    private void iaiFlash(float t, double age) {
        float sweep = KatanaMotion.handBlend(KatanaAndroid.STATE_IAI_FLASH, t, true, true);
        iaiCoil(1 - sweep, 1 - sweep, age);
        iaiCross(sweep);
    }

    /** 駆け抜けの終点と残心の始点を同じ姿勢にする。赤と銀の切っ先は体の前で交差する。 */
    private void iaiCross(float k) {
        hips.y += 1.8F * k;
        torso.xRot += 0.55F * k;
        torso.yRot -= 0.2F * k;
        head.xRot -= 0.45F * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -1.05F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.55F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.95F);
        shinR.xRot = Mth.lerp(k, shinR.xRot, 0.9F);
        armR.xRot = Mth.lerp(k, armR.xRot, -1.35F);
        armR.yRot = Mth.lerp(k, armR.yRot, -1.2F);
        armR.zRot = Mth.lerp(k, armR.zRot, -0.1F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.05F);
        katanaGrip.xRot = Mth.lerp(k, katanaGrip.xRot, -0.13F);
        katanaGrip.zRot = Mth.lerp(k, katanaGrip.zRot, 0.16F);
        armL.xRot = Mth.lerp(k, armL.xRot, -0.95F);
        armL.yRot = Mth.lerp(k, armL.yRot, 0.95F);
        armL.zRot = Mth.lerp(k, armL.zRot, 0.35F);
        forearmL.xRot = Mth.lerp(k, forearmL.xRot, -0.1F);
        katanaGripL.xRot = Mth.lerp(k, katanaGripL.xRot, 0.265F);
        backHair.xRot += 0.95F * k;
        ponytail.xRot += 1.2F * k;
        sideLockL.xRot += 0.6F * k;
        sideLockR.xRot += 0.6F * k;
        skirtBack.xRot += 0.85F * k;
        skirtTail.xRot += 0.95F * k;
        skirtLeft.zRot -= 0.25F * k;
        skirtRight.zRot += 0.25F * k;
    }

    /** 残心。遅れて斬撃が走るまで血振りの姿勢を保ち、勝敗が決まったところで納刀か勝利の構えへ移る。 */
    private void zanshin(float t, float age) {
        float flick = ease((t - 3) / 4);
        float free = KatanaMotion.handBlend(KatanaAndroid.STATE_IAI_ZANSHIN, t, true, true);
        float show = flick * free;
        iaiCross(1 - flick);
        katanaGuard(1 - free);
        presentCrimson(show, 0, 0);
        finishSlash(show, flick * (1 - ease((t - KatanaAndroid.IAI_RELEASE) / 6)), age);
    }

    private void finishSlash(float show, float wind, float age) {
        // 足を止めた残心では刃先を静止させる。撃破結果の同期待ちでも、呼吸で刀がぶれない。
        torso.xRot *= 1 - show;
        armR.xRot = Mth.lerp(show, armR.xRot, 0.25F);
        armR.zRot = Mth.lerp(show, armR.zRot, 0.65F);
        forearmR.xRot = Mth.lerp(show, forearmR.xRot, -0.25F);
        head.yRot += 0.22F * show;
        head.xRot += 0.12F * wind;
        updraft(0.35F * wind, age);
    }

    /** 血振りで張った左腕を引き寄せ、紅刀の切っ先を左肩の外で高く掲げる。 */
    private void presentCrimson(float weight, float lift, float dip) {
        armL.xRot = Mth.lerp(weight, armL.xRot, -0.55F - 0.14F * lift + 0.12F * dip);
        armL.yRot = Mth.lerp(weight, armL.yRot, 0.08F - 0.46F * lift);
        armL.zRot = Mth.lerp(weight, armL.zRot, -1.10F - 0.34F * lift + 0.12F * dip);
        forearmL.xRot = Mth.lerp(weight, forearmL.xRot, -0.65F - 0.55F * lift);
        katanaGripL.xRot = Mth.lerp(weight, katanaGripL.xRot, 0.50F - 0.15F * lift);
        katanaGripL.zRot = Mth.lerp(weight, katanaGripL.zRot, -1.27F + 0.04F * lift + 0.60F * dip);
    }

    /** 左手だけの軌道。途中で右手が次の相手を斬るときも、鞘を合わせる直前まで同じ紅刀を握る。 */
    void iaiVictoryBlade(float t) {
        if (t >= KatanaAndroid.IAI_VICTORY_GUIDE) {
            return; // 切っ先が鯉口に着いてからは鞘と腕の拘束だけで納める。
        }
        float dip = ease(t / 4) * (1 - ease((t - 4) / 7));
        // 状態間の補間には前のフレームのIK適用済みの腕が残る。元の自由な腕を再現してから一度だけ鞘へ寄せる。
        forearmL.yRot = 0;
        forearmL.zRot = 0;
        katanaGripL.yRot = 0;
        presentCrimson(1, ease((t - 4) / 9), dip);
    }

    private void iaiVictory(float t, float age) {
        float free = KatanaMotion.handBlend(KatanaAndroid.STATE_IAI_VICTORY, t, true, true);
        katanaGuard(1 - free);
        finishSlash(free, 1 - ease(t / 12), age);
        float lift = ease((t - 4) / 9) * (1 - ease((t - KatanaAndroid.IAI_VICTORY_SEAT)
                / (KatanaAndroid.IAI_VICTORY - KatanaAndroid.IAI_VICTORY_SEAT)));
        // 胸を張って切っ先を見上げ、納めるときだけ鯉口へ目を落とす
        float proud = ease((t - 6) / 7) * (1 - ease((t - KatanaAndroid.IAI_VICTORY_RETURN) / 6));
        float glance = ease((t - KatanaAndroid.IAI_VICTORY_RETURN) / 6)
                * (1 - ease((t - KatanaAndroid.IAI_VICTORY_SEAT) / (KatanaAndroid.IAI_VICTORY - KatanaAndroid.IAI_VICTORY_SEAT)));
        torso.yRot -= 0.20F * lift;
        torso.xRot -= 0.05F * proud;
        head.xRot = Mth.lerp(Math.max(proud, glance), head.xRot, -0.10F * proud + 0.10F * glance);
        head.yRot = Mth.lerp(lift, head.yRot, -0.14F);
        armR.xRot = Mth.lerp(lift, armR.xRot, 0.12F);
        armR.zRot = Mth.lerp(lift, armR.zRot, 0.39F);
        katanaGrip.xRot = Mth.lerp(lift, katanaGrip.xRot, -0.28F);
        katanaGrip.zRot = Mth.lerp(lift, katanaGrip.zRot, 1.06F);
        legL.xRot = Mth.lerp(lift, legL.xRot, -0.22F);
        legR.xRot = Mth.lerp(lift, legR.xRot, 0.16F);
    }

    /** 勝利の構え。右の打刀を脇に下げ、左肩に半分だけ抜いた紅刀を、胸を張って掲げる。納めるときに鍔へちらりと目をやる。 */
    private void victoryStance(float t) {
        katanaGuard(1);
        float open = ease(t / KatanaAndroid.VICTORY_RAISE) * (1 - ease((t - KatanaAndroid.VICTORY_SEAT)
                / (KatanaAndroid.VICTORY - KatanaAndroid.VICTORY_SEAT)));
        float glance = ease((t - KatanaAndroid.VICTORY_RETURN) / 5) * open;
        torso.yRot -= 0.36F * open;
        torso.xRot -= 0.06F * open;
        head.yRot = Mth.lerp(open, head.yRot, 0.22F - 0.40F * glance);
        head.xRot = Mth.lerp(open, head.xRot, -0.08F + 0.16F * glance);
        head.zRot = Mth.lerp(open, head.zRot, -0.06F);
        armR.xRot = Mth.lerp(open, armR.xRot, -0.26F);
        armR.zRot = Mth.lerp(open, armR.zRot, 0.28F);
        forearmR.xRot = Mth.lerp(open, forearmR.xRot, -0.32F);
        katanaGrip.zRot = Mth.lerp(open, katanaGrip.zRot, 1.10F);
        legL.xRot = Mth.lerp(open, legL.xRot, -0.15F);
        legR.xRot = Mth.lerp(open, legR.xRot, 0.12F);
    }
}
