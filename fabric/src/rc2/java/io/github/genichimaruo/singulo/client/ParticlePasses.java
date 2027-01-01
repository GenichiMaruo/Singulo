package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.platform.client.event.RenderLevelStageEvent;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;

/**
 * NeoForge draws solid particles before translucent terrain in Fast/Fancy. Vanilla draws every
 * particle after it, where a lens or a captured weapon layer could no longer include them.
 * Split the two passes only in frames that need it, so ordinary frames keep the vanilla order.
 */
public final class ParticlePasses {
    private enum Pass { ALL, OPAQUE, TRANSLUCENT }
    private static Pass pass = Pass.ALL;

    private ParticlePasses() {}

    /** Called just before the translucent terrain of Fast/Fancy. */
    public static void renderSolid(LightTexture light, Camera camera, float partial) {
        if (!AndroidWeaponLight.terrainQueued() && !GravitationalLensing.needsWorldDepth() && !GlowDepth.lateGlowPending()) return;
        if (Minecraft.useShaderTransparency() || GravitationalLensing.shaderPackInUse()) return;
        pass = Pass.OPAQUE;
        try {
            Minecraft.getInstance().particleEngine.render(light, camera, partial);
        } finally {
            pass = Pass.ALL;
        }
        pass = Pass.TRANSLUCENT;
    }

    public static boolean draws(ParticleRenderType type) {
        if (pass == Pass.ALL) return true;
        boolean opaque = type == ParticleRenderType.PARTICLE_SHEET_OPAQUE || type == ParticleRenderType.PARTICLE_SHEET_LIT;
        return opaque == (pass == Pass.OPAQUE);
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) clear();
    }

    static void clear() {
        pass = Pass.ALL;
    }
}
