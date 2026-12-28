package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.generated.ClientConfig;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 創世炉が生む銀河（核の上・夜空・エピローグで同じ形）。種（seed）から腕の数・巻き方・色が決まる。
 * 腕・星雲・星の相対位置は保存し、模様全体を回す。経過時間が長いワールドでも腕を巻き潰さない。
 */
final class GalaxyDraw {
    /** 星1つ: 半径（銀河の半径を1として）・角度・厚み方向の位置・大きさ・色・またたきの速さと位相。 */
    record Star(float r, float angle, float y, float size, int rgb, float twinkle, float phase) {}

    /** 銀河の見た目（種ごとに一度だけ作る）。 */
    record Shape(Star[] stars, int coreRgb, int armRgb, float tilt, GalaxyCloud cloud, boolean mosaic,
                 boolean singularity, int form, float saturation) {}

    private static final Map<Key, Shape> CACHE = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Shape> eldest) {
            return size() > 24;
        }
    };
    private static final int[] ARM_COLORS = {0x578DFF, 0x9868FF, 0x39CFFF, 0xFF609B, 0x52DDB1};
    private static final int CORE = 0xFFE6B8;
    private static final int HII = 0xFF78B0;
    static final int STARS = 760;

    private GalaxyDraw() {}

    /** 銀河の見た目の鍵: 種と性質（GalaxyTraits）。 */
    private record Key(long seed, int traits, boolean mosaic, float saturation) {}

    /** 覚えている形を手放す（ワールドを出るとき）。 */
    static void clear() {
        CACHE.clear();
        GalaxyMesh.clear();
    }

    /** traits は GalaxyTraits（0.21.0。形・腕の色・大きさ）。0 ならそれまでの版と同じ形。 */
    static Shape shape(long seed, int traits) {
        boolean loaded = ClientConfig.SPEC.isLoaded();
        boolean mosaic = loaded && ClientConfig.GALAXY_LIGHTWEIGHT.get();
        float saturation = loaded ? ClientConfig.GALAXY_SATURATION.get().floatValue() : 1;
        return CACHE.computeIfAbsent(new Key(seed, traits, mosaic, saturation), GalaxyDraw::build);
    }

    private static Shape build(Key key) {
        long seed = key.seed();
        int traits = key.traits();
        Random rnd = new Random(seed * 0x9E3779B97F4A7C15L + 7);
        int arms = 2 + rnd.nextInt(3);
        float twist = 3.4F + rnd.nextFloat() * 2.4F;
        float base = rnd.nextFloat() * Mth.TWO_PI;
        int armRgb = ARM_COLORS[rnd.nextInt(ARM_COLORS.length)];
        int coreRgb = FxDraw.lerpRgb(CORE, 0xFFFFFF, rnd.nextFloat() * 0.4F);
        // 染料の色: 種で選んだ色の代わりに（乱数の並びは変えないので、ほかの形は種のまま）
        net.minecraft.world.item.DyeColor dye = GalaxyTraits.dye(traits);
        if (dye != null) {
            armRgb = FxDraw.lerpRgb(dye.getTextureDiffuseColor() & 0xFFFFFF, 0xFFFFFF, 0.14F);
        }
        int form = GalaxyTraits.form(traits);
        float[][] clumps = form == GalaxyTraits.IRREGULAR ? clumps(rnd, base, GalaxyTraits.singularity(traits)) : new float[0][];
        float[][] bridges = bridges(clumps);
        Star[] stars = new Star[STARS];
        // 最小密度・最遠・軽量でも12個は描く。各腕と不規則銀河の各星団から、代表の1つを先頭に確保する。
        Star[] anchors = new Star[switch (form) {
            case GalaxyTraits.SPIRAL -> arms;
            case GalaxyTraits.BARRED -> 2;
            case GalaxyTraits.IRREGULAR -> clumps.length;
            default -> 0;
        }];
        for (int i = 0; i < STARS; i++) {
            float roll = rnd.nextFloat();
            float r;
            float a;
            float y;
            int rgb;
            int region = -1;
            switch (form) {
                case GalaxyTraits.BARRED -> {
                    if (roll < 0.2F) {
                        // 中心のふくらみ
                        r = Math.min(0.28F, Math.abs((float) rnd.nextGaussian()) * 0.1F);
                        a = rnd.nextFloat() * Mth.TWO_PI;
                        y = (float) rnd.nextGaussian() * 0.05F * (1 - r * 2);
                        rgb = FxDraw.lerpRgb(coreRgb, 0xFFFFFF, rnd.nextFloat() * 0.5F);
                    } else if (roll < 0.42F) {
                        // 中心を横切る棒（黄色みのある古い星）
                        float along = Mth.clamp((float) rnd.nextGaussian() * 0.16F, -0.34F, 0.34F);
                        float across = (float) rnd.nextGaussian() * 0.035F;
                        r = Mth.sqrt(along * along + across * across);
                        a = base + (float) Math.atan2(across, along);
                        y = (float) rnd.nextGaussian() * 0.03F;
                        rgb = FxDraw.lerpRgb(coreRgb, 0xFFD8B0, rnd.nextFloat() * 0.6F);
                    } else if (roll < 0.9F) {
                        // 棒の両端から伸びる2本の腕
                        r = 0.32F + (float) Math.pow(rnd.nextFloat(), 0.85) * 0.68F;
                        int arm = i % 2;
                        region = arm;
                        a = base + Mth.PI * arm + (r - 0.32F) * twist + (float) rnd.nextGaussian() * 0.26F * (1.1F - r * 0.6F);
                        y = (float) rnd.nextGaussian() * 0.025F;
                        rgb = rnd.nextFloat() < 0.06F ? HII : FxDraw.lerpRgb(coreRgb, armRgb, Math.min(1, r * 1.6F));
                    } else {
                        r = rnd.nextFloat() * 1.05F;
                        a = rnd.nextFloat() * Mth.TWO_PI;
                        y = (float) rnd.nextGaussian() * 0.04F;
                        rgb = FxDraw.lerpRgb(0xFFD8B0, 0xFFFFFF, rnd.nextFloat() * 0.5F);
                    }
                }
                case GalaxyTraits.ELLIPTICAL -> {
                    // 腕のない、ふくらんだ古い星の集まり（中心ほど密。厚みもある）
                    float x = (float) rnd.nextGaussian() * 0.3F, z = (float) rnd.nextGaussian() * 0.3F;
                    r = Math.min(1.05F, Mth.sqrt(x * x + z * z));
                    a = (float) Math.atan2(z, x);
                    y = (float) rnd.nextGaussian() * 0.2F * (1 - r * 0.5F);
                    rgb = FxDraw.lerpRgb(0xFFD0A0, coreRgb, rnd.nextFloat() * 0.6F);
                    if (dye != null) {
                        rgb = FxDraw.lerpRgb(rgb, armRgb, rnd.nextFloat() * 0.6F);
                    }
                }
                case GalaxyTraits.RING -> {
                    if (roll < 0.18F) {
                        // 小さな核
                        r = Math.min(0.2F, Math.abs((float) rnd.nextGaussian()) * 0.07F);
                        a = rnd.nextFloat() * Mth.TWO_PI;
                        y = (float) rnd.nextGaussian() * 0.04F;
                        rgb = FxDraw.lerpRgb(coreRgb, 0xFFFFFF, rnd.nextFloat() * 0.5F);
                    } else if (roll < 0.86F) {
                        // 明るい輪（ところどころ星の生まれる赤い雲）
                        r = 0.72F + (float) rnd.nextGaussian() * 0.05F;
                        a = rnd.nextFloat() * Mth.TWO_PI;
                        y = (float) rnd.nextGaussian() * 0.02F;
                        rgb = rnd.nextFloat() < 0.08F ? HII : FxDraw.lerpRgb(armRgb, 0xFFFFFF, rnd.nextFloat() * 0.4F);
                    } else {
                        // 核と輪のあいだの、まばらな星
                        r = rnd.nextFloat() * 0.95F;
                        a = rnd.nextFloat() * Mth.TWO_PI;
                        y = (float) rnd.nextGaussian() * 0.03F;
                        rgb = FxDraw.lerpRgb(0xFFD8B0, armRgb, rnd.nextFloat() * 0.5F);
                    }
                }
                case GalaxyTraits.IRREGULAR -> {
                    float x, z;
                    if (roll < 0.74F) {
                        // 星の生まれる塊と、塊をつなぐ流れ（若い青白い星と赤い雲）
                        region = roll < 0.4F ? i % clumps.length : -1;
                        float[] c = region >= 0 ? clumps[region] : bridges[rnd.nextInt(bridges.length)];
                        x = c[0] + (float) rnd.nextGaussian() * c[2] * 0.8F;
                        z = c[1] + (float) rnd.nextGaussian() * c[2] * 0.8F;
                        rgb = rnd.nextFloat() < 0.08F ? HII : FxDraw.lerpRgb(armRgb, 0xFFFFFF, rnd.nextFloat() * 0.5F);
                    } else {
                        // 全体を包む、淡い円盤の古い星
                        x = (float) rnd.nextGaussian() * 0.4F;
                        z = (float) rnd.nextGaussian() * 0.4F;
                        rgb = FxDraw.lerpRgb(0xFFD8B0, 0xFFFFFF, rnd.nextFloat() * 0.5F);
                    }
                    r = Math.min(1.05F, Mth.sqrt(x * x + z * z));
                    a = (float) Math.atan2(z, x);
                    y = (float) rnd.nextGaussian() * 0.05F;
                }
                default -> {
                    if (roll < 0.24F) {
                        // 中心のふくらみ（暖かい色の星が密に集まる）
                        r = Math.min(0.32F, Math.abs((float) rnd.nextGaussian()) * 0.12F);
                        a = rnd.nextFloat() * Mth.TWO_PI;
                        y = (float) rnd.nextGaussian() * 0.06F * (1 - r * 2);
                        rgb = FxDraw.lerpRgb(coreRgb, 0xFFFFFF, rnd.nextFloat() * 0.5F);
                    } else if (roll < 0.9F) {
                        // 渦の腕（外へ行くほど腕の色に、ところどころ星の生まれる赤い雲）
                        r = 0.08F + (float) Math.pow(rnd.nextFloat(), 0.85) * 0.92F;
                        int arm = i % arms;
                        region = arm;
                        a = base + Mth.TWO_PI * arm / arms + r * twist + (float) rnd.nextGaussian() * 0.32F * (1.1F - r * 0.6F);
                        y = (float) rnd.nextGaussian() * 0.025F;
                        rgb = rnd.nextFloat() < 0.06F ? HII : FxDraw.lerpRgb(coreRgb, armRgb, Math.min(1, r * 1.6F));
                        if (rnd.nextFloat() < 0.25F) {
                            rgb = FxDraw.lerpRgb(rgb, 0xFFFFFF, 0.6F);
                        }
                    } else {
                        // 腕のあいだの古い星
                        r = rnd.nextFloat() * 1.05F;
                        a = rnd.nextFloat() * Mth.TWO_PI;
                        y = (float) rnd.nextGaussian() * 0.04F;
                        rgb = FxDraw.lerpRgb(0xFFD8B0, 0xFFFFFF, rnd.nextFloat() * 0.5F);
                    }
                }
            }
            float size = 0.008F + rnd.nextFloat() * 0.014F;
            if (rnd.nextFloat() < 0.04F) {
                size *= 2.4F;                                            // ひときわ明るい星
            }
            stars[i] = new Star(r, a, y, size, GalaxyCloud.saturate(rgb, key.saturation()),
                    0.05F + rnd.nextFloat() * 0.12F, rnd.nextFloat() * Mth.TWO_PI);
            // 不規則銀河は星団の中心が核の近くにも外縁にもある。特異点の影の外まで候補を広げる。
            boolean candidate = form == GalaxyTraits.IRREGULAR ? r >= 0.2F : r >= 0.35F && r <= 0.9F;
            if (region >= 0 && candidate && anchors[region] == null) anchors[region] = stars[i];
        }
        float tilt = 10 + rnd.nextFloat() * 50;
        // i % arms で配置した順に2/4/8個飛ばすと同じ腕だけが消える。生成後に一度だけ順を混ぜ、
        // 遠くではその先頭部分を描く。近づいても既に見えている星の位置は変わらない。
        for (int i = stars.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            Star swap = stars[i];
            stars[i] = stars[j];
            stars[j] = swap;
        }
        int first = 0;
        for (Star anchor : anchors) {
            if (anchor == null) continue;
            int index = first;
            while (stars[index] != anchor) index++;
            stars[index] = stars[first];
            stars[first++] = anchor;
        }
        GalaxyCloud cloud = new GalaxyCloud(seed, traits, arms, twist, base, clumps, bridges, armRgb, coreRgb,
                key.mosaic(), key.saturation());
        return new Shape(stars, GalaxyCloud.saturate(coreRgb, key.saturation()), GalaxyCloud.saturate(armRgb, key.saturation()),
                tilt, cloud, key.mosaic(), GalaxyTraits.singularity(traits), form, key.saturation());
    }

    /**
     * 不規則な銀河の、星の生まれる塊（中心からの位置と広がり）。間隔も距離もふぞろいにしながら中心のまわりを巡らせ、
     * 片側に寄ったり、ばらばらの点に見えたりしないようにする。特異点があれば、その光に埋もれない所まで離す。
     */
    private static float[][] clumps(Random rnd, float base, boolean singularity) {
        float[][] clumps = new float[6][];
        for (int c = 0; c < clumps.length; c++) {
            float r = (singularity ? 0.58F : 0.34F) + rnd.nextFloat() * (singularity ? 0.27F : 0.48F);
            float a = base + Mth.TWO_PI * (c + rnd.nextFloat() * 0.8F) / clumps.length;
            clumps[c] = new float[] {Mth.cos(a) * r, Mth.sin(a) * r, 0.085F + rnd.nextFloat() * 0.075F};
        }
        return clumps;
    }

    /** 隣り合う塊をつなぐ、ガスと星の流れ（最後と最初の間は空けて、輪ではなく崩れた渦にする）。 */
    private static float[][] bridges(float[][] clumps) {
        int steps = 6;
        float[][] bridges = new float[Math.max(0, clumps.length - 1) * steps][];
        for (int i = 0; i < bridges.length; i++) {
            float[] from = clumps[i / steps], to = clumps[i / steps + 1];
            float k = (i % steps + 0.5F) / steps;
            float start = (float) Math.atan2(from[1], from[0]);
            float turn = Mth.positiveModulo((float) Math.atan2(to[1], to[0]) - start, Mth.TWO_PI);
            float a = start + turn * k;
            float r = Mth.lerp(k, Mth.sqrt(from[0] * from[0] + from[1] * from[1]), Mth.sqrt(to[0] * to[0] + to[1] * to[1]));
            bridges[i] = new float[] {Mth.cos(a) * r, Mth.sin(a) * r, 0.07F};
        }
        return bridges;
    }

    /** 長く稼働したワールドでも回転・瞬きを小数tickまで補間する。 */
    static float rotation(long ticks, float partial, double rate) {
        return (float) (((ticks + (double) partial) * rate) % Math.TAU);
    }

    /** 創世炉の窓とエンディングでは、同じ立体を斜め上から見る。 */
    static void preview(GuiGraphicsExtractor g, float cx, float cy, float radius, double time, long seed, int traits, float brightness) {
        if (radius < 0.1F || brightness <= 0) return;
        Shape shape = shape(seed, traits);
        // 光芒は円盤の外へ伸びるので、描く範囲は余裕を持たせる
        g.submitGuiElementRenderState(new GuiMeshState(g, cx, cy, radius * 2.6F, (pose, vc) -> render(pose, new Vector3f(), vc, new Vector3f(1, 0, 0),
                new Vector3f(0, 1, 0), new Quaternionf().rotationX(-0.68F), shape, radius,
                AnimationTime.radians(time * 0.004), brightness, time, 0, radius < 48 ? 2 : 1, 1, GalaxyView.Target.GUI)));
    }

    /** 設定の明るさ。 */
    private static double strength() {
        return ClientConfig.SPEC.isLoaded() ? ClientConfig.GALAXY_BRIGHTNESS.get() : 1;
    }

    /** eye は、pose の変換後の座標での目の位置（{@link SnapshotBlockRenderer#eye}。空はカメラが原点、GUI は使わない）。 */
    static void render(PoseStack.Pose pose, Vector3f eye, VertexConsumer vc, Vector3f right, Vector3f up, Quaternionf tilt,
                       Shape shape, float radius, float spin, float brightness, double time, float heat,
                       int stride, float birth, GalaxyView.Target target) {
        if (radius < 0.0001F || brightness <= 0.003F || birth <= 0) return;
        var view = new GalaxyView(pose, eye, vc, right, up, tilt, shape, radius, spin, (float) (brightness * strength()), target);
        view.draw(time, heat, stride, birth, density());
    }

    private static float density() {
        return ClientConfig.SPEC.isLoaded() ? ClientConfig.GALAXY_STAR_DENSITY.get().floatValue() : 1;
    }

    /** 展示の銀河の後ろに敷く淡い夜空（vc は {@link FxDraw#lateGlow}）。 */
    static void backdrop(PoseStack.Pose pose, Vector3f eye, VertexConsumer vc, Vector3f right, Vector3f up, Quaternionf tilt,
                         Shape shape, float radius, float strength) {
        new GalaxyView(pose, eye, vc, right, up, tilt, shape, radius, 0, 1, GalaxyView.Target.WORLD).backdrop(strength);
    }

    /** 展示の銀河に重ねる足し合わせの光（vc は {@link JetForgeRenderTypes#GLOW}）。 */
    static void glow(PoseStack.Pose pose, Vector3f eye, VertexConsumer vc, Vector3f right, Vector3f up, Quaternionf tilt,
                     Shape shape, float radius, float spin, float brightness, int stride) {
        new GalaxyView(pose, eye, vc, right, up, tilt, shape, radius, spin, (float) (brightness * strength()), GalaxyView.Target.GLOW).glow(stride, density());
    }
}
