package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidUpgrades;
import io.github.genichimaruo.singulo.android.AxeAndroid;
import io.github.genichimaruo.singulo.android.BitAndroid;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.GunnerAndroid;
import io.github.genichimaruo.singulo.android.KatanaAndroid;
import io.github.genichimaruo.singulo.android.SparkAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.SaberAndroid;
import io.github.genichimaruo.singulo.android.WhipAndroid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * 遺構のアンドロイドの描画。体（{@link AndroidModel}）に、光る線と目（暗くても光る）、半透明の光の刃を重ねる。
 * 技の見た目: 刃の軌跡（三日月）、回転斬りの輪、突進の残像、前触れの光、充電切れの点滅、充電の輪。
 * 印刷中は、光る走査面より下だけが実体で、上はうすい光の像（下から積み上がるように見える）。
 */
public class AndroidRenderer extends MobRenderer<RuinAndroid, AndroidModel> {
    /** 体の大きさ（モデルはプレイヤーの大きさで作り、少し縮める）。 */
    static final float SCALE = 0.85F;
    /** 画面の中（インベントリの全身）に描いている間だけ true。世界の座標で描く飾りは、体の座標で描き直す。 */
    static boolean inGui;

    public enum Variant {
        BLADE("blade_android", BladeAndroid.ACCENT, AndroidModel.BLADE_LAYER, false),
        WHIP("whip_android", WhipAndroid.ACCENT, AndroidModel.WHIP_LAYER, true),
        SABER("saber_android", SaberAndroid.ACCENT, AndroidModel.SABER_LAYER, false),
        AXE("axe_android", AxeAndroid.ACCENT, AndroidModel.AXE_LAYER, false),
        BIT("bit_android", BitAndroid.ACCENT, AndroidModel.BIT_LAYER, true),
        GUNNER("gunner_android", GunnerAndroid.ACCENT, AndroidModel.GUNNER_LAYER, false),
        KATANA("katana_android", KatanaAndroid.ACCENT, AndroidModel.KATANA_LAYER, false),
        SPARK("spark_android", SparkAndroid.ACCENT, AndroidModel.SPARK_LAYER, false),
        SHIFT("shift_android", io.github.genichimaruo.singulo.android.ShiftAndroid.ACCENT, AndroidModel.SHIFT_LAYER, false),
        MEDIC("medic_android", io.github.genichimaruo.singulo.android.MedicAndroid.ACCENT, AndroidModel.MEDIC_LAYER, false),
        SCYTHE("scythe_android", io.github.genichimaruo.singulo.android.ScytheAndroid.ACCENT, AndroidModel.SCYTHE_LAYER, false);

        final ResourceLocation texture;
        final ResourceLocation glow;
        /** 改良の段数ごとの絵（0: 改良なし、1: 1〜3段の菫、2: 4〜6段の橙。{@link AndroidUpgrades#kitIndex}）。籠手と肩当ての縁だけ色が変わる（服の光の線は型の色のまま）。 */
        final ResourceLocation[] textures;
        final ResourceLocation[] glows;
        final int accent;
        final ModelLayerLocation layer;
        /** 長い房とサイドテールが体の右（tools/androids.py の mirror と同じ）。 */
        final boolean mirror;

        Variant(String name, int accent, ModelLayerLocation layer, boolean mirror) {
            this.texture = Singulo.id("textures/entity/" + name + ".png");
            this.glow = Singulo.id("textures/entity/" + name + "_glow.png");
            this.textures = new ResourceLocation[]{texture, Singulo.id("textures/entity/" + name + "_improved.png"),
                    Singulo.id("textures/entity/" + name + "_collapsar.png")};
            this.glows = new ResourceLocation[]{glow, Singulo.id("textures/entity/" + name + "_improved_glow.png"),
                    Singulo.id("textures/entity/" + name + "_collapsar_glow.png")};
            this.accent = accent;
            this.layer = layer;
            this.mirror = mirror;
        }
    }

    private final Variant variant;
    /** 今描いている個体の、体の原点の変形（光の発射点を、体の原点からの位置に直すため）。 */
    private final org.joml.Matrix4f base = new org.joml.Matrix4f();
    /** 銃口や癒しの立方体を描いたときの発射点と、それを描いた個体の番号。 */
    private Vec3 muzzle = Vec3.ZERO;
    private int muzzleOf = -1;
    private SparkGear.Anchors sparkAnchors;

    /** 描いた装備の発射点（体の原点から）。まだ描いていなければ fallback。 */
    Vec3 muzzle(RuinAndroid android, Vec3 fallback) {
        return muzzleOf == android.getId() ? muzzle : fallback;
    }

    /** 装備から光を出すため、発射点を個体からの相対位置で記録する。 */
    void rememberMuzzle(PoseStack pose, RuinAndroid android, float x, float y, float z) {
        org.joml.Matrix4f toBody = new org.joml.Matrix4f(base).invert().mul(pose.last().pose());
        org.joml.Vector3f v = toBody.transformPosition(new org.joml.Vector3f(x, y, z));
        muzzle = new Vec3(v.x, v.y, v.z);
        muzzleOf = android.getId();
    }

    public AndroidRenderer(EntityRendererProvider.Context context, Variant variant) {
        super(context, new AndroidModel(context.bakeLayer(variant.layer)), 0.35F);
        this.variant = variant;
        addLayer(new Glow(this));
        addLayer(new UpgradeMarks(this));
        addLayer(new Blade(this));
        addLayer(new Whip(this));
        addLayer(new Saber(this));
        addLayer(new Axe(this));
        addLayer(new Dagger(this));
        addLayer(new StowedBits(this));
        addLayer(new Gun(this));
        addLayer(new Katana(this));
        addLayer(new SparkLayer(this));
        addLayer(new ShiftLayer(this));
        addLayer(new MedicLayer(this));
        addLayer(new ScytheLayer(this));
        addLayer(new Solar(this));
        addLayer(new RaidCommanderLayer(this));          // 防衛戦の指揮官の背中の光の陣
        addLayer(new RaidBreakerLayer(this));            // 防衛戦の破砕型の装甲
        addLayer(new Pickaxe(this));
        addLayer(new Tanks(this));
        addLayer(new Thrusters(this));
        addLayer(new SwimRing(this));
        // まぶたは装飾より先に描く（メガネ・モノクルの透けるレンズが先に奥行きを書くと、その奥のまぶたが隠れて目を閉じられない）
        addLayer(new Blink(this));
        addLayer(new Accessories(this));
        addLayer(new ArmorGlint(this));
        addLayer(new ArmorShield(this));
    }

    @Override
    public ResourceLocation getTextureLocation(RuinAndroid android) {
        return variant.textures[AndroidUpgrades.kitIndex(android.upgradeTier())];
    }

    @Override
    protected void scale(RuinAndroid android, PoseStack pose, float partialTick) {
        float scale = SCALE * android.raidScale();
        pose.scale(scale, scale, scale);
        if (android instanceof io.github.genichimaruo.singulo.android.ScytheAndroid scythe) {
            // 影渡り: 足元の黒い円へ、体ごと細く縮んで沈む（床の下へは動かさないので、薄い床やガラスでも透けて見えない）
            float gone = ScytheGear.sunk(scythe, partialTick);
            if (gone > 0) pose.scale(1 - 0.6F * gone, Math.max(0.02F, 1 - gone), 1 - 0.6F * gone);
        }
    }

    /**
     * 無重力や水の中で飛んでいる間は、進む向きへ体を少し傾ける（前へ進めば前のめり、横へ進めばそちらへ）。
     * 水上であお向けに浮かんで休むときは、体を寝かせて、波でゆっくり揺らす。
     */
    @Override
    protected void setupRotations(RuinAndroid android, PoseStack pose, float bob, float yBodyRot, float partialTick) {
        super.setupRotations(android, pose, bob, yBodyRot, partialTick);
        if (android.state() == RuinAndroid.STATE_FLOAT_REST) {
            float k = Mth.clamp(android.stateTime(partialTick) / 14, 0, 1);
            k = k * k * (3 - 2 * k);
            float age = android.tickCount + partialTick;
            float mid = android.getBbHeight() * 0.5F;
            pose.translate(0, mid, 0);
            pose.mulPose(Axis.XP.rotationDegrees(84 * k + 2 * Mth.sin(age * 0.07F)));      // 上が後ろへ: あお向け
            pose.mulPose(Axis.ZP.rotationDegrees(4 * Mth.sin(age * 0.05F) * k));
            pose.translate(0, -mid, 0);
            return;
        }
        float open = android.thrusterOpen(partialTick);
        if (open <= 0) {
            return;
        }
        double vx = android.getX() - android.xo, vz = android.getZ() - android.zo;
        float yaw = yBodyRot * Mth.DEG_TO_RAD;
        double forward = -vx * Mth.sin(yaw) + vz * Mth.cos(yaw);
        double side = vx * Mth.cos(yaw) + vz * Mth.sin(yaw);
        float pitch = -(float) Mth.clamp(forward * 70, -10, 18) * open;    // 上を前（-Z）へ: 前のめり
        float roll = (float) Mth.clamp(side * 50, -10, 10) * open;
        float mid = android.getBbHeight() * 0.5F;
        pose.translate(0, mid, 0);
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        pose.translate(0, -mid, 0);
    }

    @Override
    public void render(RuinAndroid android, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (inGui) {
            // InventoryScreen supplies 1 every frame. Give the model and all of its layers the world's
            // partial tick, keeping the mouse-directed body yaw and pitch for this portrait only.
            float previousBodyYaw = android.yBodyRotO, previousPitch = android.xRotO;
            android.yBodyRotO = android.yBodyRot;
            android.xRotO = android.getXRot();
            try {
                float portraitTick = Minecraft.getInstance().getFrameTime();
                renderAndroid(android, yaw, portraitTick, pose, buffers, light);
            } finally {
                android.yBodyRotO = previousBodyYaw;
                android.xRotO = previousPitch;
            }
        } else {
            renderAndroid(android, yaw, partialTick, pose, buffers, light);
        }
    }

