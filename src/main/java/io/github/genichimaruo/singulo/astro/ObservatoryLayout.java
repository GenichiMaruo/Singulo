package io.github.genichimaruo.singulo.astro;

import io.github.genichimaruo.singulo.multiblock.ShapeSpec;
import io.github.genichimaruo.singulo.multiblock.ShapeSpec.Slot;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;

/**
 * 天文観測所（0.26.0）の形: 空を向いた電波望遠鏡（パラボラアンテナ）。5×5×5。
 * <pre>
 * 1段目  まん中にコア（電力はここへ下や横から入れる）。ほかは何でもよい（ケーブルを引ける）
 * 2段目  まん中にアンテナの架台
 * 3段目  まん中にアンテナの支柱（皿の底）、そのまわり8つに反射鏡のパネル（皿の内側）
 * 4段目  外周に反射鏡のパネル（皿の縁）、四隅に干渉計の腕（受信機を支える4本の脚の根もと）、まん中にアンテナの支柱、
 *        そのまわり8つは空気（皿のくぼみ）
 * 5段目  まん中に電波受信機（この上に空が見えないと観測できない）
 * </pre>
 * 外装板の位置はない（搬入出ポートは使わない）。形ができると部品は見えなくなり、コアの描き手がなめらかなアンテナとして描く
 * （{@link DishPartBlock}）。
 */
public final class ObservatoryLayout {
    private ObservatoryLayout() {}

    /** 電波受信機の位置（箱の中の座標）。ここから上に空が見えないと観測できない。 */
    public static final int LENS_X = 2, LENS_Y = 4, LENS_Z = 2;

    public static final ShapeSpec SPEC = new ShapeSpec(5, 5, 5, 2, 0, 2, (x, y, z) -> {
        boolean center = x == 2 && z == 2;
        boolean inner = x >= 1 && x <= 3 && z >= 1 && z <= 3;
        boolean corner = (x == 0 || x == 4) && (z == 0 || z == 4);
        return switch (y) {
            case 0 -> center ? Slot.CONTROLLER : Slot.IGNORE;
            case 1 -> center ? Slot.part(SinguloBlocks.TELESCOPE_MOUNT) : Slot.IGNORE;
            case 2 -> center ? Slot.part(SinguloBlocks.TELESCOPE_TUBE) : inner ? Slot.part(SinguloBlocks.OBSERVATORY_DECK) : Slot.IGNORE;
            case 3 -> center ? Slot.part(SinguloBlocks.TELESCOPE_TUBE) : inner ? Slot.AIR
                    : corner ? Slot.part(SinguloBlocks.INTERFEROMETER_ARM) : Slot.part(SinguloBlocks.OBSERVATORY_DECK);
            default -> center ? Slot.part(SinguloBlocks.TELESCOPE_OBJECTIVE) : Slot.IGNORE;
        };
    });
}
