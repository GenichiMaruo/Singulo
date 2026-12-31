package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.GeneratedAndroidOutfits;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * アンドロイドの服（装飾の「服」の枠）。形と絵は tools/android_outfits.py（{@link GeneratedAndroidOutfits}）。
 *
 * <p>体の部位に重ねる箱と、腰から垂れる布（{@link AndroidDrape}）を、染める・染めない・型の光の色の3層に分けて描く。
 * 3層は1枚の絵に並べてあるので、描き方は1つで済む。
 */
final class AndroidOutfit {
    private static final int DYE = 0, PLAIN = 1, LIT = 2, LAYERS = 3;
    /** 腰の横の大きなリボン。腰にベルトを巻く装飾とは場所が重なるので、着けている間は描かない。 */
    private static final String BOW = "hips_bow";
    /** 上着の前の厚み。装甲の胸当てと場所が重なるので、装甲板があるときは描かない。 */
    private static final String BODICE = "torso_bodice";
    /** 首を包む毛皮やひだの襟。マフラーや付け襟と場所が重なるので、着けている間は描かない。 */
    private static final String COLLAR = "torso_collar";
    private static final Map<String, AndroidOutfit> ALL = new HashMap<>();
    /** 描くのは描画スレッドだけなので、布の形の作業場は使い回す（重ねた布のぶん）。 */
    private static final AndroidDrape[] DRAPES = {new AndroidDrape(), new AndroidDrape(), new AndroidDrape()};

    private final ResourceLocation texture;
    private final GeneratedAndroidOutfits.Outfit shape;
    /** 層ごとの、部位の名前 → 箱。 */
    private final List<Map<String, ModelPart>> layers;
    /** 脚を外へ開く量（ピクセル）。脚に厚みのある服では、左右の脚がくっついて見えないように少し開く。 */
    final float stance;
    /** 側面の斜めな箱（下の端が広がるか、すぼまる）。 */
    private final List<Slant> slants;

    private AndroidOutfit(String style, GeneratedAndroidOutfits.Outfit shape) {
        this.texture = Singulo.id("textures/entity/android_outfit_" + style + ".png");
        this.shape = shape;
        this.layers = java.util.stream.IntStream.range(0, LAYERS).mapToObj(layer -> bake(shape, layer)).toList();
        this.stance = shape.boxes().stream().anyMatch(b -> b.part().startsWith("leg") || b.part().startsWith("shin")) ? 0.05F : 0;
        this.slants = shape.boxes().stream().filter(AndroidOutfit::slanted).map(Slant::new).toList();
    }

    /**
     * 重ねて着ける装飾を、制服の寸法から外へずらす量（ピクセル）: side・deep は腰のベルトの左右と前後、front はスカートの前に下げる物、
     * bow は後ろの蝶結び、tail はしっぽ、sleeve は肩を覆う布の下の袖のふくらみ、lift は腰の位置を上げた高さ。
     */
    record Room(float side, float deep, float front, float bow, float tail, float sleeve, float lift) {
        static final Room NONE = new Room(0, 0, 0, 0, 0, 0, 0);
        private static final Map<String, Room> BY_STYLE = Map.ofEntries(
                Map.entry("long_skirt", new Room(0.05F, 0.05F, 0.25F, 0.35F, 0.65F, 0, 1)),
                Map.entry("maid_dress", new Room(0.12F, 0.12F, 0.35F, 1.3F, 0.5F, 1.1F, 0)),
                Map.entry("sailor_uniform", new Room(0.06F, 0.06F, 0.15F, 0.3F, 0.4F, 0.35F, 0)),
                Map.entry("hakama", new Room(0.1F, 0.1F, 1.2F, 0.3F, 0.8F, 0.45F, 0)),
                Map.entry("lab_coat", new Room(0.3F, 0.5F, 0.1F, 0.9F, 1.1F, 0.45F, 0)),
                Map.entry("mechanic_overalls", new Room(0.6F, 0.9F, 1.6F, 1.9F, 1.9F, 0.05F, 0)),
                Map.entry("hoodie_outfit", new Room(0.2F, 0.5F, 0.6F, 0.5F, 0.5F, 0.65F, 0)),
                Map.entry("starry_dress", new Room(0.1F, 0.1F, 0.3F, 0.4F, 0.7F, 1.05F, 1)),
                Map.entry("stage_outfit", new Room(0.12F, 0.12F, 0.4F, 0.6F, 0.8F, 0.45F, 0)),
                Map.entry("harlequin_dress", new Room(0.12F, 0.12F, 0.5F, 0.6F, 0.9F, 0.9F, 0)),
                Map.entry("winter_coat", new Room(0.3F, 0.45F, 0.65F, 0.6F, 0.8F, 0.75F, 0)),
                Map.entry("fluffy_loungewear", new Room(0.25F, 0.55F, 0.7F, 0.6F, 0.6F, 0.7F, 0)),
                Map.entry("down_jacket", new Room(0.1F, 0.2F, 0.25F, 0.35F, 0.4F, 0.9F, 0)),
                Map.entry("plaid_miniskirt", new Room(0.4F, 0.5F, 0.45F, 0.6F, 0.7F, 0.6F, 0)),
                Map.entry("slouchy_sweater", new Room(0.8F, 0.9F, 1, 1, 1, 0.9F, 0)));