    private void renderAndroid(RuinAndroid android, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (model.blade != null) {
            model.blade.visible = false;
        }
        buffers = AndroidWeaponLight.worldBuffers(buffers);
        float print = android.printProgress(partialTick);
        if (print < 1) {
            float plane = pose.last().pose().m31() + print * (android.getBbHeight() + 0.1F);
            super.render(android, yaw, partialTick, pose, ClipBuffers.below(buffers, plane), light);
            renderHologram(android, partialTick, pose, buffers, plane);
            renderPrintHead(android, print, partialTick, pose, buffers);
            return;
        }
        base.set(pose.last().pose());
        muzzleOf = -1;
        sparkAnchors = null;
        super.render(android, yaw, partialTick, pose, buffers, light);
        renderMoves(android, partialTick, pose, buffers);
        AndroidRaidFx.render(android, partialTick, pose, buffers);
        if (android instanceof SparkAndroid spark) {
            SparkGear.renderFx(spark, partialTick, pose, buffers, entityRenderDispatcher.cameraOrientation(), sparkAnchors);
        }
        if (android instanceof io.github.genichimaruo.singulo.android.ShiftAndroid shift && shift.lineFlash() > 0) {
            Vec3 from = muzzle(android, shift.lineFrom().subtract(shift.getPosition(partialTick)));
            ShiftGear.renderFx(shift, partialTick, pose, buffers, from);
        }
        if (android instanceof io.github.genichimaruo.singulo.android.ScytheAndroid scythe) {
            ScytheGear.renderFx(scythe, partialTick, pose, buffers, entityRenderDispatcher.cameraOrientation(), light);
        }
        if (android instanceof BitAndroid bit) {
            renderBits(bit, partialTick, pose, buffers, light);
        }
        if (android instanceof io.github.genichimaruo.singulo.android.MedicAndroid medic) {
            MedicGear.renderFx(this, medic, partialTick, pose, buffers, entityRenderDispatcher.cameraOrientation(), light);
        }
        if (android instanceof GunnerAndroid gun && gun.shotFlash() > 0) {
            // 小型銃の光弾の跡（撃った直後だけ、だんだん細く薄く）と、銃口の光
            float k = Mth.clamp((gun.shotFlash() - partialTick) / GunnerAndroid.FLASH, 0, 1);
            Vec3 base = android.getPosition(partialTick);
            Vec3 a = muzzle(android, gun.shotFrom().subtract(base)), b = gun.shotAt().subtract(base);
            FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE), a, b, 0.02F + 0.02F * k, 0xFFFFFF, (int) (230 * k));
            FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW), a, b, 0.05F + 0.06F * k, variant.accent, (int) (150 * k));
            VertexConsumer glow = GlowDepth.of(buffers, FxDraw.WHITE);
            pose.pushPose();
            pose.translate(a.x, a.y, a.z);
            FxDraw.billboard(pose, glow, entityRenderDispatcher.cameraOrientation(), 0.12F + 0.25F * k, variant.accent, (int) (220 * k));
            pose.popPose();
        }
        renderWorkIcon(android, partialTick, pose, buffers, light);
        if (android.dozing() && android.printed()) {
            renderSleep(android, partialTick, pose, buffers, light);
        }
    }

    /** 作業中の今していることの印（頭の上に、小さく回る物の絵）。測量メガネを掛けているときだけ見える。設定 androidWorkIcons で消せる。 */
    /** 昼寝: 頭の上に、小さな Z が3つ、ずれて浮かび上がっては消える（いつもこちらを向く）。 */
    private void renderSleep(RuinAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        float age = android.tickCount + partialTick;
        for (int i = 0; i < 3; i++) {
            float phase = ((age / 50F) + i / 3F) % 1F;             // 0〜1 で上へ
            int alpha = (int) (255 * Math.min(1, Math.min(phase * 4, (1 - phase) * 3)));
            if (alpha < 8) {
                continue;
            }
            pose.pushPose();
            pose.translate(0.15F + phase * 0.35F, android.getBbHeight() + 0.05F + phase * 0.7F, 0);
            pose.mulPose(entityRenderDispatcher.cameraOrientation());
            float scale = 0.012F + phase * 0.012F;
            pose.scale(scale, -scale, scale);
            mc.font.drawInBatch("Z", -2.5F, 0, (alpha << 24) | 0xE8F0FF, false, pose.last().pose(), buffers,
                    net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, light);
            pose.popPose();
        }
    }

    private void renderWorkIcon(RuinAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        int act = android.activity();
        var viewer = net.minecraft.client.Minecraft.getInstance().player;
        boolean stalled = android.stall() != RuinAndroid.STALL_NONE;
        if (act == RuinAndroid.ACT_NONE && !stalled || viewer == null || !io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.wearing(viewer)
                || io.github.genichimaruo.singulo.generated.ClientConfig.SPEC.isLoaded()
                && !io.github.genichimaruo.singulo.generated.ClientConfig.ANDROID_WORK_ICONS.get()) {
            return;
        }
        // 止まっている理由があるときは、作業の印の代わりに、立ち入り禁止の印（理由はアンドロイドの画面に出る）
        net.minecraft.world.item.ItemStack icon = new net.minecraft.world.item.ItemStack(stalled ? net.minecraft.world.item.Items.BARRIER : switch (act) {
            case RuinAndroid.ACT_FETCH -> net.minecraft.world.item.Items.CHEST;
            case RuinAndroid.ACT_CRAFT -> net.minecraft.world.item.Items.CRAFTING_TABLE;
            case RuinAndroid.ACT_PROCESS -> net.minecraft.world.item.Items.FURNACE;
            case RuinAndroid.ACT_MINE -> net.minecraft.world.item.Items.DIAMOND_PICKAXE;
            case RuinAndroid.ACT_DELIVER -> net.minecraft.world.item.Items.CHEST_MINECART;
            case RuinAndroid.ACT_RETURN -> net.minecraft.world.item.Items.BARREL;
            case RuinAndroid.ACT_WAIT -> net.minecraft.world.item.Items.CLOCK;
            case RuinAndroid.ACT_CHARGE -> net.minecraft.world.item.Items.REDSTONE;
            case RuinAndroid.ACT_FIGHT -> net.minecraft.world.item.Items.IRON_SWORD;
            case RuinAndroid.ACT_FARM -> net.minecraft.world.item.Items.WHEAT;
            case RuinAndroid.ACT_RANCH -> net.minecraft.world.item.Items.SHEARS;
            case RuinAndroid.ACT_FELL -> net.minecraft.world.item.Items.DIAMOND_AXE;
            case RuinAndroid.ACT_USE -> net.minecraft.world.item.Items.LEVER;
            case RuinAndroid.ACT_FISH -> net.minecraft.world.item.Items.FISHING_ROD;
            case RuinAndroid.ACT_PLANT -> net.minecraft.world.item.Items.WHEAT_SEEDS;
            default -> net.minecraft.world.item.Items.AIR;
        });
        if (icon.isEmpty()) {
            return;
        }
        float age = android.tickCount + partialTick;
        pose.pushPose();
        pose.translate(0, android.getBbHeight() + 0.45F + 0.04F * Mth.sin(age * 0.1F), 0);
        pose.mulPose(Axis.YP.rotationDegrees(age * 3));
        pose.scale(0.35F, 0.35F, 0.35F);
        net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(icon, net.minecraft.world.item.ItemDisplayContext.FIXED,
                light, OverlayTexture.NO_OVERLAY, pose, buffers, android.level(), android.getId());
        pose.popPose();
    }

    /**
     * スラスターの炎の描き方: RenderType.lightning と同じく光を足して描くが、奥行きを書かない（書くと、あとから描かれる
     * 透ける物（後ろのリボンなど）が、炎の奥にあるとして消えてしまう）。円錐の内側の面も描く。
     */
    private static final class Exhaust extends RenderType {
        static final RenderType TYPE = create("singulo_exhaust", com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR,
                com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, 1536, false, true, CompositeState.builder()
                        .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                        .setWriteMaskState(COLOR_WRITE)
                        .setTransparencyState(LIGHTNING_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setOutputState(WEATHER_TARGET)
                        .createCompositeState(false));

        private Exhaust(String name, com.mojang.blaze3d.vertex.VertexFormat format, com.mojang.blaze3d.vertex.VertexFormat.Mode mode, int size,
                        boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sort, setup, clear);
        }
    }

    /**
     * 光る部品の描き方: 陰をつけず、色そのままの明るさで描く（ふつうの体の描き方や entityTranslucentEmissive は、
     * 面の向きで暗くなるので、昼に光って見えない）。透けずに奥行きも書く。
     */
    static final class Shine extends RenderType {
        static final RenderType TYPE = create("singulo_shine", com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR,
                com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, 1536, false, false, CompositeState.builder()
                        .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                        .setWriteMaskState(COLOR_DEPTH_WRITE)
                        .setTransparencyState(NO_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .createCompositeState(false));

        private Shine(String name, com.mojang.blaze3d.vertex.VertexFormat format, com.mojang.blaze3d.vertex.VertexFormat.Mode mode, int size,
                      boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sort, setup, clear);
        }
    }

    /** 体を描くときと同じ変形（向き・裏返し・大きさ）を pose に積む。 */
    private void modelSpace(RuinAndroid android, float partialTick, PoseStack pose) {
        float bodyYaw = Mth.rotLerp(partialTick, android.yBodyRotO, android.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
        pose.scale(-1, -1, 1);
        pose.scale(SCALE, SCALE, SCALE);
        pose.translate(0, -1.501F, 0);
    }

    /** 体の向きの座標（正面が -Z、右が +X）へ。 */
    private static void bodySpace(RuinAndroid android, float partialTick, PoseStack pose) {
        float bodyYaw = Mth.rotLerp(partialTick, android.yBodyRotO, android.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
    }

    private static int argb(int alpha, int rgb) {
        return (Mth.clamp(alpha, 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    // ------------------------------------------------------------------ 印刷

    /** まだ印刷されていない上の部分の、うすい光の像。 */
    private void renderHologram(RuinAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers, float plane) {
        pose.pushPose();
        modelSpace(android, partialTick, pose);
        VertexConsumer vc = ClipBuffers.above(GlowDepth.of(buffers, variant.texture), plane);
        int flicker = 45 + (int) (20 * Mth.sin((android.tickCount + partialTick) * 0.9F));
        LegacyRender.model(model, pose, vc, FxDraw.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, argb(flicker, mix(variant.accent, 0xFFFFFF, 0.3F)));
        pose.popPose();
    }

    /** 走査面（光る四角い断面）と、その上を往復する印刷ヘッドの光。足元の台の四隅から光の糸。 */
    private void renderPrintHead(RuinAndroid android, float print, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        float t = android.tickCount + partialTick;
        float y = print * (android.getBbHeight() + 0.1F);
        VertexConsumer vc = GlowDepth.of(buffers, FxDraw.WHITE);
        pose.pushPose();
        bodySpace(android, partialTick, pose);
        pose.translate(0, y, 0);
        float half = 0.42F;
        FxDraw.box(pose, vc, -half, -0.01F, -half, half, 0.01F, half, FxDraw.FULL_BRIGHT, variant.accent, 70);
        float sweep = Mth.sin(t * 0.7F) * half;
        FxDraw.beam(pose.last(), vc, new Vec3(-half - 0.08, 0, sweep), new Vec3(half + 0.08, 0, sweep), 0.06F, 0xFFFFFF, 220);
        FxDraw.beam(pose.last(), vc, new Vec3(-half - 0.08, 0, sweep), new Vec3(half + 0.08, 0, sweep), 0.16F, variant.accent, 120);
        for (int i = 0; i < 4; i++) {
            float cx = (i & 1) == 0 ? -0.5F : 0.5F;
            float cz = (i & 2) == 0 ? -0.5F : 0.5F;
            FxDraw.beam(pose.last(), vc, new Vec3(cx, -y, cz), new Vec3(cx * 0.8, 0, cz * 0.8), 0.03F, variant.accent, 150);
        }
        pose.popPose();
    }

    // ------------------------------------------------------------------ 技の見た目

    private void renderMoves(RuinAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        int state = android.state();
        float t = android.stateTime(partialTick);
        double frameTime = android.animationAge(partialTick);
        float age = (float) frameTime;
        Quaternionf camera = entityRenderDispatcher.cameraOrientation();
        VertexConsumer glow = GlowDepth.of(buffers, FxDraw.WHITE);
        int accent = variant.accent;
        switch (state) {
            case BladeAndroid.STATE_DASH_WINDUP -> {
                // 刃に光が集まる
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(0.45, 0.95, 0.35);
                float k = Mth.clamp(t / BladeAndroid.DASH_WINDUP, 0, 1);
                float pulse = 0.85F + 0.15F * (float) Math.sin(frameTime * 2);
                FxDraw.billboard(pose, glow, camera, (0.5F + 0.9F * k) * pulse, accent, 140);
                FxDraw.billboard(pose, glow, camera, (0.2F + 0.35F * k) * pulse, 0xFFFFFF, 230);
                pose.popPose();
            }
            case BladeAndroid.STATE_DASH -> renderAfterimages(android, partialTick, pose, buffers, 1F);
            case GunnerAndroid.STATE_RAIL_CHARGE -> {
                if (android instanceof GunnerAndroid gun) {
                    // 狙いの光線: 細く揺らぎながら、溜まるほど濃く太く。狙いが固まると白く点滅する
                    boolean locked = t >= gun.railCharge() - GunnerAndroid.RAIL_LOCK;
                    float k = Mth.clamp(t / gun.railCharge(), 0, 1);
                    if (gun.boosted()) accent = SparkAndroid.ACCENT;
                    Vec3 base = android.getPosition(partialTick);
                    int color = locked && ((int) (age * 0.8F)) % 2 == 0 ? 0xFFFFFF : accent;
                    VertexConsumer fx = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
                    // The warning has the same visible endpoint as the locked server shot.
                    Vec3 from = muzzle(android, gun.railFrom(partialTick).subtract(base)), to = gun.railTo(partialTick).subtract(base);
                    FxDraw.beam(pose.last(), fx, from, to,
                            0.025F + 0.04F * k, color, (int) (70 + 120 * k));
                    glow = GlowDepth.of(buffers, FxDraw.WHITE);
                    pose.pushPose();
                    pose.translate(from.x, from.y, from.z);
                    FxDraw.billboard(pose, glow, camera, 0.15F + 0.35F * k, accent, (int) (120 + 100 * k));
                    pose.popPose();
                }
            }
            case GunnerAndroid.STATE_RAIL_FIRE -> {
                if (android instanceof GunnerAndroid gun && t < 8) {
                    // 貫く光線: 太い水緑の外側と白い芯が、だんだん細く薄く消える（放電型の電磁加速を受けると電光の色で太い）
                    float k = (1 - t / 8) * (gun.boosted() ? 1.25F : 1);
                    if (gun.boosted()) accent = SparkAndroid.ACCENT;
                    Vec3 base = android.getPosition(partialTick);
                    Vec3 a = muzzle(android, gun.railFrom().subtract(base)), b = gun.railTo().subtract(base);
                    FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE), a, b, 0.07F + 0.12F * k, 0xFFFFFF, (int) (250 * k));
                    FxDraw.beam(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW), a, b, 0.2F + 0.5F * k, accent, (int) (170 * k));
                    glow = GlowDepth.of(buffers, FxDraw.WHITE);
                    for (Vec3 at : new Vec3[]{a, b}) {
                        pose.pushPose();
                        pose.translate(at.x, at.y, at.z);
                        FxDraw.billboard(pose, glow, camera, 0.4F + 0.9F * k, accent, (int) (200 * k));
                        FxDraw.billboard(pose, glow, camera, 0.2F + 0.4F * k, 0xFFFFFF, (int) (240 * k));
                        pose.popPose();
                    }
                }
            }
            case BladeAndroid.STATE_SLASH -> {
                if (t < 3) {
                    renderAfterimages(android, partialTick, pose, buffers, 1 - t / 3);
                    // 別の描画先を取り出すと、前に取り出した描画先は閉じられるので、取り直す
                    glow = GlowDepth.of(buffers, FxDraw.WHITE);
                }
                slashTrail(android, partialTick, pose, glow, t, 4, 1.45F, 1F);
            }
            case BladeAndroid.STATE_SWING -> slashTrail(android, partialTick, pose, glow, t, 3, 1.25F, 0.6F);
            case SaberAndroid.STATE_SWEEP -> slashTrail(android, partialTick, pose, glow, t, 2, (float) SaberAndroid.SWEEP_REACH, 1.1F);
            case SaberAndroid.STATE_RIPOSTE -> slashTrail(android, partialTick, pose, glow, t, 1.5F, 1.7F, 1F);
            case SaberAndroid.STATE_CUT -> slashTrail(android, partialTick, pose, glow, t, 3, 1.4F, 0.6F);
            case SaberAndroid.STATE_THRUST_WINDUP -> {
                // 腰だめの剣に光が集まる
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(0.35, 0.75, -0.3);
                float k = Mth.clamp(t / SaberAndroid.THRUST_WINDUP, 0, 1);
                float pulse = 0.85F + 0.15F * (float) Math.sin(frameTime * 2.2);
                FxDraw.billboard(pose, glow, camera, (0.4F + 0.9F * k) * pulse, accent, 130);
                FxDraw.billboard(pose, glow, camera, (0.15F + 0.35F * k) * pulse, 0xFFFFFF, 230);
                pose.popPose();
            }
            case SaberAndroid.STATE_GUARD -> {
                // 正面の光の盾（六角の縁と、薄い面）
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(0, 1.0, -0.75);
                pose.mulPose(Axis.XP.rotationDegrees(90));
                float k = Mth.clamp(t / 4, 0, 1) * (1 - Mth.clamp((t - SaberAndroid.GUARD + 4) / 4, 0, 1));
                float shimmer = 0.9F + 0.1F * Mth.sin(age * 0.2F);
                FxDraw.ring(pose.last(), glow, 0, 0.75F * k, accent, (int) (45 * shimmer), (int) (70 * shimmer));
                FxDraw.ring(pose.last(), glow, 0.7F * k, 0.8F * k, 0xFFFFFF, (int) (200 * k), (int) (120 * k));
                pose.mulPose(Axis.YP.rotationDegrees(age * 3));
                for (int i = 0; i < 6; i++) {
                    float a0 = Mth.TWO_PI * i / 6;
                    float a1 = Mth.TWO_PI * (i + 1) / 6;
                    FxDraw.beam(pose.last(), glow, new Vec3(Mth.cos(a0) * 0.55 * k, 0, Mth.sin(a0) * 0.55 * k),
                            new Vec3(Mth.cos(a1) * 0.55 * k, 0, Mth.sin(a1) * 0.55 * k), 0.04F, accent, (int) (200 * k));
                }
                pose.popPose();
            }
            case SaberAndroid.STATE_WAVE -> {
                if (t >= 6) {
                    pose.pushPose();
                    bodySpace(android, partialTick, pose);
                    pose.translate(0, 1.2, 0);
                    pose.mulPose(Axis.ZP.rotationDegrees(-60));
                    float u = Mth.clamp((t - 6) / 2, 0, 1);
                    float fade = 1 - Mth.clamp((t - 8) / 4, 0, 1);
                    FxDraw.crescent(pose.last(), glow, Mth.lerp(u, 90, -80), 90, 1.5F, 0.55F, accent, (int) (180 * fade));
                    FxDraw.crescent(pose.last(), glow, Mth.lerp(u, 90, -80), 90, 1.5F, 0.16F, 0xFFFFFF, (int) (235 * fade));
                    pose.popPose();
                }
            }
            case BladeAndroid.STATE_SPIN -> {
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(0, 0.95, 0);
                float u = Mth.clamp(t / 7, 0, 1);
                float fade = 1 - Mth.clamp((t - 6) / 4, 0, 1);
                // 体の回転（AndroidModel.spin）と同じ向きに、刃先の軌跡が伸びる（角度は負の向きへ進む）
                float head = -360 * (1 - (1 - u) * (1 - u));
                float from = Math.min(0, head + 200);
                FxDraw.crescent(pose.last(), glow, from, head, 1.55F, 0.55F, accent, (int) (170 * fade));
                FxDraw.crescent(pose.last(), glow, from, head, 1.55F, 0.16F, 0xFFFFFF, (int) (230 * fade));
                pose.popPose();
            }
            case BladeAndroid.STATE_CAST -> {
                // 床に当てた手の下の魔法陣
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(-0.25, 0.03, -0.45);
                float k = Mth.clamp(t / 6, 0, 1) * (1 - Mth.clamp((t - 14) / 4, 0, 1));
                pose.mulPose(Axis.YP.rotationDegrees(age * 6));
                FxDraw.ring(pose.last(), glow, 0.55F * k, 0.65F * k, accent, (int) (200 * k), (int) (120 * k));
                FxDraw.ring(pose.last(), glow, 0.25F * k, 0.3F * k, 0xFFFFFF, (int) (220 * k), (int) (150 * k));
                for (int i = 0; i < 6; i++) {
                    float a = Mth.TWO_PI * i / 6;
                    FxDraw.beam(pose.last(), glow, new Vec3(Mth.cos(a) * 0.3 * k, 0, Mth.sin(a) * 0.3 * k),
                            new Vec3(Mth.cos(a) * 0.55 * k, 0, Mth.sin(a) * 0.55 * k), 0.03F, accent, (int) (200 * k));
                }
                pose.popPose();
            }
            case AxeAndroid.STATE_CLEAVE_WINDUP -> {
                // 右後ろへ引いた斧頭に光が集まる
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(-0.9, 1.15, 0.45);
                float k = Mth.clamp(t / AxeAndroid.CLEAVE_WINDUP, 0, 1);
                float pulse = 0.85F + 0.15F * (float) Math.sin(frameTime * 1.8);
                FxDraw.billboard(pose, glow, camera, (0.5F + 1.0F * k) * pulse, accent, 140);
                FxDraw.billboard(pose, glow, camera, (0.2F + 0.4F * k) * pulse, 0xFFFFFF, 230);
                pose.popPose();
            }
            case AxeAndroid.STATE_CLEAVE -> slashTrail(android, partialTick, pose, glow, t, 2.5F, (float) AxeAndroid.CLEAVE_REACH, 1.25F);
            case AxeAndroid.STATE_CHOP -> slashTrail(android, partialTick, pose, glow, t, 3, 1.5F, 0.7F);
            case AxeAndroid.STATE_SLAM_WINDUP, AxeAndroid.STATE_LEAP -> {
                // 頭上へ掲げた斧頭に光が集まる
                pose.pushPose();
                bodySpace(android, partialTick, pose);
                pose.translate(0, 2.35, 0.15);
                float k = state == AxeAndroid.STATE_LEAP ? 1 : Mth.clamp(t / AxeAndroid.SLAM_WINDUP, 0, 1);
                float pulse = 0.85F + 0.15F * (float) Math.sin(frameTime * 2);
                FxDraw.billboard(pose, glow, camera, (0.5F + 1.1F * k) * pulse, accent, 150);
                FxDraw.billboard(pose, glow, camera, (0.2F + 0.45F * k) * pulse, 0xFFFFFF, 235);
                pose.popPose();
                if (state == AxeAndroid.STATE_LEAP) {
                    renderAfterimages(android, partialTick, pose, buffers, 0.8F);
                }
            }
            case AxeAndroid.STATE_SLAM -> axeShockwave(android, partialTick, pose, buffers, t, age);
            case AxeAndroid.STATE_LEAP_WINDUP -> {
                // 足元に、踏み込む前の光の輪
                pose.pushPose();
                pose.translate(0, 0.03, 0);
                float k = Mth.clamp(t / AxeAndroid.LEAP_WINDUP, 0, 1);
                FxDraw.ring(pose.last(), glow, 0.5F * k, 0.8F * k, accent, (int) (170 * k), (int) (60 * k));
                pose.popPose();
            }
            case BitAndroid.STATE_STAB -> {
                if (t < 6) {
                    slashTrail(android, partialTick, pose, glow, t, 2, 1.1F, 0.45F);
                } else {
                    slashTrail(android, partialTick, pose, glow, t - 6, 2, 1.2F, 0.55F);
                }
            }
            case KatanaAndroid.STATE_CUT -> katanaTrail(android, partialTick, pose, glow, t - 1.5F, 2.5F, 1.85F, 52, 115, -60);
            case KatanaAndroid.STATE_RETURN_CUT -> katanaTrail(android, partialTick, pose, glow, t, 3, 1.8F, 38, -60, 115);
            case KatanaAndroid.STATE_STEP -> {
                if (t < 4) {
                    renderAfterimages(android, partialTick, pose, buffers, 0.7F * (1 - t / 4));
                    glow = GlowDepth.of(buffers, FxDraw.WHITE);
                }
                katanaTrail(android, partialTick, pose, glow, t - 3, 2, 1.75F, 6, 115, -60);
            }
            case KatanaAndroid.STATE_IAI_STANCE -> {
                if (android instanceof KatanaAndroid katana) {
                    iaiGather(katana, partialTick, pose, glow, camera, t, age);
                }
            }
            case KatanaAndroid.STATE_IAI_FLASH, KatanaAndroid.STATE_IAI_ZANSHIN, KatanaAndroid.STATE_IAI_VICTORY -> {
                if (android instanceof KatanaAndroid katana) {
                    // 勝利に分岐しても、最後の相手を倒した斬線は斬撃の時刻から消え切るまで描く。
                    if (state != KatanaAndroid.STATE_IAI_VICTORY || t < 10) {
                        float slashTime = state == KatanaAndroid.STATE_IAI_VICTORY ? KatanaAndroid.IAI_RELEASE + t : t;
                        iaiCut(katana, partialTick, pose, buffers, camera, state, slashTime, age);
                    }
                }
            }
            case RuinAndroid.STATE_LOW_POWER -> {
                // 頭の上で、橙の小さな光が点滅する（充電切れ）
                if ((int) (age / 6) % 2 == 0) {
                    pose.pushPose();
                    pose.translate(0, android.getBbHeight() + 0.3, 0);
                    FxDraw.billboard(pose, glow, camera, 0.28F, 0xFFA040, 220);
                    pose.popPose();
                }
            }
            case RuinAndroid.STATE_CHARGING_FOLLOW -> {
                // 持ち主の無線充電器から胸へ流れる光の線（ゆるく揺れる）と、足元の充電の目盛り
                Entity link = android.chargerLink();
                if (link != null) {
                    Vec3 camera3 = entityRenderDispatcher.camera.getPosition();
                    Vec3 from = link.getPosition(partialTick).add(0, link.getBbHeight() * 0.45, 0).subtract(camera3);
                    Vec3 to = android.getPosition(partialTick).add(0, android.getBbHeight() * 0.6, 0).subtract(camera3);
                    if (from.distanceToSqr(to) < 6 * 6) {
                        VertexConsumer fx = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
                        PoseStack.Pose id = new PoseStack().last();
                        Vec3 prev = from;
                        for (int i = 1; i <= 10; i++) {
                            float s = i / 10F;
                            Vec3 p = from.lerp(to, s).add(0, Mth.sin(s * Mth.PI) * 0.25 + Mth.sin(age * 0.4F + s * 9) * 0.03, 0);
                            FxDraw.beam(id, fx, prev, p, 0.05F, accent, 150);
                            prev = p;
                        }
                    }
                    glow = GlowDepth.of(buffers, FxDraw.WHITE);
                }
                chargeGauge(android, partialTick, pose, glow);
            }
            case RuinAndroid.STATE_SOLAR, RuinAndroid.STATE_RESTING -> {
                chargeGauge(android, partialTick, pose, glow);
            }
            case RuinAndroid.STATE_CHARGING -> {
                // 体を下から上へなぞる充電の輪（満ちるほど明るい）
                float charge = android.chargeFraction();
                pose.pushPose();
                for (int i = 0; i < 2; i++) {
                    float phase = ((age * 0.04F) + i * 0.5F) % 1F;
                    pose.pushPose();
                    pose.translate(0, phase * 1.1F, 0);
                    int alpha = (int) ((80 + 140 * charge) * Mth.sin(Mth.PI * phase));
                    FxDraw.ring(pose.last(), glow, 0.42F, 0.55F, accent, alpha, alpha / 3);
                    pose.popPose();
                }
                pose.popPose();
                chargeGauge(android, partialTick, pose, glow);
            }
            default -> {
            }
        }
    }

    /** 充電の目盛りの半径: 内の縁・溝・外の縁・外へにじむ光。 */
    private static final float GAUGE_IN = 0.565F, GROOVE_IN = 0.585F, LANE_IN = 0.605F, LANE_OUT = 0.735F, GROOVE_OUT = 0.755F,
            GAUGE_OUT = 0.775F, GAUGE_GLOW = 0.86F;
    /** 4分の1ごとの区切りの幅（度。中心から片側）。 */
    private static final float GAUGE_GAP = 2;

    /**
     * 足元の充電の目盛り: 型の色の輪にはさまれた暗い溝を、白い弧が時計回りに満たす。溝が暗いので、白い床でも満ちた所と残りが
     * 見分けられる。始まり（外の小さな印）はいつも見る人の側にあり、満ちかけも満ちる直前も体に隠れない。4分の1ごとに区切りがある。
     * 光は部品ごとに遠い順に並べ替えられるので、部品どうしを重ねない（重ねると、向きによって弧が溝の下になる）。
     */
    private void chargeGauge(RuinAndroid android, float partialTick, PoseStack pose, VertexConsumer glow) {
        int accent = variant.accent, groove = mix(accent, 0x05070C, 0.9F);
        Vec3 eye = entityRenderDispatcher.camera.getPosition().subtract(android.getPosition(partialTick));
        float start = (float) (Mth.atan2(eye.z, eye.x) * Mth.RAD_TO_DEG);
        float filled = 360 * Mth.clamp(android.chargeFraction(), 0, 1);
        pose.pushPose();
        pose.translate(0, 0.02, 0);
        PoseStack.Pose last = pose.last();
        FxDraw.ring(last, glow, GAUGE_IN, GROOVE_IN, accent, 190, 190);
        FxDraw.ring(last, glow, GROOVE_IN, LANE_IN, groove, 200, 200);
        FxDraw.ring(last, glow, LANE_OUT, GROOVE_OUT, groove, 200, 200);
        FxDraw.ring(last, glow, GROOVE_OUT, GAUGE_OUT, accent, 190, 190);
        // 輪と弧は面の分け方が違い、境目に床の色の点が出るので、溝へわずかに食い込ませる
        float laneIn = LANE_IN - 0.004F, laneOut = LANE_OUT + 0.004F;
        for (int q = 0; q < 4; q++) {
            float from = 90 * q + GAUGE_GAP, to = 90 * (q + 1) - GAUGE_GAP, split = Mth.clamp(filled, from, to);
            if (split > from) FxDraw.sector(last, glow, laneIn, laneOut, start + from, start + split, 0xFFFFFF, 240, 240);
            if (split < to) FxDraw.sector(last, glow, laneIn, laneOut, start + split, start + to, groove, 170, 170);
            // 区切り: これから満ちる所は型の色、過ぎた所は溝の色
            FxDraw.sector(last, glow, laneIn, laneOut, start + 90 * q - GAUGE_GAP, start + from,
                    filled > 90 * q ? groove : accent, 220, 220);
        }
        double time = android.animationAge(partialTick);
        boolean near = eye.lengthSqr() < GAUGE_DETAIL * GAUGE_DETAIL;
        gaugeGlow(last, glow, start, filled, near ? time : -1);
        FxDraw.sector(last, glow, GAUGE_GLOW, GAUGE_GLOW + 0.07F, start - 3, start + 3, accent, 240, 240);
        if (near) gaugeDetail(last, glow, start, filled, time);
        pose.popPose();
    }

    /** 目盛りの飾りを描く距離（ブロック）。これより遠いと細くて見えない。 */
    private static final double GAUGE_DETAIL = 20;

    /**
     * 満ちた所だけ外へにじむ光。3秒ごとに、明るい所が始まりから先端へ流れる（time が負か、満ちた所が短いうちは流さない）。
     * 明るい所はにじみに重ねず、その部分のにじみを明るくする。
     */
    private void gaugeGlow(PoseStack.Pose last, VertexConsumer glow, float start, float filled, double time) {
        int accent = variant.accent, pieces = 6;
        float inner = GAUGE_OUT - 0.004F, width = 36, from = filled, to = filled;
        if (time >= 0 && filled > width * 1.5F) {
            float flow = (float) (time % 60 / 60);
            from = Mth.lerp(flow * flow * (3 - 2 * flow), 0, filled - width);
            to = from + width;
            for (int i = 0; i < pieces; i++) {
                float k = Mth.sin(Mth.PI * (i + 0.5F) / pieces) * Mth.sin(Mth.PI * flow);
                FxDraw.sector(last, glow, inner, GAUGE_GLOW, start + from + width * i / pieces, start + from + width * (i + 1) / pieces,
                        mix(accent, 0xFFFFFF, 0.8F * k), (int) (130 + 115 * k), 0);
            }
        }
        if (from > 0) FxDraw.sector(last, glow, inner, GAUGE_GLOW, start, start + from, accent, 130, 0);
        if (to < filled) FxDraw.sector(last, glow, inner, GAUGE_GLOW, start + to, start + filled, accent, 130, 0);
    }

    /** 目盛りの控えめな飾り: 内側の細かい刻みと、ゆっくり回る途切れた外の輪。 */
    private void gaugeDetail(PoseStack.Pose last, VertexConsumer glow, float start, float filled, double time) {
        int accent = variant.accent;
        for (int i = 0; i < 24; i++) {
            float at = 15 * i;
            boolean quarter = i % 6 == 0;
            FxDraw.sector(last, glow, quarter ? 0.5F : 0.52F, 0.545F, start + at - 0.7F, start + at + 0.7F, accent,
                    at <= filled ? 190 : 70, at <= filled ? 190 : 70);
        }
        float turn = (float) (time * 0.5 % 360);
        for (int i = 0; i < 3; i++) {
            float from = turn + 120 * i;
            FxDraw.sector(last, glow, 0.965F, 0.98F, from, from + 62, accent, 110, 110);
            FxDraw.sector(last, glow, 0.965F, 0.98F, from + 68, from + 74, accent, 170, 170);
        }
    }

    /** 刃の軌跡（右後ろから左前への三日月。少し斜め）。 */
    private void slashTrail(RuinAndroid android, float partialTick, PoseStack pose, VertexConsumer glow, float t, float fast,
                            float radius, float amount) {
        float u = 1 - (1 - Mth.clamp(t / fast, 0, 1)) * (1 - Mth.clamp(t / fast, 0, 1));
        float fade = 1 - Mth.clamp((t - fast) / 4, 0, 1);
        if (fade <= 0) {
            return;
        }
        float head = Mth.lerp(u, 120 * amount, -55 * amount);
        float tail = Math.min(120 * amount, head + 150 * amount);
        pose.pushPose();
        bodySpace(android, partialTick, pose);
        pose.translate(0, 1.0, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(-14));
        FxDraw.crescent(pose.last(), glow, tail, head, radius, 0.6F * amount, variant.accent, (int) (180 * fade));
        FxDraw.crescent(pose.last(), glow, tail, head, radius, 0.18F * amount, 0xFFFFFF, (int) (235 * fade));
        pose.popPose();
    }

    // ------------------------------------------------------------------ 刀型の技の見た目

    /**
     * 刀の軌跡: 細く鋭い三日月（光剣の軌跡より細く、芯が白い）。刃先は start 度から end 度へ走る（正面から測って、正が右）。
     * tilt は軌跡の面の傾き（正で右側が上がる。袈裟斬りは右上から左下へ走るので正、左上からの斬り下ろしは負）。
     */
    private void katanaTrail(RuinAndroid android, float partialTick, PoseStack pose, VertexConsumer glow, float t, float fast,
                             float radius, float tilt, float start, float end) {
        if (t < 0) {
            return;
        }
        float u = 1 - (1 - Mth.clamp(t / fast, 0, 1)) * (1 - Mth.clamp(t / fast, 0, 1));
        float fade = 1 - Mth.clamp((t - fast) / 4, 0, 1);
        if (fade <= 0) {
            return;
        }
        float head = Mth.lerp(u, start, end);
        float tail = end > start ? Math.max(start, head - 140) : Math.min(start, head + 140);
        pose.pushPose();
        bodySpace(android, partialTick, pose);
        pose.translate(0, 1.05, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(tilt));
        float from = Math.min(tail, head), to = Math.max(tail, head);
        FxDraw.crescent(pose.last(), glow, from, to, radius, 0.42F, variant.accent, (int) (190 * fade));
        FxDraw.crescent(pose.last(), glow, from, to, radius + 0.02F, 0.1F, 0xFFFFFF, (int) (240 * fade));
        pose.popPose();
    }

    /**
     * 居合の構えの足元の輪と立ちのぼる光の粒。柄と鞘の光は刀の描画層で実物に合わせる。
     */
    private void iaiGather(KatanaAndroid katana, float partialTick, PoseStack pose, VertexConsumer glow, Quaternionf camera, float t, float age) {
        float k = katana.surge(partialTick);
        if (k <= 0) {
            return;
        }
        boolean locked = t >= KatanaAndroid.IAI_STANCE - KatanaAndroid.IAI_LOCK;
        int accent = variant.accent;
        pose.pushPose();
        bodySpace(katana, partialTick, pose);
        // 足元の輪（向きを固めると締まって明るく）
        pose.pushPose();
        pose.translate(0, 0.03, 0);
        float r = locked ? Mth.lerp(ease((t - (KatanaAndroid.IAI_STANCE - KatanaAndroid.IAI_LOCK)) / 4), 1.1F, 0.7F) : 0.5F + 0.6F * k;
        FxDraw.ring(pose.last(), glow, r - 0.05F, r, accent, (int) ((locked ? 230 : 150) * k), (int) (40 * k));
        FxDraw.ring(pose.last(), glow, r * 0.55F, r * 0.55F + 0.025F, 0xFFFFFF, (int) (120 * k), (int) (30 * k));
        pose.popPose();
        // 立ちのぼる光の粒（個体ごとにずらして、同じ所から続けて出ない）
        for (int i = 0; i < 10; i++) {
            float seed = i * 2.399F + katana.getId() * 0.37F;
            float phase = ((age * 0.045F) + i / 10F) % 1F;
            float a = Mth.sin(Mth.PI * phase) * k;
            if (a <= 0.02F) {
                continue;
            }
            float rad = 0.35F + 0.3F * Mth.sin(seed * 3.1F) * Mth.sin(seed * 3.1F);
            pose.pushPose();
            pose.translate(Mth.cos(seed) * rad, 0.1F + phase * 1.6F, Mth.sin(seed) * rad);
            FxDraw.billboard(pose, glow, camera, 0.05F + 0.04F * a, i % 3 == 0 ? 0xFFFFFF : accent, (int) (220 * a));
            pose.popPose();
        }
        pose.popPose();
    }

    /**
     * 紅一閃: 駆け抜けた通り道に、まっすぐな一本の斬線が走り（白い芯と紅の外側）、通り道にそって紅の残像が並ぶ。
     * 残心の間、斬線は宙に薄く残って脈打ち、遅れて斬撃が走る瞬間に太く閃いて、斜めに交わる短い斬線を散らしながら消える。
     */
    private void iaiCut(KatanaAndroid katana, float partialTick, PoseStack pose, MultiBufferSource buffers, Quaternionf camera,
                        int state, float t, float age) {
        Vec3 base = katana.getPosition(partialTick);
        Vec3 a = katana.pathFrom().subtract(base).add(0, 0.95, 0);
        Vec3 b = katana.pathTo().subtract(base).add(0, 0.95, 0);
        if (a.distanceToSqr(b) < 1e-4) {
            return;
        }
        int accent = variant.accent;
        boolean flash = state == KatanaAndroid.STATE_IAI_FLASH;
        int release = KatanaAndroid.IAI_RELEASE;
        // 振り抜いた刀の輪郭が残るよう、本体に近い残像から早めに薄くする。
        float ghost = flash ? 1 - 0.65F * ease((t - 1) / 4) : 0.35F * (1 - ease(t / 3));
        if (ghost > 0) {
            Vec3 run = a.subtract(0, 0.95, 0);
            for (int i = 1; i <= 3; i++) {
                float s = i / 4F;
                Vec3 at = run.scale(s);                    // 今の位置（原点）から、通り道の始めへ向かって
                if (at.lengthSqr() < 0.04) {
                    continue;
                }
                pose.pushPose();
                pose.translate(at.x, at.y, at.z);
                modelSpace(katana, partialTick, pose);
                int alpha = (int) (ghost * (86 - 14 * i));
                int color = mix(accent, 0xFFFFFF, 0.15F);
                model.renderToBuffer(pose, GlowDepth.of(buffers, variant.texture), FxDraw.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                        (color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, alpha / 255F);
                pose.popPose();
            }
        }
        // 駆け抜けで伸びきり、残心で薄く宙に残り、遅れて斬撃が走ると閃いて消える。
        float grow = flash ? Mth.clamp(t / KatanaAndroid.IAI_DASH, 0, 1) : 1;
        float hang = flash ? 0.7F : t < release ? Mth.lerp(ease(t / 5), 0.7F, 0.18F + 0.04F * Mth.sin(age * 0.8F)) : 0;
        float burst = !flash && t >= release ? 1 - Mth.clamp((t - release) / 10, 0, 1) : 0;
        // 二刀の斬線: 通り道にそって、上下から細長く交わる2本（始めで上下に開き、終わりで入れ替わる）
        Vec3 end = a.lerp(b, grow);
        Vec3 lift = new Vec3(0, 0.2, 0);
        float width = 0.012F + 0.018F * hang + 0.035F * burst;
        int coreAlpha = (int) Math.min(255, 250 * Math.max(hang, burst));
        int outerAlpha = (int) Math.min(255, 160 * Math.max(hang, burst));
        if (coreAlpha <= 4 && outerAlpha <= 4 && burst <= 0) {
            return;
        }
        Vec3 tilt = lift.scale(1 - 2 * grow);
        VertexConsumer core = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE);
        FxDraw.beam(pose.last(), core, a.add(lift), end.add(tilt), width, 0xFFFFFF, coreAlpha);
        FxDraw.beam(pose.last(), core, a.subtract(lift), end.subtract(tilt), width, 0xFFFFFF, coreAlpha);
        VertexConsumer outer = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        float outerWidth = 0.038F + 0.075F * hang + 0.18F * burst;
        FxDraw.beam(pose.last(), outer, a.add(lift), end.add(tilt), outerWidth, accent, outerAlpha);
        FxDraw.beam(pose.last(), outer, a.subtract(lift), end.subtract(tilt), outerWidth, accent, outerAlpha);
        if (burst > 0) {
            // 斜めに交わる短い斬線（通り道にそって、少しずつ時間をずらして閃く）
            Vec3 dir = b.subtract(a).normalize();
            Vec3 side = new Vec3(-dir.z, 0, dir.x);
            int n = Math.max(2, (int) (a.distanceTo(b) / 1.6));
            for (int i = 0; i < n; i++) {
                float s = (i + 0.5F) / n;
                float local = Mth.clamp(burst * 1.4F - (1 - s) * 0.4F, 0, 1);
                if (local <= 0) {
                    continue;
                }
                Vec3 c = a.lerp(b, s);
                float len = 0.55F * (0.6F + 0.4F * local);
                // 二刀の斬撃なので、どこも X 字に交わる
                for (Vec3 off : new Vec3[]{side.scale(len * 0.7).add(0, len, 0), side.scale(-len * 0.7).add(0, len, 0)}) {
                    FxDraw.beam(pose.last(), outer, c.subtract(off), c.add(off), 0.07F * local + 0.02F, accent, (int) (200 * local));
                    FxDraw.beam(pose.last(), outer, c.subtract(off.scale(0.8)), c.add(off.scale(0.8)), 0.025F, 0xFFFFFF, (int) (230 * local));
                }
            }
            VertexConsumer glow = GlowDepth.of(buffers, FxDraw.WHITE);
            for (Vec3 at : new Vec3[]{a, b}) {
                pose.pushPose();
                pose.translate(at.x, at.y, at.z);
                FxDraw.billboard(pose, glow, camera, 0.3F + 0.7F * burst, accent, (int) (200 * burst));
                pose.popPose();
            }
        }
    }

    /** 斧の叩きつけの衝撃波: 体の前へまっすぐ、床を走る光の帯と、先で立ち上がる光の板、走った跡の割れ目の光。 */
    private void axeShockwave(RuinAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers, float t, float age) {
        if (t < 3) {
            return;
        }
        double length = android instanceof AxeAndroid axe ? axe.shockwaveLength() : AxeAndroid.SHOCKWAVE_LENGTH;
        float front = (float) Math.min(length, 0.8 + (t - 3) * 2.2);
        float fade = 1 - Mth.clamp((t - 7) / 5, 0, 1);
        pose.pushPose();
        bodySpace(android, partialTick, pose);
        VertexConsumer vc = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
        PoseStack.Pose p = pose.last();
        Vec3 a = new Vec3(0, 0.05, -0.8);
        Vec3 b = new Vec3(0, 0.05, -front);
        FxDraw.beam(p, vc, a, b, 1.1F, variant.accent, (int) (90 * fade));
        FxDraw.beam(p, vc, a, b, 0.25F, 0xFFFFFF, (int) (200 * fade));
        // 割れ目: 帯にそってジグザグの細い光
        Vec3 prev = a;
        for (int i = 1; i <= 10; i++) {
            float s = i / 10F;
            Vec3 q = new Vec3(Mth.sin(i * 2.3F) * 0.25, 0.06, Mth.lerp(s, -0.8F, -front));
            FxDraw.beam(p, vc, prev, q, 0.08F, 0xFFE0C8, (int) (220 * fade));
            prev = q;
        }
        // 波の先: 立ち上がる光の板
        for (int k = -3; k <= 3; k++) {
            Vec3 base = new Vec3(k * 0.22, 0.05, -front);
            double h = 0.6 + 0.4 * Math.abs(Math.sin(age * 1.7 + k));
            FxDraw.beam(p, vc, base, base.add(0, h * (1 - Math.abs(k) * 0.18), 0), 0.14F, variant.accent, (int) (210 * fade));
        }
        pose.popPose();
    }

    // ------------------------------------------------------------------ ビット

    /** 背中のビットをしまう位置（体の向きの座標。背中の上、肩甲骨のあたり）。 */
    private static Vec3 stowedOffset(int i, float bodyYaw) {
        double side = (i - (BitAndroid.BITS - 1) / 2.0) * 0.12;
        double a = Math.toRadians(bodyYaw);
        Vec3 back = new Vec3(Math.sin(a), 0, -Math.cos(a));
        Vec3 right = new Vec3(Math.cos(a), 0, Math.sin(a));
        return back.scale(0.28).add(right.scale(side)).add(0, 1.2 + 0.12 * Math.abs(side), 0);
    }

    /**
     * 浮かんだビット（体の後ろ上に扇のように並ぶ）。紺の細長い菱形の本体に、菫の光の芯と、後ろの噴射の光。
     * 展開の途中は背中から飛び出していく。撃ったビットからは、相手へ光線（白い芯と水色の外側）が走る。
     */
    private void renderBits(BitAndroid bit, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        int n = bit.deployed();
        int total = Math.max(n, bit.recallingFrom(partialTick));     // n より後ろは、背中へ戻っていく途中
        if (total <= 0 || !bit.printed()) {
            return;
        }
        float back = ease(bit.recallProgress(partialTick));
        float age = bit.tickCount + partialTick;
        float bodyYaw = Mth.rotLerp(partialTick, bit.yBodyRotO, bit.yBodyRot);
        float out = 1;
        if (bit.state() == BitAndroid.STATE_DEPLOY) {
            out = ease(Mth.clamp((bit.stateTime(partialTick) - BitAndroid.DEPLOY / 2F) / 5, 0, 1));
        }
        Vec3[] at = new Vec3[total];
        float[] size = new float[total];
        for (int i = 0; i < total; i++) {
            Vec3 stowed = stowedOffset(i % BitAndroid.BITS, bodyYaw);
            Vec3 flying = bit.bitPosition(i, partialTick).subtract(bit.getPosition(partialTick));
            if (i < n) {
                at[i] = stowed.lerp(flying, out);
                size[i] = 1;
            } else {
                // 戻る: 少し上へ弧を描きながら背中の差し込み口へ吸い込まれ、小さくなる
                at[i] = flying.lerp(stowed, back).add(0, 0.35 * Mth.sin(Mth.PI * back), 0);
                size[i] = Mth.lerp(back, 1F, 0.8F);
            }
        }
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
        for (int i = 0; i < total; i++) {
            pose.pushPose();
            pose.translate(at[i].x, at[i].y, at[i].z);
            orientBit(pose, bit.bitDirection(i, partialTick));
            pose.scale(size[i], size[i], size[i]);
            bitBody(pose, solid, light);
            pose.popPose();
        }
        // 光の刃の白い芯を、別の描き先で先に描き終える（外側の光と同じ描き先だと、並べ替えで芯が隠れることがある）
        float blade = Mth.clamp(bit.slashTime(partialTick) / BitAndroid.SLASH_WINDUP, 0, 1);
        VertexConsumer core = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE);
        for (int i = 0; i < n; i++) {
            if (bit.bladeOut(i, partialTick)) {
                pose.pushPose();
                pose.translate(at[i].x, at[i].y, at[i].z);
                orientBit(pose, bit.bitDirection(i, partialTick));
                pose.scale(size[i], size[i], size[i]);
                glowBox(pose, core, -0.025F * blade, -0.01F, -0.26F - 0.62F * blade, 0.025F * blade, 0.01F, -0.23F, 0xFFFFFF, 240);
                pose.popPose();
            }
        }
        VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
        for (int i = 0; i < total; i++) {
            pose.pushPose();
            pose.translate(at[i].x, at[i].y, at[i].z);
            orientBit(pose, bit.bitDirection(i, partialTick));
            pose.scale(size[i], size[i], size[i]);
            if (i >= n) {
                // 戻る途中: 光の芯と、通り道に残る短い光の尾
                glowBox(pose, fx, -0.018F, -0.018F, -0.1F, 0.018F, 0.018F, 0.1F, variant.accent, (int) (220 * (1 - back * 0.5F)));
                pose.popPose();
                continue;
            }
            float pulse = 0.75F + 0.25F * Mth.sin(age * 0.4F + i * 1.3F);
            glowBox(pose, fx, -0.018F, -0.018F, -0.1F, 0.018F, 0.018F, 0.1F, variant.accent, (int) (200 * pulse));
            glowBox(pose, fx, -0.03F, -0.03F, 0.13F, 0.03F, 0.03F, 0.2F + 0.05F * pulse, variant.accent, (int) (120 * pulse));
            if (bit.bladeOut(i, partialTick)) {
                // 先端(-Z)に現れる光の刃。予備動作で伸び、飛び出す前に攻撃を知らせる（白い芯は上で描いた）。
                glowBox(pose, fx, -0.11F * blade, -0.022F, -0.26F - 0.65F * blade,
                        0.11F * blade, 0.022F, -0.23F, BitAndroid.ACCENT, 170);
            }
            pose.popPose();
        }
        // 光線（撃った直後だけ、だんだん細く薄く）
        int flash = bit.shotFlash();
        int shot = bit.shotBit();
        if (flash > 0 && shot < n) {
            float k = Mth.clamp((flash - partialTick) / BitAndroid.FLASH, 0, 1);
            Vec3 to = bit.shotAt().subtract(bit.getPosition(partialTick));
            PoseStack.Pose p = pose.last();
            FxDraw.beam(p, fx, bit.shotFrom().subtract(bit.getPosition(partialTick)), to, 0.16F * k + 0.04F, BitAndroid.BEAM, (int) (150 * k));
            FxDraw.beam(p, fx, bit.shotFrom().subtract(bit.getPosition(partialTick)), to, 0.05F * k + 0.015F, 0xFFFFFF, (int) (240 * k));
            pose.pushPose();
            pose.translate(at[shot].x, at[shot].y, at[shot].z);
            Quaternionf camera = entityRenderDispatcher.cameraOrientation();
            VertexConsumer glow = GlowDepth.of(buffers, FxDraw.WHITE);
            FxDraw.billboard(pose, glow, camera, 0.35F * k + 0.1F, BitAndroid.BEAM, (int) (200 * k));
            pose.popPose();
        }
    }

    private static void orientBit(PoseStack pose, Vec3 direction) {
        if (direction.lengthSqr() < 1e-6) {
            return;
        }
        // モデルの前は-Z。ワールド方向へ合わせる（本体の向きから独立）。
        float yaw = (float) Math.atan2(-direction.x, -direction.z);
        float pitch = (float) Math.asin(Mth.clamp(direction.y, -1, 1));
        pose.mulPose(Axis.YP.rotation(yaw));
        pose.mulPose(Axis.XP.rotation(pitch));
    }

    /** ビットの本体（向きの座標。前は -Z）: 細長い菱形を、太さの違う箱を重ねて作る。 */
    private static void bitBody(PoseStack pose, VertexConsumer vc, int light) {
        int navy = 0x2C345C, edge = 0x8C94B8;
        FxDraw.box(pose, vc, -0.035F, -0.035F, -0.12F, 0.035F, 0.035F, 0.12F, light, navy, 255);
        FxDraw.box(pose, vc, -0.022F, -0.022F, -0.2F, 0.022F, 0.022F, -0.12F, light, navy, 255);
        FxDraw.box(pose, vc, -0.01F, -0.01F, -0.26F, 0.01F, 0.01F, -0.2F, light, edge, 255);
        FxDraw.box(pose, vc, -0.07F, -0.006F, 0.02F, 0.07F, 0.006F, 0.12F, light, edge, 255);      // 横の小さな翼
        FxDraw.box(pose, vc, -0.028F, -0.028F, 0.12F, 0.028F, 0.028F, 0.15F, light, 0x1A1E34, 255);
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** 突進の残像（後ろへ3つ、だんだん薄く）。 */
    private void renderAfterimages(RuinAndroid android, float partialTick, PoseStack pose, MultiBufferSource buffers, float strength) {
        Vec3 v = android.getDeltaMovement().multiply(1, 0, 1);
        Vec3 dir = v.lengthSqr() > 1e-4 ? v.normalize() : Vec3.directionFromRotation(0, android.yBodyRot);
        VertexConsumer vc = GlowDepth.of(buffers, variant.texture);
        for (int i = 1; i <= 3; i++) {
            pose.pushPose();
            pose.translate(-dir.x * 0.55 * i, 0, -dir.z * 0.55 * i);
            modelSpace(android, partialTick, pose);
            int alpha = (int) (strength * (110 - 30 * i));
            LegacyRender.model(model, pose, vc, FxDraw.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, argb(alpha, mix(variant.accent, 0xFFFFFF, 0.25F)));
            pose.popPose();
        }
    }

    /**
     * 足し合わせの光の箱（RenderType.lightning 用）。各面を表裏の両方の向きで描くので、どの向きから見ても、
     * 面の向き（裏向きの面を描かない設定）で消えることがない。
     */
    static void glowBox(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int alpha) {
        PoseStack.Pose p = pose.last();
        float[][][] faces = {
                {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}},
                {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}},
                {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}},
                {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}},
                {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}},
                {{x1, y0, z0}, {x1, y0, z1}, {x1, y1, z1}, {x1, y1, z0}},
        };
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        for (float[][] f : faces) {
            for (int i = 0; i < 4; i++) {
                vc.vertex(p.pose(), f[i][0], f[i][1], f[i][2]).color(r, g, b, alpha).endVertex();
            }
            for (int i = 3; i >= 0; i--) {
                vc.vertex(p.pose(), f[i][0], f[i][1], f[i][2]).color(r, g, b, alpha).endVertex();
            }
        }
    }

    static int mix(int a, int b, float k) {
        return FxDraw.lerpRgb(a, b, k);
    }

    // ------------------------------------------------------------------ 重ねる層

    /** 光る線と目（暗くても光る）。充電切れ・充電中・印刷中は消える。 */
    final class Glow extends RenderLayer<RuinAndroid, AndroidModel> {
        Glow(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            int state = android.state();
            if (state == RuinAndroid.STATE_LOW_POWER || android.jammed() || android.printProgress(partialTick) < 0.95F) {
                return;                                  // 充電切れ・妨害で止まっている間は、目の光が消える
            }
            int alpha = 255;
            if (state == RuinAndroid.STATE_CHARGING || state == RuinAndroid.STATE_RESTING || state == RuinAndroid.STATE_FLOAT_REST
                    || state == RuinAndroid.STATE_SEABED_REST) {
                alpha = (int) (70 + 60 * Mth.sin(ageInTicks * 0.15F));
            }
            VertexConsumer vc = buffers.getBuffer(RenderType.eyes(variant.glow));
            LegacyRender.model(getParentModel(), pose, vc, 0xF00000, OverlayTexture.NO_OVERLAY, argb(alpha, 0xFFFFFF));
            if (android instanceof GunnerAndroid) {
                // レールガンを溜めている間: 普段は光らない髪の筋と毛先が、溜まるほど明るく光る（撃ったあとは消えていく）
                float t = android.stateTime(partialTick);
                float k = state == GunnerAndroid.STATE_RAIL_CHARGE ? Mth.clamp(t / GunnerAndroid.RAIL_CHARGE, 0, 1)
                        : state == GunnerAndroid.STATE_RAIL_FIRE ? 1 - Mth.clamp(t / 10, 0, 1) : 0;
                if (k > 0) {
                    float pulse = 0.8F + 0.2F * Mth.sin(ageInTicks * (0.5F + 0.8F * k));
                    int level = (int) (255 * Math.min(1, (0.25F + 0.75F * k) * pulse));
                    LegacyRender.model(getParentModel(), pose, buffers.getBuffer(RenderType.eyes(GUNNER_CHARGE)), 0xF00000, OverlayTexture.NO_OVERLAY,
                            0xFF000000 | level << 16 | level << 8 | level);
                }
            }
            if (android instanceof SparkAndroid spark) {
                // 天雷: 体の継ぎ目に電光の筋が、胸の芯から手足の先へ段ごとに浮き出て、不規則に瞬く。
                float k = spark.surge(partialTick);
                if (k > 0) {
                    float flicker = 0.7F + 0.3F * Math.abs(Mth.sin(ageInTicks * 2.3F) * Mth.sin(ageInTicks * 0.9F + 1));
                    for (int i = 0; i < SPARK_SURGE.length; i++) {
                        float stage = Mth.clamp(k * SPARK_SURGE.length - i, 0, 1);
                        if (stage <= 0) continue;
                        int level = (int) (255 * Math.min(1, stage * flicker));
                        getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(SPARK_SURGE[i])), 0xF00000,
                                OverlayTexture.NO_OVERLAY, level / 255F, level / 255F, level / 255F, 1F);
                    }
                }
            }
            if (android instanceof KatanaAndroid katana) {
                // 紅一閃: 体の継ぎ目に光の筋が、胸の芯から手足の先へ段ごとに浮き出て、心臓の鼓動のように脈打つ。
                // 遅れて斬撃が走ると、外側の段から光が引いていく。
                float k = katana.surge(partialTick);
                if (k > 0) {
                    float beat = Mth.sin(ageInTicks * 0.55F);
                    float pulse = 0.72F + 0.28F * beat * beat;
                    for (int i = 0; i < KATANA_SURGE.length; i++) {
                        float stage = Mth.clamp(k * KATANA_SURGE.length - i, 0, 1);
                        if (stage <= 0) {
                            continue;
                        }
                        int level = (int) (255 * Math.min(1, stage * pulse));
                        getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(KATANA_SURGE[i])), 0xF00000,
                                OverlayTexture.NO_OVERLAY, level / 255F, level / 255F, level / 255F, 1F);
                    }
                }
            }
        }
    }

    /**
     * 改良の段数の印: 右の肩当ての外側に、小さな光の粒を段数だけ並べる。上の列が1〜3段（菫）、下の列が4〜6段（橙）。
     * 色は改良台の段数の印と同じ。目の光と同じく、充電切れ・妨害・印刷の途中は消える。
     */
    final class UpgradeMarks extends RenderLayer<RuinAndroid, AndroidModel> {
        static final int IMPROVED = 0xB48CFF, COLLAPSAR = 0xFF9A4A;

        UpgradeMarks(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            int tier = android.upgradeTier();
            if (tier <= 0 || android.state() == RuinAndroid.STATE_LOW_POWER || android.jammed() || android.printProgress(partialTick) < 0.95F) {
                return;
            }
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            pose.pushPose();
            getParentModel().toRightPad(pose);
            for (int i = 0; i < Math.min(tier, AndroidUpgrades.MAX_TIER); i++) {
                // 肩当て（x -2〜1、y -1.5〜0.5、z -2〜2）の外の面（-X）。前（-Z）から順に
                float z = -1.45F + (i % 3) * 1.1F;
                float y = i < 3 ? -1.25F : -0.45F;
                FxDraw.box(pose, vc, -2.3F / 16, y / 16, z / 16, -2.0F / 16, (y + 0.6F) / 16, (z + 0.7F) / 16, FxDraw.FULL_BRIGHT,
                        i < 3 ? IMPROVED : COLLAPSAR);
            }
            pose.popPose();
        }
    }

    /** 放電型の天雷の溜めで体に浮き出る電光の筋（刀型と同じく3段。tools/androids.py の katana_surge で作る）。 */
    private static final ResourceLocation[] SPARK_SURGE = {
            Singulo.id("textures/entity/spark_android_surge_0.png"),
            Singulo.id("textures/entity/spark_android_surge_1.png"),
            Singulo.id("textures/entity/spark_android_surge_2.png"),
    };

    /** 射撃型がレールガンを溜めている間だけ重ねる、髪の光。 */
    private static final ResourceLocation GUNNER_CHARGE = Singulo.id("textures/entity/gunner_android_charge.png");
    /**
     * 刀型の紅一閃の間だけ重ねる、体の継ぎ目の光の筋（胸の芯から、胴・腕と腿・手足の先へ、3段に分けて浮き出る）。
     * 段ごとの絵は tools/androids.py の katana_surge。
     */
    private static final ResourceLocation[] KATANA_SURGE = {
            Singulo.id("textures/entity/katana_android_surge_0.png"),
            Singulo.id("textures/entity/katana_android_surge_1.png"),
            Singulo.id("textures/entity/katana_android_surge_2.png"),
    };

    /**
     * ソーラー充電: 空へ掲げた左手の上に、3枚の羽根のソーラーパネルが広がる（両脇の2枚が、たたまれた状態から開く）。
     * 濃い紺のセルに銀の枠と格子。パネルから腕へ、光が流れ落ちる。
     */
    final class Solar extends RenderLayer<RuinAndroid, AndroidModel> {
        Solar(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            int state = android.state();
            if (state != RuinAndroid.STATE_SOLAR && state != RuinAndroid.STATE_SOLAR_FOLD) {
                return;
            }
            AndroidModel m = getParentModel();
            float t = android.stateTime(partialTick);
            float open;
            float rise;
            if (state == RuinAndroid.STATE_SOLAR) {
                open = Mth.clamp((t - 6) / 14, 0, 1);
                rise = Mth.clamp(t / 8, 0, 1);
            } else {
                // たたむ: 羽根を閉じてから、手の中へ縮めて消す
                open = 1 - Mth.clamp(t / 8, 0, 1);
                rise = 1 - Mth.clamp((t - 7) / 6, 0, 1);
                if (rise <= 0) {
                    return;
                }
            }
            open = open * open * (3 - 2 * open);
            pose.pushPose();
            m.toLeftHand(pose);
            // 手の先（体の大きさで縮んでいるので、長さは SCALE で割る）
            pose.translate(0, (0.12F + 0.1F * rise) / SCALE, 0);
            float s = (0.35F + 0.65F * rise) / SCALE;
            pose.scale(s, s, s);
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            leaf(pose, body, light);
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(side * 0.25F, 0, 0);
                // たたまれた羽根（下に180度折り返し）から、水平に開く
                pose.mulPose(Axis.ZP.rotationDegrees(side * 180 * (1 - open)));
                pose.translate(side * 0.25F, 0, 0);
                leaf(pose, body, light);
                pose.popPose();
            }
            // 支柱
            FxDraw.box(pose, body, -0.03F, -0.2F, -0.03F, 0.03F, 0, 0.03F, light, 0xB8BEC8, 255);
            // パネルから腕へ流れ落ちる光
            VertexConsumer fx = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
            float flow = (age * 0.05F) % 1F;
            glowBox(pose, fx, -0.02F, -0.2F - flow * 0.6F, -0.02F, 0.02F, -0.1F - flow * 0.6F, 0.02F, variant.accent, (int) (180 * open));
            glowBox(pose, fx, -0.76F * open, 0.026F, -0.19F, 0.76F * open, 0.032F, 0.19F, variant.accent,
                    (int) (35 + 25 * Mth.sin(age * 0.1F)));
            pose.popPose();
        }

        /** 羽根1枚（中心が原点、幅 0.5・奥行き 0.36、上が空を向く）。 */
        private void leaf(PoseStack pose, VertexConsumer vc, int light) {
            float w = 0.25F;
            float d = 0.18F;
            FxDraw.box(pose, vc, -w, 0, -d, w, 0.025F, d, light, 0x9AA2B0, 255);
            FxDraw.box(pose, vc, -w + 0.02F, 0.024F, -d + 0.02F, w - 0.02F, 0.03F, d - 0.02F, light, 0x1E2C55, 255);
            for (int i = 1; i < 4; i++) {
                float x = -w + 2 * w * i / 4;
                FxDraw.box(pose, vc, x - 0.004F, 0.03F, -d + 0.02F, x + 0.004F, 0.033F, d - 0.02F, light, 0x6C86B8, 255);
            }
            FxDraw.box(pose, vc, -w + 0.02F, 0.03F, -0.004F, w - 0.02F, 0.033F, 0.004F, light, 0x6C86B8, 255);
        }
    }

    /**
     * 採掘: 左手に持つツルハシ。プレイヤーと同じく、柄は前腕に直角（手から前へ）、頭は柄の先で腕と同じ向きに張り出す。
     * 柄は実体（濃い金属色）、頭はアンドロイドの色で光る（先が持ち手の方へ曲がった弧）。
     */
    final class Pickaxe extends RenderLayer<RuinAndroid, AndroidModel> {
        Pickaxe(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            if (android.state() != RuinAndroid.STATE_MINING) {
                return;
            }
            pose.pushPose();
            getParentModel().toLeftHand(pose);
            float k = 1 / SCALE;
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            // 柄: 手の中（少し後ろに出る）から前へ
            FxDraw.box(pose, body, -0.022F * k, -0.022F * k, -0.42F * k, 0.022F * k, 0.022F * k, 0.08F * k, light, 0x4A505C, 255);
            // 頭の付け根
            FxDraw.box(pose, body, -0.032F * k, -0.04F * k, -0.45F * k, 0.032F * k, 0.04F * k, -0.39F * k, light, 0x8C94A2, 255);
            VertexConsumer fx = AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
            float pulse = 0.8F + 0.2F * Mth.sin(age * 0.3F);
            if (android.tool() == RuinAndroid.TOOL_AXE) {
                // 光る斧の刃: 柄の先から片側（上）へ、先ほど幅の広い刃
                for (int j = 0; j < 6; j++) {
                    float yy = 0.02F + j * 0.04F;
                    float half = 0.035F + j * 0.014F;
                    glowBox(pose, fx, -0.02F * k, yy * k, (-0.42F - half) * k, 0.02F * k, (yy + 0.04F) * k, (-0.42F + half) * k, variant.accent,
                            (int) (130 * pulse));
                }
                pose.popPose();
                return;
            }
            // 光る頭: 腕の向き（上下）に張り出し、先が持ち手の方（後ろ）へ曲がる
            for (int i = -4; i <= 4; i++) {
                float y = i * 0.045F;
                float z = -0.42F + i * i * 0.006F;
                float t = 1 - Math.abs(i) / 5F;
                float h = 0.022F + 0.01F * t;
                glowBox(pose, fx, -0.02F * k, (y - 0.026F) * k, (z - h) * k, 0.02F * k, (y + 0.026F) * k, (z + h) * k, variant.accent,
                        (int) (120 * pulse));
            }
            pose.popPose();
        }
    }

    /**
     * タンクアップグレード: 腰の左右に、ガラスの筒を1本ずつ。中の流体の色で、入っている高さまで満たす。上下に金属のふた。
     */
    /**
     * スラスター（無重力の空間で飛ぶとき）。バックパックの左右の側面に主ノズル2つ（下へ、外と少し後ろへ開いて噴く。腰の後ろの
     * バッテリーに炎がかからない。射撃型は背負ったレールガンを避けて、上寄りから後ろへ強めに噴く）、両かかとに小さな補助ノズル。
     * 無重力に入るとノズルが開いて出てきて、外へ出るとたたまれる。炎は芯の白い光と、そのまわりのプラズマの炎の二重の円錐で、
     * 進む速さと向きで長さと明るさが変わり（前や上へ進むほど主ノズルが、上へ上がるほどかかとが強く噴く）、少しずつゆらぐ。
     */
    final class Thrusters extends RenderLayer<RuinAndroid, AndroidModel> {
        private static final int SIDES = 10;

        Thrusters(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            float open = android.thrusterOpen(partialTick);
            if (open <= 0 || android.isInvisible()) {
                return;
            }
            float ease = open * open * (3 - 2 * open);
            Vec3 step = android.flightStep(partialTick);
            double horizontal = step.horizontalDistance(), vy = step.y;
            double frameTime = android.animationAge(partialTick);
            // 噴く強さ（浮いているだけでも少し噴く）。上へ上がるほどかかと、前へ進むほど主ノズルが強い。下りるときは弱める
            float main = (float) Mth.clamp(0.35 + horizontal * 5 + Math.max(vy, 0) * 4 - Math.max(-vy, 0) * 3, 0.15, 1.2) * ease;
            float heel = (float) Mth.clamp(0.3 + Math.max(vy, 0) * 8 + horizontal * 1.5 - Math.max(-vy, 0) * 4, 0.1, 1.2) * ease;
            int plasma = FxDraw.lerpRgb(variant.accent, 0x7FE8FF, 0.45F);
            AndroidModel m = getParentModel();
            for (int side = -1; side <= 1; side += 2) {
                // 主ノズル: バックパックの左右の側面の下寄り。外へ開いて噴く（腰の後ろのバッテリーやスカートに炎がかからない）
                // 射撃型は背中の低い所にレールガンを斜めに背負うので、側面の上寄りから、後ろへ強めに噴いて銃の後ろを通す
                boolean gunner = android instanceof io.github.genichimaruo.singulo.android.GunnerAndroid;
                pose.pushPose();
                m.toBackpack(pose);
                pose.translate(side * 3.3F / 16, (gunner ? -6F : -2.5F) / 16, 1.5F / 16);
                pose.mulPose(Axis.ZP.rotationDegrees(-side * (gunner ? 15 : 32)));
                pose.mulPose(Axis.XP.rotationDegrees(gunner ? 55 : 16));
                nozzle(pose, buffers, light, ease, 0.075F, android, frameTime, side, main, plasma, 0.62F);
                pose.popPose();
                // 補助ノズル: かかとの後ろ
                pose.pushPose();
                m.toShin(pose, side < 0);
                pose.translate(0, 5.6F / 16, 1.3F / 16);
                pose.mulPose(Axis.XP.rotationDegrees(14));
                nozzle(pose, buffers, light, ease, 0.05F, android, frameTime, side + 3, heel, plasma, 0.4F);
                pose.popPose();
            }
        }

        /**
         * ノズル1つ（今の pose の原点が付け根、+Y が噴く向き）。size: ノズルの口の幅。ノズルは開き具合で根元から伸びて出てくる。
         * power: 噴く強さ（炎の長さと明るさ）。reach: 一番強いときの炎の長さ（ブロック）。
         */
        private void nozzle(PoseStack pose, MultiBufferSource buffers, int light, float open, float size,
                            RuinAndroid android, double age, int seed, float power, int plasma, float reach) {
            VertexConsumer metal = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));   // 炎の描き先へ替えたあとなので、毎回取り直す
            float h = size * 0.9F * open;
            float r = size / 2;
            // 根元の台座と、口の広がったベル（暗い金属と明るい縁）
            FxDraw.box(pose, metal, -r * 0.8F, 0, -r * 0.8F, r * 0.8F, h * 0.45F, r * 0.8F, light, 0x3A4048);
            FxDraw.box(pose, metal, -r, h * 0.45F, -r, r, h, r, light, 0x8C949E);
            float ignition = ease((open - 0.45F) / 0.3F);
            if (ignition <= 0) {
                return;
            }
            // 口の奥の光
            VertexConsumer fx = buffers.getBuffer(Exhaust.TYPE);
            glowBox(pose, fx, -r * 0.7F, h - 0.004F, -r * 0.7F, r * 0.7F, h + 0.002F, r * 0.7F, 0xE8FBFF, (int) (200 * Math.min(1, power) * ignition));
            // 炎: ゆらぎ（ノズルごとに位相をずらす）
            double phase = android.getId() * 1.7 + seed * 2.3;
            float flicker = (float) (.86 + .09 * Math.sin(age * 1.9 + phase) + .05 * Math.sin(age * 4.7 + phase * 1.3));
            float length = (0.08F + reach * power) * flicker * ignition;
            pose.pushPose();
            pose.translate(0, h, 0);
            cone(pose, fx, r * 1.05F, length, plasma, (int) (Mth.clamp(150 * power, 40, 190) * ignition));
            cone(pose, fx, r * 0.5F, length * 0.5F, 0xF2FDFF, (int) (Mth.clamp(230 * power, 70, 240) * ignition));
            pose.popPose();
        }

        /** 炎の円錐（原点の輪から +Y へ。3分の1ほどで少しふくらみ、先へ向かって細く薄くなる。光を足す描き方）。 */
        private void cone(PoseStack pose, VertexConsumer vc, float radius, float length, int rgb, int alpha) {
            PoseStack.Pose p = pose.last();
            int red = (rgb >> 16) & 0xFF, green = (rgb >> 8) & 0xFF, blue = rgb & 0xFF;
            float[] ys = {0, length * 0.32F, length};
            float[] rs = {radius, radius * 1.15F, 0};
            int[] as = {alpha, (int) (alpha * 0.7F), 0};
            for (int ring = 0; ring < 2; ring++) {
                for (int i = 0; i < SIDES; i++) {
                    float a0 = Mth.TWO_PI * i / SIDES, a1 = Mth.TWO_PI * (i + 1) / SIDES;
                    float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                    vc.vertex(p.pose(), rs[ring] * c0, ys[ring], rs[ring] * s0).color(red, green, blue, as[ring]).endVertex();
                    vc.vertex(p.pose(), rs[ring] * c1, ys[ring], rs[ring] * s1).color(red, green, blue, as[ring]).endVertex();
                    vc.vertex(p.pose(), rs[ring + 1] * c1, ys[ring + 1], rs[ring + 1] * s1).color(red, green, blue, as[ring + 1]).endVertex();
                    vc.vertex(p.pose(), rs[ring + 1] * c0, ys[ring + 1], rs[ring + 1] * s0).color(red, green, blue, as[ring + 1]).endVertex();
                }
            }
        }
    }

    /**
     * 浮き輪（水の中で充電が切れたとき、ぱっとふくらんで水面まで連れていく。水上で充電している間も付けている）。
     * マイクラらしく、四角い管を八角形につないだ輪（前後左右の4本はアクセントの色、角の4つは白のしま）。管は上下の角を1段ずつ
     * 落として、ふっくらした断面にする。ふくらむときは少し大きくなってから落ち着く。空気を入れる口が前に付いている。
     */
    final class SwimRing extends RenderLayer<RuinAndroid, AndroidModel> {

        SwimRing(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            float k = android.ringOpen(partialTick);
            if (k <= 0 || android.isInvisible()) {
                return;
            }
            // ぱっとふくらむ（少し大きくなりすぎてから戻る）
            float pop = k < 1 ? k * (1.25F - 0.25F * k) + 0.15F * Mth.sin(k * Mth.PI) : 1;
            pose.pushPose();
            getParentModel().toHips(pose);
            pose.translate(0, -1.2F / 16, 0);
            pose.scale(pop, pop, pop);
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            float p = 1 / 16F;
            int accent = variant.accent, white = 0xF8FAFC;
            // 前後左右のまっすぐな管（ピクセル単位: 内側 4.5、外側 7.5、高さ ±1.5）
            for (int side = 0; side < 4; side++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(90 * side));
                tube(pose, vc, light, -3.2F * p, 3.2F * p, 4.5F * p, 7.5F * p, accent);
                pose.popPose();
            }
            // 角の管（斜め45度。白）
            for (int corner = 0; corner < 4; corner++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(45 + 90 * corner));
                tube(pose, vc, light, -2.0F * p, 2.0F * p, 5.0F * p, 8.0F * p, white);   // まっすぐな管の端どうしをつなぐ
                pose.popPose();
            }
            // 空気を入れる口（前の管の上）
            FxDraw.box(pose, vc, -0.5F * p, -2.1F * p, -6.5F * p, 0.5F * p, -1.4F * p, -5.5F * p, light, white, 255);
            pose.popPose();
        }

        /**
         * 管の1本（x0..x1 の長さ、中心から z0..z1 の前の向き（-Z）の位置）。四角い管の上下の外側の角を1段落として、ふっくらさせる。
         */
        private void tube(PoseStack pose, VertexConsumer vc, int light, float x0, float x1, float z0, float z1, int rgb) {
            float p = 1 / 16F, h = 1.5F * p, step = 0.5F * p;
            FxDraw.box(pose, vc, x0, -h + step, -z1, x1, h - step, -z0, light, rgb, 255);                    // 太い真ん中
            FxDraw.box(pose, vc, x0, -h, -z1 + step, x1, h, -z0 - step, light, rgb, 255);                    // 上下の面（角を落とした内側）
        }
    }

    final class Tanks extends RenderLayer<RuinAndroid, AndroidModel> {
        Tanks(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            boolean fluids = android.tankFill(0) >= 0, chems = android.chemFill(0) >= 0;
            if (!fluids && !chems || !android.printed()) {
                return;
            }
            for (int i = 0; i < RuinAndroid.TANKS; i++) {
                boolean left = i == 0;
                pose.pushPose();
                getParentModel().toHipSide(pose, left);
                float s = left ? 1 : -1;
                // 筒の大きさ（ピクセル）: 外側へ出して、太さ 1.8、高さ 3.6。液体と化学物質の両方なら、前に筒、後ろにボンベを細く並べる
                float x0 = s * 0.55F / 16, x1 = s * 2.35F / 16, y0 = 0.6F / 16, y1 = 4.2F / 16;
                float z0 = -0.9F / 16, z1 = fluids && chems ? -0.05F / 16 : 0.9F / 16;
                float lo = Math.min(x0, x1), hi = Math.max(x0, x1);
                if (chems) {
                    cylinder(pose, buffers, light, android, i, lo, hi, y0, y1, fluids ? 0.05F / 16 : -0.9F / 16, 0.9F / 16);
                }
                if (!fluids) {
                    pose.popPose();
                    continue;
                }
                // 蓋は筒よりほんの少し太く、ガラスの上下の面は蓋から少し離す（同じ面が重なると、境目がちらつく）
                VertexConsumer metal = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
                float lip = 0.06F / 16, gap = 0.02F / 16;
                FxDraw.box(pose, metal, lo - lip, y0 - 0.35F / 16, z0 - lip, hi + lip, y0, z1 + lip, light, 0x8C94A2, 255);
                FxDraw.box(pose, metal, lo - lip, y1, z0 - lip, hi + lip, y1 + 0.35F / 16, z1 + lip, light, 0x8C94A2, 255);
                float fill = android.tankFill(i);
                net.minecraft.world.level.material.Fluid fluid = android.tankFluid(i);
                if (fluid != null && fill > 0) {
                    // 中身: 流体そのものの絵（流れるアニメーションも動く）。ガスは上から溜まる
                    VertexConsumer liquid = buffers.getBuffer(RenderType.entityTranslucent(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS));
                    float level = (y1 - y0) * Math.min(1, fill);
                    float bottom = FluidDraw.gaseous(fluid) ? y1 - level : y0, top = FluidDraw.gaseous(fluid) ? y1 : y0 + level;
                    FluidDraw.box(pose, liquid, fluid, lo + 0.15F / 16, bottom, z0 + 0.15F / 16, hi - 0.15F / 16, top, z1 - 0.15F / 16, light,
                            FluidDraw.gaseous(fluid) ? 170 : 235);
                }
                VertexConsumer glass = buffers.getBuffer(RenderType.entityTranslucent(FxDraw.WHITE));
                FxDraw.box(pose, glass, lo, y0 + gap, z0, hi, y1 - gap, z1, light, 0xDDEEF8, 70);
                pose.popPose();
            }
        }

        /**
         * ガスボンベ（化学物質のタンク）: 鋼の胴と丸い肩、上にバルブと金のつまみ、肩の下に中身の色の帯、前に中身の見える細い窓
         * （化学物質そのものの絵で、入っている高さまで）。
         */
        private void cylinder(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, int i, float lo, float hi, float y0, float y1,
                              float z0, float z1) {
            float p = 1 / 16F;
            VertexConsumer metal = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            int steel = 0xB4BCC8, dark = 0x6E7684;
            FxDraw.box(pose, metal, lo, y0 - 0.3F * p, z0, hi, y1 - 0.4F * p, z1, light, steel, 255);                            // 胴
            float inset = 0.25F * p;
            FxDraw.box(pose, metal, lo + inset, y1 - 0.39F * p, z0 + inset, hi - inset, y1 + 0.2F * p, z1 - inset, light, dark, 255);  // 肩（胴の上の面と重ねない）
            float mx = (lo + hi) / 2, mz = (z0 + z1) / 2, v = 0.3F * p;
            FxDraw.box(pose, metal, mx - v, y1 + 0.2F * p, mz - v, mx + v, y1 + 0.8F * p, mz + v, light, 0x5A606C, 255);          // バルブ
            FxDraw.box(pose, metal, mx - 0.5F * p, y1 + 0.8F * p, mz - 0.15F * p, mx + 0.5F * p, y1 + 1.0F * p, mz + 0.15F * p, light, 0xE2BA5C, 255);
            String id = android.chemId(i);
            float fill = android.chemFill(i);
            int band = id.isEmpty() ? 0x9AA2AE : io.github.genichimaruo.singulo.android.work.Chemicals.tint(id);
            FxDraw.box(pose, metal, lo - 0.02F * p, y1 - 1.2F * p, z0 - 0.02F * p, hi + 0.02F * p, y1 - 0.8F * p, z1 + 0.02F * p, light, band, 255);  // 帯
            // 前の窓（暗いガラスの奥に、入っている高さまで中身）
            float wx0 = lo + 0.45F * (hi - lo), wx1 = hi - 0.2F * (hi - lo), wy0 = y0 + 0.2F * p, wy1 = y1 - 1.5F * p, wz = z0 - 0.01F * p;
            FxDraw.box(pose, metal, wx0, wy0, wz - 0.02F * p, wx1, wy1, wz, light, 0x2A3040, 255);
            if (!id.isEmpty() && fill > 0) {
                VertexConsumer chem = buffers.getBuffer(RenderType.entityTranslucent(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS));
                FluidDraw.chemicalBox(pose, chem, id, wx0, wy0, wz - 0.045F * p, wx1, wy0 + (wy1 - wy0) * Math.min(1, fill), wz - 0.025F * p, light, 235);
            }
        }
    }

    /**
     * 瞬き: 数秒ごと（アンドロイドごとに間合いを変える）に、目の上にまぶた（肌の色と、下の縁のまつげの線）を重ねる。
     * 1 tick かけて閉じ、2 tick 保ってから開く。目は顔（頭の前の面、z -3.5）の 5〜6 段目、左右 1〜2 列・5〜6 列。
     */
    final class Blink extends RenderLayer<RuinAndroid, AndroidModel> {
        private static final int SKIN = 0xFFECE4, CREASE = 0xE6CFC8, LASH = 0x4A3A44;

        Blink(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            if (!android.printed()) {
                return;
            }
            float closed = android.eyelidClosure(partialTick);
            if (closed <= 0) {
                return;
            }
            float p = 1 / 16F;
            float bottom = -3 + 2 * closed;
            float lashTop = bottom - .25F * closed;
            int lidColor = FxDraw.lerpRgb(CREASE, SKIN, closed);
            pose.pushPose();
            getParentModel().toHead(pose);
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            float z0 = -3.52F * p, z1 = -3.5F * p;
            for (float x0 : new float[] {-3, 1}) {
                float x1 = x0 + 2;
                FxDraw.box(pose, vc, x0 * p, -3 * p, z0, x1 * p, lashTop * p, z1, light, lidColor, 255);
                FxDraw.box(pose, vc, x0 * p, lashTop * p, z0 - 0.002F, x1 * p, bottom * p, z1, light, LASH, 255);
            }
            pose.popPose();
        }
    }

    /**
     * 装飾: 頭（リボン・髪飾り・ベレー帽・ヘッドドレス・猫耳・魔女の帽子・麦わら帽子・付け毛・ヘッドホン・うさ耳）、顔（メガネ・モノクル・バイザー・ハートのメガネ）、
     * 首/背中（マント・マフラー・妖精の羽・機械の翼・鈴のチョーカー）、腰（腰リボン・エプロン・猫やうさぎのしっぽ・工具ポーチ）、
     * 手（本・花束・ティーカップ・傘・ランタン・ほうき・ぬいぐるみ）。
     * 染めた色で描く。手に持つ物は、待機している間だけ。大きさは体のピクセル（1/16）で決める。
     */
    final class Accessories extends RenderLayer<RuinAndroid, AndroidModel> {
        private static final float P = 1 / 16F;
        /** 装飾の立体に貼る模様（面の縁の擦れ・むら・小傷の汚し）と、髪・麦わら・穂の筋の模様（tools/androids.py）。 */
        static final ResourceLocation GRAIN = io.github.genichimaruo.singulo.Singulo.id("textures/entity/android_decor_grain.png");
        static final ResourceLocation STRANDS = io.github.genichimaruo.singulo.Singulo.id("textures/entity/android_decor_strands.png");

        private static VertexConsumer grain(MultiBufferSource buffers) {
            return buffers.getBuffer(RenderType.entityCutoutNoCull(GRAIN));
        }

        private static VertexConsumer strands(MultiBufferSource buffers) {
            return buffers.getBuffer(RenderType.entityCutoutNoCull(STRANDS));
        }

        Accessories(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            if (!android.printed()) {
                return;
            }
            AndroidModel m = getParentModel();
            int hair = hairColor(android.kind());
            for (int part = 0; part < io.github.genichimaruo.singulo.android.AndroidAccessoryItem.PARTS; part++) {
                net.minecraft.world.item.ItemStack stack = android.decor(part);
                if (!(stack.getItem() instanceof io.github.genichimaruo.singulo.android.AndroidAccessoryItem acc)) {
                    continue;
                }
                if (part == io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HAND && !android.showsHeldDecor()) {
                    continue;
                }
                int c = acc.color(stack);
                pose.pushPose();
                switch (part) {
                    case io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD,
                         io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE -> m.toHead(pose);
                    case io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK -> m.toTorso(pose);
                    case io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST -> m.toHips(pose);
                    default -> {
                        if (acc.style().equals("teddy_bear")) {
                            // 手先ではなく、胸の左に抱き寄せる（腕の形は AndroidModel）。手の座標（上は -z、前は +y）に合わせ、
                            // 腕の方へ少し傾けて、息をするようにゆっくり揺らす
                            m.toTorso(pose);
                            pose.translate(2.7F * P, -1.2F * P, -2.45F * P);
                            pose.mulPose(Axis.ZP.rotationDegrees(7 + 1.5F * Mth.sin(age * 0.08F)));
                            pose.mulPose(Axis.XP.rotationDegrees(-90));
                        } else {
                            m.toLeftHand(pose);
                        }
                    }
                }
                if (acc.style().equals("bouquet")) {
                    pose.mulPose(Axis.XP.rotationDegrees(25));      // 花を前へ傾けて、前に立った人に見せる
                }
                if (acc.style().equals("umbrella")) {
                    pose.mulPose(Axis.XP.rotationDegrees(UMBRELLA_TILT));   // 傘を後ろへ傾け、肩にあずけるように持つ
                }
                if (acc.style().equals("broom")) {
                    pose.mulPose(Axis.XP.rotationDegrees(BROOM_TILT));      // ほうきは少し前へ傾けて立てて持つ
                }
                // 描き込み先は装飾ごとに取り直す（筋の模様や透ける物で別の描き方を求めると、前の描き込み先は閉じられる）
                draw(acc.style(), pose, grain(buffers), buffers, light, c, Math.min(1, limbSwingAmount), age, hair);
                if (acc.style().equals("fairy_wings")) {
                    fairyWings(pose, buffers, c, age);
                }
                if (acc.style().equals("monocle")) {
                    FxDraw.box(pose, buffers.getBuffer(RenderType.entityTranslucent(FxDraw.WHITE)), -3 * P, -3 * P, -3.86F * P,
                            -1 * P, -1 * P, -3.8F * P, light, 0xD2ECFF, 70);
                }
                if (acc.style().equals("visor")) {
                    // 光る板は透かして、奥の目が見えるようにする。端は枠の中へ差し込む（枠と同じ平面に面があるとちらつく）。
                    // 板の上を、透ける細い横線がゆっくり上下する（不透明な縦線だと、髪の房が突き抜けたように見える）
                    VertexConsumer pane = buffers.getBuffer(RenderType.entityTranslucent(FxDraw.WHITE));
                    int full = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
                    FxDraw.box(pose, pane, -4.2F * P, -3.7F * P, -4.3F * P, 4.2F * P, -0.7F * P, -4.12F * P, full, c, 120);
                    float scan = -2.2F + 1.0F * Mth.sin(age * 0.06F);
                    FxDraw.box(pose, pane, -4.2F * P, (scan - 0.1F) * P, -4.36F * P, 4.2F * P, (scan + 0.1F) * P, -4.33F * P, full,
                            mix(c, 0xFFFFFF, 0.6F), 90);
                }
                if (acc.style().equals("heart_glasses")) {
                    heartLenses(pose, buffers.getBuffer(RenderType.entityTranslucent(FxDraw.WHITE)), light, c);
                }
                if (acc.style().equals("bouquet")) {
                    // 透ける包装は、形を描き終えてから別の描き方で
                    bouquetWrap(pose, buffers.getBuffer(RenderType.entityTranslucent(FxDraw.WHITE)), light);
                }
                if (acc.style().equals("glasses")) {
                    glassesLenses(pose, buffers.getBuffer(RenderType.entityTranslucent(FxDraw.WHITE)), light);
                }
                pose.popPose();
            }
        }

        /** 機械の装飾の金具の色（ヘッドホン・バイザー・機械の翼・工具）と、いつも光って見える灯りの色。 */
        private static final int METAL = 0x3A4150, STEEL = 0xB8C0CC, LAMP = 0x7FE8FF;

        /** いつも明るい箱（ピクセル単位。機械の装飾の灯り）。 */
        private void lamp(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
            b(pose, vc, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, x0, y0, z0, x1, y1, z1, rgb);
        }

        /** アンドロイドが傘を持つ傾き（度。手の向きに対して後ろへ）。 */
        static final float UMBRELLA_TILT = -30;
        /** ほうきを持つ傾き（度。少し前へ）。 */
        static final float BROOM_TILT = 8;

        /** 猫の耳の左右の辺（耳の中の座標。高さ y での x）。根元 (-1.8, 0)・(1.8, 0) から先 (-0.18, -2.65)・(0.75, -2.65) へ。 */
        private static float earLeft(float y) {
            return -1.8F + 1.62F * (-y / 2.65F);
        }

        private static float earRight(float y) {
            return 1.8F - 1.05F * (-y / 2.65F);
        }

        /** 三角柱（ピクセル単位。前は z0、後ろは z1、後ろの面は backScale 倍）。猫の耳など斜めの辺の形に。 */
        private void ear(PoseStack pose, VertexConsumer vc, int light, float ax, float ay, float bx, float by, float cx, float cy,
                         float z0, float z1, float backScale, int rgb) {
            FxDraw.prism(pose, vc, ax * P, ay * P, bx * P, by * P, cx * P, cy * P, z0 * P, z1 * P, backScale, light, rgb);
        }

        /**
         * ダイヤの明るい面（ピクセル単位の箱。x0〜x1・y0〜y1、前は z、奥行きは胸や体の面まで）。ときどき（seed でずらす）
         * 白くきらりと光る（暗い所でも見える）。まわりの暗い面は呼ぶ側で並べる。
         */
        private void gem(PoseStack pose, VertexConsumer vc, int light, float x0, float y0, float x1, float y1, float z, float age, int seed) {
            boolean sparkle = (age + seed * 17) % 50 < 3;
            FxDraw.texBox(pose, vc, x0 * P, y0 * P, z * P, x1 * P, y1 * P, (z + 0.6F) * P,
                    sparkle ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light, sparkle ? 0xFFFFFF : 0xBFF6F2, 255);
        }

        /**
         * ダイヤのきらり（ときどき、ダイヤのそばに白い十字の星が出る。seed で gem と時刻をそろえる）。(x, y) は星の真ん中、
         * z は前の面。暗い所でも光って見える。
         */
        private void star(PoseStack pose, VertexConsumer vc, float x, float y, float z, float age, int seed) {
            if ((age + seed * 17) % 50 >= 3) {
                return;
            }
            int full = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
            FxDraw.texBox(pose, vc, (x - 0.5F) * P, (y - 0.15F) * P, z * P, (x + 0.5F) * P, (y + 0.15F) * P, (z + 0.1F) * P, full, 0xFFFFFF, 255);
            FxDraw.texBox(pose, vc, (x - 0.15F) * P, (y - 0.5F) * P, z * P, (x + 0.15F) * P, (y + 0.5F) * P, (z + 0.1F) * P, full, 0xFFFFFF, 255);
        }

        /** ツインテールの片方の変形（頭の左右の高い所から、外へ少し開いて垂らす）。pushPose するので、使い終えたら popPose。 */
        private void twinTail(PoseStack pose, int side, float walk, float age) {
            pose.pushPose();
            pose.translate(side * 4.9F * P, -6.6F * P, 1.2F * P);
            // +x の房は - に回すと外（+x）へ開く
            pose.mulPose(Axis.ZP.rotationDegrees(-side * (10 + 2 * Mth.sin(age * 0.1F + side))));
            pose.mulPose(Axis.XP.rotationDegrees(8 + 12 * walk));
        }

        /** 型ごとの髪の色（tools/androids.py の型ごとの色の hair の明るい色）。付け毛をアンドロイド自身の髪に合わせる。 */
        static int hairColor(io.github.genichimaruo.singulo.android.AndroidKind kind) {
            return io.github.genichimaruo.singulo.generated.GeneratedAndroidColors.BY_KIND.get(kind.id).hair();
        }

        /**
         * 妖精の羽（ホログラム）: 背中から少し離れて浮かび、ゆっくり上下しながら羽ばたく、光でできた4枚の羽。
         * 羽の面は奥へ3枚重ねた半透明の層（奥ほど薄い）で厚みを見せ、縁と筋は光る線（加算）。羽のまわりに光の粒が流れる。
         * 羽の形は斜めの辺の三角で作る。羽は染めた色、縁と筋は白っぽく明るい。暗い所でも光って見える。
         * 深度を書かない加算の光で、ワールドを描き終えたあとで足す（奥の雲や水がそのまま透けて見える）。
         */
        private void fairyWings(PoseStack pose, MultiBufferSource buffers, int c, float age) {
            int full = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
            float flap = 18 + 10 * Mth.sin(age * 0.18F);
            float bob = 0.35F * Mth.sin(age * 0.09F);
            float flicker = 0.88F + 0.12F * Mth.sin(age * 0.7F);
            // 羽は深度を書かない光として、ワールド（雲や水も）を描き、重力レンズも掛け終えたあとで足す。
            // 深度を書く半透明で描くと、あとから描かれる雲が羽の奥で隠れて、空が抜けて見えた。レンズより先に足すと、
            // 近くのブラックホールの歪みと影の下に入った。手前の固体には隠れる
            VertexConsumer fill = GlowDepth.afterLensing(buffers).getBuffer(JetForgeRenderTypes.GLOW);
            for (int side = -1; side <= 1; side += 2) {
                wingPose(pose, side, flap, bob);
                for (int k = 0; k < 3; k++) {
                    float z = k * 0.45F;
                    int alpha = (int) ((k == 0 ? 95 : k == 1 ? 55 : 30) * flicker);
                    int rgb = mix(c, 0xFFFFFF, 0.12F * k);
                    for (float[] t : WING_TRIS) {
                        FxDraw.prism(pose, fill, t[0] * P, t[1] * P, t[2] * P, t[3] * P, t[4] * P, t[5] * P, z * P, (z + 0.06F) * P, 1,
                                full, rgb, alpha);
                    }
                }
                pose.popPose();
            }
            VertexConsumer glow = GlowDepth.afterLensing(buffers).getBuffer(JetForgeRenderTypes.GLOW);
            int rim = mix(c, 0xFFFFFF, 0.55F);
            for (int side = -1; side <= 1; side += 2) {
                wingPose(pose, side, flap, bob);
                for (float[] e : WING_RIM) {
                    glowLine(pose, glow, e[0], e[1], e[2], e[3], 0, 0.22F, rim, (int) (230 * flicker));
                    glowLine(pose, glow, e[0], e[1], e[2], e[3], 0.9F, 0.16F, rim, (int) (110 * flicker));
                }
                for (float[] e : WING_VEINS) {
                    glowLine(pose, glow, e[0], e[1], e[2], e[3], 0.03F, 0.12F, rim, (int) (170 * flicker));
                }
                // 羽のまわりを流れる光の粒
                for (int i = 0; i < 4; i++) {
                    float t = (age * 0.015F + i / 4F + (side > 0 ? 0.13F : 0)) % 1;
                    float x = 1.0F + 5.0F * t, y = -4.5F + 8.0F * t + Mth.sin(age * 0.2F + i) * 0.6F;
                    int a = (int) (200 * Mth.sin(t * Mth.PI));
                    FxDraw.box(pose, glow, (x - 0.18F) * P, (y - 0.18F) * P, -0.4F * P, (x + 0.18F) * P, (y + 0.18F) * P, -0.04F * P,
                            full, rim, a);
                }
                pose.popPose();
            }
        }

        /** 羽の面の三角（羽の中の座標。x は外へ、y は下へ）: 上の羽2枚と下の羽2枚。 */
        private static final float[][] WING_TRIS = {
                {0, -0.5F, 5.5F, -6.0F, 6.6F, -3.0F}, {0, -0.5F, 6.6F, -3.0F, 4.2F, -0.1F},
                {0, 0.3F, 4.6F, 1.6F, 3.1F, 4.6F}, {0, 0.3F, 3.1F, 4.6F, 0.7F, 3.4F}};
        /** 羽の縁（光る線の両端）。 */
        private static final float[][] WING_RIM = {
                {0, -0.5F, 5.5F, -6.0F}, {5.5F, -6.0F, 6.6F, -3.0F}, {6.6F, -3.0F, 4.2F, -0.1F}, {4.2F, -0.1F, 0, -0.5F},
                {0, 0.3F, 4.6F, 1.6F}, {4.6F, 1.6F, 3.1F, 4.6F}, {3.1F, 4.6F, 0.7F, 3.4F}, {0.7F, 3.4F, 0, 0.3F}};
        /** 羽の筋（根元から先へ）。 */
        private static final float[][] WING_VEINS = {{0.3F, -0.5F, 5.0F, -4.9F}, {0.3F, -0.4F, 5.8F, -2.6F}, {0.3F, 0.5F, 3.3F, 3.7F}};

        /** 羽の変形（左右の羽を、背中から浮かせて羽ばたかせる）。pushPose するので、使い終えたら popPose。 */
        private void wingPose(PoseStack pose, int side, float flap, float bob) {
            pose.pushPose();
            // 背負った物（バックパックは背中から z 4.6 まで、射撃型のレールガンは背中の低い所に z 6 近くまで）に重ならないよう、
            // 背中から離して上寄りに浮かべる
            pose.translate(side * 0.6F * P, (-6.8F + bob) * P, 5.6F * P);
            // 右（+x）の羽は −、左は + に回すと、羽の先が後ろ（+z）へ開く
            pose.mulPose(Axis.YP.rotationDegrees(-side * flap));
            pose.scale(side, 1, 1);
        }

        /** 光る線（羽の中の座標の (x0, y0) から (x1, y1)。z は奥行き、w は太さ。いつも明るい）。 */
        private void glowLine(PoseStack pose, VertexConsumer vc, float x0, float y0, float x1, float y1, float z, float w, int rgb, int alpha) {
            float dx = x1 - x0, dy = y1 - y0;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            pose.pushPose();
            pose.translate(x0 * P, y0 * P, z * P);
            pose.mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
            FxDraw.box(pose, vc, 0, -w / 2 * P, -0.04F * P, len * P, w / 2 * P, 0.04F * P,
                    net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, rgb, alpha);
            pose.popPose();
        }

        /** 花束の透明な包装（下ほど細い3段と、開いた口の縁。うっすら水色に透ける）。 */
        private void bouquetWrap(PoseStack pose, VertexConsumer vc, int light) {
            int film = 0xE6F4FF, edge = 0xF4FAFF;
            float[][] boxes = {
                    {-0.55F, -0.05F, -0.9F, 0.55F, 1.05F, 0.6F}, {-0.95F, -0.45F, -1.7F, 0.95F, 1.45F, -0.8F},
                    {-1.35F, -0.85F, -2.6F, 1.35F, 1.85F, -1.6F}};
            for (float[] q : boxes) {
                FxDraw.box(pose, vc, q[0] * P, q[1] * P, q[2] * P, q[3] * P, q[4] * P, q[5] * P, light, film, 80);
            }
            float[][] rim = {
                    {-1.55F, 1.8F, -2.95F, 1.55F, 2.02F, -2.5F}, {-1.55F, -1.02F, -2.95F, 1.55F, -0.8F, -2.5F},
                    {-1.57F, -0.85F, -2.9F, -1.3F, 1.85F, -2.5F}, {1.3F, -0.85F, -2.9F, 1.57F, 1.85F, -2.5F}};
            for (float[] q : rim) {
                FxDraw.box(pose, vc, q[0] * P, q[1] * P, q[2] * P, q[3] * P, q[4] * P, q[5] * P, light, edge, 130);
            }
        }

        /** メガネのレンズ（縁の内側に、うっすら水色に透ける板）。縁は draw の "glasses"。 */
        private void glassesLenses(PoseStack pose, VertexConsumer vc, int light) {
            for (float x0 : new float[] {-3.25F, 0.85F}) {
                FxDraw.box(pose, vc, x0 * P, -3.15F * P, -3.8F * P, (x0 + 2.4F) * P, -1.05F * P, -3.74F * P, light, 0xD2ECFF, 70);
            }
        }

        /** ハートのマス目の1つの大きさ（ピクセル）と、左右の目に合わせた左上の x、上の y。1つのハートは横7マス・縦6マス。 */
        private static final float HEART = 0.52F, HEART_Y = -3.35F;
        private static final float[] HEART_X = {-3.87F, 0.23F};
        /** ハートの縁（行ごとの、始まりと終わりのマスの組）と、その内側のレンズ。 */
        private static final int[][] HEART_RIM = {{1, 3, 4, 6}, {0, 1, 3, 4, 6, 7}, {0, 1, 6, 7}, {1, 2, 5, 6}, {2, 3, 4, 5}, {3, 4}};
        private static final int[][] HEART_LENS = {{}, {1, 3, 4, 6}, {1, 6}, {2, 5}, {3, 4}, {}};

        /** ハートのメガネのレンズ（染めた色に透ける板）。横の端は縁の中へ差し込む。縁は draw の "heart_glasses"。 */
        private void heartLenses(PoseStack pose, VertexConsumer vc, int light, int c) {
            for (float x : HEART_X) {
                for (int row = 0; row < HEART_LENS.length; row++) {
                    int[] run = HEART_LENS[row];
                    for (int i = 0; i < run.length; i += 2) {
                        FxDraw.box(pose, vc, (x + run[i] * HEART - 0.1F) * P, (HEART_Y + row * HEART) * P, -4.06F * P,
                                (x + run[i + 1] * HEART + 0.1F) * P, (HEART_Y + (row + 1) * HEART) * P, -4.02F * P, light,
                                mix(c, 0xFFFFFF, 0.15F), 95);
                    }
                }
            }
        }

        /** うさ耳の1枚の板（根元が y 0、上は -y。前の面に桃色）。z はずらして、折れ目で面が重ならないようにする。 */
        private void bunnyEar(PoseStack pose, VertexConsumer vc, int light, float length, float half, float z, boolean tip, int c) {
            b(pose, vc, light, -half, -length, -0.4F + z, half, 0.4F, 0.45F + z, c);
            b(pose, vc, light, -half + 0.5F, -length + (tip ? 0 : -0.3F), -0.52F + z, half - 0.5F, 0.2F, -0.38F + z, 0xF6B4C4);
            if (tip) {
                b(pose, vc, light, -half + 0.4F, -length - 0.7F, -0.36F + z, half - 0.4F, -length, 0.41F + z, c);
            }
        }

        /** 輪（外の四角 x0..x1・y0..y1 から、内の四角 i… を抜いた4枚の板。高さ z0..z1）。 */
        private void ring(PoseStack pose, VertexConsumer vc, int light, float x0, float y0, float x1, float y1,
                          float ix0, float iy0, float ix1, float iy1, float z0, float z1, int rgb) {
            b(pose, vc, light, x0, y0, z0, x1, iy0, z1, rgb);
            b(pose, vc, light, x0, iy1, z0, x1, y1, z1, rgb);
            b(pose, vc, light, x0, iy0, z0, ix0, iy1, z1, rgb);
            b(pose, vc, light, ix1, iy0, z0, x1, iy1, z1, rgb);
        }

        /** 箱（ピクセル単位）。 */
        /** 前後（z）に長い箱（手に持つ物の穂など。筋の模様が長さの向きに走る）。 */
        private void bz(PoseStack pose, VertexConsumer vc, int light, float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
            FxDraw.texBox(pose, vc, x0 * P, y0 * P, z0 * P, x1 * P, y1 * P, z1 * P, light, rgb, 255, true);
        }

        private void b(PoseStack pose, VertexConsumer vc, int light, float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
            // 模様は長さに合わせた細かさで（体の1ピクセルに絵の1ドット）
            FxDraw.texBox(pose, vc, x0 * P, y0 * P, z0 * P, x1 * P, y1 * P, z1 * P, light, rgb, 255);
        }

        private void draw(String style, PoseStack pose, VertexConsumer vc, MultiBufferSource buffers, int light, int c, float walk, float age,
                          int hair) {
            int dark = mix(c, 0x000000, 0.25F);
            switch (style) {
                // ---- 頭（頭の箱: x -4〜4、y -8〜0、z -3.5〜3.5。前は -z）
                case "ribbon" -> {
                    // 後頭部の上に、左右の輪と結び目、短い垂れ
                    b(pose, vc, light, -0.7F, -7.9F, 4.1F, 0.7F, -6.7F, 4.9F, dark);
                    b(pose, vc, light, -3.0F, -8.8F, 4.2F, -0.7F, -6.2F, 4.8F, c);
                    b(pose, vc, light, 0.7F, -8.8F, 4.2F, 3.0F, -6.2F, 4.8F, c);
                    // 垂れ: 後ろ髪の外側に沿わせる（髪の角度・揺れに合わせる）
                    pose.popPose();
                    pose.pushPose();
                    getParentModel().toBackHair(pose);
                    b(pose, vc, light, -1.4F, -0.2F, 0.75F, -0.5F, 3.6F, 1.1F, c);
                    b(pose, vc, light, 0.5F, -0.2F, 0.75F, 1.4F, 3.2F, 1.1F, c);
                }
                case "hair_flower" -> {
                    // 右の側頭部に、花びら4枚と黄色い芯
                    float x = -4.25F;
                    b(pose, vc, light, x - 0.5F, -7.4F, -1.9F, x, -6.4F, -0.9F, 0xF7E07A);
                    b(pose, vc, light, x - 0.4F, -8.6F, -1.9F, x + 0.1F, -7.4F, -0.9F, c);
                    b(pose, vc, light, x - 0.4F, -6.4F, -1.9F, x + 0.1F, -5.2F, -0.9F, c);
                    b(pose, vc, light, x - 0.4F, -7.4F, -3.1F, x + 0.1F, -6.4F, -1.9F, c);
                    b(pose, vc, light, x - 0.4F, -7.4F, -0.9F, x + 0.1F, -6.4F, 0.3F, c);
                }
                case "beret" -> {
                    // 頭の上に少し傾けた円盤と、てっぺんの小さな柄。頭より少し小さく、少し右（-X）へ寄せて載せる。
                    // 傾けて低くなる側でも髪の殻（頭のてっぺん -8.45）がつばを突き抜けないよう少し上げ、つばを下へ厚くする
                    // （高い側は、つばの下の端が髪のてっぺんに届くので、すき間もできない）。
                    // 髪の殻の面（x ±4.45・z ±3.95）とつばの面は重ねない（重なるとちらつく）
                    pose.pushPose();
                    pose.translate(-0.3F * P, -8.4F * P, 0);
                    pose.mulPose(Axis.ZP.rotationDegrees(-10));
                    b(pose, vc, light, -4.5F, -1.1F, -4.0F, 4.5F, 0.75F, 4.0F, c);
                    b(pose, vc, light, -3.8F, -1.6F, -3.3F, 3.8F, -1.0F, 3.3F, c);
                    b(pose, vc, light, -0.3F, -2.3F, -0.3F, 0.3F, -1.5F, 0.3F, dark);
                    pose.popPose();
                }
                case "headdress" -> {
                    // 頭の上の前寄りに帯、前の縁にひだ（交互に）、両わきに小さなリボン
                    b(pose, vc, light, -4.3F, -8.7F, -2.2F, 4.3F, -8.0F, -0.8F, c);
                    for (int i = 0; i < 8; i++) {
                        float x0 = -4.3F + i * 1.075F;
                        b(pose, vc, light, x0, -9.3F - (i % 2) * 0.4F, -2.3F, x0 + 1.0F, -8.7F, -1.7F, c);
                    }
                    b(pose, vc, light, -4.6F, -8.4F, -1.8F, -4.2F, -6.8F, -1.0F, dark);
                    b(pose, vc, light, 4.2F, -8.4F, -1.8F, 4.6F, -6.8F, -1.0F, dark);
                }
                case "glasses" -> {
                    // 目（x -3〜-1・1〜3、y -3〜-1）を囲む四角い縁2つ、ブリッジ、髪の中へ消えるつる。顔の前の面（z -3.5）より少し前
                    float z0 = -3.9F, z1 = -3.62F;
                    ring(pose, vc, light, -3.75F, -3.6F, -0.35F, -0.6F, -3.25F, -3.15F, -0.85F, -1.05F, z0, z1, c);
                    ring(pose, vc, light, 0.35F, -3.6F, 3.75F, -0.6F, 0.85F, -3.15F, 3.25F, -1.05F, z0, z1, c);
                    b(pose, vc, light, -0.35F, -2.75F, z0 + 0.05F, 0.35F, -2.35F, z1 - 0.05F, c);
                    b(pose, vc, light, -4.1F, -2.75F, z0, -3.75F, -2.35F, 0.5F, dark);
                    b(pose, vc, light, 3.75F, -2.75F, z0, 4.1F, -2.35F, 0.5F, dark);
                }
                // ---- 背中（胴の箱: x -3〜3、y -8〜0、z -1.5〜1.5。後ろは +z）
                case "cape" -> {
                    // 肩から背中へ垂れるマント。歩くと後ろへなびく
                    b(pose, vc, light, -3.4F, -8.3F, -1.8F, 3.4F, -7.5F, 1.9F, dark);           // 襟
                    pose.pushPose();
                    pose.translate(0, -7.8F * P, 1.7F * P);
                    pose.mulPose(Axis.XP.rotationDegrees(6 + 22 * walk + 3 * Mth.sin(age * 0.08F)));
                    b(pose, vc, light, -3.8F, 0, 0, 3.8F, 15.5F, 0.4F, c);
                    pose.popPose();
                }
                case "mech_wings" -> {
                    // 背負った物（バックパックは z 4.6 まで）に重ならないよう、背中から離れて浮く機械の翼（妖精の羽と同じ所）。
                    // 真ん中の浮遊装置から左右に腕が伸び、3枚ずつの板の羽が開く。立っている間は半ば閉じ、歩くと大きく開く。
                    // 羽の下の縁は光る。羽は1枚ずつ奥へずらし、面が重ならないようにする
                    float bob = 0.3F * Mth.sin(age * 0.07F), open = 0.45F + 0.55F * walk + 0.05F * Mth.sin(age * 0.07F);
                    pose.pushPose();
                    pose.translate(0, (-6.0F + bob) * P, 5.4F * P);
                    b(pose, vc, light, -1.3F, -1.6F, 0, 1.3F, 1.6F, 1.2F, METAL);
                    b(pose, vc, light, -0.9F, -2.1F, 0.2F, 0.9F, -1.6F, 1.0F, c);
                    b(pose, vc, light, -0.9F, 1.6F, 0.2F, 0.9F, 2.1F, 1.0F, c);
                    lamp(pose, vc, -0.6F, -0.6F, 1.2F, 0.6F, 0.6F, 1.35F, LAMP);
                    float[] shut = {28, 52, 74}, wide = {-46, -16, 14}, length = {10, 8.5F, 6.5F};
                    for (int side = -1; side <= 1; side += 2) {
                        pose.pushPose();
                        pose.scale(side, 1, 1);
                        pose.translate(1.2F * P, -0.6F * P, 0.2F * P);
                        pose.mulPose(Axis.YP.rotationDegrees(-24 + 10 * open));                              // 先を後ろへ
                        b(pose, vc, light, 0, -0.6F, 0, 2.6F, 0.6F, 0.8F, METAL);                            // 腕
                        pose.translate(2.4F * P, 0, 0);
                        b(pose, vc, light, -0.9F, -0.9F, -0.15F, 0.9F, 0.9F, 2.6F, c);                       // 羽の付け根
                        lamp(pose, vc, -0.4F, -0.4F, 2.6F, 0.4F, 0.4F, 2.7F, LAMP);
                        for (int i = 0; i < 3; i++) {
                            pose.pushPose();
                            pose.translate(0, 0, (0.1F + 0.8F * i) * P);
                            pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(open, shut[i], wide[i])));
                            float end = length[i] - 2;
                            b(pose, vc, light, 0.6F, -1, 0, end, 1, 0.55F, i == 1 ? mix(c, 0x000000, 0.1F) : c);
                            ear(pose, vc, light, end, -1, end, 1, length[i], -1, 0, 0.55F, 1, c);            // 斜めの先
                            b(pose, vc, light, 1.4F, -0.4F, -0.08F, end - 1, 0.2F, 0.63F, dark);             // 板の溝
                            lamp(pose, vc, 1, 1, 0.12F, end, 1.3F, 0.43F, LAMP);
                            pose.popPose();
                        }
                        pose.popPose();
                    }
                    pose.popPose();
                }
                case "scarf" -> {
                    // 首に巻いて、前の左に垂れ（箱どうしを重ねない: 同じ面が重なるとちらつく）
                    b(pose, vc, light, -3.4F, -8.2F, -1.9F, 3.4F, -6.8F, -1.5F, c);
                    b(pose, vc, light, -3.4F, -8.2F, 1.5F, 3.4F, -6.8F, 1.9F, c);
                    b(pose, vc, light, -3.4F, -8.2F, -1.5F, -3.0F, -6.8F, 1.5F, c);
                    b(pose, vc, light, 3.0F, -8.2F, -1.5F, 3.4F, -6.8F, 1.5F, c);
                    pose.pushPose();
                    pose.translate(1.6F * P, -6.8F * P, -1.9F * P);
                    pose.mulPose(Axis.XP.rotationDegrees(-8 - 15 * walk));
                    b(pose, vc, light, 0.05F, 0, -0.35F, 1.55F, 4.4F, -0.05F, c);
                    b(pose, vc, light, 0, 4.4F, -0.4F, 1.6F, 5.0F, 0, dark);
                    pose.popPose();
                }
                case "waist_ribbon" -> {
                    // 腰の後ろに大きな蝶結び（腰の箱: x -3.5〜3.5、y -3〜0、z -2〜2）
                    b(pose, vc, light, -0.9F, -2.4F, 2.0F, 0.9F, -0.8F, 2.9F, dark);
                    b(pose, vc, light, -4.0F, -3.4F, 2.1F, -0.9F, -0.2F, 2.8F, c);
                    b(pose, vc, light, 0.9F, -3.4F, 2.1F, 4.0F, -0.2F, 2.8F, c);
                    // 垂れ: スカートの後ろの面の外側に沿わせる（スカートの角度・揺れに合わせる。バッテリーの内側）
                    pose.popPose();
                    pose.pushPose();
                    getParentModel().toSkirtBack(pose);
                    b(pose, vc, light, -1.25F, 0.2F, 0.35F, -0.3F, 5.6F, 0.7F, c);
                    b(pose, vc, light, 0.3F, 0.2F, 0.35F, 1.25F, 5.0F, 0.7F, c);
                }
                case "cat_tail" -> {
                    // 猫のしっぽ（0.20.0）: 腰の後ろから、太さ2ピクセル・長さ2ピクセルの節を7つつなぐ。はじめは後ろ下へ垂れ、
                    // 節ごとに上へ曲がって先が立つ。節ごとに時間をずらして左右へ振るので、根元から先へ波が伝わって揺れる
                    // （歩くと大きく）。箱は伸び縮みさせず、模様は長さに合わせて貼る（体の1ピクセルに絵の1ドット。筋は長さの向き）。
                    // 節の継ぎ目は、曲がりの外側にすき間が出ないよう、半ピクセルだけ前の節へ食い込ませる。先の節は明るい色
                    int tip = mix(c, 0xFFFFFF, 0.55F);
                    float[] bend = {-32, 12, 16, 20, 20, 16, 12};
                    VertexConsumer st = strands(buffers);
                    pose.pushPose();
                    pose.translate(0, -1.5F * P, 2 * P);
                    for (int i = 0; i < bend.length; i++) {
                        float sway = (5 + 9 * walk) * Mth.sin(age * 0.13F - i * 0.75F);
                        float lift = i == 0 ? 0 : 3 * Mth.sin(age * 0.07F - i * 0.5F);
                        pose.mulPose(Axis.XP.rotationDegrees(bend[i] + lift));
                        pose.mulPose(Axis.YP.rotationDegrees(i == 0 ? sway * 0.5F : sway));
                        bz(pose, st, light, -1, -1, i == 0 ? 0 : -0.5F, 1, 1, 2, i == bend.length - 1 ? tip : c);
                        pose.translate(0, 0, 2 * P);
                    }
                    pose.popPose();
                }
                case "bunny_tail" -> {
                    // まるいしっぽ: 後ろへ重ねた輪切り5枚の玉（1枚は縦長・横長・正方形の箱を重ねて角を落とす）。先ほど明るい。
                    // ときどき左右へぴこぴこ振る
                    float t = age % 80;
                    float wag = (t < 16 ? 14 * Mth.sin(t * Mth.PI / 4) : 0) + 6 * walk * Mth.sin(age * 0.5F);
                    int soft = mix(c, 0xFFFFFF, 0.45F);
                    pose.pushPose();
                    pose.translate(0, -1.0F * P, 2.0F * P);
                    pose.mulPose(Axis.YP.rotationDegrees(wag));
                    pose.mulPose(Axis.XP.rotationDegrees(18));
                    b(pose, vc, light, -0.8F, -0.8F, -0.6F, 0.8F, 0.8F, 0.8F, dark);
                    float[] cut = {0.2F, 0.8F, 1.4F, 3.0F, 3.6F, 4.1F}, radius = {1.2F, 1.75F, 2.1F, 1.75F, 1.15F};
                    for (int i = 0; i < radius.length; i++) {
                        float r = radius[i], z0 = cut[i], z1 = cut[i + 1];
                        int col = i < 3 ? c : i == 3 ? mix(c, soft, 0.5F) : soft;
                        b(pose, vc, light, -r, -0.5F * r, z0, r, 0.5F * r, z1, col);
                        b(pose, vc, light, -0.5F * r, -r, z0 + 0.03F, 0.5F * r, r, z1 - 0.03F, col);
                        b(pose, vc, light, -0.8F * r, -0.8F * r, z0 + 0.06F, 0.8F * r, 0.8F * r, z1 - 0.06F, col);
                    }
                    pose.popPose();
                }
                case "tool_pouch" -> {
                    // 腰を回るベルトと金具。スカートの前の面に沿わせて、左にふた付きのポーチ、右にスパナとドライバーを差した筒
                    b(pose, vc, light, -4, -3.1F, -2.5F, 4, -2, -2, dark);
                    b(pose, vc, light, -4, -3.1F, 2, 4, -2, 2.5F, dark);
                    b(pose, vc, light, -4, -3.1F, -2, -3.5F, -2, 2, dark);
                    b(pose, vc, light, 3.5F, -3.1F, -2, 4, -2, 2, dark);
                    b(pose, vc, light, -0.8F, -3.3F, -2.7F, 0.8F, -1.8F, -2.4F, STEEL);
                    pose.popPose();
                    pose.pushPose();
                    getParentModel().toSkirtFront(pose);
                    b(pose, vc, light, 0.6F, 0.3F, -1.8F, 3.6F, 3.4F, -0.35F, c);                            // ポーチ
                    b(pose, vc, light, 0.45F, 0.1F, -2.05F, 3.75F, 1.4F, -0.33F, dark);                      // ふた
                    b(pose, vc, light, 1.7F, 1.1F, -2.2F, 2.5F, 1.8F, -1.9F, STEEL);                         // 留め金
                    b(pose, vc, light, -3.4F, 0.3F, -1.5F, -0.9F, 2.6F, -0.35F, c);                          // 工具を差す筒
                    b(pose, vc, light, -3.5F, 0.9F, -1.6F, -0.8F, 1.4F, -0.33F, dark);
                    b(pose, vc, light, -3.05F, -1.4F, -1.2F, -2.45F, 0.3F, -0.7F, STEEL);                    // スパナ
                    b(pose, vc, light, -3.35F, -1.9F, -1.25F, -2.15F, -1.4F, -0.65F, STEEL);
                    b(pose, vc, light, -3.35F, -2.5F, -1.25F, -3.0F, -1.9F, -0.65F, STEEL);
                    b(pose, vc, light, -2.5F, -2.5F, -1.25F, -2.15F, -1.9F, -0.65F, STEEL);
                    b(pose, vc, light, -1.8F, -1.3F, -1.3F, -1.1F, 0.3F, -0.6F, 0xE88A2A);                   // ドライバーの握り
                }
                // ---- 手（左手の先。前腕を前へ水平に出すので、上は -z、前は +y）
                case "book" -> {
                    // 立てて開いた本（表紙は染めた色、中は白いページ）
                    b(pose, vc, light, -1.5F, 0.6F, -3.6F, 1.5F, 1.1F, -0.2F, c);
                    b(pose, vc, light, -1.3F, 0.3F, -3.4F, 1.3F, 0.6F, -0.4F, 0xF4F1E6);
                    b(pose, vc, light, -0.1F, 0.2F, -3.6F, 0.1F, 1.1F, -0.2F, dark);
                }
                case "teddy_bear" -> {
                    // 前（+y）を向いて抱かれるくま。毛は染めた色で、鼻先・おなか・足の裏は生成り、首に赤いリボン
                    int cream = 0xFAE4C6, eye = 0x2C1E22, red = 0xE23E54;
                    b(pose, vc, light, -1.35F, 0.3F, -2.7F, 1.35F, 2.1F, 0.0F, c);                      // 体
                    b(pose, vc, light, -0.85F, 2.0F, -2.2F, 0.85F, 2.25F, -0.5F, cream);
                    b(pose, vc, light, -1.6F, 0.1F, -5.2F, 1.6F, 2.4F, -2.65F, c);                      // 頭
                    b(pose, vc, light, -0.75F, 2.3F, -3.95F, 0.75F, 2.95F, -2.95F, cream);              // 鼻先
                    b(pose, vc, light, -0.3F, 2.85F, -3.98F, 0.3F, 3.05F, -3.55F, eye);
                    b(pose, vc, light, -1.45F, 0.2F, -2.85F, 1.45F, 2.3F, -2.5F, red);                  // リボン
                    b(pose, vc, light, -0.3F, 2.2F, -2.9F, 0.3F, 2.75F, -2.35F, mix(red, 0x000000, 0.25F));
                    for (int side = -1; side <= 1; side += 2) {
                        pose.pushPose();
                        pose.scale(side, 1, 1);
                        b(pose, vc, light, 0.9F, 0.8F, -6.0F, 2.0F, 1.6F, -4.8F, c);                    // 耳
                        b(pose, vc, light, 1.15F, 1.5F, -5.75F, 1.75F, 1.7F, -5.15F, cream);
                        b(pose, vc, light, 0.75F, 2.3F, -4.4F, 1.15F, 2.5F, -3.95F, eye);               // 目
                        b(pose, vc, light, 1.2F, 0.9F, -2.35F, 1.95F, 2.5F, -1.5F, dark);               // 腕
                        b(pose, vc, light, 0.45F, 1.7F, -0.9F, 1.55F, 3.2F, 0.15F, dark);               // 足
                        b(pose, vc, light, 0.7F, 3.1F, -0.65F, 1.3F, 3.3F, -0.1F, cream);
                        b(pose, vc, light, 0.25F, 2.25F, -3.0F, 1.15F, 2.6F, -2.25F, red);              // 蝶結び
                        pose.popPose();
                    }
                }
                case "bouquet" -> {
                    // 透明な包装（下ほど細い。透けて茎が見える。包装は透けるので、最後に別の描き方で描く: bouquetWrap）と、
                    // 正面に染めた色のリボンの蝶結び。
                    // 口の上に花をこんもり盛る: 中央に高く赤いバラ、まわりに6輪（白・桃・黄・薄桃のデイジーなど、芯つき）、
                    // 紫のラベンダーの穂、かすみ草の白い粒、外へ広がる葉。
                    // 面がぴったり重なるとちらつくので、箱どうしは少しずつ食い込ませ、高さもずらす
                    int leaf = 0x5E9E48, deep = 0x3F7A34, stem = 0x4E8A3A;
                    b(pose, vc, light, -0.4F, 0.15F, -2.6F, -0.1F, 0.45F, 0.5F, stem);         // 茎（包装ごしに見える）
                    b(pose, vc, light, 0.1F, 0.25F, -2.6F, 0.4F, 0.55F, 0.3F, stem);
                    b(pose, vc, light, -0.15F, 0.6F, -2.6F, 0.15F, 0.9F, 0.4F, 0x5A9A44);
                    b(pose, vc, light, -1.25F, -0.75F, -2.8F, 1.25F, 1.75F, -2.45F, deep);     // 口の中の葉
                    b(pose, vc, light, -1.0F, -0.5F, -1.45F, 1.0F, 1.5F, -1.1F, c);            // リボン（染めた色）
                    b(pose, vc, light, -1.3F, 1.45F, -1.75F, -0.2F, 1.8F, -0.85F, c);
                    b(pose, vc, light, 0.2F, 1.45F, -1.75F, 1.3F, 1.8F, -0.85F, c);
                    b(pose, vc, light, -0.25F, 1.45F, -1.5F, 0.25F, 1.9F, -1.05F, dark);
                    b(pose, vc, light, -0.6F, 1.52F, -1.1F, -0.3F, 1.7F, 0.05F, c);
                    b(pose, vc, light, 0.3F, 1.52F, -1.1F, 0.6F, 1.7F, -0.15F, c);
                    // 外へ広がる葉
                    b(pose, vc, light, -2.25F, 0.2F, -3.6F, -1.45F, 0.8F, -2.6F, leaf);
                    b(pose, vc, light, 1.45F, 0.15F, -3.5F, 2.25F, 0.75F, -2.6F, leaf);
                    b(pose, vc, light, -0.3F, -1.45F, -3.55F, 0.3F, -0.7F, -2.65F, leaf);
                    b(pose, vc, light, -0.25F, 1.75F, -3.45F, 0.35F, 2.4F, -2.7F, leaf);
                    // 中央のバラ（高く、濃い芯）
                    b(pose, vc, light, -0.65F, -0.15F, -4.6F, 0.65F, 1.15F, -3.4F, 0xD8334A);
                    b(pose, vc, light, -0.25F, 0.25F, -4.7F, 0.25F, 0.75F, -4.5F, 0x9E1E34);
                    // まわりの6輪: x, y, てっぺん, 花びら, 芯
                    float[][] ring = {
                            {1.1F, 0.5F, -3.9F}, {-1.1F, 0.5F, -3.8F}, {0.55F, 1.45F, -3.95F},
                            {-0.55F, 1.45F, -3.85F}, {0.55F, -0.45F, -3.75F}, {-0.55F, -0.45F, -3.9F}};
                    int[][] colors = {
                            {0xFAFAFA, 0xF6C83A}, {0xF29AB8, 0xF6D24A}, {0xF6D24A, 0xE88A2A},
                            {0xFAFAFA, 0xF6C83A}, {0xF8C4D6, 0xF6D24A}, {0xF6D24A, 0xE88A2A}};
                    for (int i = 0; i < ring.length; i++) {
                        float x = ring[i][0], y = ring[i][1], top = ring[i][2];
                        b(pose, vc, light, x - 0.55F, y - 0.55F, top, x + 0.55F, y + 0.55F, top + 1.0F, colors[i][0]);
                        b(pose, vc, light, x - 0.2F, y - 0.2F, top - 0.1F, x + 0.2F, y + 0.2F, top + 0.05F, colors[i][1]);
                    }
                    // ラベンダーの穂
                    b(pose, vc, light, -1.65F, -0.45F, -4.4F, -1.15F, 0.05F, -3.0F, 0xA68AD8);
                    b(pose, vc, light, 1.23F, 1.18F, -4.2F, 1.67F, 1.62F, -3.0F, 0xB89CE6);
                    // かすみ草
                    float[][] dots = {{0.0F, 2.05F, -3.5F}, {-1.5F, 1.3F, -3.4F}, {1.55F, -0.3F, -3.45F}, {-1.0F, -1.0F, -3.4F}, {1.1F, 1.95F, -3.3F}};
                    for (float[] d : dots) {
                        b(pose, vc, light, d[0] - 0.17F, d[1] - 0.17F, d[2], d[0] + 0.17F, d[1] + 0.17F, d[2] + 0.34F, 0xFFFFFF);
                    }
                }
                case "teacup" -> {
                    // 手のひらの上に、受け皿とカップ。カップは底と4枚の壁で中が凹み、紅茶は縁より低い所に張る。
                    // 縁は金、横に輪の取っ手（z は負の向きが上）
                    b(pose, vc, light, -1.5F, -0.1F, -0.4F, 1.5F, 2.7F, -0.15F, c);                 // 受け皿
                    b(pose, vc, light, -1.25F, 0.15F, -0.5F, 1.25F, 2.45F, -0.4F, c);               // 受け皿の縁の盛り上がり
                    b(pose, vc, light, -0.9F, 0.4F, -0.7F, 0.9F, 2.2F, -0.4F, c);                   // 底
                    b(pose, vc, light, -0.9F, 0.4F, -2.0F, 0.9F, 0.65F, -0.7F, c);                  // 手前の壁
                    b(pose, vc, light, -0.9F, 1.95F, -2.0F, 0.9F, 2.2F, -0.7F, c);                  // 奥の壁
                    b(pose, vc, light, -0.9F, 0.65F, -2.0F, -0.65F, 1.95F, -0.7F, c);               // 左の壁
                    b(pose, vc, light, 0.65F, 0.65F, -2.0F, 0.9F, 1.95F, -0.7F, c);                 // 右の壁
                    b(pose, vc, light, -0.95F, 0.35F, -2.15F, 0.95F, 0.65F, -2.0F, 0xE0B850);        // 金の縁（手前）
                    b(pose, vc, light, -0.95F, 1.95F, -2.15F, 0.95F, 2.25F, -2.0F, 0xE0B850);        // 金の縁（奥）
                    b(pose, vc, light, -0.95F, 0.65F, -2.15F, -0.65F, 1.95F, -2.0F, 0xE0B850);       // 金の縁（左）
                    b(pose, vc, light, 0.65F, 0.65F, -2.15F, 0.95F, 1.95F, -2.0F, 0xE0B850);         // 金の縁（右）
                    b(pose, vc, light, -0.65F, 0.65F, -1.55F, 0.65F, 1.95F, -1.45F, 0x8A5A3A);       // 紅茶（縁より低い）
                    b(pose, vc, light, 0.9F, 1.05F, -1.75F, 1.55F, 1.55F, -1.55F, c);               // 取っ手（上）
                    b(pose, vc, light, 0.9F, 1.05F, -0.95F, 1.55F, 1.55F, -0.75F, c);               // 取っ手（下）
                    b(pose, vc, light, 1.35F, 1.05F, -1.55F, 1.55F, 1.55F, -0.95F, c);              // 取っ手（外側）
                }
                case "umbrella" -> {
                    // 柄を上へ。頭の上に、染めた色の傘（下ほど広い4段のなだらかな屋根）、縁の8か所に骨の先、
                    // てっぺんの石突き。手元は曲がった持ち手（z は負の向きが上）
                    b(pose, vc, light, -0.25F, 0.2F, -22F, 0.25F, 0.7F, 0.6F, 0x5A4A3A);              // 柄
                    b(pose, vc, light, -0.25F, 0.2F, 0.6F, 1.2F, 0.7F, 1.1F, 0x4A3A2C);              // 持ち手（下へ曲がる）
                    b(pose, vc, light, 0.8F, 0.2F, -0.4F, 1.3F, 0.7F, 0.6F, 0x4A3A2C);
                    // 布: 下ほど広い4段の輪（内側を抜く）。下から見ると、内側が段々に凹んで見える
                    ring(pose, vc, light, -8.5F, -8.0F, 8.5F, 8.9F, -6.8F, -6.3F, 6.8F, 7.2F, -21.3F, -20.8F, c);
                    ring(pose, vc, light, -6.8F, -6.3F, 6.8F, 7.2F, -4.5F, -4.0F, 4.5F, 4.9F, -22.0F, -21.3F, c);
                    ring(pose, vc, light, -4.5F, -4.0F, 4.5F, 4.9F, -2.2F, -1.7F, 2.2F, 2.6F, -22.6F, -22.0F, dark);
                    b(pose, vc, light, -2.2F, -1.7F, -23.1F, 2.2F, 2.6F, -22.6F, c);                // てっぺん
                    b(pose, vc, light, -0.3F, 0.15F, -24.0F, 0.3F, 0.75F, -23.1F, 0xC8C8C8);         // 石突き
                    float[][] tips = {{-8.5F, -8.0F}, {-0.3F, -8.0F}, {8.0F, -8.0F}, {-8.5F, 0.15F}, {8.0F, 0.15F},
                            {-8.5F, 8.4F}, {-0.3F, 8.4F}, {8.0F, 8.4F}};
                    for (float[] t : tips) {                                                            // 骨の先
                        b(pose, vc, light, t[0], t[1], -20.8F, t[0] + 0.5F, t[1] + 0.5F, -20.4F, 0xC8C8C8);
                    }
                }
                case "cat_ears" -> {
                    // 細いカチューシャ（髪の殻 y -8.45・x ±4.45 から少し離す）と、本物の猫に似せた耳。
                    // 耳は箱が主で、段の角だけ斜めの三角で埋めた、根元の広い低い三角（先は小さく平ら）。裏は真ん中ほど厚く丸い。
                    // 少し外へ開いて前を向き、先は少し外寄り。内側は桃色（真ん中に濃い筋）、根元に白い毛、先は少し濃い。
                    // ときどき片方ずつ、ぴくっと外へ動く
                    b(pose, vc, light, -4.65F, -8.95F, -1.0F, 4.65F, -8.5F, -0.45F, dark);
                    b(pose, vc, light, -4.85F, -8.5F, -1.0F, -4.55F, -6.4F, -0.45F, dark);
                    b(pose, vc, light, 4.55F, -8.5F, -1.0F, 4.85F, -6.4F, -0.45F, dark);
                    int tip = mix(c, 0x000000, 0.2F);
                    for (int side = -1; side <= 1; side += 2) {
                        float t = (age + (side > 0 ? 37 : 0)) % 90;
                        float twitch = t < 6 ? 12 * Mth.sin(t / 6 * Mth.PI) : 0;
                        pose.pushPose();
                        pose.translate(side * 2.5F * P, -8.65F * P, -0.7F * P);       // 根元は髪（てっぺん -8.45）に少し埋まる
                        pose.mulPose(Axis.ZP.rotationDegrees(side * (12 + twitch)));   // 先を外へ
                        pose.mulPose(Axis.YP.rotationDegrees(-side * 12));             // 内側を少し外へ向ける
                        pose.scale(side, 1, 1);                                        // 左右対称（先は外寄り）
                        // 耳は箱が主: 根元が広く低い三角（猫の耳。縦長だとウサギに見える）。左右の辺は、根元 (-1.8, 0) と
                        // (1.8, 0) から先 (-0.18, -2.65)・(0.75, -2.65) へのまっすぐな線で、3段の箱をその線の内側に置き、
                        // 段の角を斜めの三角で線まで埋める。先は幅1ドットほどの小さな平らで、少し濃い。根元は髪に少し埋める
                        float z0 = -0.3F, z1 = 0.5F;
                        float[] ys = {0, -1.0F, -1.85F, -2.65F};
                        for (int i = 0; i < 3; i++) {
                            float yb = ys[i], yt = ys[i + 1];
                            float lb = earLeft(yb), lt = earLeft(yt), rb = earRight(yb), rt = earRight(yt);
                            int col = i == 2 ? tip : c;
                            b(pose, vc, light, lt, yt, z0, rt, yb, z1, col);
                            ear(pose, vc, light, lb, yb, lt, yb, lt, yt, z0, z1, 1, col);      // 内側の辺
                            ear(pose, vc, light, rb, yb, rt, yb, rt, yt, z0, z1, 1, col);      // 外側の辺
                        }
                        b(pose, vc, light, -1.8F, 0, z0, 1.8F, 0.3F, z1, c);                    // 髪に埋まる根元
                        // 裏の丸み（真ん中ほど厚い箱。少し陰になる）
                        b(pose, vc, light, -1.15F, -0.9F, z1, 1.15F, 0.3F, 0.82F, mix(c, 0x000000, 0.08F));
                        b(pose, vc, light, -0.5F, -1.6F, z1, 0.9F, -0.9F, 0.72F, mix(c, 0x000000, 0.1F));
                        // 内側の桃色（前の面のすぐ前）と真ん中の濃い筋
                        b(pose, vc, light, -1.0F, -0.9F, -0.36F, 1.2F, 0.0F, z0, 0xF6B4C4);
                        b(pose, vc, light, -0.45F, -1.6F, -0.36F, 0.85F, -0.9F, z0, 0xF6B4C4);
                        b(pose, vc, light, -0.05F, -1.4F, -0.4F, 0.5F, -0.2F, -0.36F, 0xE893AA);
                        // 根元の白い毛（前へ少しふくらむ房2つ）
                        b(pose, vc, light, -1.1F, -0.8F, -0.6F, -0.35F, 0.0F, z0, 0xFFF8FA);
                        b(pose, vc, light, 0.35F, -0.6F, -0.55F, 1.0F, 0.0F, z0, 0xF6EEF2);
                        pose.popPose();
                    }
                }
                case "witch_hat" -> {
                    // 広いつばと、上ほど細い段のとんがり（先は後ろへ折れる）。山のすそに金の帯と留め金。
                    // つばの下に頭に沿う内側の帯（少し傾けても髪の角がのぞかない）。整数ピクセルの箱
                    pose.pushPose();
                    pose.translate(0, -8.5F * P, 0);
                    pose.mulPose(Axis.ZP.rotationDegrees(-3));
                    b(pose, vc, light, -7, -1, -6, 7, 0, 6, c);                                       // つば
                    b(pose, vc, light, -5, 0, -4.5F, 5, 1, 4.5F, dark);                               // 内側の帯
                    b(pose, vc, light, -4, -4, -4, 4, -1, 4, c);                                      // 山
                    b(pose, vc, light, -4.5F, -2, -4.5F, 4.5F, -1, 4.5F, 0xE0B850);                    // 金の帯
                    b(pose, vc, light, -1, -2, -4.75F, 1, -1, -4.5F, 0xF4D27A);                        // 留め金
                    b(pose, vc, light, -3, -6, -3, 3, -4, 3, c);
                    b(pose, vc, light, -2, -8, -2, 2, -6, 2, dark);
                    b(pose, vc, light, -1, -9, -1, 1, -8, 2, dark);
                    b(pose, vc, light, -1, -10, 1, 1, -9, 3, dark);                                    // 後ろへ折れる先
                    b(pose, vc, light, -1, -10, 3, 1, -9.5F, 4, dark);
                    pose.popPose();
                }
                case "straw_hat" -> {
                    // 麦わらのつば（縁は少し下がる）と、上が少しまるい山。山に巻いた染めた色のリボンは後ろで結ぶ。
                    // 麦わらは筋の模様、つばの上に編み目の輪。整数ピクセルの箱
                    int straw = 0xE8C878, straw2 = 0xF0D48A, weave = 0xC9A458;
                    pose.pushPose();
                    pose.translate(0, -8.5F * P, 0);
                    pose.mulPose(Axis.ZP.rotationDegrees(4));
                    b(pose, vc, light, -4.5F, -2, -4.5F, 4.5F, -1, 4.5F, c);                         // リボン
                    b(pose, vc, light, -1, -3, 4.5F, 1, -1, 5, dark);                                 // 後ろの結び目
                    b(pose, vc, light, -1, -1, 4.6F, 0, 1, 5.1F, c);                                  // 垂れ
                    b(pose, vc, light, 0, -1, 4.6F, 1, 0.5F, 5.1F, c);
                    VertexConsumer st = strands(buffers);
                    b(pose, st, light, -7, -1, -7, 7, 0, 7, straw);                                  // つば
                    b(pose, st, light, -7, 0, -7, 7, 0.5F, -6, weave);                                // 縁（少し下がる）
                    b(pose, st, light, -7, 0, 6, 7, 0.5F, 7, weave);
                    b(pose, st, light, -7, 0, -6, -6, 0.5F, 6, weave);
                    b(pose, st, light, 6, 0, -6, 7, 0.5F, 6, weave);
                    b(pose, st, light, -6, -1.06F, -6, 6, -1, -5, weave);                             // 編み目の輪（つばの上）
                    b(pose, st, light, -6, -1.06F, 5, 6, -1, 6, weave);
                    b(pose, st, light, -6, -1.06F, -5, -5, -1, 5, weave);
                    b(pose, st, light, 5, -1.06F, -5, 6, -1, 5, weave);
                    b(pose, st, light, -4, -4, -4, 4, -1, 4, straw);                                  // 山
                    b(pose, st, light, -3, -5, -3, 3, -4, 3, straw2);                                 // 山の上のまるみ
                    pose.popPose();
                }
                case "ponytail" -> {
                    // 後頭部の高い所に、染めた色のシュシュと小さなリボン。そこからアンドロイド自身の髪の色の房が、
                    // 中ほどでふくらみ、先が後ろへ巻いて垂れる（筋の模様。後ろの面に光の筋）。歩くと揺れる。整数ピクセルの箱
                    int shade = mix(hair, 0x000000, 0.16F), shine = mix(hair, 0xFFFFFF, 0.3F);
                    pose.pushPose();
                    pose.translate(0, -7 * P, 4.5F * P);
                    b(pose, vc, light, -2, -1, -0.5F, 2, 1, 1.5F, c);                                 // シュシュ
                    b(pose, vc, light, -3, -2, 0, -1, -1, 1, c);                                      // リボンの輪
                    b(pose, vc, light, 1, -2, 0, 3, -1, 1, c);
                    b(pose, vc, light, -1, -2, 0, 1, -1, 1, dark);                                    // 結び目
                    pose.popPose();
                    VertexConsumer st = strands(buffers);
                    pose.pushPose();
                    pose.translate(0, -6 * P, 5 * P);
                    pose.mulPose(Axis.XP.rotationDegrees(16 + 14 * walk + 3 * Mth.sin(age * 0.1F)));
                    pose.mulPose(Axis.ZP.rotationDegrees(4 * Mth.sin(age * 0.07F)));
                    b(pose, st, light, -1, 0, 0, 1, 2, 2, hair);
                    b(pose, st, light, -2, 2, 0, 2, 5, 2, hair);                                      // ふくらみ
                    b(pose, st, light, -1, 5, 0, 1, 7, 2, hair);
                    b(pose, st, light, -1, 7, 0.5F, 1, 8, 1.5F, shade);
                    b(pose, st, light, -1, 8, 1.5F, 1, 9, 2.5F, shade);                               // 先が後ろへ巻く
                    b(pose, st, light, -1, 2, 2, 0, 5, 2.1F, shine);                                  // 光の筋
                    pose.popPose();
                }
                case "twin_tails" -> {
                    // 頭の左右の高い所に、染めた色の髪留めと小さなリボン。そこから髪の色の房が垂れ、先は内へ巻く
                    // （筋の模様。外側の面に光の筋）。外へ少し開き、歩くと後ろへ揺れる。整数ピクセルの箱
                    int shade = mix(hair, 0x000000, 0.16F), shine = mix(hair, 0xFFFFFF, 0.3F);
                    for (int side = -1; side <= 1; side += 2) {
                        twinTail(pose, side, walk, age);
                        b(pose, vc, light, -1, -1, -1, 1, 1, 1, c);
                        b(pose, vc, light, -1, -2, -2, 1, -1, -1, c);                                 // リボンの輪（前と後ろ）
                        b(pose, vc, light, -1, -2, 1, 1, -1, 2, c);
                        b(pose, vc, light, -1, -2, -1, 1, -1, 1, dark);                               // 結び目
                        pose.popPose();
                    }
                    VertexConsumer st = strands(buffers);
                    for (int side = -1; side <= 1; side += 2) {
                        twinTail(pose, side, walk, age);
                        b(pose, st, light, -1, 1, -1, 1, 3, 1, hair);
                        b(pose, st, light, -1, 3, -1.5F, 1, 6, 1.5F, hair);                           // ふくらみ
                        b(pose, st, light, -1, 6, -1, 1, 8, 1, hair);
                        b(pose, st, light, -1, 8, -0.5F, 1, 9, 0.5F, shade);
                        float in = side > 0 ? -1 : 0;                                                  // 先は内へ巻く
                        b(pose, st, light, in, 9, -0.5F, in + 1, 10, 0.5F, shade);
                        float sx = side > 0 ? 1 : -1.1F;
                        b(pose, st, light, sx, 3, -0.5F, sx + 0.1F, 6, 0.5F, shine);                  // 外側の光の筋
                        pose.popPose();
                    }
                }
                case "headphones" -> {
                    // 頭の上（髪の殻 y -8.45・x ±4.45）を渡るバンドと、両耳の耳当て。バンドはアホ毛（z 0.5 まで）の後ろを通す。
                    // 耳当ては横の髪を押さえる。外の面の輪の灯りは、ゆっくり明るさが変わる
                    b(pose, vc, light, -4.6F, -9.5F, 0.6F, 4.6F, -8.55F, 1.6F, c);
                    int beat = mix(LAMP, 0x2A7C98, 0.5F + 0.5F * Mth.sin(age * 0.15F));
                    for (int side = -1; side <= 1; side += 2) {
                        pose.pushPose();
                        pose.scale(side, 1, 1);
                        b(pose, vc, light, 4.55F, -9.1F, 0.65F, 5.35F, -5.4F, 1.55F, dark);                  // バンドの横
                        b(pose, vc, light, 4.5F, -5.6F, -1.4F, 5.3F, -1.9F, 1.8F, METAL);                    // 耳に当たるクッション
                        b(pose, vc, light, 5.3F, -5.9F, -1.7F, 6.3F, -1.6F, 2.1F, c);                        // 外の殻
                        lamp(pose, vc, 6.3F, -5.2F, -1.0F, 6.42F, -2.3F, 1.4F, beat);
                        b(pose, vc, light, 6.3F, -4.6F, -0.4F, 6.5F, -2.9F, 0.8F, METAL);                    // 輪の真ん中
                        pose.popPose();
                    }
                    // 左の耳当ての下から口元へ伸びるマイク（バイザーの下を通す）
                    b(pose, vc, light, 5.5F, -1.6F, -1.4F, 6.0F, 0.1F, -0.9F, METAL);
                    b(pose, vc, light, 5.5F, -0.3F, -4.4F, 5.95F, 0.1F, -1.4F, METAL);
                    b(pose, vc, light, 2.9F, -0.3F, -4.8F, 5.95F, 0.1F, -4.4F, METAL);
                    lamp(pose, vc, 2.0F, -0.45F, -4.9F, 2.9F, 0.25F, -4.2F, LAMP);
                }
                case "bunny_ears" -> {
                    // 猫耳と同じカチューシャから、長い耳が2本。左（-x）はまっすぐ立ち、右は途中で外へ折れて垂れる。
                    // 歩くと後ろへなびいて弾み、立っている間は、ときどき片方ずつぴくっと動く
                    b(pose, vc, light, -4.65F, -8.95F, -1.0F, 4.65F, -8.5F, -0.45F, dark);
                    b(pose, vc, light, -4.85F, -8.5F, -1.0F, -4.55F, -6.4F, -0.45F, dark);
                    b(pose, vc, light, 4.55F, -8.5F, -1.0F, 4.85F, -6.4F, -0.45F, dark);
                    for (int side = -1; side <= 1; side += 2) {
                        float t = (age + (side > 0 ? 47 : 0)) % 110;
                        float twitch = t < 8 ? 9 * Mth.sin(t / 8 * Mth.TWO_PI) : 0;
                        float back = walk * (12 + 7 * Mth.sin(age * 0.45F + side)) + 2 * Mth.sin(age * 0.06F + side);
                        pose.pushPose();
                        pose.translate(side * 2.1F * P, -8.75F * P, -0.7F * P);
                        pose.mulPose(Axis.ZP.rotationDegrees(side * (9 + twitch)));
                        pose.mulPose(Axis.XP.rotationDegrees(-back));
                        if (side < 0) {
                            bunnyEar(pose, vc, light, 6.2F, 1.15F, 0, true, c);
                        } else {
                            bunnyEar(pose, vc, light, 3.4F, 1.15F, 0, false, c);
                            pose.translate(0.1F * P, -3.2F * P, 0);
                            float fold = 118 + 0.8F * back + twitch;
                            // 折れ目の外側のすき間を埋める中継ぎ（折れ角の半分の向き。前後の面は上下の耳とわずかにずらす）
                            pose.pushPose();
                            pose.mulPose(Axis.ZP.rotationDegrees(fold / 2));
                            b(pose, vc, light, -1.13F, -0.68F, -0.43F, 0.2F, 0.68F, 0.42F, c);
                            b(pose, vc, light, -0.63F, -0.45F, -0.55F, 0.1F, 0.45F, -0.41F, 0xF6B4C4);
                            pose.popPose();
                            pose.mulPose(Axis.ZP.rotationDegrees(fold));
                            bunnyEar(pose, vc, light, 2.9F, 1.1F, -0.06F, true, c);
                        }
                        pose.popPose();
                    }
                }
                // ---- 顔（頭と同じ変形）
                case "heart_glasses" -> {
                    // 目を囲むハートの縁2つ（マス目を積む。レンズは透けるので呼ぶ側で描く）と、ブリッジ、髪の中へ消えるつる
                    for (float x : HEART_X) {
                        for (int row = 0; row < HEART_RIM.length; row++) {
                            int[] run = HEART_RIM[row];
                            for (int i = 0; i < run.length; i += 2) {
                                b(pose, vc, light, x + run[i] * HEART, HEART_Y + row * HEART, -4.2F, x + run[i + 1] * HEART,
                                        HEART_Y + (row + 1) * HEART, -3.7F, c);
                            }
                        }
                    }
                    b(pose, vc, light, -0.3F, -2.6F, -4.12F, 0.3F, -2.2F, -3.75F, dark);
                    b(pose, vc, light, -4.15F, -2.75F, -4.1F, -3.75F, -2.35F, 0.5F, dark);
                    b(pose, vc, light, 3.75F, -2.75F, -4.1F, 4.15F, -2.35F, 0.5F, dark);
                }
                case "visor" -> {
                    // 目（y -3〜-1）の前を横に渡る光る板（透けるので、呼ぶ側で描く）と、上の枠、こめかみの機械。
                    // こめかみの機械は横の髪を押さえる（AndroidModel.holdSideLocks）
                    b(pose, vc, light, -4.6F, -4.1F, -4.4F, 4.6F, -3.5F, -4.0F, METAL);
                    for (int side = -1; side <= 1; side += 2) {
                        pose.pushPose();
                        pose.scale(side, 1, 1);
                        b(pose, vc, light, 4.0F, -3.5F, -4.4F, 4.6F, -0.5F, -4.0F, METAL);                   // 板の横の枠
                        b(pose, vc, light, 4.4F, -4.0F, -4.35F, 5.35F, -1.2F, -1.0F, METAL);                 // こめかみの機械
                        b(pose, vc, light, 4.4F, -5.1F, -3.1F, 5.15F, -4.0F, -1.0F, METAL);                  // 横の髪の付け根を覆う金具
                        lamp(pose, vc, 5.35F, -3.1F, -3.7F, 5.45F, -2.1F, -2.3F, c);
                        pose.popPose();
                    }
                    lamp(pose, vc, -4.2F, -0.85F, -4.36F, 4.2F, -0.6F, -4.05F, c);                           // 板の下の縁
                }
                case "monocle" -> {
                    // 右目（x -3〜-1、y -3〜-1）を囲む丸い縁（四角の角を抜いた1ピクセルの輪）と、頬へ垂れる鎖。
                    // レンズは透ける板（呼ぶ側で描く）
                    float z0 = -3.9F, z1 = -3.6F;
                    b(pose, vc, light, -3, -4, z0, -1, -3, z1, c);
                    b(pose, vc, light, -3, -1, z0, -1, 0, z1, c);
                    b(pose, vc, light, -4, -3, z0, -3, -1, z1, c);
                    b(pose, vc, light, -1, -3, z0, 0, -1, z1, c);
                    int chain = mix(c, 0x000000, 0.2F);
                    b(pose, vc, light, -4, -1, -3.85F, -3, 1, -3.65F, chain);
                    b(pose, vc, light, -4.6F, 0, -3.85F, -4, 1, -1.5F, chain);
                }
                // ---- ネクタイとダイヤ（0.18.0）。どれもピクセル単位の箱。胴の箱: x -3〜3、y -8〜0、z -1.5〜1.5（前は -z）。
                // 胸（y -7〜-4）と装甲板は前へ z -2.4 近くまで出るので、胸の上の物はそれより前（z -2.4〜-2.9）に置く
                case "bell_choker" -> {
                    // 首もとのベルト（腕の内側に隠れる横は描かない）、胸の板（z -2.4 まで）の前に、斜めの面で広がる蝶結び、その下に金の鈴。
                    // 鈴は上の輪を軸に、歩くと左右へ揺れる
                    int gold = 0xF4C43E, shade = 0xB8842A, tail = mix(c, 0x000000, 0.12F);
                    b(pose, vc, light, -3.3F, -8.04F, -1.95F, 3.3F, -7.15F, -1.45F, c);
                    b(pose, vc, light, -3.3F, -8.04F, 1.45F, 3.3F, -7.15F, 1.95F, c);
                    for (int side = -1; side <= 1; side += 2) {
                        pose.pushPose();
                        pose.scale(side, 1, 1);
                        // 垂れ: 結び目から斜め下の外へ。先は斜めに切る（輪より奥）
                        ear(pose, vc, light, 0.1F, -6.5F, 1.0F, -6.5F, 2.2F, -4.5F, -2.8F, -2.42F, 1, tail);
                        ear(pose, vc, light, 0.1F, -6.5F, 2.2F, -4.5F, 1.2F, -4.2F, -2.8F, -2.42F, 1, tail);
                        // 輪: 結び目から外へ斜めに広がり、外の角は斜めに落とす
                        b(pose, vc, light, 0.4F, -7.05F, -3.1F, 2.7F, -6.35F, -2.45F, c);
                        ear(pose, vc, light, 0.4F, -7.05F, 2.7F, -7.05F, 2.7F, -7.85F, -3.1F, -2.45F, 1, c);
                        ear(pose, vc, light, 0.4F, -6.35F, 2.7F, -6.35F, 2.7F, -5.55F, -3.1F, -2.45F, 1, c);
                        b(pose, vc, light, 2.7F, -7.35F, -3.1F, 3.15F, -6.05F, -2.45F, c);
                        ear(pose, vc, light, 2.7F, -7.85F, 2.7F, -7.35F, 3.15F, -7.35F, -3.1F, -2.45F, 1, c);
                        ear(pose, vc, light, 2.7F, -5.55F, 2.7F, -6.05F, 3.15F, -6.05F, -3.1F, -2.45F, 1, c);
                        ear(pose, vc, light, 1.1F, -6.7F, 2.6F, -7.3F, 2.6F, -6.1F, -3.18F, -3.05F, 1, dark);   // 輪の中
                        pose.popPose();
                    }
                    b(pose, vc, light, -0.6F, -7.25F, -3.35F, 0.6F, -6.15F, -2.4F, mix(c, 0xFFFFFF, 0.18F)); // 結び目
                    pose.pushPose();
                    pose.translate(0, -6.2F * P, -3.55F * P);
                    pose.mulPose(Axis.ZP.rotationDegrees((3 + 20 * walk) * Mth.sin(age * (0.08F + (walk > 0.05F ? 0.27F : 0)))));
                    pose.scale(0.78F, 0.78F, 0.78F);
                    b(pose, vc, light, -0.3F, -0.2F, -0.3F, 0.3F, 0.4F, 0.3F, shade);                  // 吊り輪
                    b(pose, vc, light, -0.7F, 0.3F, -0.7F, 0.7F, 0.7F, 0.7F, gold);
                    b(pose, vc, light, -1.0F, 0.6F, -1.0F, 1.0F, 2.1F, 0.8F, gold);
                    b(pose, vc, light, -1.08F, 1.2F, -1.08F, 1.08F, 1.45F, 0.85F, shade);              // 胴の帯
                    b(pose, vc, light, -0.7F, 2.0F, -0.7F, 0.7F, 2.4F, 0.6F, gold);
                    b(pose, vc, light, -0.15F, 1.6F, -1.06F, 0.15F, 2.05F, -0.95F, 0x4A3018);          // 切れ目
                    b(pose, vc, light, -0.7F, 0.8F, -1.05F, -0.4F, 1.1F, -0.95F, 0xFFF2B8);            // 光る点
                    pose.popPose();
                }
                case "necktie" -> {
                    // 横から見て（左が前、1マス1ピクセル。体の前の面は z -1.5、胸の層は z -2.5 まで）:
                    //   空空ネ体   1段目: 結び目は胸の層（体のすぐ前）
                    //   空ネ胸体   2〜4段目: 胸の前の層に、まっすぐ垂らす
                    //   空ネ胸体
                    //   空ネ胸体
                    //   空ネ空体   5〜6段目: 同じ層のまままっすぐ下ろす（体とのあいだは空気）。6段目は先の三角（ワンポイントの斜め）
                    //   空ネ空体
                    // 幅2ピクセル、1段おきに少し濃い縞。結び目は同じ布の少し暗い色
                    int stripe = mix(c, 0x000000, 0.22F);
                    // 形はそのまま、全体を体の方へ 0.3 ピクセル寄せる
                    float shift = 0.3F, front = -3.5F + shift, back = -2.5F + shift;
                    // 結び目の上の面は胴の上の面（y -8）と、下の面は胸の上の面（y -7）と同じ高さで重なるとちらつくので、
                    // 上はわずかに上へ、下はわずかに胸の中へずらす
                    b(pose, vc, light, -1, -8.03F, back, 1, -6.97F, -1.5F + shift, mix(c, 0x000000, 0.1F));  // 1段目（結び目）
                    for (int r = 0; r < 4; r++) {                                                      // 2〜5段目
                        float y = -7 + r;
                        b(pose, vc, light, -1, y, front, 1, y + 1, back, r % 2 == 1 ? stripe : c);
                    }
                    ear(pose, vc, light, -1, -3, 1, -3, 0, -2, front, back, 1, c);                     // 6段目（先）
                }
                case "diamond_necklace" -> {
                    // 前から見て（1マス1ピクセル、x -3〜3）:
                    //   空金空空金空   首の高さ（y -8〜-7）に左右の金具
                    //   空空ダダ空空   その下の真ん中に 2×2 のダイヤ（上の段は明るく、ときどききらりと光る）
                    //   空空ダダ空空
                    //   空空空空空空
                    // 横からはネクタイと同じ段差: 金具は胸の層（体のすぐ前）、ダイヤは胸の前の層。全体を体の方へ 0.3 ピクセル寄せる。
                    // 首の後ろは鎖が回る
                    float shift = 0.3F, front = -3.5F + shift, back = -2.5F + shift, body = -1.5F + shift;
                    b(pose, vc, light, -3, -8, 1.5F, 3, -7, 2.0F, c);                                // 首の後ろ
                    // 金具の上の面は胴の上の面と、下の面は胸の上の面と重なるとちらつくので、わずかにずらす
                    b(pose, vc, light, -2, -8.03F, back, -1, -6.97F, body, c);                        // 金具
                    b(pose, vc, light, 1, -8.03F, back, 2, -6.97F, body, c);
                    FxDraw.texBox(pose, vc, -1 * P, -7 * P, front * P, 1 * P, -6 * P, back * P,
                            (age % 50) < 3 ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light,
                            (age % 50) < 3 ? 0xFFFFFF : 0xBFF6F2, 255);                               // ダイヤの上の段
                    b(pose, vc, light, -1, -6, front, 1, -5, back, 0x6FD8D2);                          // ダイヤの下の段
                    star(pose, vc, 1.5F, -7.5F, front - 0.1F, age, 0);
                }
                case "diamond_earrings" -> {
                    // 髪の殻（x ±4.45）の1ピクセル外、横の髪（z -3〜-1）より後ろに、頭の下の縁から下がる金具とダイヤ
                    // （頭の箱: x -4〜4、y -8〜0）。少し揺れる
                    for (int side = -1; side <= 1; side += 2) {
                        pose.pushPose();
                        pose.translate(side * 5 * P, -1 * P, 0.5F * P);
                        pose.mulPose(Axis.ZP.rotationDegrees(side * 5 * Mth.sin(age * 0.12F + side)));
                        b(pose, vc, light, -0.5F, 0, -0.5F, 0.5F, 1, 0.5F, c);                         // 金具
                        gem(pose, vc, light, -0.5F, 1, 0.5F, 2, -0.5F, age, side);
                        b(pose, vc, light, -0.5F, 2, -0.5F, 0.5F, 3, 0.5F, 0x6FD8D2);
                        b(pose, vc, light, -0.5F, 3, -0.4F, 0.5F, 3.5F, 0.4F, 0x3AA8B0);
                        pose.popPose();
                    }
                }
                case "diamond_tiara" -> {
                    // 頭の上（髪の殻 y -8.45）に乗る1ピクセルの帯と、5つの小さな山（真ん中が高い）。真ん中にダイヤ、
                    // 両わきに桃色の石、山の先に真珠の粒。ダイヤは、ときどききらりと光り、星が出る。
                    // 石の板は山の前の面（z -2.5）よりわずかに前に置き、真珠は山の上の面よりわずかに上に置く
                    // （同じ位置に面が重なるとちらつく）
                    int pearl = 0xF6F0E6, pink = 0xF4A6C6;
                    float plate = -2.52F, face = -2.75F;
                    b(pose, vc, light, -4, -9.5F, -2.5F, 4, -8.5F, -1.5F, c);
                    b(pose, vc, light, -1, -11.5F, -2.5F, 1, -9.5F, -1.5F, c);                       // 真ん中の山
                    b(pose, vc, light, -3, -10.5F, -2.5F, -2, -9.5F, -1.5F, c);
                    b(pose, vc, light, 2, -10.5F, -2.5F, 3, -9.5F, -1.5F, c);
                    b(pose, vc, light, -0.5F, -12.53F, -2.2F, 0.5F, -11.53F, -1.8F, pearl);           // 山の先の真珠
                    b(pose, vc, light, -3, -11.53F, -2.2F, -2, -10.53F, -1.8F, pearl);
                    b(pose, vc, light, 2, -11.53F, -2.2F, 3, -10.53F, -1.8F, pearl);
                    b(pose, vc, light, -4.5F, -10, -2.2F, -3.5F, -9, -1.8F, pearl);                   // 帯の両はしの粒
                    b(pose, vc, light, 3.5F, -10, -2.2F, 4.5F, -9, -1.8F, pearl);
                    boolean sparkle = age % 50 < 3;
                    FxDraw.texBox(pose, vc, -1 * P, -11 * P, face * P, 1 * P, -10 * P, plate * P,
                            sparkle ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light, sparkle ? 0xFFFFFF : 0xBFF6F2, 255);
                    b(pose, vc, light, -1, -10, face, 1, -9.5F, plate, 0x6FD8D2);
                    b(pose, vc, light, -3, -10, face, -2, -9.5F, plate, pink);
                    b(pose, vc, light, 2, -10, face, 3, -9.5F, plate, pink);
                    star(pose, vc, 1.5F, -11.5F, face - 0.1F, age, 0);
                }
                // ---- 腰（腰の箱: x -3.5〜3.5、y -3〜0、z -2〜2。前は -z）
                case "diamond_brooch" -> {
                    // スカートの前の面に沿わせて（スカートと同じ角度で斜めに）留める、リボン結びのブローチ。
                    // スカートの前の面の中の座標（x -4〜4、上から y 0〜5、外の面は z -0.3）の左寄り・上のほうに、
                    // 左右の輪と短い垂れ（染めた色）、結び目にダイヤ。ときどき星が出る
                    pose.popPose();
                    pose.pushPose();
                    getParentModel().toSkirtFront(pose);
                    int tail = mix(c, 0x000000, 0.18F);
                    b(pose, vc, light, -3, 0, -0.65F, -1, 2, -0.32F, c);                              // 左の輪
                    b(pose, vc, light, 0, 0, -0.65F, 2, 2, -0.32F, c);                                // 右の輪
                    b(pose, vc, light, -2, 2, -0.6F, -1, 2.5F, -0.32F, tail);                         // 垂れ
                    b(pose, vc, light, 0, 2, -0.6F, 1, 2.5F, -0.32F, tail);
                    gem(pose, vc, light, -1, 0, 0, 1, -0.92F, age, 3);                                // 結び目のダイヤ
                    b(pose, vc, light, -1, 1, -0.87F, 0, 2, -0.32F, 0x6FD8D2);
                    star(pose, vc, 0.5F, -0.5F, -1.0F, age, 3);
                }
                case "apron" -> {
                    // 腰ひも（前と横）、後ろの蝶結び、スカートの前の面に沿う前掛け（ポケットと、すその1ピクセルおきのフリル）。
                    // 整数ピクセルの箱
                    b(pose, vc, light, -4, -3, -2.5F, 4, -2, -2, c);
                    b(pose, vc, light, -4, -3, -2, -3.5F, -2, 2, c);
                    b(pose, vc, light, 3.5F, -3, -2, 4, -2, 2, c);
                    b(pose, vc, light, -2, -4, 2, 2, -2, 2.5F, c);                                    // 後ろの蝶結び
                    b(pose, vc, light, -1, -2, 2, 0, 1, 2.4F, c);
                    pose.popPose();
                    pose.pushPose();
                    getParentModel().toSkirtFront(pose);
                    int frill = mix(c, 0x000000, 0.08F);
                    b(pose, vc, light, -3, 0, -0.8F, 3, 4, -0.3F, c);
                    b(pose, vc, light, -1, 1, -0.9F, 1, 2, -0.8F, mix(c, 0x000000, 0.12F));          // ポケット
                    for (int i = 0; i < 6; i++) {
                        b(pose, vc, light, -3 + i, 4, -0.8F, -2 + i, i % 2 == 0 ? 5 : 4.5F, -0.3F, frill);
                    }
                }
                // ---- 手（つづき）
                case "lantern" -> {
                    // 手から下げたランタン（下は +z）。吊り輪・屋根・四隅の柱・台は染めた色、ガラスの中に灯る火
                    // （いつも明るく見える）。少し揺れる。整数ピクセルの箱
                    int full = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
                    b(pose, vc, light, -0.5F, 0, -0.5F, 0.5F, 1, 1, dark);                           // 吊り輪
                    pose.pushPose();
                    pose.translate(0, 0.5F * P, 1 * P);
                    pose.mulPose(Axis.XP.rotationDegrees(6 * Mth.sin(age * 0.09F)));
                    b(pose, vc, light, -1.5F, -1.5F, 0, 1.5F, 1.5F, 1, c);                          // 屋根
                    FxDraw.texBox(pose, vc, -1 * P, -1 * P, 1 * P, 1 * P, 1 * P, 3 * P, full, 0xFFD27A, 255);       // ガラス
                    FxDraw.texBox(pose, vc, -0.5F * P, -0.5F * P, 1.5F * P, 0.5F * P, 0.5F * P, 2.5F * P, full, 0xFFF6CC, 255);   // 火
                    for (float[] q : new float[][] {{-1.5F, -1.5F}, {1, -1.5F}, {-1.5F, 1}, {1, 1}}) {
                        b(pose, vc, light, q[0], q[1], 1, q[0] + 0.5F, q[1] + 0.5F, 3, c);            // 柱
                    }
                    b(pose, vc, light, -1.5F, -1.5F, 3, 1.5F, 1.5F, 3.5F, c);                        // 台
                    pose.popPose();
                }
                case "broom" -> {
                    // 魔女のほうき（上は -z）: 木の柄と頭の握り、染めた色の結び目2本。穂は束ねて先へ広がり、
                    // 毛先は1ピクセルずつ不ぞろい（筋の模様は柄の向き）。整数ピクセルの箱
                    int wood = 0x8A6440, woodDark = 0x6E4E30, bristle = 0xD9B860, bristle2 = 0xC9A44E;
                    b(pose, vc, light, -0.5F, 0, -13, 0.5F, 1, 5, wood);
                    b(pose, vc, light, -1, -0.5F, -14, 1, 1.5F, -13, woodDark);
                    b(pose, vc, light, -1, -0.5F, 4, 1, 1.5F, 5, c);
                    VertexConsumer st = strands(buffers);
                    bz(pose, st, light, -1, -0.5F, 5, 1, 1.5F, 6, bristle);
                    bz(pose, st, light, -2, -1, 6, 2, 2, 8, bristle);
                    bz(pose, st, light, -2, -1.5F, 8, 2, 2.5F, 10, bristle2);
                    bz(pose, st, light, -2, -1, 10, -1, 0, 10.5F, bristle2);                          // 不ぞろいな毛先
                    bz(pose, st, light, 0, 0, 10, 1, 1, 11, bristle2);
                    bz(pose, st, light, 1, 1, 10, 2, 2, 10.5F, bristle2);
                    bz(pose, st, light, -1, 1.5F, 10, 0, 2.5F, 10.5F, bristle2);
                    VertexConsumer band = grain(buffers);
                    b(pose, band, light, -2.25F, -1.25F, 6.5F, 2.25F, 2.25F, 7, c);                   // 穂の上の結び目
                }
                default -> {
                }
            }
        }
    }

    /**
     * 上位の装甲板のエネルギーシールド: 体の部位の一部を、少し外側から透けて光る殻で覆う（頭は覆わない）。殻は部位ごとに、その部位の
     * 動きに合わせて描くので、手足が動いてもずれない。Mk2 は胴と両肩（上腕）、Mk3 はさらに前腕・腰・太ももまで覆う。
     * 模様は流れる（Mk2 は菫の六角の格子、Mk3 はコラプサーの橙の光の筋）。ふだんはかすかに光り、攻撃を受けた瞬間に明るく瞬く。
     * 装甲の部品は Mk1 のまま。
     */
    final class ArmorShield extends RenderLayer<RuinAndroid, AndroidModel> {
        /** 殻を部位の箱からどれだけ外へ出すか（画素）。 */
        private static final float GAP = 0.7F;

        /** 覆う部位: 変形・箱（画素。部位の模型の箱と同じ）・Mk3 だけか。 */
        private record Plate(java.util.function.BiConsumer<AndroidModel, PoseStack> to, float x0, float y0, float z0, float x1, float y1, float z1,
                             boolean collapsarOnly) {}

        private static final Plate[] PLATES = {
                new Plate(AndroidModel::toTorso, -3, -8, -1.5F, 3, 0, 1.5F, false),                       // 胴
                new Plate((m, p) -> m.toArm(p, true), -1, -0.5F, -1, 1, 4.5F, 1, false),                  // 左の上腕
                new Plate((m, p) -> m.toArm(p, false), -1, -0.5F, -1, 1, 4.5F, 1, false),                 // 右の上腕
                new Plate(AndroidModel::toLeftForearm, -1, 0, -1, 1, 5, 1, true),                         // 左の前腕
                new Plate(AndroidModel::toRightForearm, -1.5F, 0, -1.5F, 1.5F, 5, 1.5F, true),            // 右の前腕（籠手）
                new Plate(AndroidModel::toHips, -3.5F, -3, -2, 3.5F, 0, 2, true),                         // 腰
                new Plate((m, p) -> m.toLeg(p, true), -1.5F, 0, -1.5F, 1.5F, 6, 1.5F, true),              // 左の太もも
                new Plate((m, p) -> m.toLeg(p, false), -1.5F, 0, -1.5F, 1.5F, 6, 1.5F, true),             // 右の太もも
        };

        ArmorShield(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            var chest = android.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
            var tier = io.github.genichimaruo.singulo.android.AndroidArmorPlateItem.tierOf(chest);
            if (chest.isEmpty() || tier == io.github.genichimaruo.singulo.android.AndroidArmorPlateItem.Tier.MK1 || !android.printed()) {
                return;
            }
            boolean collapsar = tier == io.github.genichimaruo.singulo.android.AndroidArmorPlateItem.Tier.MK3;
            float hit = android.hurtTime > 0 ? (android.hurtTime - partialTick) / Math.max(1, android.hurtDuration) : 0;
            float pulse = 0.85F + 0.15F * Mth.sin(age * (collapsar ? 0.11F : 0.07F));
            float strength = Mth.clamp((collapsar ? 0.5F : 0.4F) * pulse + 0.7F * Math.max(0, hit), 0, 1);
            int rgb = tier.tint;
            int shade = (int) (((rgb >> 16) & 0xFF) * strength) << 16 | (int) (((rgb >> 8) & 0xFF) * strength) << 8
                    | (int) ((rgb & 0xFF) * strength);
            float scroll = age * (collapsar ? 0.012F : 0.006F);
            var vc = new ScrolledUv(GlowDepth.additive(buffers).getBuffer(collapsar ? GlowDepth.ARMOR_COLLAPSAR : GlowDepth.ARMOR_HEX),
                    scroll % 1F, (collapsar ? scroll * 0.35F : scroll) % 1F);
            AndroidModel m = getParentModel();
            for (Plate plate : PLATES) {
                if (plate.collapsarOnly() && !collapsar) continue;
                pose.pushPose();
                plate.to().accept(m, pose);
                float g = GAP;
                FxDraw.texBox(pose, vc, (plate.x0() - g) / 16F, (plate.y0() - g) / 16F, (plate.z0() - g) / 16F,
                        (plate.x1() + g) / 16F, (plate.y1() + g) / 16F, (plate.z1() + g) / 16F, light, shade, 255);
                pose.popPose();
            }
        }
    }

    /** 絵の位置を (u, v) だけずらして書く入れ物。 */
    private record ScrolledUv(VertexConsumer inner, float u, float v) implements VertexConsumer {
        @Override public VertexConsumer vertex(double x, double y, double z) { inner.vertex(x, y, z); return this; }
        @Override public VertexConsumer color(int red, int green, int blue, int alpha) { inner.color(red, green, blue, alpha); return this; }
        @Override public VertexConsumer uv(float x, float y) { inner.uv(x + u, y + v); return this; }
        @Override public VertexConsumer overlayCoords(int x, int y) { inner.overlayCoords(x, y); return this; }
        @Override public VertexConsumer uv2(int x, int y) { inner.uv2(x, y); return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { inner.normal(x, y, z); return this; }
        @Override public void endVertex() { inner.endVertex(); }
        @Override public void defaultColor(int red, int green, int blue, int alpha) { inner.defaultColor(red, green, blue, alpha); }
        @Override public void unsetDefaultColor() { inner.unsetDefaultColor(); }
    }

    /** エンチャントした装甲板の光沢（防具と同じ光沢を、装甲の部品だけに重ねる）。 */
    final class ArmorGlint extends RenderLayer<RuinAndroid, AndroidModel> {
        ArmorGlint(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            if (android.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).hasFoil()) {
                getParentModel().renderArmor(pose, buffers.getBuffer(RenderType.armorEntityGlint()), light, OverlayTexture.NO_OVERLAY);
            }
        }
    }

    /** 透きとおって光る刃。前触れのあいだは強く光る。 */
    /**
     * 光の鞭。柄の先から、動きに合わせた曲線で描く（待機: 床へ垂れる、振りかぶり: 頭の後ろ、打ち込み: 前へ伸びて波打つ、
     * 絡め取り: 相手まで張る、叩きつけ: 頭上で回してから床へ）。叩きつけの衝撃波も描く。
     */
    final class Whip extends RenderLayer<RuinAndroid, AndroidModel> {
        Whip(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            AndroidModel m = getParentModel();
            if (m.whipHandle == null || !(android instanceof WhipAndroid whip) || android.weaponStowed()) {
                return;
            }
            if (inGui) {
                hangInGui(pose, m, age, buffers);
                return;
            }
            Vec3 camera = entityRenderDispatcher.camera.getPosition();
            pose.pushPose();
            m.toWhip(pose);
            org.joml.Vector3f h = pose.last().pose().transformPosition(new org.joml.Vector3f());
            pose.popPose();
            Vec3 hand = new Vec3(h.x, h.y, h.z);
            Vec3 origin = android.getPosition(partialTick).subtract(camera);
            float bodyYaw = Mth.rotLerp(partialTick, android.yBodyRotO, android.yBodyRot);
            Vec3 fwd = Vec3.directionFromRotation(0, bodyYaw);
            Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 up = new Vec3(0, 1, 0);
            int state = android.state();
            float t = android.stateTime(partialTick);
            Vec3 end;
            Vec3 ctrl;
            float wave = 0;
            float tension = 0;
            switch (state) {
                case WhipAndroid.STATE_LASH_WINDUP -> {
                    float k = Mth.clamp(t / 6, 0, 1);
                    end = origin.add(up.scale(2.2 + 0.4 * k)).subtract(fwd.scale(1.2 + 0.6 * k));
                    ctrl = hand.add(up.scale(0.7)).subtract(fwd.scale(0.4));
                    wave = 0.12F;
                }
                case WhipAndroid.STATE_LASH, WhipAndroid.STATE_BIND -> {
                    Entity linked = whip.linked();
                    if (state == WhipAndroid.STATE_BIND && linked != null && t >= WhipAndroid.BIND_THROW) {
                        end = linked.getPosition(partialTick).add(0, linked.getBbHeight() * 0.55, 0).subtract(camera);
                        ctrl = hand.lerp(end, 0.5).add(0, -0.15, 0);
                        tension = 1;
                        wave = 0.05F;
                    } else {
                        if (state == WhipAndroid.STATE_BIND) {
                            Entity aim = whip.bindAim();
                            Vec3 tip = origin.add(fwd.scale(whip.bindReach())).add(up);
                            if (aim != null && whip.distanceTo(aim) <= whip.bindReach() + aim.getBbWidth() / 2) {
                                tip = aim.getPosition(partialTick).subtract(camera).add(0, aim.getBbHeight() * .55, 0);
                            }
                            double extension = Mth.smoothstep(Mth.clamp(t / WhipAndroid.BIND_THROW, 0, 1));
                            end = origin.add(fwd.scale(.6)).add(up).lerp(tip, extension);
                        } else {
                            float full = (float) whip.reach();
                            float reach = t < 2 ? Mth.lerp(t / 2, 0.6F, full)
                                    : t < 4 ? full : Mth.lerp(Mth.clamp((t - 4) / 5, 0, 1), full, 1.2F);
                            end = origin.add(fwd.scale(reach)).add(up);
                        }
                        ctrl = hand.lerp(end, 0.4).add(up.scale(0.6 * (1 - Mth.clamp(t / 3, 0, 1))));
                        wave = 0.35F * (1 - Mth.clamp(t / 8, 0, 1));
                    }
                }
                case WhipAndroid.STATE_CRACK -> {
                    float u = 1 - (1 - Mth.clamp(t / 2, 0, 1)) * (1 - Mth.clamp(t / 2, 0, 1));
                    double a = Math.toRadians(Mth.lerp(u, 70, -70));
                    Vec3 dir = fwd.scale(Math.cos(a)).add(side.scale(Math.sin(a)));
                    end = origin.add(dir.scale(2.8)).add(up.scale(0.9));
                    ctrl = hand.lerp(end, 0.5).add(side.scale(0.4 * (1 - u)));
                    wave = 0.15F;
                }
                case WhipAndroid.STATE_SLAM_WINDUP -> {
                    double a = age * 1.4;
                    end = origin.add(up.scale(2.9)).add(fwd.scale(Math.cos(a) * 1.5)).add(side.scale(Math.sin(a) * 1.5));
                    ctrl = hand.add(up.scale(0.8));
                    wave = 0.08F;
                }
                case WhipAndroid.STATE_SLAM -> {
                    float u = 1 - (1 - Mth.clamp(t / 2, 0, 1)) * (1 - Mth.clamp(t / 2, 0, 1));
                    float back = Mth.clamp((t - 9) / 5, 0, 1);
                    end = origin.add(fwd.scale(Mth.lerp(u, -0.5F, 3.3F) * (1 - back) + 0.4 * back))
                            .add(up.scale(Mth.lerp(u, 2.9F, 0.05F)));
                    ctrl = hand.lerp(end, 0.5).add(up.scale(0.5 * (1 - u)));
                    wave = 0.1F;
                    shockwave(origin, fwd, side, t, age, buffers);
                }
                default -> {
                    // 床へ垂れて、少し後ろへ引きずる
                    Vec3 ground = new Vec3(hand.x, origin.y + 0.03, hand.z).subtract(fwd.scale(0.25));
                    float sway = Mth.sin(age * 0.08F) * 0.06F;
                    end = ground.subtract(fwd.scale(0.9)).add(side.scale(0.25 + sway));
                    ctrl = new Vec3(hand.x, origin.y + 0.15, hand.z).add(side.scale(sway));
                    wave = 0.03F;
                }
            }
            // 光は足し合わせで描く（深度を書かないので、交差した板どうしが隠し合ってちらつかない）
            drawWhip(hand, ctrl, end, side, wave, tension, age, AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW),
                    android.active() || RuinAndroid.charging(state) ? 1F : 0.4F);
        }

        /**
         * 画面の中の姿（インベントリの全身）: 世界の座標やカメラは使えないので、体の座標のまま、床へ垂れた形で描く。
         * 体の座標は下が +y・前が -z で、足もとは y = 1.501、長さはブロックを SCALE で割った値。
         */
        private void hangInGui(PoseStack pose, AndroidModel m, float age, MultiBufferSource buffers) {
            PoseStack local = new PoseStack();
            m.toWhip(local);
            org.joml.Vector3f h = local.last().pose().transformPosition(new org.joml.Vector3f());
            Vec3 hand = new Vec3(h.x, h.y, h.z);
            double floor = 1.501 - 0.03 / SCALE;
            Vec3 back = new Vec3(0, 0, 1 / SCALE);                  // 後ろ（ブロック1つ分）
            Vec3 side = new Vec3(hand.x < 0 ? -1 / SCALE : 1 / SCALE, 0, 0);   // 持つ手の側
            float sway = Mth.sin(age * 0.08F) * 0.06F;
            Vec3 end = new Vec3(hand.x, floor, hand.z).add(back.scale(1.15)).add(side.scale(0.25 + sway));
            Vec3 ctrl = new Vec3(hand.x, 1.501 - 0.15 / SCALE, hand.z).add(side.scale(sway));
            PoseStack.Pose last = pose.last();
            VertexConsumer vc = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
            int n = 20;
            Vec3 prev = hand;
            for (int i = 1; i <= n; i++) {
                float s = (float) i / n;
                Vec3 p = hand.scale((1 - s) * (1 - s)).add(ctrl.scale(2 * (1 - s) * s)).add(end.scale(s * s));
                float width = Mth.lerp(s, 0.075F, 0.035F) / SCALE;
                FxDraw.beam(last, vc, prev, p, width * 1.8F, variant.accent, 150);
                FxDraw.beam(last, vc, prev, p, width * 0.55F, 0xFFFFFF, 235);
                prev = p;
            }
        }

        /** 柄の先 from から end まで、二次曲線に波を足した鞭。 */
        private void drawWhip(Vec3 from, Vec3 ctrl, Vec3 end, Vec3 side, float wave, float tension, float age, VertexConsumer vc,
                              float brightness) {
            PoseStack.Pose id = new PoseStack().last();
            int n = 20;
            Vec3 prev = from;
            for (int i = 1; i <= n; i++) {
                float s = (float) i / n;
                Vec3 p = from.scale((1 - s) * (1 - s)).add(ctrl.scale(2 * (1 - s) * s)).add(end.scale(s * s));
                double w = wave * Math.sin(s * Math.PI * 3 - age * 0.9) * 4 * s * (1 - s) * (1 - tension * 0.7);
                p = p.add(side.scale(w)).add(0, w * 0.5, 0);
                float width = Mth.lerp(s, 0.075F, 0.035F);
                FxDraw.beam(id, vc, prev, p, width * 1.8F, variant.accent, (int) (150 * brightness));
                FxDraw.beam(id, vc, prev, p, width * 0.55F, 0xFFFFFF, (int) (235 * brightness));
                prev = p;
            }
        }

        /** 叩きつけの衝撃波: 床を前へ走る光の帯と、先端の光。 */
        private void shockwave(Vec3 origin, Vec3 fwd, Vec3 side, float t, float age, MultiBufferSource buffers) {
            if (t < 1) {
                return;
            }
            float front = (float) Math.min(WhipAndroid.WAVE_RANGE, 1.2 + (t - 1) * WhipAndroid.WAVE_SPEED);
            float fade = 1 - Mth.clamp((t - 10) / 4, 0, 1);
            VertexConsumer vc = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
            PoseStack.Pose id = new PoseStack().last();
            Vec3 a = origin.add(fwd.scale(1.0)).add(0, 0.05, 0);
            Vec3 b = origin.add(fwd.scale(front)).add(0, 0.05, 0);
            FxDraw.beam(id, vc, a, b, 0.55F, variant.accent, (int) (90 * fade));
            FxDraw.beam(id, vc, a, b, 0.14F, 0xFFFFFF, (int) (200 * fade));
            // 波の先: 立ち上がる光の板
            for (int k = -2; k <= 2; k++) {
                Vec3 base = b.add(side.scale(k * 0.25));
                double h = 0.5 + 0.35 * Math.abs(Math.sin(age * 1.7 + k));
                FxDraw.beam(id, vc, base, base.add(0, h * (1 - Math.abs(k) * 0.2), 0), 0.12F, variant.accent, (int) (200 * fade));
            }
        }
    }

    /** 光の刀身。柄の先から伸びる（横薙ぎで伸び、溜め突きと構えで強く光る）。足し合わせで描く。 */
    final class Saber extends RenderLayer<RuinAndroid, AndroidModel> {
        Saber(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            AndroidModel m = getParentModel();
            if (m.hilt == null || android.weaponStowed()) {
                return;
            }
            int state = android.state();
            float t = android.stateTime(partialTick);
            float len = 1.15F;
            float glow = 1F;
            if (state == SaberAndroid.STATE_SWEEP) {
                float out = t < 2 ? t / 2 : t < 5 ? 1 : 1 - Mth.clamp((t - 5) / 3, 0, 1);
                len = Mth.lerp(out, 1.15F, (float) SaberAndroid.SWEEP_REACH);
            } else if (state == SaberAndroid.STATE_THRUST_WINDUP || state == SaberAndroid.STATE_GUARD) {
                glow = 1.25F + 0.1F * Mth.sin(age * 0.25F);
            } else if (state == SaberAndroid.STATE_THRUST && t < 5) {
                len = 1.5F;
                glow = 1.3F;
            } else if (state == RuinAndroid.STATE_LOW_POWER) {
                len = 0.35F;
                glow = 0.35F;
            } else if (RuinAndroid.charging(state)) {
                len = 0.6F;
                glow = 0.5F;
            }
            // 柄の座標（+Y が刀身の向き。体の大きさ SCALE で縮んでいるので、ブロックの長さは SCALE で割る）で、
            // 四角い光の棒を2重（色の外側と白い芯）に描く。細い板と違って、どの向きから見ても途切れない
            pose.pushPose();
            m.toBlade(pose);
            m.hilt.translateAndRotate(pose);
            pose.translate(0, 3.5F / 16, 0);
            float l = len / SCALE;
            float outer = 0.045F * glow / SCALE;
            float core = 0.017F / SCALE;
            int a = (int) Math.min(255, 140 * glow);
            int c = (int) (230 * Math.min(1, glow));
            // 芯を別の描き先で先に描いてから、外側を描く（同じ描き先だと、並べ替えで芯が隠れることがある）
            glowBox(pose, AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE), -core, 0, -core, core, l + 0.08F / SCALE, core, 0xFFFFFF, c);
            glowBox(pose, AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW), -outer, 0, -outer, outer, l, outer, variant.accent, a);
            pose.popPose();
        }
    }

    /**
     * 斧型の両手斧: 長い柄（濃い金属、握りに革巻き、端に石突き）の先に、両刃の斧頭。斧頭の芯は金属で、刃は光る
     * （真ん中が広い三日月の形を、薄い光の箱を重ねて作る）。前触れのあいだは強く光る。
     */
    final class Axe extends RenderLayer<RuinAndroid, AndroidModel> {
        Axe(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            AndroidModel m = getParentModel();
            if (m.axeGrip == null || !android.printed() || android.weaponStowed()) {
                return;
            }
            int state = android.state();
            float glow = state == RuinAndroid.STATE_LOW_POWER ? 0.3F : RuinAndroid.charging(state) ? 0.5F
                    : state == AxeAndroid.STATE_CLEAVE_WINDUP || state == AxeAndroid.STATE_SLAM_WINDUP || state == AxeAndroid.STATE_LEAP
                    ? 1.3F + 0.1F * Mth.sin(age * 0.4F) : 0.85F + 0.08F * Mth.sin(age * 0.2F);
            pose.pushPose();
            m.toBlade(pose);
            m.axeGrip.translateAndRotate(pose);
            float k = 1 / SCALE;
            pose.scale(k, k, k);                       // ここからはブロックの長さで描く
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            float r = 0.028F;
            FxDraw.box(pose, body, -r, -0.42F, -r, r, 1.02F, r, light, 0x3C424E, 255);                       // 柄
            FxDraw.box(pose, body, -r - 0.006F, -0.12F, -r - 0.006F, r + 0.006F, 0.16F, r + 0.006F, light, 0x5A3E30, 255);  // 革巻き
            FxDraw.box(pose, body, -0.04F, -0.5F, -0.04F, 0.04F, -0.42F, 0.04F, light, 0x8C94A2, 255);    // 石突き
            FxDraw.box(pose, body, -0.045F, 0.78F, -0.07F, 0.045F, 1.06F, 0.07F, light, 0x6E7684, 255);   // 斧頭の芯
            FxDraw.box(pose, body, -0.035F, 1.06F, -0.035F, 0.035F, 1.14F, 0.035F, light, 0x8C94A2, 255); // 先の飾り
            VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
            // 刃: 三日月の輪郭を細かく区切り、両面の板と刃先の白い帯・縁を、互いに重ならない面だけで描く
            // （光は奥行きも書くので、同じ平面に面が重なるとちらつく）
            PoseStack.Pose p = pose.last();
            int a = (int) Math.min(255, 150 * glow);
            int edge = (int) Math.min(255, 210 * glow);
            int n = 12;
            float h = 0.5F, y0 = 0.68F, inner = 0.05F, w = 0.018F, band = 0.025F;
            for (int side = -1; side <= 1; side += 2) {
                for (int j = 0; j < n; j++) {
                    float ya = y0 + h * j / n, yb = y0 + h * (j + 1) / n;
                    float ra = side * (inner + bladeReach(j / (float) n)), rb = side * (inner + bladeReach((j + 1) / (float) n));
                    float ea = ra + side * band, eb = rb + side * band;
                    for (float x = -w; x <= w; x += 2 * w) {
                        glowQuad(p, fx, x, ya, side * inner, x, yb, side * inner, x, yb, rb, x, ya, ra, variant.accent, a);
                        glowQuad(p, fx, x, ya, ra, x, yb, rb, x, yb, eb, x, ya, ea, 0xFFFFFF, edge);
                    }
                    glowQuad(p, fx, -w, ya, ea, w, ya, ea, w, yb, eb, -w, yb, eb, 0xFFFFFF, edge);   // 刃先の縁
                }
            }
            pose.popPose();
        }
    }

    /** 斧の刃の張り出し（柄の向きの位置 0〜1。真ん中が広く、上下の端が少し後ろへ反る三日月）。 */
    private static float bladeReach(float s) {
        return 0.06F + 0.27F * Mth.sin(Mth.PI * s);
    }

    /** 足し合わせの光の四角形（表裏の両方の向きで描く）。 */
    private static void glowQuad(PoseStack.Pose p, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1,
                                 float x2, float y2, float z2, float x3, float y3, float z3, int rgb, int alpha) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        vc.vertex(p.pose(), x0, y0, z0).color(r, g, b, alpha).endVertex();
        vc.vertex(p.pose(), x1, y1, z1).color(r, g, b, alpha).endVertex();
        vc.vertex(p.pose(), x2, y2, z2).color(r, g, b, alpha).endVertex();
        vc.vertex(p.pose(), x3, y3, z3).color(r, g, b, alpha).endVertex();
        vc.vertex(p.pose(), x3, y3, z3).color(r, g, b, alpha).endVertex();
        vc.vertex(p.pose(), x2, y2, z2).color(r, g, b, alpha).endVertex();
        vc.vertex(p.pose(), x1, y1, z1).color(r, g, b, alpha).endVertex();
        vc.vertex(p.pose(), x0, y0, z0).color(r, g, b, alpha).endVertex();
    }

    /** ビット型の短剣: 短い柄と鍔、光の刃（白い芯と菫の外側）。 */
    final class Dagger extends RenderLayer<RuinAndroid, AndroidModel> {
        Dagger(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            AndroidModel m = getParentModel();
            if (m.daggerGrip == null || !android.printed() || android.weaponStowed()) {
                return;
            }
            int state = android.state();
            float glow = state == RuinAndroid.STATE_LOW_POWER ? 0.3F : RuinAndroid.charging(state) ? 0.5F
                    : state == BitAndroid.STATE_STAB ? 1.3F : 0.9F;
            float len = state == RuinAndroid.STATE_LOW_POWER ? 0.12F : 0.42F;
            pose.pushPose();
            m.toBlade(pose);
            m.daggerGrip.translateAndRotate(pose);
            float k = 1 / SCALE;
            pose.scale(k, k, k);
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            FxDraw.box(pose, body, -0.022F, -0.12F, -0.022F, 0.022F, 0.06F, 0.022F, light, 0x2C345C, 255);
            FxDraw.box(pose, body, -0.07F, 0.06F, -0.018F, 0.07F, 0.09F, 0.018F, light, 0x8C94B8, 255);
            float outer = 0.03F * glow;
            // 白い芯を別の描き先で先に描き終える（外側と同じ描き先だと、並べ替えで外側が先に奥行きを書き、芯が隠れる）
            glowBox(pose, AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE), -0.01F, 0.095F, -0.005F, 0.01F, 0.11F + len, 0.005F, 0xFFFFFF,
                    (int) (230 * Math.min(1, glow)));
            glowBox(pose, AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW), -outer, 0.09F, -0.008F - outer * 0.4F, outer, 0.09F + len,
                    0.008F + outer * 0.4F, variant.accent, (int) Math.min(255, 150 * glow));
            pose.popPose();
        }
    }

    /**
     * 射撃型の銃: ふだんは右手の片手持ちの小型銃（白い外装に水緑の光の線）と、腰の後ろに斜めに掛けたたたんだレールガン。
     * レールガンを出すと、背中のレールガンの部品（機関部・握り・銃床・2本のレール・光る芯・3つのコイル・照準・銃口）が
     * 順に弧を描いて手元へ飛び、そのまま組み上がる（飛んでいる間は光る）。溜めの間はレールの間とコイルが光り、しまうときは逆に背中へ戻る。
     */
    final class Gun extends RenderLayer<RuinAndroid, AndroidModel> {
        /**
         * レールガンの部品: 箱（画素の単位。+X が銃口、+Y が下（握りの側）、+Z が背負ったときの外側）・色・塗り方・飛び始める tick。
         * 塗り方は 0 がふつうの色、1 が光る水緑、2 が白っぽく光る水緑、3〜5 が順に脈打つコイルの帯。
         */
        private record Part(float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int tone, int delay) {
        }

        /** 部品にくっついたぼんやりした光（部品といっしょに動く）。coil はどのコイルの脈に合わせるか（-1 は脈打たない）。 */
        private record Halo(int anchor, float x0, float y0, float z0, float x1, float y1, float z1, int alpha, int coil) {
        }

        private static final int WHITE = 0xE6EAF0, DARK = 0x363C4C, LIGHT = 0xCDD3DE;
        private static final int SOLID = 0, ACCENT = 1, HOT = 2, BAND = 3;
        /** 小型銃の大きさ（握りを中心に）。 */
        private static final float PISTOL_SCALE = 1.3F;
        /** 小型銃の銃身の軸の高さ（画素。上が負）。 */
        private static final float PISTOL_AXIS = 0.42F;
        /** 背中の留め具の位置（銃の長さの向き）。留め具は背中に残る。 */
        private static final float[] CLAMPS = {-2.6F, 4.5F};
        /** 部品が背中から手元へ飛ぶのにかかる tick。 */
        private static final float FLIGHT = 6;
        /** 銃の画素の座標から握りの座標へ: 銃口（+X）が握りの +Y、下（+Y）が握りの +Z、外側（+Z）が握りの +X。 */
        private static final Quaternionf TO_HAND = new Quaternionf().rotationAxis(Mth.TWO_PI / 3, 0.57735F, 0.57735F, 0.57735F);
        private static final Part[] PARTS;
        private static final Halo[] HALOS;
        private static final int CORE, LENS;
        private static final int[] COILS = new int[3];

        static {
            java.util.List<Part> parts = new java.util.ArrayList<>();
            // 面がぴったり重なるとちらつくので、つながる部品は少しずつ食い込ませる
            // 機関部: 黒い芯に白い装甲板を重ね、継ぎ目に光る線と放熱の溝
            parts.add(new Part(-4.6F, -1.05F, -0.95F, 1.4F, 1.05F, 0.95F, DARK, SOLID, 0));
            parts.add(new Part(-4.3F, -1.4F, -1.3F, 1.0F, 0.45F, 1.3F, WHITE, SOLID, 0));
            parts.add(new Part(-3.9F, 0.4F, -1.1F, 0.6F, 1.25F, 1.1F, LIGHT, SOLID, 0));
            parts.add(new Part(-3.6F, 0.5F, 1.05F, 0.3F, 0.7F, 1.2F, 0, ACCENT, 0));
            parts.add(new Part(-3.6F, 0.5F, -1.2F, 0.3F, 0.7F, -1.05F, 0, ACCENT, 0));
            for (int i = 0; i < 3; i++) {
                float x = -3.4F + i * 0.9F;
                parts.add(new Part(x, -0.95F, 1.25F, x + 0.45F, 0.05F, 1.38F, DARK, SOLID, 0));
                parts.add(new Part(x, -0.95F, -1.38F, x + 0.45F, 0.05F, -1.25F, DARK, SOLID, 0));
            }
            parts.add(new Part(-3.4F, 1.0F, -0.4F, -2.5F, 2.4F, 0.4F, DARK, SOLID, 0));             // 握り
            // 銃床（上下の棒と床尾板。間を抜いて奥行きを見せる）
            parts.add(new Part(-7.9F, -1.0F, -0.5F, -4.4F, -0.45F, 0.5F, LIGHT, SOLID, 2));
            parts.add(new Part(-7.8F, 0.45F, -0.4F, -4.4F, 0.95F, 0.4F, DARK, SOLID, 2));
            parts.add(new Part(-8.5F, -1.3F, -0.7F, -7.7F, 1.3F, 0.7F, DARK, SOLID, 2));
            parts.add(new Part(-8.6F, -0.9F, -0.3F, -8.4F, 0.9F, 0.3F, 0, ACCENT, 2));
            // 上下のレールと、その間の光る芯
            parts.add(new Part(1.2F, -1.0F, -0.6F, 8.2F, -0.5F, 0.6F, DARK, SOLID, 3));
            parts.add(new Part(1.2F, 0.5F, -0.6F, 8.2F, 1.0F, 0.6F, DARK, SOLID, 3));
            CORE = parts.size();
            parts.add(new Part(1.5F, -0.3F, -0.3F, 8.1F, 0.3F, 0.3F, 0, HOT, 4));
            // 照準器
            parts.add(new Part(-2.9F, -2.0F, -0.45F, -0.3F, -1.35F, 0.45F, DARK, SOLID, 5));
            LENS = parts.size();
            parts.add(new Part(-0.35F, -1.9F, -0.3F, -0.2F, -1.5F, 0.3F, 0, HOT, 5));
            // 角形コイル（銃身を四方から囲む）
            for (int i = 0; i < 3; i++) {
                float x0 = 2.3F + i * 1.85F, x1 = x0 + 0.85F;
                int d = 6 + i;
                COILS[i] = parts.size();
                parts.add(new Part(x0, -1.5F, -1.05F, x1, -0.95F, 1.05F, WHITE, SOLID, d));
                parts.add(new Part(x0, 0.95F, -1.05F, x1, 1.5F, 1.05F, WHITE, SOLID, d));
                parts.add(new Part(x0, -1.0F, 0.55F, x1, 1.0F, 1.0F, WHITE, SOLID, d));
                parts.add(new Part(x0, -1.0F, -1.0F, x1, 1.0F, -0.55F, WHITE, SOLID, d));
                parts.add(new Part(x0 + 0.2F, -0.75F, 0.95F, x1 - 0.2F, 0.75F, 1.1F, 0, BAND + i, d));
                parts.add(new Part(x0 + 0.2F, -0.75F, -1.1F, x1 - 0.2F, 0.75F, -0.95F, 0, BAND + i, d));
            }
            // 銃口（溝を切った制退器と、光る口）
            parts.add(new Part(8.0F, -1.3F, -0.9F, 9.0F, 1.3F, 0.9F, DARK, SOLID, 9));
            parts.add(new Part(8.3F, -1.45F, -1.0F, 8.6F, 1.45F, 1.0F, LIGHT, SOLID, 9));
            int tip = parts.size();
            parts.add(new Part(8.9F, -0.45F, -0.45F, 9.1F, 0.45F, 0.45F, 0, HOT, 9));
            PARTS = parts.toArray(Part[]::new);
            HALOS = new Halo[]{
                    new Halo(CORE, 1.55F, -0.42F, -0.5F, 7.95F, 0.42F, 0.5F, 130, -1),
                    new Halo(COILS[0], 2.25F, -1.6F, -1.15F, 3.2F, 1.6F, 1.15F, 90, 0),
                    new Halo(COILS[1], 4.1F, -1.6F, -1.15F, 5.05F, 1.6F, 1.15F, 90, 1),
                    new Halo(COILS[2], 5.95F, -1.6F, -1.15F, 6.9F, 1.6F, 1.15F, 90, 2),
                    new Halo(tip, 8.95F, -0.7F, -0.7F, 9.4F, 0.7F, 0.7F, 150, -1),
            };
        }

        Gun(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            AndroidModel m = getParentModel();
            if (m.gunGrip == null || !(android instanceof GunnerAndroid gun) || !android.printed()) {
                return;
            }
            int state = android.state();
            float t = android.stateTime(partialTick);
            boolean rail = GunnerAndroid.railOut(state);
            float glow = state == RuinAndroid.STATE_LOW_POWER ? 0.3F : RuinAndroid.charging(state) ? 0.5F : 0.85F + 0.1F * Mth.sin(age * 0.2F);
            org.joml.Matrix4f back = stowedFrame(pose, m), hand = null;
            float atHip = gun.pistolHolster(partialTick);
            org.joml.Matrix4f holster = null;
            if (atHip > 0) {
                pose.pushPose();
                m.toHips(pose);
                pose.translate(-4.6F / 16, -1.2F / 16, 0.2F / 16);
                pose.mulPose(new Quaternionf().setFromNormalized(new org.joml.Matrix3f(0, 1, 0, 0, 0, 1, 1, 0, 0)));
                float s = PISTOL_SCALE / SCALE / 18;
                pose.scale(s, s, s);
                pose.translate(-0.6F, 0, 0);
                holster = new org.joml.Matrix4f(pose.last().pose());
                if (atHip == 1) pistol(pose, buffers, light, glow, age, 0, -1, 0);
                pose.popPose();
                if (!rail && atHip == 1) {
                    railgun(pose, buffers, light, android, state, t, age, glow, back, null);
                    return;
                }
            }
            pose.pushPose();
            m.toBlade(pose);
            m.gunGrip.translateAndRotate(pose);
            float k = 1 / SCALE;
            pose.scale(k, k, k);
            Vec3 origin = android.getPosition(partialTick);
            // 射撃型の仕草（リロード・一回し）の効き（0〜1。構えていない間だけ。始めと終わりはなめらかに）
            int kind = android.gesture();
            boolean reloading = kind == GunnerAndroid.GESTURE_RELOAD;
            boolean inspecting = kind == GunnerAndroid.GESTURE_INSPECT && state == RuinAndroid.STATE_IDLE;
            float gestureTime = android.gestureTime(partialTick), gesture = 0;
            if (state == RuinAndroid.STATE_IDLE && (reloading || kind == GunnerAndroid.GESTURE_TWIRL)) {
                gesture = ease(Math.min(gestureTime / 5, (RuinAndroid.GESTURE_TICKS - gestureTime) / 5));
            }
            if (inspecting) gesture = AndroidModel.inspectionPose(gestureTime);
            if (atHip < 1) {
                pose.pushPose();
                pose.scale(PISTOL_SCALE, PISTOL_SCALE, PISTOL_SCALE);
                boolean firing = state == GunnerAndroid.STATE_SHOT && gun.shotFlash() > 0;
                float aiming = firing ? 1 : gun.pistolAim(partialTick);
                if (aiming < 1) {
                    // 射撃を終えたときだけ銃口を下ろす。持ち替えや待機の切り替わりでは同じ向きを保つ。
                    float yaw = Mth.rotLerp(partialTick, android.yBodyRotO, android.yBodyRot) * Mth.DEG_TO_RAD;
                    Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
                    Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
                    Vec3 rel = fwd.scale(0.45).add(right.scale(0.25));
                    if (gesture > 0) {
                        // 仕草の間: リロードは胸の前で少し上向きに、一回しは前へ向けて回したあと、銃口を真上へ立てる
                        Vec3 at = reloading || inspecting ? new Vec3(0, 1.1, 0).add(fwd.scale(1.2)).subtract(right.scale(0.4))
                                : new Vec3(0, 1.1, 0).add(fwd.scale(1.5)).add(right.scale(0.4)).lerp(
                                new Vec3(0, 3.2, 0).add(fwd.scale(0.3)).add(right.scale(1.0)), ease((gestureTime - 13) / 5));
                        rel = rel.lerp(at, gesture);
                    }
                    aimToward(pose, rel, -0.025F, 90, 1 - aiming);
                }
                if (aiming > 0) {
                    // 発射光が見えている間は、その弾を撃った位置に向ける。
                    aimToward(pose, (firing ? gun.shotAt() : gun.aim(partialTick)).subtract(origin), -0.025F, firing ? 180 : 70, aiming);
                }
                // 銃の画素の座標へ（銃身の軸を z = -0.025、握りを手の中に）
                float p = 1 / 18F;
                pose.translate(0, 0, -0.025F);
                pose.mulPose(TO_HAND);
                pose.scale(p, p, p);
                pose.translate(0, PISTOL_AXIS, 0);
                if (gesture > 0 && kind == GunnerAndroid.GESTURE_TWIRL) {
                    // 一回し: 用心金に掛けた指を軸に、銃を2回転させる
                    float spin = ease((gestureTime - 1) / 12);
                    pose.translate(1.2F, 1.0F, 0);
                    pose.mulPose(Axis.ZP.rotation(-Mth.TWO_PI * 2 * spin));
                    pose.translate(-1.2F, -1.0F, 0);
                }
                float flash = Mth.clamp((gun.shotFlash() - partialTick) / GunnerAndroid.FLASH, 0, 1);
                if (atHip > 0) push(pose, pistolTransfer(pose.last().pose(), holster, atHip));
                pistol(pose, buffers, light, glow, age, flash, reloading && gesture > 0 ? gestureTime : -1,
                        inspecting ? AndroidModel.magazineOut(gestureTime) : 0);
                if (!rail) rememberMuzzle(pose, android, 4.7F, -PISTOL_AXIS, 0);
                if (atHip > 0) pose.popPose();
                pose.popPose();
            }
            if (rail) {
                if (state != GunnerAndroid.STATE_RAIL_ASSEMBLE || t > 8) {
                    // しまう間も、部品が背中へ戻り終わるまでは狙いの向きのまま（撃った向きから急に向きが変わらない）
                    aimToward(pose, gun.railTo(partialTick).subtract(origin), -0.045F, 180, switch (state) {
                        case GunnerAndroid.STATE_RAIL_ASSEMBLE -> ease((t - 8) / 8);
                        case GunnerAndroid.STATE_RAIL_STOW -> 1 - ease((t - 7) / 3);
                        default -> 1;
                    });
                }
                // 銃の画素の座標へ（銃身の軸を z = -0.045、握りを手の中に）
                float p = 1 / 16F;
                pose.translate(0, 0, -0.045F);
                pose.mulPose(TO_HAND);
                pose.scale(p, p, p);
                pose.translate(2.95F, 0, 0);
                hand = new org.joml.Matrix4f(pose.last().pose());
                rememberMuzzle(pose, android, 9.1F, 0, 0);
            }
            pose.popPose();
            railgun(pose, buffers, light, android, state, t, age, glow, back, hand);
        }

        /**
         * 銃身（+Y、銃身の軸は z = axisZ）を、狙いの点 rel（体の原点から）へぴったり向ける（手首で合わせる）。
         * 腕の向きで大まかに狙い、残りの差を手首で埋めるので、射線と銃の向きがそろう。曲げは maxDeg 度まで、k の割合で。
         */
        private void aimToward(PoseStack pose, Vec3 rel, float axisZ, float maxDeg, float k) {
            org.joml.Vector3f v = base.transformPosition(new org.joml.Vector3f((float) rel.x, (float) rel.y, (float) rel.z), new org.joml.Vector3f());
            new org.joml.Matrix4f(pose.last().pose()).invert().transformPosition(v);
            v.sub(0, 0, axisZ);
            if (v.lengthSquared() < 1e-6F || k <= 0) {
                return;
            }
            v.normalize();
            Quaternionf q = new Quaternionf().rotationTo(0, 1, 0, v.x, v.y, v.z);
            float angle = (float) Math.acos(Mth.clamp(v.y, -1, 1));
            float limit = maxDeg * Mth.DEG_TO_RAD;
            float amount = k * (angle > limit ? limit / angle : 1);
            if (amount < 1) {
                q = new Quaternionf().slerp(q, amount);
            }
            pose.translate(0, 0, axisZ);
            pose.mulPose(q);
            pose.translate(0, 0, -axisZ);
        }

        /** Rigid transfer between two scaled model frames, including the frame right before seating. */
        private static org.joml.Matrix4f pistolTransfer(org.joml.Matrix4f hand, org.joml.Matrix4f hip, float progress) {
            var at = hand.getTranslation(new org.joml.Vector3f()).lerp(hip.getTranslation(new org.joml.Vector3f()), progress);
            var rotation = hand.getUnnormalizedRotation(new Quaternionf()).slerp(hip.getUnnormalizedRotation(new Quaternionf()), progress);
            var scale = hand.getScale(new org.joml.Vector3f()).lerp(hip.getScale(new org.joml.Vector3f()), progress);
            return new org.joml.Matrix4f().translationRotateScale(at, rotation, scale);
        }

        /** 腰の後ろ（後ろ髪の下）に、銃口側（体の左）を少し上げて斜めに掛けたレールガンの、画素の座標の変形。 */
        private org.joml.Matrix4f stowedFrame(PoseStack pose, AndroidModel m) {
            pose.pushPose();
            m.toTorso(pose);
            float p = 1 / 16F;
            pose.translate(0, -1.9F * p, 2.85F * p);
            pose.mulPose(Axis.ZP.rotationDegrees(-14));
            pose.scale(p, p, p);
            org.joml.Matrix4f frame = new org.joml.Matrix4f(pose.last().pose());
            pose.popPose();
            return frame;
        }

        /** 部品の、背中から手元への進み（0 は背中、1 は手元）。 */
        private static float progress(int state, float t, int delay) {
            return switch (state) {
                case GunnerAndroid.STATE_RAIL_ASSEMBLE -> Mth.clamp((t - delay) / FLIGHT, 0, 1);
                case GunnerAndroid.STATE_RAIL_CHARGE, GunnerAndroid.STATE_RAIL_FIRE -> 1;
                case GunnerAndroid.STATE_RAIL_STOW -> 1 - Mth.clamp((t - (9 - delay) * 0.35F) / 4F, 0, 1);   // 銃口側から順に、7 tick ほどで戻り終わる
                default -> 0;
            };
        }

        /** 飛んでいる部品が回り込む、体の軸からの距離（ブロック）。胴と腕を避けて、体の外側を通る。 */
        private static final float CLEARANCE = 0.55F;

        /**
         * 飛んでいる部品の変形: 部品の中心が、体の縦の軸のまわりを背中の側から回り込んで、背中と手元の間を進む
         * （まっすぐ進むと胴を突き抜ける）。途中は軸から CLEARANCE 以上離れ、少し上へ弧を描く。
         * 向きは背中の向きと手元の向きの間を回り、途中で少し小さくなる。
         */
        private org.joml.Matrix4f flight(org.joml.Matrix4f from, org.joml.Matrix4f to, Part p, float d) {
            float e = ease(d), arc = Mth.sin(e * Mth.PI);
            org.joml.Vector3f c = new org.joml.Vector3f((p.x0 + p.x1) / 2, (p.y0 + p.y1) / 2, (p.z0 + p.z1) / 2);
            // 体の原点の座標（縦の軸が体の中心を通る）で、軸のまわりの角度・軸からの距離・高さを、それぞれつなぐ
            org.joml.Matrix4f toBody = new org.joml.Matrix4f(base).invert();
            org.joml.Vector3f a = toBody.transformPosition(from.transformPosition(c, new org.joml.Vector3f()));
            org.joml.Vector3f b = toBody.transformPosition(to.transformPosition(c, new org.joml.Vector3f()));
            org.joml.Vector3f behind = toBody.transformDirection(from.transformDirection(0, 0, 1, new org.joml.Vector3f()));
            float angleA = (float) Math.atan2(a.x, a.z), angleB = (float) Math.atan2(b.x, b.z);
            float back = (float) Math.atan2(behind.x, behind.z);
            // 回る向きは2通り: 途中の向きが背中に近いほうを通る（体の前を横切らない）
            float turn = Mth.wrapDegrees((angleB - angleA) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            float other = turn - Math.signum(turn) * Mth.TWO_PI;
            float offTurn = Math.abs(Mth.wrapDegrees((angleA + turn / 2 - back) * Mth.RAD_TO_DEG));
            float offOther = Math.abs(Mth.wrapDegrees((angleA + other / 2 - back) * Mth.RAD_TO_DEG));
            float angle = angleA + (offOther < offTurn ? other : turn) * e;
            float radius = Mth.lerp(e, (float) Mth.length(a.x, a.z), (float) Mth.length(b.x, b.z));
            radius += Math.max(0, CLEARANCE - radius) * arc;
            org.joml.Vector3f at = new org.joml.Vector3f(Mth.sin(angle) * radius, Mth.lerp(e, a.y, b.y) + 0.3F * arc, Mth.cos(angle) * radius);
            base.transformPosition(at);
            Quaternionf q = from.getUnnormalizedRotation(new Quaternionf()).slerp(to.getUnnormalizedRotation(new Quaternionf()), e);
            float s = Mth.lerp(e, from.getScale(new org.joml.Vector3f()).x, to.getScale(new org.joml.Vector3f()).x) * (1 - 0.3F * arc);
            return new org.joml.Matrix4f().translation(at).rotate(q).scale(s).translate(-c.x, -c.y, -c.z);
        }

        /** 変形 frame で描き始める（終わったら popPose）。 */
        private static void push(PoseStack pose, org.joml.Matrix4f frame) {
            pose.pushPose();
            pose.last().pose().set(frame);
            pose.last().normal().set(frame.getUnnormalizedRotation(new Quaternionf()));
        }

        /**
         * レールガン: 部品ごとに、背中・飛んでいる途中・手元のどこかに描く。背負い物があるときは、背中に残っている部品と留め具は描かない。
         * 光る部品は昼でも光って見えるように明るさを最大で描き、まわりにぼんやりした光を重ねる。充電切れ・充電中は光が弱まる。
         */
        private void railgun(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, int state, float t, float age,
                             float glow, org.joml.Matrix4f back, org.joml.Matrix4f hand) {
            boolean onBack = !android.hasBackpack();
            float[] done = new float[PARTS.length];
            org.joml.Matrix4f[] at = new org.joml.Matrix4f[PARTS.length];
            for (int i = 0; i < PARTS.length; i++) {
                done[i] = hand == null ? 0 : progress(state, t, PARTS[i].delay);
                at[i] = done[i] <= 0 ? (onBack ? back : null) : done[i] >= 1 ? hand : flight(back, hand, PARTS[i], done[i]);
            }
            int accent = mix(mix(DARK, variant.accent, 0.35F + 0.65F * glow), 0xFFFFFF, 0.12F * glow);
            int hot = mix(accent, 0xFFFFFF, 0.35F * glow);
            // 溜め: コイルが銃床側から1つずつ灯り（stage）、撃つと消えていく。ふだんは銃床側から銃口へ、順に光が走る（wave）
            float charge = state == GunnerAndroid.STATE_RAIL_CHARGE ? Mth.clamp(t / GunnerAndroid.RAIL_CHARGE, 0, 1)
                    : state == GunnerAndroid.STATE_RAIL_FIRE ? 1 - Mth.clamp(t / GunnerAndroid.RAIL_FIRE, 0, 1) : 0;
            boolean charging = hand != null && (state == GunnerAndroid.STATE_RAIL_CHARGE || state == GunnerAndroid.STATE_RAIL_FIRE);
            float[] wave = new float[3], stage = new float[3];
            for (int i = 0; i < 3; i++) {
                wave[i] = 0.5F + 0.5F * Mth.sin(age * 0.2F - i * 1.3F);
                stage[i] = state == GunnerAndroid.STATE_RAIL_CHARGE ? Mth.clamp((t - GunnerAndroid.RAIL_STAGES[i]) / 2, 0, 1) : charge;
            }
            // 狙いを固めたら、照準器のレンズが白く点滅する
            boolean locked = state == GunnerAndroid.STATE_RAIL_CHARGE && t >= GunnerAndroid.RAIL_CHARGE - GunnerAndroid.RAIL_LOCK;
            boolean blink = locked && ((int) (age * 0.8F)) % 2 == 0;
            // 先に形（同じ描き方をまとめて描く。描き方を混ぜると、前の描き方の受け口が閉じられる）
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            if (onBack) {
                push(pose, back);
                for (float x : CLAMPS) {
                    FxDraw.box(pose, body, x - 0.6F, -0.8F, -1.6F, x + 0.6F, 0.8F, -0.9F, light, DARK, 255);   // 留め具
                }
                pose.popPose();
            }
            for (int i = 0; i < PARTS.length; i++) {
                Part p = PARTS[i];
                if (at[i] != null && p.tone == SOLID) {
                    push(pose, at[i]);
                    FxDraw.box(pose, body, p.x0, p.y0, p.z0, p.x1, p.y1, p.z1, light, p.rgb, 255);
                    pose.popPose();
                }
            }
            // 光る部品は、陰のつかない描き方で
            VertexConsumer shine = buffers.getBuffer(Shine.TYPE);
            if (onBack) {
                push(pose, back);
                for (float x : CLAMPS) {
                    glowBox(pose, shine, x - 0.65F, -0.2F, -1.5F, x + 0.65F, 0.2F, -1.0F, accent, 255);
                }
                pose.popPose();
            }
            for (int i = 0; i < PARTS.length; i++) {
                Part p = PARTS[i];
                if (at[i] == null || p.tone == SOLID) {
                    continue;
                }
                int rgb = switch (p.tone) {
                    case ACCENT -> accent;
                    case HOT -> i == LENS && blink ? 0xFFFFFF : hot;
                    default -> charging ? mix(DARK, mix(hot, 0xFFFFFF, 0.5F), 0.15F + 0.85F * stage[p.tone - BAND])
                            : mix(DARK, hot, 0.3F + 0.7F * wave[p.tone - BAND] * glow);
                };
                push(pose, at[i]);
                glowBox(pose, shine, p.x0, p.y0, p.z0, p.x1, p.y1, p.z1, rgb, 255);
                pose.popPose();
            }
            // 次にぼんやりした光
            VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
            for (Halo h : HALOS) {
                if (at[h.anchor] != null) {
                    push(pose, at[h.anchor]);
                    float k = h.coil < 0 ? 1 : charging ? stage[h.coil] : wave[h.coil];
                    glowBox(pose, fx, h.x0, h.y0, h.z0, h.x1, h.y1, h.z1, variant.accent, (int) (h.alpha * glow * k));
                    pose.popPose();
                }
            }
            // 飛んでいる部品は光に包まれている
            for (int i = 0; i < PARTS.length; i++) {
                if (done[i] > 0 && done[i] < 1) {
                    Part p = PARTS[i];
                    float g = 0.35F;
                    push(pose, at[i]);
                    glowBox(pose, fx, p.x0 - g, p.y0 - g, p.z0 - g, p.x1 + g, p.y1 + g, p.z1 + g, variant.accent, (int) (170 * (1 - done[i] * 0.6F)));
                    pose.popPose();
                }
            }
            // 溜めと発射: 灯ったコイルが光に包まれ（灯った瞬間は大きく広がる）、レールの間を光が満たしていく
            if (charge > 0 && hand != null) {
                float pulse = 0.85F + 0.15F * Mth.sin(age * (1.2F + 2F * charge));
                push(pose, hand);
                for (int i = 0; i < 3; i++) {
                    if (stage[i] <= 0) {
                        continue;
                    }
                    float x0 = 2.3F + i * 1.85F;
                    float pop = state == GunnerAndroid.STATE_RAIL_CHARGE ? Math.max(0, 1 - (t - GunnerAndroid.RAIL_STAGES[i]) / 5) : 0;
                    float g = 0.25F + 0.2F * charge + 0.6F * pop;
                    glowBox(pose, fx, x0 - g, -1.5F - g, -1.05F - g, x0 + 0.85F + g, 1.5F + g, 1.05F + g, variant.accent,
                            (int) Math.min(255, 160 * stage[i] * pulse + 90 * pop));
                }
                glowBox(pose, fx, 1.55F, -0.46F, -0.52F, 7.95F, 0.46F, 0.52F, variant.accent, (int) (200 * charge * pulse));
                if (locked) {
                    glowBox(pose, fx, -0.6F, -2.2F, -0.7F, 0.1F, -1.2F, 0.7F, blink ? 0xFFFFFF : variant.accent, blink ? 220 : 120);
                }
                pose.popPose();
            }
            // 最後に白い芯
            VertexConsumer core = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.CORE);
            if (at[CORE] != null) {
                push(pose, at[CORE]);
                glowBox(pose, core, 1.6F, -0.12F, -0.12F, 8.0F, 0.12F, 0.12F, 0xFFFFFF, (int) (160 * glow));
                pose.popPose();
            }
            if (charge > 0 && hand != null) {
                push(pose, hand);
                glowBox(pose, core, 1.6F, -0.2F, -0.2F, 9.2F, 0.2F, 0.2F, 0xFFFFFF, (int) (240 * charge));
                pose.popPose();
            }
        }

        /**
         * 片手持ちの小型銃（画素の単位。+X が銃口、+Y が下（握りの側）、+Z が横）。白い遊底に光る線、銃口の手前に脈打つコイル、
         * 握りの背に光るエネルギーの窓、握りの底にエネルギーカートリッジ。撃った直後は銃口が強く光る。
         * reload: リロード（カートリッジの交換）の仕草の tick（-1 はしていない）。空のカートリッジが抜け落ち、新しいカートリッジが
         * 飛んできて押し込まれ、握りの窓が下から満ちて、満ちた瞬間に強く光る。
         * 面がぴったり重なるとちらつくので、つながる部品は少し食い込ませる。
         */
        private void pistol(PoseStack pose, MultiBufferSource buffers, int light, float glow, float age, float flash, float reload, float inspection) {
            boolean reloading = reload >= 0;
            float fill = !reloading ? 1 : reload < GunnerAndroid.RELOAD_EJECT + 2 ? 1 - ease((reload - GunnerAndroid.RELOAD_EJECT) / 2)
                    : ease((reload - GunnerAndroid.RELOAD_INSERT - 1) / (GunnerAndroid.RELOAD_DONE - GunnerAndroid.RELOAD_INSERT - 1));
            float filled = reloading ? Math.max(0, 1 - Math.abs(reload - GunnerAndroid.RELOAD_DONE) / 4) : 0;
            int accent = mix(mix(DARK, variant.accent, 0.35F + 0.65F * glow), 0xFFFFFF, 0.12F * glow);
            int hot = mix(accent, 0xFFFFFF, Math.min(1, 0.35F * glow + 0.6F * flash));
            float wave = 0.5F + 0.5F * Mth.sin(age * 0.25F);
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            FxDraw.box(pose, body, -1.0F, -0.1F, -0.45F, 3.6F, 0.7F, 0.45F, light, DARK, 255);          // 骨組み
            FxDraw.box(pose, body, -1.3F, -0.95F, -0.55F, 3.4F, 0.0F, 0.55F, light, WHITE, 255);        // 遊底
            FxDraw.box(pose, body, -0.8F, -1.15F, -0.3F, 2.8F, -0.9F, 0.3F, light, LIGHT, 255);
            FxDraw.box(pose, body, -1.3F, -1.25F, -0.35F, -0.7F, -0.9F, 0.35F, light, DARK, 255);       // 照門
            FxDraw.box(pose, body, 3.3F, -0.75F, -0.4F, 4.6F, -0.1F, 0.4F, light, DARK, 255);           // 銃身の先
            FxDraw.box(pose, body, 3.7F, -0.95F, -0.55F, 4.1F, 0.1F, 0.55F, light, WHITE, 255);         // コイル
            FxDraw.box(pose, body, -0.7F, 0.5F, -0.4F, 0.5F, 2.8F, 0.4F, light, DARK, 255);             // 握り
            FxDraw.box(pose, body, -0.8F, 2.7F, -0.45F, 0.6F, 2.95F, 0.45F, light, LIGHT, 255);
            FxDraw.box(pose, body, 0.4F, 1.25F, -0.15F, 2.0F, 1.45F, 0.15F, light, DARK, 255);          // 用心金
            FxDraw.box(pose, body, 1.85F, 0.6F, -0.15F, 2.05F, 1.35F, 0.15F, light, DARK, 255);
            FxDraw.box(pose, body, 0.9F, 0.6F, -0.08F, 1.1F, 1.1F, 0.08F, light, LIGHT, 255);           // 引き金
            for (boolean spent : new boolean[]{false, true}) {
                if (cartridge(pose, reload, spent, inspection)) {
                    FxDraw.box(pose, body, -0.45F, 0, -0.28F, 0.25F, 1.9F, 0.28F, light, DARK, 255);         // カートリッジ
                    FxDraw.box(pose, body, -0.55F, 1.9F, -0.35F, 0.35F, 2.15F, 0.35F, light, LIGHT, 255);
                    pose.popPose();
                }
            }
            // 光る部品は、陰のつかない描き方で
            VertexConsumer shine = buffers.getBuffer(Shine.TYPE);
            int line = mix(DARK, mix(accent, 0xFFFFFF, 0.6F * filled), 0.25F + 0.75F * fill);     // リロード中は暗く、満ちると光る
            glowBox(pose, shine, -0.6F, -0.55F, 0.5F, 2.9F, -0.35F, 0.6F, line, 255);            // 光る線
            glowBox(pose, shine, -0.6F, -0.55F, -0.6F, 2.9F, -0.35F, -0.5F, line, 255);
            int band = mix(DARK, hot, 0.3F + 0.7F * wave * glow);
            glowBox(pose, shine, 3.75F, -0.7F, 0.5F, 4.05F, -0.15F, 0.6F, band, 255);
            glowBox(pose, shine, 3.75F, -0.7F, -0.6F, 4.05F, -0.15F, -0.5F, band, 255);
            glowBox(pose, shine, 4.5F, -0.6F, -0.2F, 4.7F, -0.25F, 0.2F, hot, 255);              // 銃口
            for (boolean spent : new boolean[]{false, true}) {
                if (cartridge(pose, reload, spent, inspection)) {
                    // カートリッジの光る芯（空のカートリッジは消えている）
                    int core = spent ? mix(DARK, accent, 0.15F) : accent;
                    glowBox(pose, shine, -0.3F, 0.3F, 0.26F, 0.1F, 1.6F, 0.32F, core, 255);
                    glowBox(pose, shine, -0.3F, 0.3F, -0.32F, 0.1F, 1.6F, -0.26F, core, 255);
                    pose.popPose();
                }
            }
            if (fill > 0) {
                // エネルギーの窓（下から満ちる）
                glowBox(pose, shine, -0.75F, 2.4F - 1.5F * fill, -0.2F, -0.55F, 2.4F, 0.2F, mix(accent, 0xFFFFFF, 0.6F * filled), 255);
            }
            VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
            glowBox(pose, fx, 3.65F, -1.05F, -0.65F, 4.15F, 0.2F, 0.65F, variant.accent, (int) (90 * wave * glow));
            glowBox(pose, fx, 4.55F, -0.75F - 0.3F * flash, -0.35F - 0.3F * flash, 4.95F + 0.6F * flash, -0.1F + 0.3F * flash,
                    0.35F + 0.3F * flash, variant.accent, (int) Math.min(255, 140 * glow + 110 * flash));
            glowBox(pose, fx, -0.85F, 2.5F - 1.7F * fill, -0.3F, -0.6F, 2.5F, 0.3F, variant.accent, (int) (80 * glow * fill + 150 * filled));
            if (reloading && reload < GunnerAndroid.RELOAD_INSERT + 1 && cartridge(pose, reload, false, 0)) {
                glowBox(pose, fx, -0.6F, -0.15F, -0.45F, 0.4F, 2.3F, 0.45F, variant.accent, (int) (130 * glow));   // 運ばれてくる新しいカートリッジ
                pose.popPose();
            }
        }

        /** カートリッジを握りに押し込んだときの、カートリッジの上端の高さ（画素）。 */
        private static final float CARTRIDGE_IN = 0.95F;

        /**
         * カートリッジ（上端の中央が原点）を描く位置へ変形を積む（描かないときは積まずに false）。積んだら popPose すること。
         * spent: 抜け落ちる空のカートリッジ（リロードの始めだけ見える）。そうでなければ、握りに入っているカートリッジ
         * （リロード中は、左手の側から飛んできて、握りの下で向きをそろえ、下から押し込まれる）。
         */
        private static boolean cartridge(PoseStack pose, float reload, boolean spent, float inspection) {
            float x = 0, y = CARTRIDGE_IN, z = 0, turn = 0, tilt = 0, size = 1;
            if (spent) {
                float d = Math.max(0, reload - GunnerAndroid.RELOAD_EJECT);
                if (reload < 0 || d > 7) {
                    return false;
                }
                // 握りから抜けて、くるりと回りながら落ちていく
                y += 2.2F * ease(d / 2) + (d > 2 ? 0.4F * (d - 2) * (d - 2) : 0);
                turn = d > 2 ? -0.45F * (d - 2) : 0;
                size = 1 - 0.5F * Mth.clamp((d - 4) / 3, 0, 1);
            } else if (reload >= 0 && reload < GunnerAndroid.RELOAD_INSERT + 1) {
                float start = 5, under = GunnerAndroid.RELOAD_INSERT - 1;
                if (reload < start) {
                    return false;               // まだ左手の中: 空のカートリッジが抜けたところ
                }
                if (reload < under) {
                    // 左手の側の下から、握りの真下へ。向きもそろえていく
                    float u = ease((reload - start) / (under - start));
                    x = Mth.lerp(u, -1.0F, 0);
                    y = Mth.lerp(u, CARTRIDGE_IN + 5.5F, CARTRIDGE_IN + 2.4F);
                    z = Mth.lerp(u, 4.0F, 0);
                    tilt = (1 - u) * 1.1F;
                } else {
                    // 下から、ぐっと押し込む
                    y = Mth.lerp(ease((reload - under) / 2), CARTRIDGE_IN + 2.4F, CARTRIDGE_IN);
                }
            }
            pose.pushPose();
            pose.translate(0, 2.7F * inspection, 0.6F * inspection);
            pose.translate(x - 0.1F, y + 1, z);
            pose.mulPose(Axis.ZP.rotation(turn));
            pose.mulPose(Axis.XP.rotation(tilt));
            pose.scale(size, size, size);
            pose.translate(0.1F, -1, 0);
            return true;
        }
    }

    /** ビット型の、背中にしまったビット（浮かべていない間）。背中の上に、翼のように並ぶ。 */
    final class StowedBits extends RenderLayer<RuinAndroid, AndroidModel> {
        StowedBits(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            if (!(android instanceof BitAndroid bit) || !android.printed()) {
                return;
            }
            int out = bit.recallingFrom(partialTick);          // 戻っていく途中のビットは、着くまで背中に描かない
            if (bit.state() == BitAndroid.STATE_DEPLOY && bit.stateTime(partialTick) < BitAndroid.DEPLOY / 2F) {
                out = 0;                                  // 送り出す前は、まだ背中にある
            }
            if (out >= BitAndroid.BITS) {
                return;
            }
            pose.pushPose();
            getParentModel().toTorso(pose);
            float k = 1 / SCALE;
            // 別の描画先を取り出すと前の描画先は閉じられるので、本体を全部描いてから光を描く
            VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            for (int i = out; i < BitAndroid.BITS; i++) {
                stowed(pose, i, k);
                bitBody(pose, solid, light);
                pose.popPose();
            }
            VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
            for (int i = out; i < BitAndroid.BITS; i++) {
                stowed(pose, i, k);
                glowBox(pose, fx, -0.018F, -0.018F, -0.1F, 0.018F, 0.018F, 0.1F, variant.accent,
                        (int) (110 + 50 * Mth.sin(age * 0.15F + i)));
                pose.popPose();
            }
            pose.popPose();
        }

        /** しまったビット i の位置へ（pushPose する）。左右3基ずつ、背中の上から外へ斜めに開く（先が上）。 */
        private void stowed(PoseStack pose, int i, float k) {
            float p = 1 / 16F;
            int side = i % 2 == 0 ? 1 : -1;
            int row = i / 2;
            pose.pushPose();
            pose.translate(side * (1.2F + row * 0.9F) * p, (-6.6F + row * 1.1F) * p, 2.1F * p);
            pose.mulPose(Axis.ZP.rotationDegrees(side * (25 + row * 18)));
            pose.mulPose(Axis.XP.rotationDegrees(90));
            pose.scale(k * 0.8F, k * 0.8F, k * 0.8F);
        }
    }

    /**
     * 刀型の2本の刀と鞘。
     * <ul>
     * <li>腰の刀（ふだん使いの打刀）: 左の腰に、鯉口を前上がりに、鐺を後ろ下へ差す（黒漆に銀の金具）。抜いている間は右手に。
     *     刀身は素の鋼に、白く冴えた刃文。</li>
     * <li>背中の紅い刀（紅一閃の刀）: 左肩の上から右の腰へ斜めに背負う（朱の漆に金の金具と、背の側の紅の光の線）。
     *     紅一閃で引き抜き、勝利時は刀礼を取ってから納める。刀身は暗い鋼に紅く光る刃文で、光が満ちるほど強く光る。</li>
     * </ul>
     */
    /** 換装型の尾・道具・狐の耳（{@link ShiftGear}）。 */
    final class ShiftLayer extends RenderLayer<RuinAndroid, AndroidModel> {
        ShiftLayer(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            if (android instanceof io.github.genichimaruo.singulo.android.ShiftAndroid shift) {
                ShiftGear.renderGear(AndroidRenderer.this, getParentModel(), pose, buffers, light, shift, partialTick, shift.animationAge(partialTick));
            }
        }
    }

    /** 放電型の腰の機械・両腕の放電籠手・その間のケーブル（{@link SparkGear}）。 */
    final class SparkLayer extends RenderLayer<RuinAndroid, AndroidModel> {
        SparkLayer(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            if (android instanceof SparkAndroid spark) {
                SparkGear.renderGear(getParentModel(), pose, buffers, light, spark, partialTick, age);
                sparkAnchors = SparkGear.anchors(getParentModel(), new org.joml.Matrix4f(base).invert().mul(pose.last().pose()));
            }
        }
    }

    /** 大鎌型の黒い光輪と大鎌（{@link ScytheGear}）。 */
    final class ScytheLayer extends RenderLayer<RuinAndroid, AndroidModel> {
        ScytheLayer(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            if (android instanceof io.github.genichimaruo.singulo.android.ScytheAndroid scythe) {
                ScytheGear.renderGear(getParentModel(), pose, buffers, light, scythe, partialTick, age);
            }
        }
    }

    /** 支援型の装備（救護の背嚢の印と、右腕の照射器）。 */
    final class MedicLayer extends RenderLayer<RuinAndroid, AndroidModel> {
        MedicLayer(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            if (android instanceof io.github.genichimaruo.singulo.android.MedicAndroid medic && android.printed()) {
                MedicGear.renderGear(AndroidRenderer.this, getParentModel(), pose, buffers, light, medic, partialTick, age);
            }
        }
    }

    final class Katana extends RenderLayer<RuinAndroid, AndroidModel> {
        private static final int LACQUER = 0x1A161C, LACQUER_HI = 0x2C2630, CRIMSON = 0x9C1A2E, GOLD = 0xB89650, DARK_GOLD = 0x6E5A38;
        private static final int SHU = 0x7A1424, SHU_HI = 0x9A2032, SILVER = 0xA8AEB8, IRON = 0x3A3840;
        private static final int WRAP = 0x221C24, SILK = 0x5E5866;
        private static final float UCHI_SAYA = 0.92F, BENI_SAYA = 1.06F;
        // 朱鞘の金具と金具の間に見える漆面（鯉口から鐺へ、始点と終点の組）。
        private static final float[] BENI_PANELS = {0.035F, 0.11F, 0.15F, 0.40F, 0.42F, 0.68F, 0.70F, BENI_SAYA - 0.06F};
        private static final float INLAY_HALF_WIDTH = 0.009F;

        Katana(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float age, float netHeadYaw, float headPitch) {
            AndroidModel m = getParentModel();
            if (m.katanaGrip == null || m.katanaGripL == null || !android.printed() || !(android instanceof KatanaAndroid katana)) {
                return;
            }
            int state = android.state();
            float glow = state == RuinAndroid.STATE_LOW_POWER ? 0.3F : RuinAndroid.charging(state) ? 0.5F : 0.85F + 0.1F * Mth.sin(age * 0.2F);
            float surge = katana.surge(partialTick);
            float time = katana.stateTime(partialTick);
            KatanaCareKit.render(m, pose, buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE)), light, katana, partialTick);
            float insertion = KatanaMotion.interruptedBladeTime(katana, partialTick);
            renderSword(pose, buffers, light, false, katana.bladeInHand(partialTick),
                    insertion >= 0 ? KatanaAndroid.STATE_MAINTENANCE : state, insertion >= 0 ? insertion : time, glow, surge * 0.5F);
            if (KatanaMotion.clothInHand(katana, partialTick)) {
                float exit = katana.maintenanceExitProgress(partialTick);
                float clothTime = exit >= 0 ? katana.maintenanceExitTime(partialTick) : time;
                float unfold = KatanaMotion.clothUnfold(clothTime) * (1 - KatanaMotion.ease(exit, 0, 0.8F));
                pose.pushPose();
                m.toKatanaHand(pose, true);
                // 握った折り目から布の白い面を籠手の手前へ広げ、刃と布が触れている所を見せる。
                pose.translate(0, 0, -0.62F * unfold / 16F);
                pose.mulPose(Axis.YP.rotation(Mth.PI * unfold));
                pose.scale((1 + 1.25F * unfold) / 16F, (1 + 0.95F * unfold) / 16F, (1 + 0.35F * unfold) / 16F);
                KatanaCareKit.cloth(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE)), light);
                pose.popPose();
            }
            float finisher = katana.iaiVictoryTime(partialTick);
            if (finisher >= 0) {
                float heat = 1 - 0.35F * ease(finisher / KatanaAndroid.IAI_VICTORY_SEAT);
                renderSword(pose, buffers, light, true, false, KatanaAndroid.STATE_IAI_VICTORY, finisher, glow, heat);
                return;
            }
            float salute = katana.victoryTime(partialTick);
            if (salute >= 0) {
                // 戦闘に戻っても、半抜きの紅刀は左手と同じ時計で鞘へ戻る。
                float exposed = KatanaMotion.exposure(KatanaAndroid.STATE_VICTORY, salute, true, false);
                renderSword(pose, buffers, light, true, false, KatanaAndroid.STATE_VICTORY, salute, glow, exposed);
            } else {
                renderSword(pose, buffers, light, true, katana.greatBladeInHand(partialTick), state, time, glow, surge);
            }
        }

        private void renderSword(PoseStack pose, MultiBufferSource buffers, int light, boolean crimson, boolean inHand,
                                 int state, float time, float glow, float surge) {
            AndroidModel model = getParentModel();
            float exposed = KatanaMotion.exposure(state, time, crimson, inHand);
            float travel = KatanaMotion.stroke(crimson) * exposed;
            float hand = KatanaMotion.handBlend(state, time, crimson, inHand);
            pose.pushPose();
            model.toKatanaMouth(pose, crimson);
            pose.scale(1 / SCALE, 1 / SCALE, 1 / SCALE);
            scabbard(pose, buffers, light, crimson, state, time);
            if (hand == 0) {
                pose.translate(0, -travel, KatanaMotion.curveOffset(exposed));
                katana(pose, buffers, light, crimson, travel, glow, surge, state, time);
            }
            pose.popPose();
            if (hand == 0) {
                return;
            }

            pose.pushPose();
            model.toKatanaHand(pose, crimson);
            pose.scale(1 / SCALE, 1 / SCALE, 1 / SCALE);
            pose.translate(0, AndroidModel.KATANA_GRIP_TO_GUARD, 0);
            katana(pose, buffers, light, crimson, travel, glow, surge, state, time);
            pose.popPose();
        }

        /** 鞘（+Y が鐺の向き。原点が鯉口）。beni なら背中の紅い刀の朱鞘（金の金具と、背の側の光の線）、そうでなければ腰の黒鞘（銀の金具）。 */
        private void scabbard(PoseStack pose, MultiBufferSource buffers, int light, boolean beni, int state, float time) {
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            float saya = beni ? BENI_SAYA : UCHI_SAYA;
            int lacquer = beni ? SHU : LACQUER, hi = beni ? SHU_HI : LACQUER_HI;
            int metal = beni ? GOLD : SILVER, mouth = beni ? DARK_GOLD : IRON;
            float hx = 0.03F, hz = beni ? 0.046F : 0.032F;
            FxDraw.box(pose, body, -hx, 0.03F, -hz, hx, saya - 0.05F, hz, light, lacquer, 255, !beni);
            FxDraw.box(pose, body, -hx - 0.004F, 0, -hz - 0.004F, hx + 0.004F, 0.035F, hz + 0.004F, light, mouth, 255);        // 鯉口
            FxDraw.box(pose, body, -hx - 0.004F, saya - 0.06F, -hz - 0.004F, hx + 0.004F, saya, hz + 0.004F, light, metal, 255); // 鐺
            float charge = switch (state) {
                case KatanaAndroid.STATE_IAI_STANCE -> ease((time - 4) / (KatanaAndroid.IAI_STANCE - KatanaAndroid.IAI_LOCK - 4F));
                case KatanaAndroid.STATE_IAI_FLASH -> 1;
                default -> 0;
            };
            float front = Mth.lerp(charge, saya - 0.02F, 0.01F);
            float power = !beni || charge == 0 ? 0 : state == KatanaAndroid.STATE_IAI_FLASH ? 1 - ease(time / 3) : 1;
            scabbardBand(pose, body, light, hx + 0.006F, hz + 0.006F, 0.11F, 0.15F, beni ? LACQUER : CRIMSON, front, power);
            scabbardBand(pose, body, light, hx + 0.002F, hz + 0.002F, 0.40F, 0.42F, hi, front, power);
            scabbardBand(pose, body, light, hx + 0.002F, hz + 0.002F, 0.68F, 0.70F, hi, front, power);
            // 下げ緒（栗形から垂れる紐。腰の刀は紅、背中の刀は黒）
            FxDraw.box(pose, body, hx, 0.12F, -0.008F, hx + 0.012F, 0.3F, 0.008F, light, beni ? LACQUER : CRIMSON, 255);
            if (beni) {
                // 紅い筋は金具の間に見える漆面そのものに描く。溜めの光も同じ面の色で走らせる。
                float brightness = state == RuinAndroid.STATE_LOW_POWER ? 0.3F : RuinAndroid.charging(state) ? 0.5F : 1;
                int red = mix(SHU, variant.accent, brightness);
                int charged = mix(red, 0xFFAB97, power);
                FxDraw.box(pose, body, -0.012F, saya - 0.01F, -0.012F, 0.012F, saya + 0.006F, 0.012F,
                        FxDraw.FULL_BRIGHT, charged, 255);
                scabbardInlay(pose.last(), buffers, body, light, hx, hz, front, red, charged);
                int seat = switch (state) {
                    case KatanaAndroid.STATE_IAI_ZANSHIN -> KatanaAndroid.IAI_SHEATHE_SEAT;
                    case KatanaAndroid.STATE_IAI_VICTORY -> KatanaAndroid.IAI_VICTORY_SEAT;
                    default -> -1;
                };
                if (seat >= 0 && time >= seat && time < seat + 5) {
                    // 鍔の当たった場所から一度だけ紅の輪を放つ。
                    float u = (time - seat) / 5;
                    float radius = Mth.lerp(ease(u), 0.065F, 0.34F);
                    VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
                    FxDraw.ring(pose.last(), fx, radius - 0.027F * (1 - u), radius, variant.accent, (int) (240 * (1 - u)), 0);
                    FxDraw.octahedron(pose.last(), fx, 0.13F * (1 - u), 0.045F * (1 - u), 0xFFF2CE, (int) (230 * (1 - u)));
                }
            }
        }

        private void scabbardBand(PoseStack pose, VertexConsumer body, int light, float hx, float hz, float y0, float y1,
                                  int color, float front, float power) {
            float lit = power * ease(((y0 + y1) * 0.5F - front) / 0.10F);
            if (lit > 0) {
                light = LightTexture.pack(Math.max(LightTexture.block(light), Math.round(15 * lit)), LightTexture.sky(light));
                color = mix(color, 0xFFB195, lit);
            }
            FxDraw.box(pose, body, -hx, y0, -hz, hx, y1, hz, light, color, 255);
        }

        private void scabbardInlay(PoseStack.Pose pose, MultiBufferSource buffers, VertexConsumer body, int light,
                                   float hx, float z, float front, int red, int charged) {
            // 漆から細い発光部の縁へ色をなじませる。中央には面を置かず、発光部と辺だけを共有する。
            float core = INLAY_HALF_WIDTH;
            for (int i = 0; i < BENI_PANELS.length; i += 2) {
                float y0 = BENI_PANELS[i], y1 = BENI_PANELS[i + 1];
                inlayStrip(pose, body, -hx, -core, y0, y1, z, SHU, light, red, FxDraw.FULL_BRIGHT);
                inlayStrip(pose, body, core, hx, y0, y1, z, red, FxDraw.FULL_BRIGHT, SHU, light);
            }
            // ビーコンの芯と同じ、不透明で陰影を受けない材質。溜めの色も同じ一枚の面の中で切り替える。
            VertexConsumer emitter = buffers.getBuffer(RenderType.beaconBeam(FxDraw.WHITE, false));
            for (int i = 0; i < BENI_PANELS.length; i += 2) {
                float y0 = BENI_PANELS[i], y1 = BENI_PANELS[i + 1];
                float split = Mth.clamp(front, y0, y1);
                if (split > y0) inlayStrip(pose, emitter, -core, core, y0, split, z, red, FxDraw.FULL_BRIGHT, red, FxDraw.FULL_BRIGHT);
                if (split < y1) inlayStrip(pose, emitter, -core, core, split, y1, z, charged, FxDraw.FULL_BRIGHT, charged, FxDraw.FULL_BRIGHT);
            }
        }

        private void inlayStrip(PoseStack.Pose pose, VertexConsumer body, float x0, float x1, float y0, float y1, float z,
                                int left, int leftLight, int right, int rightLight) {
            FxDraw.vertex(body, pose, x0, y0, z, left, 255, leftLight, 0, 0, 1);
            FxDraw.vertex(body, pose, x1, y0, z, right, 255, rightLight, 0, 0, 1);
            FxDraw.vertex(body, pose, x1, y1, z, right, 255, rightLight, 0, 0, 1);
            FxDraw.vertex(body, pose, x0, y1, z, left, 255, leftLight, 0, 0, 1);
        }

        /**
         * 刀（+Y が刀身の向き、+Z が刃の向き。原点が鍔の上）。刀身と光は鯉口から出た長さだけ描く。
         * beni なら背中の紅い刀（紅の柄巻に金の鍔、暗い鋼に紅く光る刃文）、そうでなければ腰の打刀（灰の柄巻に鉄の鍔、素の鋼に白い刃文）。
         * surge（0〜1）で、刃文の光と刀身の紅のにじみが強まる。
         */
        private void katana(PoseStack pose, MultiBufferSource buffers, int light, boolean beni, float visibleLength, float glow, float surge,
                            int state, float time) {
            if (beni) {
                float lock = switch (state) {
                    case KatanaAndroid.STATE_IAI_STANCE -> ease((time - (KatanaAndroid.IAI_STANCE - KatanaAndroid.IAI_LOCK)) / 2);
                    case KatanaAndroid.STATE_IAI_FLASH -> 1 - ease(time / 2);
                    default -> 0;
                };
                if (lock > 0) {
                    float pulse = lock * (0.85F + 0.15F * Mth.cos((time - KatanaAndroid.IAI_STANCE) * 1.5F));
                    VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
                    pose.pushPose();
                    pose.translate(0, -0.27F, 0);
                    FxDraw.octahedron(pose.last(), fx, 0.12F * pulse, 0.16F * pulse, variant.accent, (int) (160 * pulse));
                    FxDraw.octahedron(pose.last(), fx, 0.045F * pulse, 0.12F * pulse, 0xFFF3C8, (int) (245 * pulse));
                    pose.popPose();
                }
            }
            VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));
            float r = 0.021F;
            FxDraw.box(pose, body, -r, -0.26F, -r, r, -0.03F, r, light, WRAP, 255);
            for (int i = 0; i < 5; i++) {
                float y = -0.24F + i * 0.045F;
                FxDraw.box(pose, body, -r - 0.003F, y, -r - 0.003F, r + 0.003F, y + 0.018F, r + 0.003F, light, beni ? CRIMSON : SILK, 255);
            }
            FxDraw.box(pose, body, -r - 0.004F, -0.285F, -r - 0.004F, r + 0.004F, -0.255F, r + 0.004F, light, beni ? GOLD : SILVER, 255);   // 柄頭
            FxDraw.box(pose, body, -0.055F, -0.03F, -0.06F, 0.055F, -0.005F, 0.06F, light, beni ? CRIMSON : LACQUER, 255);                  // 鍔
            FxDraw.box(pose, body, -0.058F, -0.026F, -0.063F, 0.058F, -0.009F, 0.063F, light, beni ? DARK_GOLD : IRON, 255);
            if (visibleLength == 0) {
                return;
            }
            FxDraw.box(pose, body, -0.012F, -0.005F, -0.026F, 0.012F, Math.min(0.04F, visibleLength), 0.026F,
                    light, beni ? GOLD : SILVER, 255); // はばき
            if (visibleLength <= 0.04F) {
                return;
            }
            float waveFront = switch (state) {
                case KatanaAndroid.STATE_VICTORY -> Mth.lerp(ease((time - KatanaAndroid.VICTORY_RAISE) / 8), -0.25F, 0.85F);
                case KatanaAndroid.STATE_IAI_FLASH -> Mth.lerp(ease(time / KatanaAndroid.IAI_FLASH), -0.25F, 1.25F);
                case KatanaAndroid.STATE_IAI_ZANSHIN -> Mth.lerp(ease((time - 3) / 6), -0.25F, 1.25F);
                case KatanaAndroid.STATE_IAI_VICTORY -> Mth.lerp(ease((time - 9) / 12), -0.25F, 1.25F);
                default -> -1;
            };
            float heat = beni ? 0.6F * glow + surge : 0.45F * surge;
            KatanaBlade.render(pose.last(), buffers, body, light, beni, visibleLength, surge, heat, waveFront);
            boolean raised = state == KatanaAndroid.STATE_IAI_VICTORY;
            float gleamTime = time - (raised ? 16 : 15);
            if (beni && (raised || state == KatanaAndroid.STATE_VICTORY) && gleamTime > 0 && gleamTime < 7) {
                // 半抜きでの一礼は鍔に近い刃、抜き身を掲げる刀礼は切っ先に光が届く瞬間に光らせる。
                float gleam = Mth.sin(gleamTime * Mth.PI / 7);
                pose.pushPose();
                pose.translate(0, visibleLength * (raised ? 0.96F : 0.32F), raised ? -KatanaMotion.curveOffset(0.96F) : 0.034F);
                FxDraw.octahedron(pose.last(), AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW), 0.045F * gleam,
                        0.09F * gleam, 0xFFDF9D, (int) (210 * gleam));
                pose.popPose();
            }
            if (beni && state == KatanaAndroid.STATE_IAI_FLASH && time > 1 && time < 3) {
                // 抜けきった刀が横切る間だけ、棟から短い紅の残光を引く。刃先と同じ手首座標を使う。
                float swing = Mth.sin((time - 1) * Mth.HALF_PI);
                float span = 0.22F * swing;
                float baseY = 0.28F * visibleLength, baseZ = -KatanaMotion.curveOffset(0.28F);
                float tipZ = -KatanaMotion.curveOffset(1);
                int bright = argb((int) (125 * swing), variant.accent), clear = argb(0, variant.accent);
                PoseStack.Pose p = pose.last();
                VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
                fx.vertex(p.pose(), 0, baseY, baseZ).color(bright).endVertex();
                fx.vertex(p.pose(), 0, visibleLength, tipZ).color(bright).endVertex();
                fx.vertex(p.pose(), 0, visibleLength - span * 0.4F, tipZ - span).color(clear).endVertex();
                fx.vertex(p.pose(), 0, baseY, baseZ - span * 0.05F).color(clear).endVertex();
                fx.vertex(p.pose(), 0, baseY, baseZ - span * 0.05F).color(clear).endVertex();
                fx.vertex(p.pose(), 0, visibleLength - span * 0.4F, tipZ - span).color(clear).endVertex();
                fx.vertex(p.pose(), 0, visibleLength, tipZ).color(bright).endVertex();
                fx.vertex(p.pose(), 0, baseY, baseZ).color(bright).endVertex();
            }
        }
    }


    final class Blade extends RenderLayer<RuinAndroid, AndroidModel> {
        Blade(RenderLayerParent<RuinAndroid, AndroidModel> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, RuinAndroid android, float limbSwing, float limbSwingAmount,
                           float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            AndroidModel m = getParentModel();
            if (m.blade == null || android.weaponStowed()) {
                return;
            }
            int state = android.state();
            float k = state == RuinAndroid.STATE_LOW_POWER ? 0.35F : state == BladeAndroid.STATE_DASH_WINDUP
                    || state == BladeAndroid.STATE_DASH ? 1F : 0.8F + 0.08F * Mth.sin(ageInTicks * 0.3F);
            pose.pushPose();
            m.toBlade(pose);
            m.blade.visible = true;
            LegacyRender.part(m.blade, pose, AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.SURFACE), FxDraw.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, argb((int) (255 * k), 0xFFFFFF));
            m.blade.visible = false;
            // 刃のまわりの、ほのかな光（刃より少しだけ大きい、薄い光の箱を2重に。刃の明るさに合わせて息づく）
            m.blade.translateAndRotate(pose);
            float p = 1 / 16F;
            VertexConsumer fx = AndroidWeaponLight.buffer(buffers, AndroidWeaponLight.Layer.GLOW);
            glowBox(pose, fx, -0.9F * p, -0.4F * p, -1.4F * p, 0.9F * p, 14.9F * p, 1.4F * p, variant.accent, (int) (38 * k));
            glowBox(pose, fx, -1.5F * p, -0.8F * p, -2.0F * p, 1.5F * p, 15.3F * p, 2.0F * p, variant.accent, (int) (16 * k));
            pose.popPose();
        }
    }
}
