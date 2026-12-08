package io.github.genichimaruo.singulo.astro;

import io.github.genichimaruo.singulo.multiblock.ShapeSpec;
import io.github.genichimaruo.singulo.multiblock.ShapeSpec.Slot;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;

/**
 * 天文観測所（0.26.0）の形。5×5 の床板の上に、低い手すり（床板）と四隅の干渉計の腕、まん中に空を向いた望遠鏡
 * （架台・鏡筒2段・対物鏡）。コアは手すりの手前の中央（下から2段目）。手すりの内側は何を置いてもよい。
 * 床板はマルチブロック搬入出ポートと入れ替えられ、そこから電力を入れる。
 */
public final class ObservatoryLayout {
    private ObservatoryLayout() {}

    /** 望遠鏡の対物鏡の位置（箱の中の座標）。ここから上に空が見えないと観測できない。 */
    public static final int LENS_X = 2, LENS_Y = 4, LENS_Z = 2;

    public static final ShapeSpec SPEC = new ShapeSpec(5, 5, 5, 2, 1, 0, (x, y, z) -> {
        boolean center = x == 2 && z == 2;
        if (y == 0) {
            return Slot.panel(SinguloBlocks.OBSERVATORY_DECK);
        }
        if (y == 1) {
            boolean edgeX = x == 0 || x == 4, edgeZ = z == 0 || z == 4;
            if (edgeX && edgeZ) return Slot.part(SinguloBlocks.INTERFEROMETER_ARM);
            if (x == 2 && z == 0) return Slot.CONTROLLER;
            if (edgeX || edgeZ) return Slot.panel(SinguloBlocks.OBSERVATORY_DECK);
            return center ? Slot.part(SinguloBlocks.TELESCOPE_MOUNT) : Slot.IGNORE;
        }
        if (!center) return Slot.IGNORE;
        return y == LENS_Y ? Slot.part(SinguloBlocks.TELESCOPE_OBJECTIVE) : Slot.part(SinguloBlocks.TELESCOPE_TUBE);
    });
}
