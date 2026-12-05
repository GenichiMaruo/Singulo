package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;

/** Flywheel's flat-lit instances already carry the packed natural and panel light in two shorts. */
public final class FlywheelLighting {
    private static final ResourceLocation COMMON_FRAGMENT = ResourceLocation.fromNamespaceAndPath("flywheel", "internal/common.frag");
    private static final Pattern COMMENTS = Pattern.compile("//[^\\n\\r]*|/\\*(?s:.*?)\\*/");
    private static final Pattern LIGHTMAP = Pattern.compile("\\bflw_lightTex\\b");
    private static final Pattern LIGHT_INPUT = Pattern.compile("\\bflw_fragLight\\s*=\\s*flw_vertexLight\\s*;");
    private static final Pattern SAMPLE = Pattern.compile("\\btexture\\s*\\(\\s*flw_lightTex\\s*,\\s*"
            + "clamp\\s*\\(\\s*flw_fragLight\\s*,\\s*0\\.5\\s*/\\s*16\\.0\\s*,\\s*15\\.5\\s*/\\s*16\\.0\\s*\\)\\s*\\)");
    private static volatile boolean usesExpandedLightmap;

    private FlywheelLighting() {}

    public static void beginReload() {
        usesExpandedLightmap = false;
    }

    public static String adapt(ResourceLocation name, String source) {
        if (!COMMON_FRAGMENT.equals(name)) return source;
        // Keep offsets into the original resource. A commented stock sample or an alternative
        // lightmap read in another shader branch is not enough to select the expanded texture.
        String code = COMMENTS.matcher(source).replaceAll(m -> " ".repeat(m.end() - m.start()));
        var references = LIGHTMAP.matcher(code);
        var sample = SAMPLE.matcher(code);
        var inputs = LIGHT_INPUT.matcher(code).results().limit(2).toList();
        if (!references.find() || references.find() || !sample.find()
                || inputs.size() != 1 || inputs.getFirst().end() > sample.start()) {
            usesExpandedLightmap = false;
            Singulo.LOGGER.info("Custom Flywheel light sampler detected; using the vanilla-sized lightmap");
            return source;
        }
        usesExpandedLightmap = true;
        // Material and light shader hooks read and write normal sky values. Capture the panel
        // level before they run so a material can still supply its own light (including 1.0).
        int afterInput = inputs.getFirst().end();
        return "#include \"singulo:rayleigh_light.glsl\"\n"
                + source.substring(0, afterInput)
                + "\n    float singuloPanel = singulo_unpackPanel(flw_lightTex, flw_fragLight.y);"
                + source.substring(afterInput, sample.start())
                + "singulo_sampleLight(flw_lightTex, flw_fragLight, singuloPanel)" + source.substring(sample.end());
    }

    public static boolean usesExpandedLightmap() {
        return usesExpandedLightmap;
    }
}
