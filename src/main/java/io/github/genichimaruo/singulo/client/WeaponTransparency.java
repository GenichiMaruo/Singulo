package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** Fast/Fancy equivalent of Fabulous' depth-sorted weapon and translucent terrain layers. */
final class WeaponTransparency {
    private static final float[] TRANSPARENT = {0, 0, 0, 0};
    private static ShaderInstance shader;
    private static ShaderInstance particleShader;
    private static ShaderInstance cloudShader;
    private static TextureTarget weapons;
    private static TextureTarget terrain;
    private static TextureTarget lensedWeapons;
    /** Main depth just before and just after vanilla draws the clouds into the main target. */
    private static TextureTarget beforeClouds;
    private static TextureTarget afterClouds;
    /** The weapon layer was composited into main this frame / its depth was saved before the clouds. */
    private static boolean composited, cloudsPending;

    private WeaponTransparency() {}

    static void registerShaders(RegisterShadersEvent event) {
        shader = null;
        particleShader = null;
        cloudShader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("weapon_transparency"),
                    DefaultVertexFormat.POSITION_TEX), loaded -> shader = loaded);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("jet_particles"),
                    DefaultVertexFormat.PARTICLE), loaded -> particleShader = loaded);
        } catch (IOException e) {
            Singulo.LOGGER.error("Could not load the weapon transparency shader", e);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("weapon_clouds"),
                    DefaultVertexFormat.POSITION), loaded -> cloudShader = loaded);
        } catch (IOException e) {
            // Without it the clouds keep drawing over weapons, as before.
            Singulo.LOGGER.error("Could not load the weapon cloud shader", e);
        }
    }

    static boolean available() {
        return shader != null;
    }

    /** Keep vanilla particle blend/depth state. Only its contribution behind a lit jet changes. */
    static void drawParticles(Runnable draw) {
        ShaderInstance previous = RenderSystem.getShader();
        if (weapons == null || particleShader == null || previous != GameRenderer.getParticleShader()) {
            draw.run();
            return;
        }
        // ShaderInstance binds its declared samplers consecutively. Vanilla owns slots 0 and 1
        // (particle atlas, light map); restore the two extra bindings as well as the active unit.
        int active = GlStateManager._getActiveTexture();
        RenderSystem.activeTexture(GL13.GL_TEXTURE2);
        int oldColor = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(GL13.GL_TEXTURE3);
        int oldDepth = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(active);
        try {
            particleShader.setSampler("JetColor", weapons.getColorTextureId());
            particleShader.setSampler("JetDepth", weapons.getDepthTextureId());
            RenderSystem.setShader(() -> particleShader);
            draw.run();
        } finally {
            RenderSystem.setShader(() -> previous);
            RenderSystem.activeTexture(GL13.GL_TEXTURE2);
            RenderSystem.bindTexture(oldColor);
            RenderSystem.activeTexture(GL13.GL_TEXTURE3);
            RenderSystem.bindTexture(oldDepth);
            RenderSystem.activeTexture(active);
        }
    }

    /** 透ける地形を別の画面に描かせる。奥行きは固体のもので始める。 */
    static void beginLensTerrain(RenderTarget main) {
        try (var state = new LensLayerState()) {
            terrain = sized(terrain, main);
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            prepare(terrain, main);
        }
        terrain.bindWrite(false);
    }

    /**
     * 別の画面に描いた透ける地形のうち、cells の奥行きの画素を main に重ねる。main の奥行きは変えない（{@link #finishLensTerrain} が
     * まとめて書く）。武器の光の層 lensed はあとで重ねるので、地形より奥の光を behindWeapons の範囲で地形の濃さだけ弱めておく。
     */
    static void resolveTerrain(RenderTarget main, List<LensTerrainCells.Cell> cells,
                               @Nullable RenderTarget lensed, List<LensTerrainCells.Cell> behindWeapons) {
        if (cells.isEmpty()) return;
        try (var state = new LensLayerState()) {
            layerState();
            main.bindWrite(false);
            RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            terrainSamplers();
            drawTerrain(1, cells);
            if (lensed != null && !behindWeapons.isEmpty()) {
                lensed.bindWrite(false);
                RenderSystem.blendFunc(GL11.GL_ZERO, GL11.GL_ONE_MINUS_SRC_ALPHA);
                drawTerrain(1, behindWeapons);
            }
        } finally {
            main.bindWrite(false);
        }
    }

    /**
     * 残りの透ける地形 rest をすべて重ね、あとで描く粒子や雲が隠れるよう、地形の奥行きを main に書く。
     * 武器の光（drawWeapons。なければ null）は、残りの地形と画素ごとに前後を比べて重ねる。
     */
    static void finishLensTerrain(RenderTarget main, List<LensTerrainCells.Cell> rest, @Nullable Runnable drawWeapons, boolean lensed) {
        try (var state = new LensLayerState()) {
            if (drawWeapons != null) {
                weapons = sized(weapons, main);
                RenderSystem.disableScissor();
                RenderSystem.colorMask(true, true, true, true);
                prepare(weapons, main);
                weapons.bindWrite(false);
                if (lensed) resolveInto(weapons);
                drawWeapons.run();
                compositeWeapons(main, rest);
            }
            layerState();
            main.bindWrite(false);
            RenderSystem.depthMask(true);
            RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            if (drawWeapons != null) RenderSystem.colorMask(false, false, false, false);
            terrainSamplers();
            drawTerrain(2, rest);
        } finally {
            main.bindWrite(false);
        }
    }

    private static void drawTerrain(int pass, List<LensTerrainCells.Cell> cells) {
        shader.safeGetUniform("TerrainPass").set(pass);
        try {
            drawCells(cells);
        } finally {
            shader.safeGetUniform("TerrainPass").set(0);
        }
    }

    private static void layerState() {
        RenderSystem.disableScissor();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        GlStateManager._stencilMask(0);
        RenderSystem.disableCull();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.enableBlend();
    }

    /** 使わないサンプラーも、描き込み先ではなく読むだけの層に向ける。 */
    private static void terrainSamplers() {
        shader.setSampler("WeaponColor", terrain.getColorTextureId());
        shader.setSampler("WeaponDepth", terrain.getDepthTextureId());
        shader.setSampler("TerrainColor", terrain.getColorTextureId());
        shader.setSampler("TerrainDepth", terrain.getDepthTextureId());
    }

    static void clear() {
        if (weapons != null) weapons.destroyBuffers();
        if (terrain != null) terrain.destroyBuffers();
        if (lensedWeapons != null) lensedWeapons.destroyBuffers();
        if (beforeClouds != null) beforeClouds.destroyBuffers();
        if (afterClouds != null) afterClouds.destroyBuffers();
        weapons = null;
        terrain = null;
        lensedWeapons = null;
        beforeClouds = null;
        afterClouds = null;
        composited = cloudsPending = false;
    }

    static RenderTarget lensedLayer() {
        return lensedWeapons;
    }

    static void capture(RenderTarget main, Runnable drawWeapons) {
        try (var state = new LensLayerState()) {
            lensedWeapons = sized(lensedWeapons, main);
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            prepare(lensedWeapons, main);
            if (Minecraft.useShaderTransparency() && Minecraft.getInstance().levelRenderer.getItemEntityTarget() != null) {
                // Vanilla seeds its item/entity layer before drawing entities. Let the coils' overlapping
                // faces accumulate there first, then depth-test the assembled glow against the opaque gun.
                var itemLayer = Minecraft.getInstance().levelRenderer.getItemEntityTarget();
                if (itemLayer != null) {
                    weapons = sized(weapons, itemLayer);
                prepare(weapons, itemLayer);
                weapons.bindWrite(true);
                drawWeapons.run();
                drawWeaponLayer(weapons, lensedWeapons);
                    return;
                }
            }
            lensedWeapons.bindWrite(true);
            drawWeapons.run();
        }
    }

    static void begin(RenderTarget main, Runnable drawWeapons, boolean lensed) {
        var state = new LegacyGlState();
        try {
            weapons = sized(weapons, main);
            terrain = sized(terrain, main);
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            prepare(terrain, main);
            prepare(weapons, main);
        } finally {
            state.restore();
            main.bindWrite(false);
        }
        weapons.bindWrite(false);
        try {
            if (lensed) resolveInto(weapons);
            drawWeapons.run();
        } finally {
            main.bindWrite(false);
        }
        terrain.bindWrite(false);
    }

    private static TextureTarget sized(TextureTarget previous, RenderTarget main) {
        if (previous != null) {
            if (previous.width == main.width && previous.height == main.height
                    && previous.isStencilEnabled() == main.isStencilEnabled()) return previous;
            previous.destroyBuffers();
        }
        var target = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        if (main.isStencilEnabled()) target.enableStencil();
        return target;
    }

    private static void prepare(RenderTarget target, RenderTarget main) {
        target.bindWrite(false);
        // Clearing just the color attachment preserves the world's clear color.
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, TRANSPARENT);
        copyDepth(main, target);
    }

    private static void copyDepth(RenderTarget from, RenderTarget to) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        int mask = GL11.GL_DEPTH_BUFFER_BIT | (from.isStencilEnabled() ? GL11.GL_STENCIL_BUFFER_BIT : 0);
        GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height, mask, GL11.GL_NEAREST);
    }

    /** Transfer just the warped weapon pixels. Empty pixels must leave the destination's own depth intact. */
    static void resolveInto(RenderTarget destination) {
        try (var state = new LensLayerState()) {
            drawWeaponLayer(lensedWeapons, destination);
        }
    }

    private static void drawWeaponLayer(RenderTarget source, RenderTarget destination) {
        destination.bindWrite(true);
        RenderSystem.disableScissor();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        GlStateManager._stencilMask(0);
        RenderSystem.disableCull();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        shader.setSampler("WeaponColor", source.getColorTextureId());
        shader.setSampler("WeaponDepth", source.getDepthTextureId());
        // Assign even the unused samplers to read-only attachments, never to the current draw target.
        shader.setSampler("TerrainColor", source.getColorTextureId());
        shader.setSampler("TerrainDepth", source.getDepthTextureId());
        shader.safeGetUniform("WeaponOnly").set(1);
        drawCells(LensTerrainCells.EVERYTHING);
    }

    /** Capture and resolve may run between independent renderers, including Fabulous' item/entity pass. */
    static final class LensLayerState implements AutoCloseable {
        private final FramebufferBindings bindings = new FramebufferBindings();
        private final LegacyGlState gl = new LegacyGlState();
        private final ShaderInstance previousShader = RenderSystem.getShader();
        private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        private final int active = GlStateManager._getActiveTexture();
        private final int[] textures;
        private final int[] shaderTextures;

        private LensLayerState() { this(4); }

        LensLayerState(int units) {
            textures = new int[units];
            shaderTextures = new int[units];
            for (int unit = 0; unit < textures.length; unit++) {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
                textures[unit] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                shaderTextures[unit] = RenderSystem.getShaderTexture(unit);
            }
            RenderSystem.activeTexture(active);
        }

        @Override
        public void close() {
            for (int unit = 0; unit < textures.length; unit++) {
                RenderSystem.setShaderTexture(unit, shaderTextures[unit]);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
                RenderSystem.bindTexture(textures[unit]);
            }
            RenderSystem.activeTexture(active);
            RenderSystem.setShader(() -> previousShader);
            GlStateManager._glUseProgram(program);
            gl.restore();
            bindings.close();
        }
    }

    static void finish(RenderTarget main) {
        var state = new LegacyGlState();
        try {
            // Subsequent particles, tripwire and outlines use the vanilla terrain depth.
            RenderSystem.disableScissor();
            copyDepth(terrain, main);
            compositeWeapons(main, LensTerrainCells.EVERYTHING);
        } finally {
            state.restore();
        }
        // The state saved on entry has begin()'s private terrain target bound (translucent terrain was drawn into it).
        // Restoring that binding sent every later draw of the frame (particles, clouds, weather and the first-person
        // hand) into a target that is never shown again, so the rest of the frame must go to the main target.
        main.bindWrite(false);
    }

    /** Blend the weapon and terrain layers over main in per-pixel depth order. rest covers the whole screen. */
    private static void compositeWeapons(RenderTarget main, List<LensTerrainCells.Cell> rest) {
        main.bindWrite(false);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        GlStateManager._stencilMask(0);
        RenderSystem.disableCull();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        shader.setSampler("WeaponColor", weapons.getColorTextureId());
        shader.setSampler("WeaponDepth", weapons.getDepthTextureId());
        shader.setSampler("TerrainColor", terrain.getColorTextureId());
        shader.setSampler("TerrainDepth", terrain.getDepthTextureId());
        shader.safeGetUniform("WeaponOnly").set(0);
        drawCells(rest);
        composited = true;
    }

    /**
     * Just before vanilla's clouds (after particles). finish() left main with the terrain depth only, so
     * Fast/Fancy clouds behind a weapon pass the depth test and paint over it. Remember the depth they test.
     */
    static void captureBeforeClouds(RenderTarget main) {
        cloudsPending = false;
        if (!composited || weapons == null || cloudShader == null) return;
        var minecraft = Minecraft.getInstance();
        // Fabulous draws clouds into their own target and sorts them against the weapon layer by depth.
        if (minecraft.options.getCloudsType() == CloudStatus.OFF || minecraft.levelRenderer.getCloudsTarget() != null) return;
        try (var bindings = new FramebufferBindings()) {
            beforeClouds = sized(beforeClouds, main);
            copyDepth(main, beforeClouds);
        }
        cloudsPending = true;
    }

    /** After clouds and weather: put the weapon layer back over the clouds that were drawn behind it. */
    static void redrawOverClouds(RenderTarget main) {
        composited = false;
        if (!cloudsPending) return;
        cloudsPending = false;
        if (weapons == null || beforeClouds == null || cloudShader == null) return;
        try (var state = new LensLayerState(4)) {
            RenderSystem.disableScissor();
            afterClouds = sized(afterClouds, main);
            copyDepth(main, afterClouds);
            main.bindWrite(false);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            GlStateManager._stencilMask(0);
            RenderSystem.disableCull();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            cloudShader.setSampler("WeaponColor", weapons.getColorTextureId());
            cloudShader.setSampler("WeaponDepth", weapons.getDepthTextureId());
            cloudShader.setSampler("BeforeClouds", beforeClouds.getDepthTextureId());
            cloudShader.setSampler("AfterClouds", afterClouds.getDepthTextureId());
            cloudShader.apply();
            try {
                // ShaderInstance applies its own blend mode; restore the premultiplied pass.
                RenderSystem.enableBlend();
                RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
                var triangle = Tesselator.getInstance().getBuilder();
                triangle.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
                triangle.vertex(-1, -1, 0).endVertex();
                triangle.vertex(3, -1, 0).endVertex();
                triangle.vertex(-1, 3, 0).endVertex();
                BufferUploader.draw(triangle.end());
            } finally {
                cloudShader.clear();
                VertexBuffer.unbind();
            }
        }
    }

    /** Frames whose world render stops early must not reuse this frame's layer. */
    static void endFrame() {
        composited = cloudsPending = false;
    }

    private static void drawCells(List<LensTerrainCells.Cell> cells) {
        var quads = Tesselator.getInstance().getBuilder();
        quads.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (var cell : cells) {
            float x0 = cell.minX() * 2 - 1, y0 = cell.minY() * 2 - 1, x1 = cell.maxX() * 2 - 1, y1 = cell.maxY() * 2 - 1;
            quads.vertex(x0, y0, 0).uv(cell.near(), cell.far()).endVertex();
            quads.vertex(x1, y0, 0).uv(cell.near(), cell.far()).endVertex();
            quads.vertex(x1, y1, 0).uv(cell.near(), cell.far()).endVertex();
            quads.vertex(x0, y1, 0).uv(cell.near(), cell.far()).endVertex();
        }
        // ShaderInstance は掛けるときに JSON の混ぜ方へ戻すので、呼び出し側が決めた混ぜ方を掛け直す
        int source = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), destination = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        shader.apply();
        try {
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(source, destination);
            BufferUploader.draw(quads.end());
        } finally {
            shader.clear();
            VertexBuffer.unbind();
        }
    }
}
