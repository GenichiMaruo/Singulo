package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroidKind;
import io.github.genichimaruo.singulo.android.SaberAndroid;
import io.github.genichimaruo.singulo.android.WhipAndroid;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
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
import net.minecraft.world.entity.EquipmentSlot;

/** Original common body and the three ruin variants. */
public final class BladeModel<T extends RuinAndroid> extends HierarchicalModel<T> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(SinguloFabric.id("blade_android"), "main");
    public static final ModelLayerLocation SABER_LAYER = new ModelLayerLocation(SinguloFabric.id("saber_android"), "main");
    public static final ModelLayerLocation WHIP_LAYER = new ModelLayerLocation(SinguloFabric.id("whip_android"), "main");
    private final ModelPart root;
    private final ModelPart hips;
    private final ModelPart torso;
    private final ModelPart head;
    private final ModelPart backHair;
    private final ModelPart sideLockL;
    private final ModelPart sideLockR;
    private final ModelPart ponytail;
    private final ModelPart ahoge;
    private final ModelPart skirtFront;
    private final ModelPart skirtBack;
    private final ModelPart skirtLeft;
    private final ModelPart skirtRight;
    private final ModelPart skirtTail;
    private final ModelPart armL;
    private final ModelPart forearmL;
    private final ModelPart armR;
    private final ModelPart forearmR;
    private final ModelPart legL;
    private final ModelPart shinL;
    private final ModelPart legR;
    private final ModelPart shinR;
    private final ModelPart blade;
    private final ModelPart armorChest;
    private final ModelPart armorPad;
    private final ModelPart padR;
    private final ModelPart backpack;
    private final ModelPart strapL;
    private final ModelPart strapR;
    private final ModelPart thrusterL;
    private final ModelPart thrusterR;
    private final ModelPart batteryL;
    private final ModelPart batteryR;
    private final float hairSide;
    private float partialTick;

    public BladeModel(ModelPart root) {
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
        this.hairSide = ponytail.getInitialPose().x > 0 ? 1 : -1;
        this.armorChest = torso.getChild("armor_chest");
        this.armorPad = armL.getChild("armor_pad");
        this.padR = armR.getChild("pad_r");
        this.backpack = torso.getChild("backpack");
        this.strapL = torso.getChild("strap_l");
        this.strapR = torso.getChild("strap_r");
        this.thrusterL = torso.getChild("thruster_l");
        this.thrusterR = torso.getChild("thruster_r");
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

    public static LayerDefinition createLayer() { return createLayer(RuinAndroidKind.BLADE); }

    public static LayerDefinition createLayer(RuinAndroidKind variant) {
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
        float m = variant == RuinAndroidKind.WHIP ? -1 : 1;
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
        if (variant == RuinAndroidKind.BLADE) {
            PartDefinition blade = forearmR.addOrReplaceChild("blade", cube(98, 32, -0.5F, 0, -1, 1, 13, 2, def(-0.3F, 0, -0.15F)),
                    PartPose.offset(-1.55F, -1, 0)); // 籠手の面と重ならないよう、わずかに食い込ませる
            // 先端は刃の中へ少し食い込ませ、細くする（刃の面と同じ所に面が重なると、ちらつくので）
            blade.addOrReplaceChild("blade_tip", cube(104, 32, -0.5F, 12.5F, -0.5F, 1, 2, 1, def(-0.32F, 0, -0.1F)), PartPose.ZERO);
        }
        if (variant == RuinAndroidKind.SABER) {
            // 光剣の柄（握った手から前へ。+Y が刀身の向き）と、鍔
            PartDefinition hilt = forearmR.addOrReplaceChild("hilt", cube(114, 32, -0.5F, -1.5F, -0.5F, 1, 4, 1, def(-0.05F)),
                    PartPose.offsetAndRotation(0, 4.4F, -0.2F, -Mth.HALF_PI, 0, 0));
            hilt.addOrReplaceChild("guard", cube(118, 32, -1.5F, 2.5F, -0.5F, 3, 1, 1, def(-0.1F)), PartPose.ZERO);
        }
        if (variant == RuinAndroidKind.WHIP) {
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

    ModelPart blade() { return blade; }

    void toBlade(PoseStack pose) {
        root.translateAndRotate(pose);
        hips.translateAndRotate(pose);
        torso.translateAndRotate(pose);
        armR.translateAndRotate(pose);
        forearmR.translateAndRotate(pose);
    }

    void toHilt(PoseStack pose) {
        toBlade(pose);
        forearmR.getChild("hilt").translateAndRotate(pose);
    }

    void toWhip(PoseStack pose) {
        toBlade(pose);
        forearmR.getChild("whip_handle").translateAndRotate(pose);
        pose.translate(0, 4 / 16F, 0);
    }

    @Override public ModelPart root() { return root; }

    @Override
    public void prepareMobModel(T android, float limbSwing, float limbSwingAmount, float partialTick) {
        this.partialTick = partialTick;
    }

    @Override
    public void setupAnim(T android, float limbSwing, float limbSwingAmount, float age, float netHeadYaw, float headPitch) {
        root.getAllParts().forEach(ModelPart::resetPose);
        boolean armored = !android.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        armorChest.visible = armored;
        armorPad.visible = armored;
        // The base model contains the original optional pieces, hidden until
        // the real inventory and accessories can supply their tracked state.
        backpack.visible = strapL.visible = strapR.visible = batteryL.visible = batteryR.visible = false;
        thrusterL.visible = thrusterR.visible = true;
        if (blade != null) blade.visible = false;  // drawn by the original dedicated blade layer
        int state = android.state();
        double frameAge = android.tickCount + (double) partialTick;
        float t = android.visibleStateTicks() + partialTick;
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
        switch (state) {
            case RuinAndroid.STATE_LOW_POWER, RuinAndroid.STATE_CHARGING -> lowPower();
            case RuinAndroid.STATE_SOLAR -> solar(t, age);
            case RuinAndroid.STATE_SOLAR_FOLD -> solarFold(t, age);
            case RuinAndroid.STATE_RESTING -> resting(t, age);
            case BladeAndroid.STATE_DASH_WINDUP -> dashWindup(t, frameAge);
            case BladeAndroid.STATE_DASH -> dash();
            case BladeAndroid.STATE_SLASH -> slash(t, 4, 1F);
            case BladeAndroid.STATE_SWING -> slash(t, 3, 0.6F);
            case BladeAndroid.STATE_SPIN_WINDUP -> spinWindup(t);
            case BladeAndroid.STATE_SPIN -> spin(t);
            case BladeAndroid.STATE_CAST -> cast(t);
            case WhipAndroid.STATE_LASH_WINDUP -> lashWindup(t);
            case WhipAndroid.STATE_LASH -> lash(t, 1F);
            case WhipAndroid.STATE_CRACK -> crack(t);
            case WhipAndroid.STATE_BIND -> bind(t);
            case WhipAndroid.STATE_SLAM_WINDUP -> slamWindup(t, frameAge);
            case WhipAndroid.STATE_SLAM -> slam(t);
            case SaberAndroid.STATE_THRUST_WINDUP -> thrustWindup(t);
            case SaberAndroid.STATE_THRUST -> thrust(t);
            case SaberAndroid.STATE_SWEEP_WINDUP -> sweepWindup(t);
            case SaberAndroid.STATE_SWEEP -> sweep(t, 2F);
            case SaberAndroid.STATE_RIPOSTE -> sweep(t, 1.5F);
            case SaberAndroid.STATE_CUT -> slash(t, 3, 0.6F);
            case SaberAndroid.STATE_GUARD -> guard(t, age);
            case SaberAndroid.STATE_WAVE -> wave(t);
            default -> { }
        }
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float easeOut(float x) {
        x = Mth.clamp(x, 0, 1);
        return 1 - (1 - x) * (1 - x) * (1 - x);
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

    private void solarFold(float t, float age) {
        float down = ease((t - 9) / 10);
        float keep = 1 - down;
        solar(8 * keep, age);
    }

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

    private void slash(float t, float fast, float amount) {
        float u = easeOut(t / fast);
        float back = 1 - ease((t - fast) / 4);
        float k = back * amount;
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, -1.9F, -1.15F));
        armR.yRot = Mth.lerp(u, 1.25F, -0.95F) * k;
        armR.zRot = Mth.lerp(k, armR.zRot, 0.2F);
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.15F);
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
    }

    /** 横薙ぎの前触れ: 剣を右へ高く引き、体をひねる。 */
    private void sweepWindup(float t) {
        float k = ease(t / 6);
        armR.xRot = Mth.lerp(k, armR.xRot, -1.45F);
        armR.yRot = 1.3F * k;
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.2F);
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
            armR.zRot = Mth.lerp(k, armR.zRot, 0.4F);
            forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.3F);
            torso.xRot -= 0.15F * k;
            armL.xRot = -0.6F * k;
            return;
        }
        float u = easeOut((t - 6) / 2);
        float k = 1 - ease((t - 10) / 4);
        armR.xRot = Mth.lerp(k, armR.xRot, Mth.lerp(u, -2.8F, -0.6F));
        armR.zRot = Mth.lerp(k, armR.zRot, Mth.lerp(u, 0.4F, -0.3F));
        forearmR.xRot = Mth.lerp(k, forearmR.xRot, -0.2F);
        torso.xRot += 0.35F * u * k;
        torso.yRot -= 0.3F * u * k;
        hips.y += 1.5F * u * k;
        legL.xRot = Mth.lerp(k, legL.xRot, -0.7F);
        shinL.xRot = Mth.lerp(k, shinL.xRot, 0.7F);
        legR.xRot = Mth.lerp(k, legR.xRot, 0.5F);
        backHair.xRot += 0.3F * u * k;
    }

    // ------------------------------------------------------------------ 鞭型の動き

    /** 鞭打ちの前触れ: 右腕を頭の上・後ろへ高く上げ、体を少し反らす。左腕は前へ。 */
    private void lashWindup(float t) {
        float k = ease(t / 6);
        armR.xRot = Mth.lerp(k, armR.xRot, -2.75F);
        armR.zRot = Mth.lerp(k, armR.zRot, 0.35F);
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
        armR.zRot = Mth.lerp(k, armR.zRot, 0.15F);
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
        if (t < WhipAndroid.BIND_THROW) {
            lash(t * 0.6F, 1F);
            return;
        }
        float k = ease((t - WhipAndroid.BIND_THROW) / 4) * (1 - ease((t - WhipAndroid.BIND + 4) / 4));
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
        armR.zRot = Mth.lerp(k, armR.zRot, 0.25F + (float) Math.cos(spin) * 0.15F);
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
        armR.zRot = Mth.lerp(k, armR.zRot, 0.1F);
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

}
