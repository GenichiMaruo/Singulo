package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import com.mojang.blaze3d.vertex.PoseStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * ワールドの光（entityTranslucentEmissive の白い絵）の描き方を2つ直す。どちらもブロックエンティティをすべて描き終えた時点にまとめて描く。
 * <ul>
 *   <li>奥から順に描く: 装置を描く順のままだと、あとに描かれた奥の光や装置が手前の光の上に重なる。全部の光を1つにまとめ、面ごとに
 *       遠い順に並べ替えて、固体をすべて描いたあとで描く</li>
 *   <li>深度も書く: 光は深度を書かないので、あとから描かれる水・窓・雲が光の手前に割り込む。光と同じ形を、明るい所（不透明度 0.6 以上）
 *       だけ深度に書く。ぼんやりした光の縁は書かないので、後ろの景色は隠さない</li>
 * </ul>
 * 鍛造炉のジェットとビームだけは、ワールドを描き終えたあとで足す（{@link #additive}）。
 * シェーダーパック使用時は何もせず、ふつうの描き方のままシェーダーパックに任せる。重力レンズの前後に分ける光（{@link JetGroup}）だけは、
 * レンズと同じく合成のあとで足す（先に描くと、レンズの影と円盤が手前のジェットを塗りつぶす）。
 *
 * <h2>雲との前後（0.27.0 でまとめた）</h2>
 * {@link #of} は明るい所しか深度を書かないので、淡い光（消えかけのビーム・光の縁・リフトの道など）はあとから描く雲に上書きされる
 * （雲が光より奥にあっても、雲が手前に見える）。淡い光や、すぐ消える光は「あとで描く光」（{@link #late}・{@link #additive}）にする。
 * 体のように重なり順が大事な半透明の光は {@link #sky} にする（雲のほうを先に描く）。
 * あとで描く光は、雲と天気を描き終えてから、固体の奥行きに雲の奥行きだけを重ねた奥行き（{@code late_depth} のシェーダー）と比べて描く:
 * 手前の雲は光を隠し、奥の雲は光に重ならない。ガラスや水の奥行きは入れない（窓の奥の光が消えないように）。
 * <ul>
 *   <li>{@link #late}: ふつうの半透明の光（白い絵に頂点の色。面を遠い順に並べ替える）。昼の空の前でも見える芯の色に</li>
 *   <li>{@link #additive}: 足し合わせの光（{@link JetForgeRenderTypes#GLOW}・{@link JetForgeRenderTypes#BEAM_TYPE}）。光の暈に。
 *       アンドロイドの装甲板の殻（{@link #ARMOR_HEX}・{@link #ARMOR_COLLAPSAR}）も</li>
 * </ul>
 * ワールドの半透明の光を {@code RenderType.entityTranslucentEmissive} などで直接描かない（ブロックエンティティの時点で描かれ、雲が上に重なる）。
 */
final class GlowDepth extends RenderType {
    @Nullable
    private static ShaderInstance shader;

    private static final RenderType TYPE = create("singulo_glow_depth", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
            1536, false, false, CompositeState.builder()
                    .setShaderState(new ShaderStateShard(() -> shader))
                    .setWriteMaskState(DEPTH_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    /** 光そのもの（entityTranslucentEmissive と同じ描き方で、面を遠い順に並べ替える）。 */
    private static final RenderType COLOR = create("singulo_glow_sorted", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
            1536, false, true, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                    .setTextureState(new TextureStateShard(FxDraw.WHITE, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOverlayState(OVERLAY)
                    .createCompositeState(false));

    /**
     * 管の中の液体（液体パイプ）の色。深度は書かず、面を遠い順に並べて重ねる。深度を書くと、並べ替えの順がずれた所で手前の面が
     * 奥の面をはじいて、面が抜けて見える（中心の箱・腕・流れの帯が重なり合うため）。
     */
    private static final RenderType FLUID_COLOR = create("singulo_pipe_fluid", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
            1536, false, true, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER)
                    .setTextureState(new TextureStateShard(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));

    /** 夜空専用。エンティティの発光シェーダーも法線で光量が変わるため、星の色は位置と色だけで描く。 */
    static final RenderType SKY_COLOR = create("singulo_galaxy_sky", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
            4096, false, true, CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));

    /** 管の中の液体の深度（色のあとに、同じ形を深度だけ書く。あとから描く窓のガラスや水が、液体の手前に割り込まないように）。 */
    private static final RenderType FLUID_DEPTH = create("singulo_pipe_fluid_depth", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
            1536, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER)
                    .setTextureState(new TextureStateShard(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS, false, false))
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY)
                    .setWriteMaskState(DEPTH_WRITE)
                    .createCompositeState(false));

    /**
     * あとで描く、ふつうの半透明の光（{@link #late}）。entityTranslucentEmissive と同じ描き方で、面を遠い順に並べ替え、深度は書かない。
     */
    static final RenderType LATE_COLOR = create("singulo_late_glow", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
            1536, false, true, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                    .setTextureState(new TextureStateShard(FxDraw.WHITE, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOverlayState(OVERLAY)
                    .createCompositeState(false));

    /**
     * アンドロイドの装甲板の、六角の殻と重力場の殻。バニラの energySwirl は足し合わせの光なのに奥行きも書くので、殻の奥にいる
     * アンドロイドが、あとから描かれるときに消える。奥行きを書かずに、固体をすべて描いたあとで足す。模様は頂点の UV をずらして流す
     * （描き方ごとに入れ物が1つなので、流れの位置は描き方に持たせない）。
     */
    static final RenderType ARMOR_HEX = armorShell("hex", Singulo.id("textures/entity/android_shield_hex.png"));
    static final RenderType ARMOR_COLLAPSAR = armorShell("collapsar", Singulo.id("textures/entity/android_shield_collapsar.png"));

    private static RenderType armorShell(String name, ResourceLocation texture) {
        return create("singulo_armor_shell_" + name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENERGY_SWIRL_SHADER)
                        .setTextureState(new TextureStateShard(texture, false, false))
                        .setTransparencyState(ADDITIVE_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false));
    }

    private static final MultiBufferSource.BufferSource FLUID_SOURCE = fluidSource();

    private static MultiBufferSource.BufferSource fluidSource() {
        java.util.Map<RenderType, BufferBuilder> buffers = new java.util.LinkedHashMap<>();
        buffers.put(FLUID_COLOR, new BufferBuilder(1 << 18));
        buffers.put(FLUID_DEPTH, new BufferBuilder(1 << 18));
        return MultiBufferSource.immediateWithBuffers(buffers, new BufferBuilder(1 << 10));
    }

    /**
     * 管の中の液体の入れ物。ワールドの中では色と深度の2つに同じ面を書き、ブロックエンティティを描き終えた時点で、色（遠い順）→
     * 深度の順にまとめて描く。ワールドの外やシェーダーパック使用時は、これまでどおりの描き方（{@link FluidLook#buffer}）。
     */
    static VertexConsumer fluid(MultiBufferSource buffers) {
        if (!active || GravitationalLensing.shaderPackInUse()) {
            return FluidLook.buffer(buffers);
        }
        glowPending = true;
        return VertexMultiConsumer.create(FLUID_SOURCE.getBuffer(FLUID_COLOR), FLUID_SOURCE.getBuffer(FLUID_DEPTH));
    }

    private static final RenderType MOUNTED_ANDROID_LIGHT = create("singulo_mounted_android_light",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));
    private static final MultiBufferSource.BufferSource MOUNTED_ANDROID_SOURCE =
            MultiBufferSource.immediate(new BufferBuilder(1536));

    /** Spark casings and their inset lamps are one optical surface in the Fancy scene buffer. */
    static VertexConsumer mountedAndroidLight(MultiBufferSource buffers) {
        if (!active || AndroidRenderer.inGui || GravitationalLensing.shaderPackInUse()
                || net.minecraft.client.Minecraft.useShaderTransparency()) {
            return AndroidWeaponLight.lightning(buffers, AndroidWeaponLight.Layer.GLOW);
        }
        glowPending = true;
        return MOUNTED_ANDROID_SOURCE.getBuffer(MOUNTED_ANDROID_LIGHT);
    }

    private static final MultiBufferSource.BufferSource SOURCE = MultiBufferSource.immediate(new BufferBuilder(1 << 18));
    private static final MultiBufferSource.BufferSource COLOR_SOURCE = MultiBufferSource.immediate(new BufferBuilder(1 << 20));
    /** 鍛造炉のジェットとビーム（加算の光）。種類ごとに入れ物を分けて、水や雲まで描き終えてからまとめて描く。 */
    private static final LateSource JET_SOURCE = jetSource();
    /** このフレームに描くジェットがあるか。 */
    private static boolean jetsPending;
    // Legacy AFTER_LEVEL exposes the projection stack, not the model-view stack.
    // Capture the matrix under which the buffered block-entity vertices were built.
    private static final org.joml.Matrix4f jetModelView = new org.joml.Matrix4f();
    /** 実体とブロックエンティティの頂点を画面へ写すときの行列（1.20.1 では頂点がカメラの向きまで含む）。 */
    static org.joml.Matrix4f entityModelView() {
        return jetModelView;
    }

    /** 固体と白い光だけの奥行き（ジェットはこれと比べる）。 */
    @Nullable
    private static TextureTarget solidDepth;
    /** solidDepth がこのフレームに写したものか（写していなければ前のフレームの古い奥行き）。 */
    private static boolean solidDepthFresh;

    /**
     * 透ける物（ガラス・水など）を描く前の、固体だけの奥行き（このフレームに写していなければ null）。重力レンズが、手前の物に
     * 隠れるかを見るのに使う。
     */
    @Nullable
    static RenderTarget solidDepthThisFrame() {
        return solidDepthFresh ? solidDepth : null;
    }
    /** 固体に雲を重ねた奥行きと、このフレームに作ったものか。 */
    @Nullable
    private static TextureTarget cloudDepth;
    private static boolean cloudDepthFresh;
    /**
     * あとで描く光の描き込み先: 色は main、奥行きは固体（と雲）。光は奥行きを書かないので、main の奥行きを写して入れ替え、
     * 描いてから戻す必要がない（4K では1回の往復が約 0.25 ms で、ジェットの組ごとに2回かかっていた）。
     */
    private static int lateFramebuffer;

    private static LateSource jetSource() {
        return jetSource(1 << 20);
    }

    /**
     * あとで描く光の入れ物。白い半透明の光と足し合わせの光は {@link FxBatch} に集めて GPU で形を作り、模様や絵のある光は頂点で受け取る。
     */
    private static final class LateSource implements MultiBufferSource {
        private final MultiBufferSource.BufferSource rest;
        private final FxBatch soft = new FxBatch(FxBatch.Look.LIT);
        private final FxBatch bright = new FxBatch(FxBatch.Look.ADDITIVE);
        private final FxBatch tubes = new FxBatch(FxBatch.Look.TUBE);

        private LateSource(MultiBufferSource.BufferSource rest) {
            this.rest = rest;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            if (FxBatch.available()) {
                if (type == LATE_COLOR) return soft;
                if (type == JetForgeRenderTypes.GLOW) return bright;
            }
            return rest.getBuffer(type);
        }

        /** 半透明を先に（足し合わせの光は順によらない）。 */
        void endBatch() {
            soft.draw(LATE_COLOR, null);
            bright.draw(JetForgeRenderTypes.GLOW, null);
            tubes.draw(JetForgeRenderTypes.BEAM_TYPE, null);
            rest.endBatch();
        }

        void close() {
            soft.close();
            bright.close();
            tubes.close();
        }
    }

    /** あとで描く光の受け口。どの入れ物に書くかと、書いたことの印を持つ。 */
    private record Late(MultiBufferSource world, LateSource source, Runnable mark) implements MultiBufferSource {
        @Override
        public VertexConsumer getBuffer(RenderType type) {
            if (!lateType(type)) return world.getBuffer(type);
            mark.run();
            return source.getBuffer(type);
        }
    }

    /** ジェットの筒を GPU で作るときの入れ物。使えなければ null（頂点で {@link JetForgeRenderTypes#BEAM_TYPE} に書く）。 */
    @Nullable
    static FxBatch tubes(MultiBufferSource buffers) {
        if (!(buffers instanceof Late late) || !FxBatch.available()) return null;
        late.mark.run();
        return late.source.tubes;
    }

    /** size は最初に取る大きさ（足りなければ伸びる）。 */
    private static LateSource jetSource(int size) {
        java.util.Map<RenderType, BufferBuilder> buffers = new java.util.LinkedHashMap<>();
        buffers.put(LATE_COLOR, new BufferBuilder(Math.min(size, 1 << 16)));   // 半透明を先に（足し合わせの光は順によらない）
        buffers.put(JetForgeRenderTypes.GLOW, new BufferBuilder(size));
        buffers.put(JetForgeRenderTypes.BEAM_TYPE, new BufferBuilder(size));
        buffers.put(ARMOR_HEX, new BufferBuilder(1 << 12));
        buffers.put(ARMOR_COLLAPSAR, new BufferBuilder(1 << 12));
        return new LateSource(MultiBufferSource.immediateWithBuffers(buffers, new BufferBuilder(1 << 10)));
    }

    /**
     * 鍛造炉のジェットとビームの入れ物。ワールドを描き終えたあと、固体だけの奥行きと比べて足す。重力レンズとの順は
     * {@link GravitationalLensing} が決める（奥のレンズ → ジェット → 手前のレンズ）。
     * 深度は書かない（書くと重力レンズがジェットを手前の物と見て、歪みが切れる）。
     * 加算の光なので、半透明の物やほかの光との前後はほとんど見た目に出ない。
     */
    static MultiBufferSource additive(MultiBufferSource buffers) {
        return late(buffers, JET_SOURCE, () -> jetsPending = true);
    }

    /** ワールドの外やシェーダーパック使用時は、ふつうの入れ物。 */
    private static MultiBufferSource late(MultiBufferSource buffers, LateSource source, Runnable mark) {
        if (active && !GravitationalLensing.shaderPackInUse()) return new Late(buffers, source, mark);
        return type -> buffers.getBuffer(type == LATE_COLOR ? RenderType.entityTranslucentEmissive(FxDraw.WHITE) : type);
    }

    private static boolean lateType(RenderType type) {
        return type == JetForgeRenderTypes.GLOW || type == JetForgeRenderTypes.BEAM_TYPE || type == LATE_COLOR
                || type == ARMOR_HEX || type == ARMOR_COLLAPSAR;
    }

    /**
     * あとで描く、ふつうの半透明の光の入れ物（白い絵に頂点の色。{@link FxDraw} の形をそのまま描ける）。雲と天気を描き終えてから、
     * 固体と雲の奥行きと比べて描く。ワールドの外やシェーダーパック使用時は、ふつうの半透明の光る面。
     */
    static VertexConsumer late(MultiBufferSource buffers) {
        return additive(buffers).getBuffer(LATE_COLOR);
    }

    /**
     * 鍛造炉1基ぶんのジェットの光。炉心のブラックホール（重力レンズ）より奥の光（far）と手前の光（near）を分けて持ち、
     * {@link GravitationalLensing} が遠い炉から順に「奥の光 → その炉のレンズ → 手前の光」と描く。
     * 手前の光をレンズより先に描くと、ブラックホールの影と円盤が、カメラとのあいだにあるジェットの上に出てしまう。
     */
    static final class JetGroup {
        final Vec3 core;
        final LensGroup lensGroup = new LensGroup();
        private final LateSource far;
        private final LateSource near;
        private boolean farPending;
        private boolean nearPending;
        /** 手前の光の前に重ねる立体のプラズマ。 */
        private final List<PlasmaVolume.Cloud> volumes = new ArrayList<>();

        /** レンズを掛けたあとで、立体のプラズマを重ねる（{@link PlasmaVolume#available} のときだけ渡す）。 */
        void volume(PlasmaVolume.Cloud cloud) {
            volumes.add(cloud);
            nearPending = true;
        }

        /** 炉心より奥（near が false）か手前（true）に、これから足す光があるか。 */
        boolean pending(boolean near) {
            return near ? nearPending : farPending;
        }

        private JetGroup(Vec3 core, LateSource far, LateSource near) {
            this.core = core;
            this.far = far;
            this.near = near;
        }
    }

    private static final List<JetGroup> GROUPS = new ArrayList<>();
    /** 炉ごとの入れ物の使い回し（フレームごとに作らない）。 */
    private static final List<LateSource> POOL = new ArrayList<>();
    private static int pooled;

    static void clear() {
        active = latePending = jetsPending = glowPending = skyPending = solidDepthFresh = beforeCloudsFresh = cloudsDrawn = cloudDepthFresh = false;
        opaqueBlockLayers.clear();
        GROUPS.clear();
        JET_PATHS.clear();
        pooled = 0;
        POOL.forEach(LateSource::close);
        POOL.clear();
        JET_SOURCE.close();
        LATE_SOURCE.close();
        GLOW.close();
        UNDER.close();
        FxBatch.clear();
        if (solidDepth != null) solidDepth.destroyBuffers();
        if (cloudDepth != null) cloudDepth.destroyBuffers();
        if (beforeClouds != null) beforeClouds.destroyBuffers();
        solidDepth = cloudDepth = beforeClouds = null;
        if (lateFramebuffer != 0) GlStateManager._glDeleteFramebuffers(lateFramebuffer);
        lateFramebuffer = 0;
    }

    private static LateSource pooledSource() {
        if (pooled == POOL.size()) {
            POOL.add(jetSource(1 << 16));
        }
        return POOL.get(pooled++);
    }

    /** このフレームの光を、レンズとはさんで描けるか。 */
    private static boolean withLenses() {
        return active && (!GravitationalLensing.shaderPackInUse() || GravitationalLensing.afterShaderPack());
    }

    /** 炉心 core の炉のジェットの組を、このフレームに作る。ワールドの外や、シェーダーパック使用時にレンズを切っていれば null（ふつうの入れ物に描く）。 */
    @Nullable
    static JetGroup group(Vec3 core) {
        if (!withLenses()) {
            return null;
        }
        JetGroup g = new JetGroup(core, pooledSource(), pooledSource());
        GROUPS.add(g);
        return g;
    }

    /** 組 group の、炉心より奥（near が false）か手前（true）の光の入れ物。group が null ならふつうの {@link #additive}。 */
    static MultiBufferSource additive(MultiBufferSource buffers, @Nullable JetGroup group, boolean near) {
        if (group == null) {
            return additive(buffers);
        }
        return near ? new Late(buffers, group.near, () -> group.nearPending = true)
                : new Late(buffers, group.far, () -> group.farPending = true);
    }

    /** このフレームの炉ごとのジェットの組。 */
    static List<JetGroup> jetGroups() {
        return GROUPS;
    }

    /**
     * 重力レンズを掛け終えたあとで足す光（アンドロイドの妖精の羽など、ブラックホールの近くでも歪みの手前に見せたい物）。
     * ジェットと同じく深度は書かず、固体の奥行きと比べて足す。
     */
    private static final LateSource LATE_SOURCE = jetSource(1 << 16);
    private static boolean latePending;

    /** 重力レンズのあとで足す光の入れ物（ワールドの外やシェーダーパック使用時は、ふつうの入れ物）。 */
    static MultiBufferSource afterLensing(MultiBufferSource buffers) {
        return late(buffers, LATE_SOURCE, () -> latePending = true);
    }

    /** このフレームに、レンズの前後に合わせて描く「あとで描く光」があるか。 */
    static boolean lateGlowPending() {
        if (jetsPending) return true;
        for (JetGroup g : GROUPS) {
            if (g.farPending || g.nearPending) return true;
        }
        return false;
    }

    /** 組のない「あとで描く光」があるか。 */
    static boolean sharedJetsPending() {
        return jetsPending;
    }

    private static boolean anyPending() {
        return latePending || lateGlowPending();
    }

    /** ジェットの通り道: 出している炉心と両端。 */
    private record JetPath(Vec3 core, Vec3 from, Vec3 to) {}

    private static final List<JetPath> JET_PATHS = new ArrayList<>();
    /** ジェットの太さのめやす（ブロック）。これより離れて見える所は重ならない。 */
    private static final double JET_REACH = 3;

    /** このフレームのジェットの通り道を覚える（レンズとの前後を決めるのに使う）。 */
    static void jetPath(Vec3 core, Vec3 from, Vec3 to) {
        if (withLenses()) {
            JET_PATHS.add(new JetPath(core, from, to));
        }
    }

    /**
     * pos にあるレンズが、カメラから見てジェットの奥にあるか。半径 region のレンズと画面で重なる所のジェットが、レンズより手前なら奥。
     * ジェットを出している本人のレンズは奥に数えない（ジェットごと歪めて見せる）。
     */
    static boolean behindJet(Vec3 camera, Vec3 pos, float region) {
        Vec3 toLens = pos.subtract(camera);
        double distance = toLens.length();
        if (distance < 1.0E-3) {
            return false;
        }
        Vec3 view = toLens.scale(1 / distance);
        double reach = (region + JET_REACH) / distance;
        for (JetPath jet : JET_PATHS) {
            if (jet.core.distanceToSqr(pos) < 1) {
                continue;
            }
            for (int i = 0; i <= 32; i++) {
                Vec3 toPoint = jet.from.lerp(jet.to, i / 32.0).subtract(camera);
                double along = toPoint.dot(view);
                if (along > 0.5 && along < distance && toPoint.subtract(view.scale(along)).length() / along <= reach) {
                    return true;
                }
            }
        }
        return false;
    }

    /** ワールドの中で光を描いている間だけ true（手に持った物や画面の絵は対象にしない）。 */
    private static boolean active;
    private static boolean glowPending;
    private static final Set<RenderType> opaqueBlockLayers = new LinkedHashSet<>();

    /** Vanilla drains the fixed block sheets before AFTER_BLOCK_ENTITIES, but can leave a textured door or machine in the shared buffer. */
    static VertexConsumer opaque(MultiBufferSource buffers, RenderType type) {
        if (active) opaqueBlockLayers.add(type);
        return buffers.getBuffer(type);
    }

    static boolean inWorld() {
        return active;
    }

    private GlowDepth(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling, boolean sort,
                      Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

    /** 光を描き終えてから描く、半透明の固体（最後の記録者の翼の骨）。 */
    private static final MultiBufferSource.BufferSource GLAZED_SOURCE = MultiBufferSource.immediate(new com.mojang.blaze3d.vertex.BufferBuilder(1 << 16));

    /**
     * 少し透ける固体の入れ物（外向きの面だけ・陰影つき）。光の色と深度を書き終えたあとで描くので、光との前後は深度で決まる:
     * 手前の光（羽根）は上に重なり、奥の光は透けて見える。光と一緒に並べ替えると、長い面と小さな面の前後が視点で入れ替わってちらつく。
     */
    static VertexConsumer glazed(MultiBufferSource buffers, ResourceLocation texture) {
        RenderType type = RenderType.entityTranslucentCull(texture);
        if (!active || shader == null || GravitationalLensing.shaderPackInUse()) {
            return buffers.getBuffer(type);
        }
        glowPending = true;
        return GLAZED_SOURCE.getBuffer(type);
    }

    /** {@link #of} の光を GPU で作るときの入れ物と、その下に敷く足し合わせの光。 */
    private static final FxBatch GLOW = new FxBatch(FxBatch.Look.LIT), UNDER = new FxBatch(FxBatch.Look.ADDITIVE);

    /** このフレームに、固体のあとで描く物がある（{@link HangingDrop}）。 */
    static void needGlowPass() {
        glowPending = true;
    }

    /**
     * {@link #of} の光より先に、固体の上へ足す光（ケーブルの被膜）。奥行きは書かない。まとめて描けないときは type の描き方。
     */
    static VertexConsumer under(MultiBufferSource buffers, RenderType type) {
        if (!active || !FxBatch.available()) return buffers.getBuffer(type);
        glowPending = true;
        return UNDER;
    }

    /** 光の入れ物。白い絵の光だけまとめて描く（模様のある絵は透ける所まで深度に書いてしまうので、これまでどおり）。 */
    static VertexConsumer of(MultiBufferSource buffers, ResourceLocation texture) {
        if (!active || shader == null || !FxDraw.WHITE.equals(texture) || GravitationalLensing.shaderPackInUse()) {
            return buffers.getBuffer(RenderType.entityTranslucentEmissive(texture));
        }
        glowPending = true;
        if (FxBatch.available()) return GLOW;
        return VertexMultiConsumer.create(SOURCE.getBuffer(TYPE), COLOR_SOURCE.getBuffer(COLOR));
    }

    /** このフレームに {@link #sky} の光があるか。 */
    private static boolean skyPending;

    /**
     * 空を背にする、半透明の大きな体（最後の記録者の翼など）の光の入れ物。描き方は {@link #of} と同じで、このフレームの雲を
     * 光より先に描かせる（{@link JetCloudOrdering}）。奥の雲は羽を通して透け、手前の雲は羽を隠す。
     * {@link #late} と違い、固体・骨・手前のガラスとの重なり順は変わらない。
     */
    static VertexConsumer sky(MultiBufferSource buffers) {
        if (active && !GravitationalLensing.shaderPackInUse()) skyPending = true;
        return of(buffers, FxDraw.WHITE);
    }

    static boolean skyGlowPending() {
        return skyPending;
    }

    static void registerShaders(RegisterShadersEvent event) {
        shader = null;
        cloudShader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("glow_depth"), DefaultVertexFormat.NEW_ENTITY),
                    s -> shader = s);
        } catch (IOException e) {
            // 読めなければ深度を書かない（これまでどおりの見た目）で続ける
            Singulo.LOGGER.error("光の深度のシェーダーを読めなかった", e);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("late_depth"), DefaultVertexFormat.POSITION),
                    s -> cloudShader = s);
        } catch (IOException e) {
            // 読めなければ、あとで描く光は固体の奥行きだけと比べる（これまでどおり）
            Singulo.LOGGER.error("雲の奥行きのシェーダーを読めなかった", e);
        }
    }

    // ------------------------------------------------------------------ 雲の奥行き

    @Nullable
    private static ShaderInstance cloudShader;
    /** 雲を描く前の奥行き（固体・ガラス・水）。 */
    @Nullable
    private static TextureTarget beforeClouds;
    /** beforeClouds をこのフレームに写したか、雲と天気を描き終えたか。 */
    private static boolean beforeCloudsFresh, cloudsDrawn;

    /** 雲を描く直前（粒子のあと）: このフレームにあとで描く光があれば、今の奥行きを写しておく。 */
    private static void captureBeforeClouds() {
        if (!solidDepthFresh || cloudShader == null || !anyPending()) return;
        RenderTarget main = net.minecraft.client.Minecraft.getInstance().getMainRenderTarget();
        try (var bindings = new FramebufferBindings()) {
            beforeClouds = sized(beforeClouds, main);
            copyDepth(main, beforeClouds);
            beforeCloudsFresh = true;
        }
    }

    /**
     * あとで描く光が比べる奥行き。雲を描き終えていれば、固体の奥行きに雲の奥行きだけを重ねたもの（1フレームに1度だけ作る）。
     * 雲の奥行きがなければ（雲より前に描くとき・シェーダーがない）、固体の奥行きだけ。
     */
    private static RenderTarget lateDepth(RenderTarget main) {
        if (!cloudsDrawn || cloudShader == null) return solidDepth;
        if (cloudDepthFresh) return cloudDepth;

        RenderTarget before = beforeClouds, after = main;
        RenderTarget clouds = net.minecraft.client.Minecraft.getInstance().levelRenderer.getCloudsTarget();
        if (clouds != null) {
            // Fabulous composites into main, so its post-composite depth is not the clouds' depth.
            // The separate target starts empty: only samples closer than solid geometry can hide light.
            if (clouds.width != main.width || clouds.height != main.height || clouds.getDepthTextureId() < 0) {
                return solidDepth;
            }
            before = solidDepth;
            after = clouds;
        } else if (!beforeCloudsFresh || before == null) {
            return solidDepth;
        }
        cloudDepth = sized(cloudDepth, main);
        cloudDepth.bindWrite(false);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        cloudShader.setSampler("SolidDepth", solidDepth.getDepthTextureId());
        cloudShader.setSampler("BeforeClouds", before.getDepthTextureId());
        cloudShader.setSampler("AfterClouds", after.getDepthTextureId());
        cloudShader.apply();
        try {
            var triangle = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
            triangle.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
            triangle.vertex(-1, -1, 0).endVertex();
            triangle.vertex(3, -1, 0).endVertex();
            triangle.vertex(-1, 3, 0).endVertex();
            com.mojang.blaze3d.vertex.BufferUploader.draw(triangle.end());
        } finally {
            cloudShader.clear();
            com.mojang.blaze3d.vertex.VertexBuffer.unbind();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.bindTexture(previousTexture);
        }
        cloudDepthFresh = true;
        return cloudDepth;
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            active = true;
            GravitationalLensing.nextFrame(event.getPoseStack());
            opaqueBlockLayers.clear();
            solidDepthFresh = skyPending = false;
            beforeCloudsFresh = cloudsDrawn = cloudDepthFresh = false;
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            if (!GravitationalLensing.shaderPackInUse()) captureBeforeClouds();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            cloudsDrawn = true;
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            active = false;
            jetModelView.set(RenderSystem.getModelViewStack().last().pose());
            boolean worldLens = GravitationalLensing.needsWorldDepth();
            // シェーダーパック使用時は、透ける地形の直前に写す（captureSolidDepth）
            boolean needsDepth = worldLens || anyPending() && !GravitationalLensing.shaderPackInUse();
            boolean lensWeapons = worldLens && AndroidWeaponLight.canPrepareLensing();
            solidDepthFresh = false;
            boolean weapons = AndroidWeaponLight.hasQueuedLayer();
            if (!glowPending && !needsDepth && !weapons) return;
            RenderTarget main = net.minecraft.client.Minecraft.getInstance().getMainRenderTarget();
            var state = new LegacyGlState();
            try (var bindings = new FramebufferBindings()) {
                if (!glowPending && !needsDepth && GravitationalLensing.shaderPackInUse()) {
                    // A pack switch can leave a Fabulous weapon batch from the previous pipeline.
                    AndroidWeaponLight.afterBlockEntities();
                    return;
                }
                RenderSystem.disableScissor();
                main.bindWrite(true);
                // The subsequent depth snapshot is taken from main, so opaque and glow draws belong there too.
                var shared = net.minecraft.client.Minecraft.getInstance().renderBuffers().bufferSource();
                shared.endBatch(RenderType.entitySolid(FxDraw.WHITE));
                shared.endBatch(RenderType.entityCutoutNoCull(FxDraw.WHITE));
                for (RenderType type : opaqueBlockLayers) shared.endBatch(type);
                if (weapons && !lensWeapons) {
                    AndroidWeaponLight.afterBlockEntities();
                    main.bindWrite(true);
                }
                HangingDrop.drawAll();
                // 管の中の液体: 色を遠い順に重ねてから、深度を書く
                FLUID_SOURCE.endBatch(FLUID_COLOR);
                FLUID_SOURCE.endBatch(FLUID_DEPTH);
                UNDER.draw(JetForgeRenderTypes.GLOW, null);
                GLOW.draw(COLOR, TYPE);
                MOUNTED_ANDROID_SOURCE.endBatch();
                COLOR_SOURCE.endBatch();
                SOURCE.endBatch();
                GLAZED_SOURCE.endBatch();
                glowPending = false;
                if (lensWeapons) AndroidWeaponLight.prepareLensing(main);
                if (needsDepth) {
                    solidDepth = sized(solidDepth, main);
                    copyDepth(main, solidDepth);
                    solidDepthFresh = true;
                }
            } finally {
                state.restore();
            }
        }
    }

    /** 今の画面の奥行きを、このフレームの固体だけの奥行きとして写す。 */
    static void captureSolidDepth() {
        RenderTarget main = net.minecraft.client.Minecraft.getInstance().getMainRenderTarget();
        try (var bindings = new FramebufferBindings()) {
            solidDepth = sized(solidDepth, main);
            copyDepth(main, solidDepth);
            solidDepthFresh = true;
        }
    }

    /** 固体の奥行きと比べてジェットを足す（画面の奥行きは変えないので、重力レンズはジェットのない奥行きを読む）。このフレームのジェットがなければ何もしない。 */
    static void drawJets(RenderLevelStageEvent event) {
        if (jetsPending) {
            jetsPending = false;
            flush(event, JET_SOURCE);
        }
    }

    /** 組 g の奥（near が false）か手前（true）の光を足す。 */
    static void drawJets(RenderLevelStageEvent event, JetGroup g, boolean near) {
        if (near ? g.nearPending : g.farPending) {
            if (near) {
                g.nearPending = false;
            } else {
                g.farPending = false;
            }
            flush(event, near ? g.near : g.far, near ? g.volumes : List.of());
        }
    }

    /** このフレームの残りのジェットを全部足し、組を片付ける（フレームの終わりに必ず呼ぶ）。 */
    static void finishJets(RenderLevelStageEvent event) {
        drawJets(event);
        for (JetGroup g : GROUPS) {
            drawJets(event, g, false);
            drawJets(event, g, true);
        }
        GROUPS.clear();
        pooled = 0;
        JET_PATHS.clear();
        if (latePending) {
            latePending = false;
            flush(event, LATE_SOURCE);
        }
    }

    private static void flush(RenderLevelStageEvent event, LateSource source) {
        flush(event, source, List.of());
    }

    private static void flush(RenderLevelStageEvent event, LateSource source, List<PlasmaVolume.Cloud> volumes) {
        RenderTarget main = net.minecraft.client.Minecraft.getInstance().getMainRenderTarget();
        if (!solidDepthFresh) {
            source.endBatch();
            return;
        }
        var state = new LegacyGlState();
        try (var bindings = new FramebufferBindings()) {
            RenderSystem.disableScissor();
            RenderTarget depth = lateDepth(main);
            main.bindWrite(true);
            if (!volumes.isEmpty()) {
                PlasmaVolume.draw(volumes, event, depth.getDepthTextureId());
            }
            bindLate(main, depth);
            PoseStack modelView = RenderSystem.getModelViewStack();
            modelView.pushPose();
            try {
                modelView.last().pose().set(jetModelView);
                RenderSystem.applyModelViewMatrix();
                source.endBatch();
            } finally {
                modelView.popPose();
                RenderSystem.applyModelViewMatrix();
            }
        } finally {
            state.restore();
        }
    }

    /** main の色に、depth の奥行きと比べながら描く。どちらも作り直されうるので、毎回つなぎ直す。 */
    private static void bindLate(RenderTarget main, RenderTarget depth) {
        if (lateFramebuffer == 0) lateFramebuffer = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lateFramebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depth.getDepthTextureId(), 0);
    }

    /** main と同じ大きさ・形式の深度の置き場。 */
    private static TextureTarget sized(@Nullable TextureTarget target, RenderTarget main) {
        if (target != null && target.width == main.width && target.height == main.height
                && target.isStencilEnabled() == main.isStencilEnabled()) {
            return target;
        }
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            if (target != null) {
                target.destroyBuffers();
            }
            TextureTarget created = new TextureTarget(main.width, main.height, true, net.minecraft.client.Minecraft.ON_OSX);
            if (main.isStencilEnabled()) {
                created.enableStencil();
            }
            return created;
        } finally {
            RenderSystem.bindTexture(previousTexture);
        }
    }

    private static void copyDepth(RenderTarget from, RenderTarget to) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
    }
}
