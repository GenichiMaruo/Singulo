package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * 降着ジェット鍛造炉と光砲で使う光の描き方。
 * <ul>
 *   <li>{@link #GLOW}: 色だけの面（輪・閃光・破片・稲妻など）</li>
 *   <li>{@link #BEAM_TYPE}: 炉の加算合成。ジェットとビームのシェーダー（jet_beam。軸に沿って流れる渦と波を画素ごとに描く）。読めなかったときは
 *       {@link #beam()} が null を返し、呼び出し側で GLOW の帯に切り替える</li>
 *   <li>{@link #FLOW}: 同じプラズマを半透明で描く帯。九尾の白い芯の両側に使う。</li>
 * </ul>
 */
final class JetForgeRenderTypes extends RenderType {
    @Nullable
    private static ShaderInstance beamShader;
    // jet_beam packs the profile into UV.y in intervals of four. Profile -1 is
    // the same plasma field as profile 0 with motion supplied by the caller's UV.x.
    static final float ADVECTED_PLASMA = -4;

    static final RenderType GLOW = create("singulo_jet_forge_glow", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
            4096, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    static final RenderType BEAM_TYPE = jetMaterial("singulo_jet_forge_beam", LIGHTNING_TRANSPARENCY, MAIN_TARGET, false);
    static final RenderType FLOW = jetMaterial("singulo_jet_plasma_flow", TRANSLUCENT_TRANSPARENCY, MAIN_TARGET, true);
    static final RenderType LAYER_FLOW = jetMaterial("singulo_jet_plasma_flow_layered", TRANSLUCENT_TRANSPARENCY, ITEM_ENTITY_TARGET, true);

    // All three use the same jet_beam program. UV.x is distance along the jet;
    // UV.y from -1 to +1 selects its flowing plasma profile.
    private static RenderType jetMaterial(String name, TransparencyStateShard blend, OutputStateShard target, boolean sort) {
        return create(name, DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 16384, false, sort,
                CompositeState.builder().setShaderState(new ShaderStateShard(() -> beamShader))
                        .setTransparencyState(blend).setOutputState(target).setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL).createCompositeState(false));
    }

    private JetForgeRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling, boolean sort,
                                Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

    /**
     * ビームのシェーダーの描き方（読めなかったときは null）。シェーダーパック使用時は、合成のあとで足す組
     * （{@link GlowDepth#group}）の光にだけ使える。
     */
    @Nullable
    static RenderType beam(@Nullable GlowDepth.JetGroup group) {
        return beamShader == null || group == null && GravitationalLensing.shaderPackInUse() ? null : BEAM_TYPE;
    }

    static void registerShaders(RegisterShadersEvent event) {
        beamShader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Singulo.id("jet_beam"),
                    DefaultVertexFormat.POSITION_TEX_COLOR), s -> beamShader = s);
        } catch (IOException e) {
            Singulo.LOGGER.error("降着ジェット鍛造炉のビームのシェーダーを読めなかった", e);
        }
    }
}
