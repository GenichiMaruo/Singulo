package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.generated.GeneratedAndroidColors;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * アンドロイドの顔のアイコン（11×11）。実際のテクスチャの顔（8×8）をデフォルメしたもの:
 * まっすぐで長めの前髪、上まぶた・白目と瞳・瞳の下の発光色の目、頬の赤み、横に流れる髪。
 * 髪と瞳の色は、テクスチャと同じ tools/androids.py の型ごとの色から生成する。
 */
final class AndroidFace {
    private static final String[] FACE = {
            "..ooooooo..", ".ohbLbbbho.", "ohbbbbbbbho", "ohbbbbbbbho", "ohhshhhshho", "ohllsssllho",
            "ohwissswiho", "oheessseeho", "ohrsssssrho", "ohhSsssShho", "oho.ccc.oho"};

    private AndroidFace() {}

    static void draw(GuiGraphicsExtractor g, int x, int y, AndroidKind kind) {
        GeneratedAndroidColors.Colors c = GeneratedAndroidColors.BY_KIND.get(kind.id);
        for (int j = 0; j < FACE.length; j++) {
            String row = FACE[j];
            for (int i = 0; i < row.length(); i++) {
                int color = switch (row.charAt(i)) {
                    case 'o' -> GuiSkin.mix(0xFF000000 | c.hairDeep(), 0xFF2A2F3A, 0.35F);
                    case 'h' -> c.hairShade();
                    case 'b' -> c.hair();
                    case 'L' -> GuiSkin.mix(0xFF000000 | c.hair(), 0xFFFFFFFF, 0.55F);
                    case 's' -> 0xFFECE4;
                    case 'S' -> 0xEED6CE;
                    case 'c' -> 0xD9B3A8;
                    case 'l' -> c.hairDeep();
                    case 'w' -> 0xFCFDFF;
                    case 'i' -> c.iris();
                    case 'e' -> c.irisLight();
                    case 'r' -> 0xF6BAC2;
                    default -> -1;
                };
                if (color != -1) {
                    g.fill(x + i, y + j, x + i + 1, y + j + 1, 0xFF000000 | color);
                }
            }
        }
    }
}
