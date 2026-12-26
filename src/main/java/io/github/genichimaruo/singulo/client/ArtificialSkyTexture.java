package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock.Sky;
import java.io.IOException;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/** 正距円筒図法の天球を読み込み時に2つの半球へ展開し、経度の継ぎ目と極をまたいで描けるようにする。 */
final class ArtificialSkyTexture extends SimpleTexture {
    private static final int SIZE = 512;
    static final double RADIUS = (SIZE - 1) / (2.0 * SIZE);

    private ArtificialSkyTexture(Sky sky) {
        super(Singulo.id("textures/artificial_sky/" + sky.getSerializedName() + ".png"));
    }

    static Identifier id(Sky sky) {
        return Singulo.id("artificial_sky/" + sky.getSerializedName());
    }

    // 26.1 の getTexture は未登録の識別子をそのままファイルとして読む。
    // 初回のリロード前に登録し、以後も TextureManager に元の PNG から投影し直してもらう。
    static void registerAll(TextureManager textures) {
        for (Sky sky : Sky.values()) textures.register(id(sky), new ArtificialSkyTexture(sky));
    }

    @Override
    public TextureContents loadContents(ResourceManager resources) throws IOException {
        try (TextureContents source = super.loadContents(resources)) {
            return new TextureContents(project(source.image()), source.metadata());
        }
    }

    static NativeImage project(NativeImage sky) {
        int width = sky.getWidth(), height = sky.getHeight();
        NativeImage disks = new NativeImage(2 * SIZE, SIZE, false);
        for (int row = 0; row < SIZE; row++) {
            double z = row + 0.5 - SIZE / 2;
            for (int col = 0; col < SIZE; col++) {
                double x = col + 0.5 - SIZE / 2;
                // 天球の左端から北・東・南・西・北。極からの角度はステレオ投影の逆変換で求める。
                double u = 0.5 - Math.atan2(x, z) / (2 * Math.PI);
                double radius = Math.sqrt(x * x + z * z) / (SIZE * RADIUS);
                double v = 2 * Math.atan(Math.min(radius, 1)) / Math.PI;
                int sx = Math.min(width - 1, (int) (u * width));
                int sy = (int) (v * height);
                disks.setPixel(col, row, sky.getPixel(sx, sy));
                disks.setPixel(col + SIZE, row, sky.getPixel(sx, height - 1 - sy));
            }
        }
        return disks;
    }
}
