package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import io.github.genichimaruo.singulo.Singulo;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.CompareOp;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;

/**
 * ワールドの光（entityTranslucentEmissive の白い絵）の描き方を2つ直す。どちらもブロックエンティティをすべて描き終えた時点にまとめて描く。
 * <ul>
 *   <li>奥から順に描く: 装置を描く順のままだと、あとに描かれた奥の光や装置が手前の光の上に重なる。全部の光を1つにまとめ、面ごとに
 *       遠い順に並べ替えて、固体をすべて描いたあとで描く</li>
 *   <li>深度も書く: 光は深度を書かないので、あとから描かれる水・窓・雲が光の手前に割り込む。光と同じ形を、明るい所（不透明度 0.6 以上）
 *       だけ深度に書く。ぼんやりした光の縁は書かないので、後ろの景色は隠さない</li>
 * </ul>
 * ジェットと消えかけのビームなどはワールドの終わりに足す（{@link #additive}・{@link #late}）。
 * 一般の後段の光には固体の奥行きと雲だけを合わせる。ジェットをレンズの前後で描く経路には、その時点の奥行きを使い続ける。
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
final class GlowDepth {
    private static final RenderPipeline DEPTH_PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
            .withLocation(Singulo.id("pipeline/glow_depth")).withVertexShader(Singulo.id("core/glow_depth"))
            .withFragmentShader(Singulo.id("core/glow_depth"))
            .withVertexFormat(DefaultVertexFormat.ENTITY, VertexFormat.Mode.QUADS)
            .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_NONE))
            .withDepthStencilState(DepthStencilState.DEFAULT).withCull(false).build();
    private static final RenderPipeline CLOUD_DEPTH_PIPELINE = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/late_depth"))
            .withVertexShader(Singulo.id("core/late_depth"))
            .withFragmentShader(Singulo.id("core/late_depth"))
            .withSampler("SolidDepth").withSampler("BeforeClouds").withSampler("AfterClouds")
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_NONE))
            .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true)).withCull(false).build();
    private static final RenderPipeline GLAZED_PIPELINE = RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
            .withLocation(Singulo.id("pipeline/glazed"))
            .withShaderDefine("ALPHA_CUTOUT", 0.1F).withShaderDefine("PER_FACE_LIGHTING").withSampler("Sampler1")
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).withCull(true).build();
    private static final java.util.function.Function<Identifier, RenderType> GLAZED = net.minecraft.util.Util.memoize(texture ->
            RenderType.create("singulo_glazed", RenderSetup.builder(GLAZED_PIPELINE).withTexture("Sampler0", texture)
                    .useLightmap().useOverlay().sortOnUpload().createRenderSetup()));
    private static final RenderPipeline COLOR_PIPELINE = RenderPipeline.builder(RenderPipelines.ENTITY_EMISSIVE_SNIPPET)
            .withLocation(Singulo.id("pipeline/glow_sorted")).withSampler("Sampler1")
            .withShaderDefine("ALPHA_CUTOUT",0.1F).withShaderDefine("PER_FACE_LIGHTING")
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL,false)).withCull(false).build();
    private static RenderPipeline fluidPipeline(boolean depth) {
        return RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET).withLocation(Singulo.id("pipeline/pipe_fluid_"+depth))
                .withSampler("Sampler1").withShaderDefine("ALPHA_CUTOUT",0.1F)
                .withColorTargetState(depth ? new ColorTargetState(Optional.empty(),ColorTargetState.WRITE_NONE) : new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL,depth)).withCull(true).build();
    }
    /** 夜空専用。エンティティの発光シェーダーも法線で光量が変わるため、星の色は位置と色だけで描く。far はシェーダーパック用で、深度を最遠面にそろえる。 */
    private static RenderPipeline skyPipeline(boolean far) {
        var builder = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET).withCull(false)
                .withLocation(Singulo.id(far ? "pipeline/galaxy_sky_far" : "pipeline/galaxy_sky"));
        if (far) builder.withVertexShader(Singulo.id("core/sky_far"));
        return builder.build();
    }
    /** バニラの ENERGY_SWIRL から、奥行きの書き込みとテクスチャ行列を除いたもの。 */
    private static final RenderPipeline ARMOR_SHELL_PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withLocation(Singulo.id("pipeline/armor_shell")).withVertexShader("core/entity").withFragmentShader("core/entity")
            .withShaderDefine("ALPHA_CUTOUT", 0.1F).withShaderDefine("EMISSIVE").withShaderDefine("NO_OVERLAY")
            .withShaderDefine("NO_CARDINAL_LIGHTING").withSampler("Sampler0")
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).withCull(false)
            .withVertexFormat(DefaultVertexFormat.ENTITY, VertexFormat.Mode.QUADS)
            .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false)).build();
    private static final RenderPipeline SKY_PIPELINE = skyPipeline(false), SKY_FAR_PIPELINE = skyPipeline(true);
    static final RenderType SKY_COLOR = RenderType.create("singulo_galaxy_sky",
            RenderSetup.builder(SKY_PIPELINE).sortOnUpload().createRenderSetup());
    static final RenderType SKY_COLOR_FAR = RenderType.create("singulo_galaxy_sky_far",
            RenderSetup.builder(SKY_FAR_PIPELINE).sortOnUpload().createRenderSetup());
    private static final RenderPipeline FLUID_COLOR_PIPELINE=fluidPipeline(false), FLUID_DEPTH_PIPELINE=fluidPipeline(true);
    private static final RenderType TYPE=RenderType.create("singulo_glow_depth",RenderSetup.builder(DEPTH_PIPELINE).createRenderSetup());
    static final RenderType LATE_COLOR = RenderType.create("singulo_late_glow", RenderSetup.builder(COLOR_PIPELINE)
            .withTexture("Sampler0", FxDraw.WHITE).useOverlay().sortOnUpload().createRenderSetup());
    private static final RenderType COLOR=RenderType.create("singulo_glow_sorted",RenderSetup.builder(COLOR_PIPELINE)
            .withTexture("Sampler0",FxDraw.WHITE).useOverlay().sortOnUpload().createRenderSetup());
    private static RenderType fluidType(String name,RenderPipeline pipeline,boolean sort) {
        var setup=RenderSetup.builder(pipeline).withTexture("Sampler0",net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS).useLightmap().useOverlay();
        if(sort)setup.sortOnUpload();
        return RenderType.create(name,setup.createRenderSetup());
    }
    private static final RenderType FLUID_COLOR=fluidType("singulo_pipe_fluid",FLUID_COLOR_PIPELINE,true);
    private static final RenderType FLUID_DEPTH=fluidType("singulo_pipe_fluid_depth",FLUID_DEPTH_PIPELINE,false);

    /**
     * アンドロイドの装甲板の、六角の殻と重力場の殻。バニラの energySwirl は足し合わせの光なのに奥行きも書くので、殻の奥にいる
     * アンドロイドが、あとから描かれるときに消える。奥行きを書かずに、固体をすべて描いたあとで足す。模様は頂点の UV をずらして流す
     * （描き方ごとに入れ物が1つなので、流れの位置は描き方に持たせない）。
     */
    static final RenderType ARMOR_HEX = armorShell("hex", Singulo.id("textures/entity/android_shield_hex.png"));
    static final RenderType ARMOR_COLLAPSAR = armorShell("collapsar", Singulo.id("textures/entity/android_shield_collapsar.png"));

    private static RenderType armorShell(String name, Identifier texture) {
        return RenderType.create("singulo_armor_shell_" + name, RenderSetup.builder(ARMOR_SHELL_PIPELINE)
                .withTexture("Sampler0", texture).useLightmap().useOverlay().createRenderSetup());
    }

    private static final MultiBufferSource.BufferSource FLUID_SOURCE = fluidSource();

    private static MultiBufferSource.BufferSource fluidSource() {
        java.util.SequencedMap<RenderType, ByteBufferBuilder> buffers = new java.util.LinkedHashMap<>();
        buffers.put(FLUID_COLOR, new ByteBufferBuilder(1 << 18));
        buffers.put(FLUID_DEPTH, new ByteBufferBuilder(1 << 18));
        return MultiBufferSource.immediateWithBuffers(buffers, new ByteBufferBuilder(1 << 10));
    }

    /**
     * 管の中の液体の入れ物。ワールドの中では色と深度の2つに同じ面を書き、ブロックエンティティを描き終えた時点で、色（遠い順）→
     * 深度の順にまとめて描く。ワールドの外やシェーダーパック使用時は、これまでどおりの描き方（{@link FluidLook#buffer}）。
     */
    static VertexConsumer fluid(MultiBufferSource buffers) {
        if (!isActive() || GravitationalLensing.shaderPackInUse()) {
            return FluidLook.buffer(buffers);
        }
        return VertexMultiConsumer.create(route(buffers, FLUID_SOURCE, FLUID_COLOR), route(buffers, FLUID_SOURCE, FLUID_DEPTH));
    }

    private static final MultiBufferSource.BufferSource SOURCE = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 18));
    private static final MultiBufferSource.BufferSource COLOR_SOURCE = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 20));
    /** 鍛造炉のジェットとビーム（加算の光）。種類ごとに入れ物を分けて、水や雲まで描き終えてからまとめて描く。 */
    private static final LateSource JET_SOURCE = jetSource();
    /** このフレームに描くジェットがあるか。 */
    private static boolean jetsPending;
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
    /** Late world effects use opaque terrain plus cloud depth, without translucent terrain. */
    @Nullable private static TextureTarget lateOpaqueDepth;
    @Nullable private static TextureTarget beforeCloudDepth;
    @Nullable private static TextureTarget afterCloudDepth;
    private static boolean lateOpaqueFresh, cloudDepthFresh;
    /** 固体に雲を重ねた奥行きと、今の雲で作ったものか（1フレームに1度だけ作る）。 */
    @Nullable private static TextureTarget worldFxDepth;
    private static boolean worldFxFresh;

    private static LateSource jetSource() {
        return jetSource(1 << 20);
    }

    /**
     * あとで描く光の入れ物。白い半透明の光と足し合わせの光は {@link FxBatch} に集めて GPU で形を作り、模様や絵のある光は頂点で受け取る。
     */
    private static final class LateSource implements FxBatch.Source {
        private final MultiBufferSource.BufferSource rest;
        private final FxBatch soft = new FxBatch(FxBatch.Look.LIT);
        private final FxBatch bright = new FxBatch(FxBatch.Look.ADDITIVE);
        private final FxBatch tubes = new FxBatch(FxBatch.Look.TUBE);

        private LateSource(MultiBufferSource.BufferSource rest) {
            this.rest = rest;
        }

        @Override
        public @Nullable FxBatch batch(RenderType type) {
            if (type == TUBES) return tubes;
            if (!FxBatch.available()) return null;
            return type == LATE_COLOR ? soft : type == JetForgeRenderTypes.GLOW ? bright : null;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            FxBatch batch = batch(type);
            return batch != null ? batch : rest.getBuffer(type);
        }

        /** 半透明を先に（足し合わせの光は順によらない）。 */
        void endBatch() {
            soft.draw(false);
            bright.draw(false);
            tubes.draw(false);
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
            return route(world, source, type);
        }
    }

    /** GPU で作るジェットの筒を {@link LateSource} から引く目印（この描き方では描かない）。 */
    private static final RenderType TUBES = RenderType.create("singulo_jet_tubes", RenderSetup.builder(COLOR_PIPELINE).createRenderSetup());

    /** ジェットの筒を GPU で作るときの入れ物。使えなければ null（頂点で {@link JetForgeRenderTypes#BEAM_TYPE} に書く）。 */
    static @Nullable FxBatch tubes(MultiBufferSource buffers) {
        if (!(buffers instanceof Late late) || !FxBatch.available()) return null;
        late.mark.run();
        return FxBatch.of(route(late.world, late.source, TUBES), 0, 0, 0);
    }

    /** size は最初に取る大きさ（足りなければ伸びる）。 */
    private static LateSource jetSource(int size) {
        return jetSource(size, null);
    }

    private static LateSource jetSource(int size, @Nullable List<ByteBufferBuilder> owned) {
        java.util.SequencedMap<RenderType, ByteBufferBuilder> buffers = new java.util.LinkedHashMap<>();
        buffers.put(LATE_COLOR, new ByteBufferBuilder(Math.min(size, 1 << 16)));
        buffers.put(JetForgeRenderTypes.GLOW, new ByteBufferBuilder(size));
        buffers.put(JetForgeRenderTypes.BEAM_TYPE, new ByteBufferBuilder(size));
        buffers.put(ARMOR_HEX, new ByteBufferBuilder(1 << 12));
        buffers.put(ARMOR_COLLAPSAR, new ByteBufferBuilder(1 << 12));
        var fallback = new ByteBufferBuilder(1 << 10);
        if (owned != null) {
            owned.addAll(buffers.values());
            owned.add(fallback);
        }
        return new LateSource(MultiBufferSource.immediateWithBuffers(buffers, fallback));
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
        if (isActive() && !GravitationalLensing.shaderPackInUse()) return new Late(buffers, source, mark);
        return type -> buffers.getBuffer(type == LATE_COLOR ? net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(FxDraw.WHITE) : type);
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

    private static boolean lateType(RenderType type) {
        return type == LATE_COLOR || type == JetForgeRenderTypes.GLOW || type == JetForgeRenderTypes.BEAM_TYPE
                || type == ARMOR_HEX || type == ARMOR_COLLAPSAR;
    }

    static VertexConsumer late(MultiBufferSource buffers) {
        return additive(buffers).getBuffer(LATE_COLOR);
    }

    private static final List<JetGroup> GROUPS = new ArrayList<>();
    /** 炉ごとの入れ物の使い回し（フレームごとに作らない）。 */
    private static final List<LateSource> POOL = new ArrayList<>();
    private static final List<ByteBufferBuilder> poolBuffers = new ArrayList<>();
    private static int pooled;

    static void clear() {
        active = latePending = jetsPending = skyPending = solidDepthFresh = false;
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
        LIQUID.close();
        FxBatch.clear();
        poolBuffers.forEach(ByteBufferBuilder::close);
        poolBuffers.clear();
        if (solidDepth != null) solidDepth.destroyBuffers();
        if (worldFxDepth != null) worldFxDepth.destroyBuffers();
        if (lateOpaqueDepth != null) lateOpaqueDepth.destroyBuffers();
        if (beforeCloudDepth != null) beforeCloudDepth.destroyBuffers();
        if (afterCloudDepth != null) afterCloudDepth.destroyBuffers();
        solidDepth = worldFxDepth = lateOpaqueDepth = beforeCloudDepth = afterCloudDepth = null;
        resetCloudDepth();
    }

    private static LateSource pooledSource() {
        if (pooled == POOL.size()) {
            POOL.add(jetSource(1 << 16, poolBuffers));
        }
        return POOL.get(pooled++);
    }

    /** このフレームの光を、レンズとはさんで描けるか。 */
    private static boolean withLenses() {
        return isActive() && (!GravitationalLensing.shaderPackInUse() || GravitationalLensing.afterShaderPack());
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
    private static final java.util.Set<RenderType> opaqueBlockLayers = new java.util.LinkedHashSet<>();

    /** Vanilla drains the fixed block sheets before AFTER_BLOCK_ENTITIES, but can leave a textured door or machine in the shared buffer. */
    static VertexConsumer opaque(MultiBufferSource buffers, RenderType type) {
        if (active) opaqueBlockLayers.add(type);
        return buffers.getBuffer(type);
    }

    static boolean inWorld() {
        return isActive();
    }

    private GlowDepth() {}
    private static int extractionDepth;
    static void beginExtract() { extractionDepth++; }
    static void endExtract() { extractionDepth--; }
    /** あとでまとめて描くか。監視カメラの撮影中はその場で描く（まとめると映像に映らず、プレイヤーの画面に出てしまう）。 */
    private static boolean isActive() { return !CameraCapture.capturing() && (active || extractionDepth > 0); }
    private record Route(MultiBufferSource source, RenderType actual) {
        /** 光を件で受け取る入れ物（頂点で受け取るなら null）。 */
        @Nullable FxBatch batch() {
            return source instanceof FxBatch.Source parts ? parts.batch(actual) : null;
        }
    }
    private static final java.util.Map<RenderType,Route> ROUTES = new java.util.IdentityHashMap<>();
    static VertexConsumer route(MultiBufferSource buffers, MultiBufferSource source, RenderType actual) {
        if (extractionDepth == 0) {
            AndroidWeaponLight.noteDeferred(source, actual);
            return AndroidWeaponLight.track(source, actual, source.getBuffer(actual));
        }
        for (var e : ROUTES.entrySet()) if (e.getValue().source == source && e.getValue().actual == actual) return buffers.getBuffer(e.getKey());
        RenderType marker=RenderType.create("singulo_deferred_"+ROUTES.size(),RenderSetup.builder(actual.pipeline()).createRenderSetup());
        ROUTES.put(marker,new Route(source,actual));
        return buffers.getBuffer(marker);
    }
    /** 記録するとき、marker の描き先が光を件で受け取れるなら、その光の決め方。 */
    static FxBatch.@Nullable Look look(RenderType marker) {
        Route route = ROUTES.get(marker);
        FxBatch batch = route == null ? null : route.batch();
        return batch == null ? null : batch.look();
    }
    static boolean submitDeferred(SnapshotBlockRenderer.Batch batch, PoseStack pose) {
        Route route=ROUTES.get(batch.type());
        if(route==null)return false;
        if (batch.parts() != null) {
            FxBatch target = route.batch();
            if (target != null) target.add(batch.parts(), pose.last());
        }
        if (batch.mesh().isEmpty()) return true;
        AndroidWeaponLight.noteDeferred(route.source, route.actual);
        VertexConsumer output=AndroidWeaponLight.track(route.source, route.actual, route.source.getBuffer(route.actual));
        batch.mesh().emit(pose.last(),output);
        return true;
    }

    /** 光を描き終えてから描く、半透明の固体（最後の記録者の翼の骨）。 */
    private static final MultiBufferSource.BufferSource GLAZED_SOURCE = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));

    /**
     * 少し透ける固体の入れ物（外向きの面だけ・陰影つき）。光の色と深度を書き終えたあとで描くので、光との前後は深度で決まる:
     * 手前の光（羽根）は上に重なり、奥の光は透けて見える。光と一緒に並べ替えると、長い面と小さな面の前後が視点で入れ替わってちらつく。
     */
    static VertexConsumer glazed(MultiBufferSource buffers, Identifier texture) {
        RenderType type = GLAZED.apply(texture);
        if (!isActive() || GravitationalLensing.shaderPackInUse()) {
            return buffers.getBuffer(type);
        }
        return route(buffers, GLAZED_SOURCE, type);
    }

    /** {@link #of} の光を GPU で作るときの入れ物と、その下に敷く足し合わせの光、懸垂タンクの液体。 */
    private static final FxBatch GLOW = new FxBatch(FxBatch.Look.LIT), UNDER = new FxBatch(FxBatch.Look.ADDITIVE),
            LIQUID = new FxBatch(FxBatch.Look.LIT);
    /** 固体のあとで描く光を、描き方の目印で引く。 */
    private static final FxBatch.Source SOLID_LIGHT = type -> type == COLOR ? GLOW : type == FLUID_COLOR ? LIQUID : UNDER;

    /**
     * {@link #of} の光より先に、固体の上へ足す光（ケーブルの被膜）。奥行きは書かない。まとめて描けないときは type の描き方。
     */
    static VertexConsumer under(MultiBufferSource buffers, RenderType type) {
        if (!isActive() || !FxBatch.available()) return buffers.getBuffer(type);
        return route(buffers, SOLID_LIGHT, JetForgeRenderTypes.GLOW);
    }

    /** 懸垂タンクの液体（{@link HangingDrop}）の入れ物。まとめて描けなければ null。 */
    static @Nullable FxBatch liquid(MultiBufferSource buffers) {
        if (!isActive() || !FxBatch.available()) return null;
        return FxBatch.of(route(buffers, SOLID_LIGHT, FLUID_COLOR), 0, 0, 0);
    }

    /** 光の入れ物。白い絵の光だけまとめて描く（模様のある絵は透ける所まで深度に書いてしまうので、これまでどおり）。 */
    static VertexConsumer of(MultiBufferSource buffers, Identifier texture) {
        if (!isActive() || !FxDraw.WHITE.equals(texture) || GravitationalLensing.shaderPackInUse()) {
            return buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(texture));
        }
        if (FxBatch.available()) return route(buffers, SOLID_LIGHT, COLOR);
        return VertexMultiConsumer.create(route(buffers, SOURCE, TYPE), route(buffers, COLOR_SOURCE, COLOR));
    }

    /** このフレームに {@link #sky} の光があるか（形を記録するときに立て、雲を先に描くか決めたところで下ろす）。 */
    private static boolean skyPending;

    /**
     * 空を背にする、半透明の大きな体（最後の記録者の翼など）の光の入れ物。描き方は {@link #of} と同じで、このフレームの雲を
     * 光より先に描かせる（{@link JetCloudOrdering}）。奥の雲は羽を通して透け、手前の雲は羽を隠す。
     * {@link #late} と違い、固体・骨・手前のガラスとの重なり順は変わらない。
     */
    static VertexConsumer sky(MultiBufferSource buffers) {
        if (isActive() && !GravitationalLensing.shaderPackInUse()) skyPending = true;
        return of(buffers, FxDraw.WHITE);
    }

    static boolean skyGlowPending() {
        return skyPending;
    }

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(DEPTH_PIPELINE);event.registerPipeline(COLOR_PIPELINE);event.registerPipeline(GLAZED_PIPELINE);
        event.registerPipeline(FLUID_COLOR_PIPELINE);event.registerPipeline(FLUID_DEPTH_PIPELINE);
        event.registerPipeline(CLOUD_DEPTH_PIPELINE);event.registerPipeline(SKY_PIPELINE);event.registerPipeline(SKY_FAR_PIPELINE);
        event.registerPipeline(ARMOR_SHELL_PIPELINE);
    }

    static void resetCloudDepth() {
        lateOpaqueFresh = cloudDepthFresh = worldFxFresh = false;
    }

    /** Run around the cloud pass itself while its frame-graph target is allocated. */
    static void captureCloudDraw(RenderTarget target, Runnable draw) {
        if (!lateOpaqueFresh || GravitationalLensing.shaderPackInUse() || target.getDepthTextureView() == null
                || lateOpaqueDepth == null || lateOpaqueDepth.width != target.width || lateOpaqueDepth.height != target.height) {
            draw.run();
            return;
        }
        beforeCloudDepth = sized(beforeCloudDepth, target);
        copyDepth(target, beforeCloudDepth);
        draw.run();
        afterCloudDepth = sized(afterCloudDepth, target);
        copyDepth(target, afterCloudDepth);
        cloudDepthFresh = true;
        worldFxFresh = false;
    }

    /** 一般の後段の光が比べる奥行き: 固体に、描き終えた雲の奥行きだけを重ねたもの。 */
    private static RenderTarget worldFxDepth() {
        if (!lateOpaqueFresh || lateOpaqueDepth == null) return solidDepth;
        if (!cloudDepthFresh || beforeCloudDepth == null || afterCloudDepth == null) return lateOpaqueDepth;
        if (worldFxFresh && worldFxDepth != null) return worldFxDepth;
        RenderTarget target = worldFxDepth = sized(worldFxDepth, lateOpaqueDepth);
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Singulo opaque and cloud depth for late effects",
                target.getColorTextureView(), OptionalInt.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(CLOUD_DEPTH_PIPELINE);
            pass.bindTexture("SolidDepth", lateOpaqueDepth.getDepthTextureView(), sampler);
            pass.bindTexture("BeforeClouds", beforeCloudDepth.getDepthTextureView(), sampler);
            pass.bindTexture("AfterClouds", afterCloudDepth.getDepthTextureView(), sampler);
            pass.draw(0, 3);
        }
        worldFxFresh = true;
        return target;
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event instanceof RenderLevelStageEvent.AfterSky) {
            active = true;
            opaqueBlockLayers.clear();
            solidDepthFresh = false;
        } else if (event instanceof RenderLevelStageEvent.AfterOpaqueFeatures) {
            AndroidWeaponLight.flushBodyLights(event.getModelViewMatrix());
            if ((jetsPending || latePending) && !GravitationalLensing.shaderPackInUse()) {
                RenderTarget main = net.minecraft.client.Minecraft.getInstance().getMainRenderTarget();
                lateOpaqueDepth = sized(lateOpaqueDepth, main);
                copyDepth(main, lateOpaqueDepth);
                lateOpaqueFresh = true;
                worldFxFresh = false;
            }
            // Standard clouds must contribute color and depth before an active Jet Forge lens or sky-backed glow.
            if (GravitationalLensing.needsJetClouds()
                    && event.getLevelRenderer() instanceof JetCloudOrdering clouds) {
                clouds.singulo$drawCloudsBeforeJet();
            }
            skyPending = false;
            // Capture only the opaque pass for the early world lenses. The weapon,
            // liquid and special-glass queues are submitted after translucent terrain.
            if (anyPending() || GravitationalLensing.hasSources() || GravitationalLensing.holdsStaff()) captureSolidDepth();
        } else if (event instanceof RenderLevelStageEvent.AfterTranslucentFeatures) {
            active = false;
            // 固体をすべて描いてから、光を奥から順に描き、最後に深度を書く
            net.minecraft.client.Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
            Matrix4fStack modelView=RenderSystem.getModelViewStack();
            modelView.pushMatrix();
            try {
                modelView.set(event.getModelViewMatrix());
                AndroidWeaponLight.afterBlockEntities(event.getModelViewMatrix());
                LIQUID.draw(false);
                // 管の中の液体: 色を遠い順に重ねてから、深度を書く
                FLUID_SOURCE.endBatch(FLUID_COLOR);
                FLUID_SOURCE.endBatch(FLUID_DEPTH);
                UNDER.draw(false);
                GLOW.draw(true);
                COLOR_SOURCE.endBatch();
                SOURCE.endBatch();
                GLAZED_SOURCE.endBatch();
            } finally { modelView.popMatrix(); }
            // シェーダーパック使用時は、透ける地形の直前に写し直す（GravitationalLensing.beforePackTranslucents）
            if (anyPending()) captureSolidDepth();
        }
    }

    /** 今の画面の奥行きを、このフレームの固体だけの奥行きとして写す。 */
    static void captureSolidDepth() {
        RenderTarget main = net.minecraft.client.Minecraft.getInstance().getMainRenderTarget();
        solidDepth = sized(solidDepth, main);
        copyDepth(main, solidDepth);
        solidDepthFresh = true;
    }

    /** 固体の奥行きと比べてジェットを足す（画面の奥行きは変えないので、重力レンズはジェットのない奥行きを読む）。このフレームのジェットがなければ何もしない。 */
    static void drawJets(RenderLevelStageEvent event) {
        if (jetsPending) {
            jetsPending = false;
            flush(event, JET_SOURCE, true);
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
            flush(event, near ? g.near : g.far, false, near ? g.volumes : List.of());
        }
    }

    /** このフレームの残りのジェットを全部足し、組を片付ける（フレームの終わりに必ず呼ぶ）。 */
    static void finishJets(RenderLevelStageEvent event) {
        drawJets(event);
        for (JetGroup g : GROUPS) {
            drawJets(event, g, false);
            drawJets(event, g, true);
        }
        ROUTES.clear();
        GROUPS.clear();
        pooled = 0;
        JET_PATHS.clear();
        if (latePending) {
            latePending = false;
            flush(event, LATE_SOURCE, true);
        }
    }

    private static void flush(RenderLevelStageEvent event, LateSource source, boolean worldFx) {
        flush(event, source, worldFx, List.of());
    }

    /**
     * 色は main に、奥行きは固体（と雲）と比べながら描く。光は奥行きを書かないので、main の奥行きを写して入れ替え、描いてから
     * 戻す必要がない（画面全体の写しが、ジェットの組ごとに要らなくなる）。
     */
    private static void flush(RenderLevelStageEvent event, LateSource source, boolean worldFx, List<PlasmaVolume.Cloud> volumes) {
        if (!solidDepthFresh || solidDepth == null) {
            source.endBatch();
            return;
        }
        RenderTarget depth = worldFx ? worldFxDepth() : solidDepth;
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        var previousDepth = RenderSystem.outputDepthTextureOverride;
        modelView.pushMatrix();
        try {
            modelView.set(event.getModelViewMatrix());
            if (!volumes.isEmpty()) PlasmaVolume.draw(volumes, event, worldFxDepth().getDepthTextureView());
            RenderSystem.outputDepthTextureOverride = depth.getDepthTextureView();
            source.endBatch();
        } finally {
            RenderSystem.outputDepthTextureOverride = previousDepth;
            modelView.popMatrix();
        }
    }

    /** main と同じ大きさ・形式の深度の置き場。 */
    private static TextureTarget sized(@Nullable TextureTarget target, RenderTarget main) {
        if(target!=null && target.width==main.width && target.height==main.height && target.useStencil==main.useStencil)return target;
        if(target!=null)target.destroyBuffers();
        return new TextureTarget("Singulo deferred depth",main.width,main.height,true,main.useStencil);
    }
    private static void copyDepth(RenderTarget from, RenderTarget to) { to.copyDepthFrom(from); }
}
