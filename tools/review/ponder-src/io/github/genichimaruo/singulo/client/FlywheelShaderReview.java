package io.github.genichimaruo.singulo.client;

import net.minecraft.resources.ResourceLocation;

final class FlywheelShaderReview {
    private static final ResourceLocation COMMON = ResourceLocation.parse("flywheel:internal/common.frag");
    private static final String INPUT = "flw_fragLight = flw_vertexLight;";
    private static final String FULLBRIGHT = "flw_fragLight = vec2(1.0);";
    private static final String SAMPLE = "texture(flw_lightTex, clamp(flw_fragLight, 0.5 / 16.0, 15.5 / 16.0))";

    static void verify() {
        boolean original = FlywheelLighting.usesExpandedLightmap();
        String stock = INPUT + "\n" + FULLBRIGHT + "\nflw_fragColor *= " + SAMPLE + ";";
        try {
            String result = FlywheelLighting.adapt(COMMON, "// " + SAMPLE + "\n" + stock);
            int unpack = result.indexOf("singulo_unpackPanel(");
            int override = result.indexOf(FULLBRIGHT);
            int read = result.indexOf("singulo_sampleLight(flw_lightTex, flw_fragLight, singuloPanel)");
            if (!FlywheelLighting.usesExpandedLightmap() || unpack < 0 || unpack >= override || override >= read)
                throw new AssertionError("Flywheel material must receive natural sky and retain its fullbright override");

            checkFallback(stock.replace(SAMPLE, "/* " + SAMPLE + " */ texture(flw_lightTex, customUV)"));
            checkFallback(stock + "\nflw_fragColor *= " + SAMPLE + ";");
            checkFallback(stock.replace(INPUT, "// " + INPUT));
        } finally {
            if (original) FlywheelLighting.adapt(COMMON, stock);
            else FlywheelLighting.beginReload();
        }
    }

    private static void checkFallback(String source) {
        String result = FlywheelLighting.adapt(COMMON, source);
        if (!source.equals(result) || FlywheelLighting.usesExpandedLightmap())
            throw new AssertionError("Unrecognized Flywheel shader must keep its source and use the natural lightmap");
    }
}
