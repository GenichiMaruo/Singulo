package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.client.renderer.RenderPipelines;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.jspecify.annotations.Nullable;

/** Fast/Fancy equivalent of Fabulous' depth-sorted weapon and translucent terrain layers. */
final class WeaponTransparency {
    private static final RenderPipeline COMPOSITE = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/weapon_transparency"))
            .withVertexShader(Singulo.id("core/lens_terrain"))
            .withFragmentShader(Singulo.id("core/weapon_transparency"))
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS)
            .withSampler("WeaponColor").withSampler("WeaponDepth")
            .withSampler("TerrainColor").withSampler("TerrainDepth")
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withDepthStencilState(Optional.empty()).withCull(false).build();

    private static final RenderPipeline RESOLVE_WEAPONS = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/lensed_weapon_resolve"))
            .withVertexShader(Singulo.id("core/weapon_transparency"))
            .withFragmentShader(Singulo.id("core/weapon_layer_resolve"))
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
            .withSampler("WeaponColor").withSampler("WeaponDepth")
            .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();


    /** 透ける地形を区画（{@link LensTerrainCells}）ごとに main へ重ねる。 */
    private static final RenderPipeline TERRAIN_BEHIND = terrain("lens_terrain", BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA, ColorTargetState.WRITE_ALL, false);
    /** あとで重ねる武器の光を、その手前の地形の濃さだけ弱める。 */
    private static final RenderPipeline TERRAIN_OVER_WEAPONS = terrain("lens_terrain_over_weapons",
            new BlendFunction(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_ALPHA), ColorTargetState.WRITE_ALL, false);
    /** 残りの地形を重ね、奥行きも書く。武器の光と一緒に重ね終えていれば、奥行きだけ。 */
    private static final RenderPipeline TERRAIN_REST = terrain("lens_terrain_rest", BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA, ColorTargetState.WRITE_ALL, true);
    private static final RenderPipeline TERRAIN_REST_DEPTH = terrain("lens_terrain_rest_depth",
            BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA, ColorTargetState.WRITE_NONE, true);

    private static RenderPipeline terrain(String name, BlendFunction blend, int write, boolean rest) {
        var builder = RenderPipeline.builder().withLocation(Singulo.id("pipeline/" + name))
                .withVertexShader(Singulo.id("core/lens_terrain")).withFragmentShader(Singulo.id("core/lens_terrain"))
                .withVertexFormat(DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS)
                .withSampler("TerrainColor").withSampler("TerrainDepth")
                .withColorTargetState(new ColorTargetState(Optional.of(blend), write))
                .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, rest)).withCull(false);
        if (rest) builder.withShaderDefine("REST");
        return builder.build();
    }

    private static final RenderPipeline JET_PARTICLES = RenderPipeline.builder(RenderPipelines.PARTICLE_SNIPPET)
            .withLocation(Singulo.id("pipeline/jet_particles"))
            .withFragmentShader(Singulo.id("core/jet_particles"))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withSampler("JetColor").withSampler("JetDepth").build();

    private static final RenderPipeline WEAPON_CLOUDS = RenderPipeline.builder()
            .withLocation(Singulo.id("pipeline/weapon_clouds"))
            .withVertexShader(Singulo.id("core/weapon_transparency"))
            .withFragmentShader(Singulo.id("core/weapon_clouds"))
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
            .withSampler("WeaponColor").withSampler("WeaponDepth")
            .withSampler("BeforeClouds").withSampler("AfterClouds")
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withDepthStencilState(Optional.empty()).withCull(false).build();

    private static TextureTarget beforeClouds;
    private static TextureTarget afterClouds;
    private static boolean composited;
    private static TextureTarget weapons;
    private static TextureTarget terrain;
    private static TextureTarget lensedWeapons;
    private static RenderTarget captureTarget;

    private WeaponTransparency() {}

    static void registerShaders(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(COMPOSITE);
        event.registerPipeline(WEAPON_CLOUDS);
        event.registerPipeline(RESOLVE_WEAPONS);
        event.registerPipeline(JET_PARTICLES);
        event.registerPipeline(TERRAIN_BEHIND);
        event.registerPipeline(TERRAIN_OVER_WEAPONS);
        event.registerPipeline(TERRAIN_REST);
        event.registerPipeline(TERRAIN_REST_DEPTH);
    }

    static void setParticlePipeline(RenderPass pass, RenderPipeline vanilla, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        if (weapons == null || vanilla != RenderPipelines.TRANSLUCENT_PARTICLE) {
            original.call(pass, vanilla);
            return;
        }
        original.call(pass, JET_PARTICLES);
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        pass.bindTexture("JetColor", weapons.getColorTextureView(), sampler);
        pass.bindTexture("JetDepth", weapons.getDepthTextureView(), sampler);
    }

    static void clear() {
        if (weapons != null) weapons.destroyBuffers();
        if (terrain != null) terrain.destroyBuffers();
        if (lensedWeapons != null) lensedWeapons.destroyBuffers();
        if (beforeClouds != null) beforeClouds.destroyBuffers();
        if (afterClouds != null) afterClouds.destroyBuffers();
        beforeClouds = afterClouds = null;
        composited = false;
        lensedWeapons = null;
        captureTarget = null;
        weapons = null;
        terrain = null;
    }

    static RenderTarget weaponTarget() { return weapons; }
    static RenderTarget terrainTarget() { return terrain; }

    static RenderTarget capturedLayer() { return lensedWeapons; }
    static RenderTarget captureTarget() { return captureTarget; }

    private static TextureTarget sized(TextureTarget target, RenderTarget ref, String name) {
        if (target != null && target.width == ref.width && target.height == ref.height && target.useStencil == ref.useStencil) return target;
        if (target != null) target.destroyBuffers();
        return new TextureTarget(name, ref.width, ref.height, true, ref.useStencil);
    }

    private static void seed(TextureTarget target, RenderTarget opaque) {
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(target.getColorTexture(), 0);
        target.copyDepthFrom(opaque);
    }

    static void capture(RenderTarget main, Runnable drawWeapons) {
        lensedWeapons = sized(lensedWeapons, main, "Singulo weapon lens");
        seed(lensedWeapons, main);
        captureTarget = lensedWeapons;
        try {
            drawWeapons.run();
        } finally {
            captureTarget = null;
        }
    }

    static void resolveLensed(RenderTarget destination) {
        if (lensedWeapons != null && destination != null) resolve(lensedWeapons, destination);
    }

    private static void resolve(RenderTarget source, RenderTarget destination) {
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Singulo resolve lensed weapons", destination.getColorTextureView(), OptionalInt.empty(),
                destination.getDepthTextureView(), java.util.OptionalDouble.empty())) {
            pass.setPipeline(RESOLVE_WEAPONS);
            pass.bindTexture("WeaponColor", source.getColorTextureView(), sampler);
            pass.bindTexture("WeaponDepth", source.getDepthTextureView(), sampler);
            pass.draw(0, 3);
        }
    }

    static void begin(RenderTarget main, Runnable drawWeapons, boolean lensed) {
        weapons = sized(weapons, main, "Singulo translucent weapons");
        terrain = sized(terrain, main, "Singulo translucent terrain");
        seed(weapons, main);
        seed(terrain, main);
        if (lensed) resolveLensed(weapons);
        drawWeapons.run();
    }

    /** 透ける地形を別の画面に描かせる。奥行きは固体のもので始める。 */
    static void beginLensTerrain(RenderTarget main) {
        terrain = sized(terrain, main, "Singulo translucent terrain");
        seed(terrain, main);
    }

    /**
     * 別の画面に描いた透ける地形のうち、cells の奥行きの画素を main に重ねる。main の奥行きは変えない（{@link #finishLensTerrain} が
     * まとめて書く）。武器の光の層 lensed はあとで重ねるので、地形より奥の光を behindWeapons の範囲で地形の濃さだけ弱めておく。
     */
    static void resolveTerrain(RenderTarget main, List<LensTerrainCells.Cell> cells,
                               @Nullable RenderTarget lensed, List<LensTerrainCells.Cell> behindWeapons) {
        if (cells.isEmpty()) return;
        drawCells("Singulo terrain behind a lens", TERRAIN_BEHIND, main, true, cells, WeaponTransparency::bindTerrain);
        if (lensed != null && !behindWeapons.isEmpty()) {
            drawCells("Singulo terrain over lensed weapons", TERRAIN_OVER_WEAPONS, lensed, true, behindWeapons, WeaponTransparency::bindTerrain);
        }
    }

    /**
     * 残りの透ける地形 rest をすべて重ね、あとで描く粒子や雲が隠れるよう、地形の奥行きを main に書く。
     * 武器の光（drawWeapons。なければ null）は、残りの地形と画素ごとに前後を比べて重ねる。
     */
    static void finishLensTerrain(RenderTarget main, List<LensTerrainCells.Cell> rest, @Nullable Runnable drawWeapons, boolean lensed) {
        if (drawWeapons != null) {
            weapons = sized(weapons, main, "Singulo translucent weapons");
            seed(weapons, main);
            if (lensed) resolveLensed(weapons);
            drawWeapons.run();
            compositeWeapons(main, rest);
        }
        drawCells("Singulo remaining terrain", drawWeapons == null ? TERRAIN_REST : TERRAIN_REST_DEPTH, main, true, rest, WeaponTransparency::bindTerrain);
    }

    static void finish(RenderTarget main) {
        // Subsequent particles and outlines use the vanilla terrain depth.
        main.copyDepthFrom(terrain);
        compositeWeapons(main, LensTerrainCells.EVERYTHING);
    }

    /** Blend the weapon and terrain layers over main in per-pixel depth order. rest covers the whole screen. */
    private static void compositeWeapons(RenderTarget main, List<LensTerrainCells.Cell> rest) {
        drawCells("Singulo weapon and terrain composite", COMPOSITE, main, false, rest, pass -> {
            var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            pass.bindTexture("WeaponColor", weapons.getColorTextureView(), sampler);
            pass.bindTexture("WeaponDepth", weapons.getDepthTextureView(), sampler);
            bindTerrain(pass);
        });
        composited = true;
    }

    private static void bindTerrain(RenderPass pass) {
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        pass.bindTexture("TerrainColor", terrain.getColorTextureView(), sampler);
        pass.bindTexture("TerrainDepth", terrain.getDepthTextureView(), sampler);
    }

    private static void drawCells(String name, RenderPipeline pipeline, RenderTarget target, boolean depth,
                                  List<LensTerrainCells.Cell> cells, Consumer<RenderPass> bindings) {
        var quads = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (var cell : cells) {
            float x0 = cell.minX() * 2 - 1, y0 = cell.minY() * 2 - 1, x1 = cell.maxX() * 2 - 1, y1 = cell.maxY() * 2 - 1;
            quads.addVertex(x0, y0, 0).setUv(cell.near(), cell.far());
            quads.addVertex(x1, y0, 0).setUv(cell.near(), cell.far());
            quads.addVertex(x1, y1, 0).setUv(cell.near(), cell.far());
            quads.addVertex(x0, y1, 0).setUv(cell.near(), cell.far());
        }
        try (var mesh = quads.buildOrThrow()) {
            var vertices = DefaultVertexFormat.POSITION_TEX.uploadImmediateVertexBuffer(mesh.vertexBuffer());
            var sequence = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
            int count = mesh.drawState().indexCount();
            var indices = sequence.getBuffer(count);
            try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> name, target.getColorTextureView(),
                    OptionalInt.empty(), depth ? target.getDepthTextureView() : null, java.util.OptionalDouble.empty())) {
                pass.setPipeline(pipeline);
                bindings.accept(pass);
                pass.setVertexBuffer(0, vertices);
                pass.setIndexBuffer(indices, sequence.type());
                pass.drawIndexed(0, 0, count, 1);
            }
        }
    }

    static void beginCloudFrame() {
        composited = false;
    }

    /** Separate Fabulous clouds already depth-sort; only repair the vanilla shared target. */
    static void aroundClouds(RenderTarget target, Runnable draw) {
        if (!composited || target != net.minecraft.client.Minecraft.getInstance().getMainRenderTarget()
                || weapons == null || weapons.width != target.width || weapons.height != target.height
                || target.getDepthTextureView() == null) {
            draw.run();
            return;
        }
        composited = false;
        beforeClouds = sized(beforeClouds, target, "Singulo weapon cloud depth (before)");
        beforeClouds.copyDepthFrom(target);
        draw.run();
        afterClouds = sized(afterClouds, target, "Singulo weapon cloud depth (after)");
        afterClouds.copyDepthFrom(target);
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Singulo depth-ordered weapons over clouds", target.getColorTextureView(), OptionalInt.empty())) {
            pass.setPipeline(WEAPON_CLOUDS);
            pass.bindTexture("WeaponColor", weapons.getColorTextureView(), sampler);
            pass.bindTexture("WeaponDepth", weapons.getDepthTextureView(), sampler);
            pass.bindTexture("BeforeClouds", beforeClouds.getDepthTextureView(), sampler);
            pass.bindTexture("AfterClouds", afterClouds.getDepthTextureView(), sampler);
            pass.draw(0, 3);
        }
    }
}
