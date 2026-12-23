package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.genesis.GalaxyBirths;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 夜空の銀河（サーバーの GenesisGalaxies から受け取る）。種と同じ並びで性質（GalaxyTraits）を持つ。
 * 新しく生まれた銀河は、しばらくかけて現れる。
 */
public final class ClientGalaxies {
    private static final GalaxyBirths BIRTHS = new GalaxyBirths();
    private static List<Integer> traits = List.of();

    private ClientGalaxies() {}

    public static void set(List<Long> newSeeds, List<Integer> newTraits, boolean fresh) {
        BIRTHS.sync(newSeeds, fresh);
        traits = List.copyOf(newTraits);
    }

    /** 空が霧や状態異常で見えない間は、描画も誕生時計も止める。 */
    static boolean clearView(Camera camera) {
        return camera.getFluidInCamera() == FogType.NONE
                && !(camera.entity() instanceof LivingEntity viewer
                && (viewer.hasEffect(MobEffects.BLINDNESS) || viewer.hasEffect(MobEffects.DARKNESS)));
    }

    static void onClientTick(ClientTickEvent.Post event) {
        if (!BIRTHS.pending()) return;
        Minecraft mc = Minecraft.getInstance();
        var level = mc.level;
        var sky = mc.gameRenderer.getMainCamera().attributeProbe();
        boolean visible = level != null && level.dimension() == Level.OVERWORLD && !mc.isPaused() && mc.screen == null
                && sky.getValue(EnvironmentAttributes.STAR_BRIGHTNESS, 1) >= 0.1F && level.getRainLevel(1) == 0
                && clearView(mc.gameRenderer.getMainCamera());
        BIRTHS.tick(visible, visible ? sky.getValue(EnvironmentAttributes.STAR_ANGLE, 1) / 360 : 0);
    }

    static List<Long> seeds() {
        return BIRTHS.seeds();
    }

    /** i 番目の銀河の性質（届いていなければ 0）。 */
    static int traits(int i) {
        return i < traits.size() ? traits.get(i) : 0;
    }

    /** 現れ具合（0〜1）。夜空が見える時間だけで30秒。 */
    static float appear(long seed) {
        return appear(seed, 1);
    }

    static float appear(long seed, float partialTick) {
        return BIRTHS.progress(seed, partialTick);
    }

    /** いちばん新しい銀河（なければ 0）。 */
    static long latest() {
        return seeds().isEmpty() ? 0 : seeds().getLast();
    }

    /** いちばん新しい銀河の性質（なければ 0）。 */
    static int latestTraits() {
        return seeds().isEmpty() ? 0 : traits(seeds().size() - 1);
    }
}