        static Room of(io.github.genichimaruo.singulo.android.RuinAndroid android) {
            return BY_STYLE.getOrDefault(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT), NONE);
        }
    }

    /** 首に巻くマフラーを、服の襟・フード・身ごろの外へ広げる倍率（左右・前後）。首まわりの大きい服だけ、個別に決める。 */
    record Neck(float side, float deep) {
        private static final Neck PLAIN = new Neck(1.03F, 1.07F);
        private static final Map<String, Neck> BY_STYLE = Map.of(
                "sailor_uniform", new Neck(1.1F, 1.32F),
                "lab_coat", new Neck(1.1F, 1.34F),
                "hoodie_outfit", new Neck(1.13F, 1.38F),
                "down_jacket", new Neck(1.14F, 1.3F),
                "slouchy_sweater", new Neck(1.12F, 1.32F));

        static Neck of(io.github.genichimaruo.singulo.android.RuinAndroid android) {
            return BY_STYLE.getOrDefault(android.decorStyle(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.OUTFIT), PLAIN);
        }
    }

    /** 服の見た目の種類から（服でなければ null）。 */
    @Nullable
    static AndroidOutfit of(String style) {
        if (style.isEmpty()) return null;
        AndroidOutfit known = ALL.get(style);
        if (known != null) return known;
        var shape = GeneratedAndroidOutfits.BY_STYLE.get(style);
        if (shape == null) return null;
        AndroidOutfit made = new AndroidOutfit(style, shape);
        ALL.put(style, made);
        return made;
    }

    /** 隠す制服の部品（skirt・chest・shins など）。 */
    Set<String> hide() {
        return shape.hide();
    }

    /** 短く大きく広がる布の、後ろの裾の張り出し（腰の部位の中の y・z）。マントがその上に掛かる。長い布や広がらない布では null。 */
    @Nullable
    org.joml.Vector2f hem(AndroidModel m) {
        if (shape.cloths().isEmpty()) return null;
        var cloth = shape.cloths().get(0);
        if (cloth.length() > 8 || cloth.flare() < 0.5F) return null;
        float bend = AndroidDrape.bend(cloth, (m.skirtBack.xRot - AndroidDrape.REST_BACK) * cloth.swing(), 0.5F);
        return new org.joml.Vector2f(cloth.top() + cloth.length() * net.minecraft.util.Mth.cos(bend),
                cloth.halfZ() + cloth.length() * net.minecraft.util.Mth.sin(bend) + (cloth.bells() == null ? 0 : 0.5F));
    }

    private static boolean slanted(GeneratedAndroidOutfits.Box box) {
        return box.flareRight() != 0 || box.flareLeft() != 0 || box.flareFront() != 0 || box.flareBack() != 0;
    }

    /** 側面の斜めな箱。絵の貼り方は {@link ModelPart.Cube} と同じで、下の4つの角だけを動かす。 */
    private static final class Slant {
        private final String part;
        private final float pivotX, pivotY, pivotZ;
        private final org.joml.Quaternionf turn;
        /** 面ごとの、4つの角（x・y・z・u・v）と向き。 */
        private final float[] quads = new float[6 * 23];

        Slant(GeneratedAndroidOutfits.Box b) {
            part = b.part();
            pivotX = b.pivotX() / 16;
            pivotY = b.pivotY() / 16;
            pivotZ = b.pivotZ() / 16;
            turn = new org.joml.Quaternionf().rotationZYX(b.rotZ(), b.rotY(), b.rotX());
            float x0 = b.x() - b.growX(), y0 = b.y() - b.growY(), z0 = b.z() - b.growZ();
            float x1 = b.x() + b.w() + b.growX(), y1 = b.y() + b.h() + b.growY(), z1 = b.z() + b.d() + b.growZ();
            // 角の番号: 1 = 左（+x）、2 = 下（+y）、4 = 後ろ（+z）
            org.joml.Vector3f[] p = new org.joml.Vector3f[8];
            for (int i = 0; i < 8; i++) {
                boolean low = (i & 2) != 0;
                p[i] = new org.joml.Vector3f((i & 1) == 0 ? x0 - (low ? b.flareRight() : 0) : x1 + (low ? b.flareLeft() : 0), low ? y1 : y0,
                        (i & 4) == 0 ? z0 - (low ? b.flareFront() : 0) : z1 + (low ? b.flareBack() : 0));
            }
            float u = b.u(), v = b.v(), w = b.w(), h = b.h(), d = b.d();
            face(0, p, 5, 4, 0, 1, u + d, v, u + d + w, v + d);                              // 上
            face(1, p, 3, 2, 6, 7, u + d + w, v + d, u + d + 2 * w, v);                      // 下
            face(2, p, 0, 4, 6, 2, u, v + d, u + d, v + d + h);                              // 右
            face(3, p, 1, 0, 2, 3, u + d, v + d, u + d + w, v + d + h);                      // 前
            face(4, p, 5, 1, 3, 7, u + d + w, v + d, u + 2 * d + w, v + d + h);              // 左
            face(5, p, 4, 5, 7, 6, u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h);      // 後ろ
        }

        private void face(int face, org.joml.Vector3f[] p, int a, int b, int c, int d, float u0, float v0, float u1, float v1) {
            int at = face * 23;
            int[] corners = {a, b, c, d};
            for (int i = 0; i < 4; i++) {
                org.joml.Vector3f q = p[corners[i]];
                quads[at++] = q.x / 16;
                quads[at++] = q.y / 16;
                quads[at++] = q.z / 16;
                quads[at++] = (i == 0 || i == 3 ? u1 : u0) / GeneratedAndroidOutfits.WIDTH;
                quads[at++] = (i < 2 ? v0 : v1) / (LAYERS * GeneratedAndroidOutfits.LAYER);
            }
            org.joml.Vector3f n = new org.joml.Vector3f(p[c]).sub(p[a]).cross(new org.joml.Vector3f(p[d]).sub(p[b])).normalize();
            quads[at++] = n.x;
            quads[at++] = n.y;
            quads[at] = n.z;
        }

        void draw(AndroidModel m, PoseStack pose, VertexConsumer vc, int layer, int light, int rgb) {
            if (hidden(m, part)) return;
            pose.pushPose();
            attach(m, pose, part);
            pose.translate(pivotX, pivotY, pivotZ);
            pose.mulPose(turn);
            PoseStack.Pose last = pose.last();
            float down = (float) layer / LAYERS;
            for (int q = 0; q < quads.length; q += 23) {
                for (int at = q; at < q + 20; at += 5) {
                    FxDraw.uvVertex(vc, last, quads[at], quads[at + 1], quads[at + 2], quads[at + 3], quads[at + 4] + down, light, rgb, 255,
                            quads[q + 20], quads[q + 21], quads[q + 22]);
                }
            }
            pose.popPose();
        }
    }

    private static Map<String, ModelPart> bake(GeneratedAndroidOutfits.Outfit shape, int layer) {
        MeshDefinition mesh = new MeshDefinition();
        Set<String> parts = new java.util.LinkedHashSet<>();
        int i = 0;
        for (var box : shape.boxes()) {
            if (slanted(box)) continue;
            var part = parts.add(box.part()) ? mesh.getRoot().addOrReplaceChild(box.part(), CubeListBuilder.create(), PartPose.ZERO)
                    : mesh.getRoot().getChild(box.part());
            part.addOrReplaceChild("box" + i++, CubeListBuilder.create().texOffs(box.u(), box.v() + layer * GeneratedAndroidOutfits.LAYER)
                            .addBox(box.x(), box.y(), box.z(), box.w(), box.h(), box.d(), new CubeDeformation(box.growX(), box.growY(), box.growZ())),
                    PartPose.offsetAndRotation(box.pivotX(), box.pivotY(), box.pivotZ(), box.rotX(), box.rotY(), box.rotZ()));
        }
        ModelPart root = LayerDefinition.create(mesh, GeneratedAndroidOutfits.WIDTH, LAYERS * GeneratedAndroidOutfits.LAYER).bakeRoot();
        Map<String, ModelPart> baked = new HashMap<>();
        for (String part : parts) baked.put(part, root.getChild(part));
        return baked;
    }

    /** 今の装飾や装備と場所が重なるので、描かない部位か。 */
    private static boolean hidden(AndroidModel m, String part) {
        return m.belted && part.equals(BOW) || m.armorChest.visible && part.equals(BODICE) || m.collared && part.equals(COLLAR);
    }

    /** 体の部位までの変形を pose に積む。 */
    private static void attach(AndroidModel m, PoseStack pose, String part) {
        switch (part) {
            case "head" -> m.toHead(pose);
            case "torso", BODICE, COLLAR -> m.toTorso(pose);
            case "hips", BOW -> m.toHips(pose);
            case "arm_l", "arm_r" -> {
                m.toArm(pose, part.equals("arm_l"));
                if (m.padR.skipDraw) pose.scale(0.91F, 1, 0.91F);           // ケープの下では、袖のふくらみを押さえる
            }
            case "forearm_l" -> m.toLeftForearm(pose);
            case "forearm_r" -> m.toRightForearm(pose);
            case "leg_l" -> m.toLeg(pose, true);
            case "leg_r" -> m.toLeg(pose, false);
            case "shin_l" -> m.toShin(pose, true);
            case "shin_r" -> m.toShin(pose, false);
            default -> throw new IllegalArgumentException(part);
        }
    }

    /** color は染めた色、accent は型の光の色（glow なら暗い所でも光る）、seated はいすに座っているか、age は時刻（tick）。 */
    void draw(AndroidModel m, PoseStack pose, MultiBufferSource buffers, int light, int color, int accent, boolean glow, boolean seated, float age) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        for (int layer = DYE; layer < LAYERS; layer++) {
            int rgb = layer == DYE ? color : layer == PLAIN ? 0xFFFFFF : accent;
            int shine = layer == LIT && glow ? FxDraw.FULL_BRIGHT : light;
            for (var part : layers.get(layer).entrySet()) {
                if (hidden(m, part.getKey())) continue;
                pose.pushPose();
                attach(m, pose, part.getKey());
                part.getValue().render(pose, vc, shine, OverlayTexture.NO_OVERLAY, (rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F, 1);
                pose.popPose();
            }
            for (Slant slant : slants) slant.draw(m, pose, vc, layer, shine, rgb);
        }
        for (int i = 0; i < shape.cloths().size(); i++) {
            var cloth = shape.cloths().get(i);
            if (i == 0) DRAPES[0].solve(m, cloth, seated);
            else DRAPES[i].follow(DRAPES[0], shape.cloths().get(0), cloth);
            pose.pushPose();
            m.root().translateAndRotate(pose);
            for (int layer = DYE; layer < LAYERS; layer++) {
                DRAPES[i].draw(pose.last(), vc, cloth, layer, layer == LIT && glow ? FxDraw.FULL_BRIGHT : light,
                        layer == DYE ? color : layer == PLAIN ? 0xFFFFFF : accent);
            }
            if (cloth.bells() != null) DRAPES[i].bells(pose.last(), vc, cloth, light);
            pose.popPose();
        }
        if (glow) shine(m, pose, buffers, accent);
        for (int i = 0; i < shape.cloths().size(); i++) {
            var cloth = shape.cloths().get(i);
            if (cloth.stars() == 0) continue;
            pose.pushPose();
            m.root().translateAndRotate(pose);
            DRAPES[i].stars(pose.last(), buffers.getBuffer(RenderType.eyes(FxDraw.WHITE)), cloth, age);
            pose.popPose();
        }
    }

    /** 光の層にもう一度光を足す（制服の光る線と同じ明るさにする）。布の形は、描いたばかりのものを使う。 */
    private void shine(AndroidModel m, PoseStack pose, MultiBufferSource buffers, int accent) {
        VertexConsumer vc = buffers.getBuffer(RenderType.eyes(texture));
        for (var part : layers.get(LIT).entrySet()) {
            if (hidden(m, part.getKey())) continue;
            pose.pushPose();
            attach(m, pose, part.getKey());
            part.getValue().render(pose, vc, FxDraw.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    (accent >> 16 & 255) / 255F, (accent >> 8 & 255) / 255F, (accent & 255) / 255F, 1);
            pose.popPose();
        }
        for (Slant slant : slants) slant.draw(m, pose, vc, LIT, FxDraw.FULL_BRIGHT, accent);
        pose.pushPose();
        m.root().translateAndRotate(pose);
        for (int i = 0; i < shape.cloths().size(); i++) {
            DRAPES[i].draw(pose.last(), vc, shape.cloths().get(i), LIT, FxDraw.FULL_BRIGHT, accent);
        }
        pose.popPose();
    }
}
