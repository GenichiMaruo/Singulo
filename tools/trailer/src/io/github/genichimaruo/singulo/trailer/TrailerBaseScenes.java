package io.github.genichimaruo.singulo.trailer;

import net.minecraft.world.phys.Vec3;

/**
 * 「いつもの工場」（{@link TrailerBase}）の中を、プレイヤーの目の高さで撮る場面。
 * どの場面も施設を同じに建て直す（アンドロイドは場面ごとに新しく働き始める）。
 *
 * <p>流れは「電力をたどる」: 炉（動力の源）→ 幹線に沿って廊下を抜け加工場へ → 機械の列とアンドロイド →
 * 加工場の全景 → 大型機械棟 → 制御室からブラックホールを見下ろす。
 * どのカメラも動きは1つだけ（まっすぐ進む・横に流す・ブラックホールを見たまま回る）。見る向きは動きに合わせて
 * 一定にし、途中であちこちを見回さない。
 */
final class TrailerBaseScenes {
    private TrailerBaseScenes() { }

    // ------------------------------------------------------------------ 動力室

    /** 1. 炉のまわりを、低い目線でゆっくり回る（ブラックホールを見たまま）。足もとから四方へ幹線が伸びる。 */
    static Shot reactor(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        Vec3 hole = b.blackHole();
        CameraPath path = CameraPath.builder()
                .orbit(0, 14, b.at(0.5, 0, 0.5), hole.add(0, -1, 0), 13.5, 11.5, 2.1, 2.4, -40, -130, 10)
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }

    /** 2. 炉の下から出る幹線の上を、西へまっすぐ進む。回廊の下をくぐって廊下へ入り、加工場が見えてくる。 */
    static Shot tube(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        // 見る点を進む先の遠くに置き、向きを変えずに進む（低い目線から、だんだん目の高さへ）
        CameraPath path = CameraPath.builder()
                .at(0, b.at(-7, 1.0, 0.5), b.at(-60, 1.3, 0.5))
                .at(5, b.at(-19, 1.4, 0.5), b.at(-70, 1.6, 0.5))
                .at(10, b.eye(-31, 0.5), b.at(-80, 1.6, 0.5))
                .at(14, b.shopEye(9, 0.5), b.shop(-40, 1.6, 0.5))
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }

    /** 8. 制御室（監視回廊）を歩く。手すりの向こうのブラックホールを見たまま、机とラックの前を回る。 */
    static Shot gallery(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        Vec3 hole = b.blackHole();
        double y = TrailerBase.GALLERY_Y + 1 + TrailerBase.EYE;
        // 円弧の上を等速で回る（2点だけだと弦をまっすぐ進んでしまうので、節を細かく打つ）
        CameraPath.Builder path = CameraPath.builder();
        int steps = 9;
        for (int i = 0; i <= steps; i++) {
            double f = (double) i / steps;
            path.at(15 * f, b.polar(-165 + 90 * f, 17.6, y), hole);
        }
        return new Shot(path.build(), b::upkeep, Shot.NOTHING);
    }

    // ------------------------------------------------------------------ 大型機械棟

    /** 7. 大型装置が2列に連なる通路を、東へまっすぐ。見る向きは前のまま、少しずつ見上げて装置の高さを見せる。 */
    static Shot heavy(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        int x0 = TrailerBase.HEAVY_X0, x1 = b.heavyEnd();
        double top = b.heavyTop();
        CameraPath path = CameraPath.builder()
                .at(0, b.eye(x0 + 2, 0.5), b.at(x0 + 30, 2.0, 0.5))
                .at(16, b.eye(x1 - 8, 0.5), b.at(x1 + 6, top * 0.9, 0.5))
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }

    // ------------------------------------------------------------------ 加工場（加工場の座標）

    /** 3. 加工場の北の通路を、西へまっすぐ歩く。左に島、右に機械の列（前方の少し右を見たまま）。 */
    static Shot hall(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        CameraPath path = CameraPath.builder()
                .at(0, b.shopEye(12, -5), b.shop(-8, 1.2, -7.5))
                .at(14, b.shopEye(-10, -5), b.shop(-30, 1.2, -7.5))
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }

    /** 4. 南の機械の列を真横から見たまま、東へ横に流す。材料を入れ、できた物を取り出すアンドロイド。 */
    static Shot row(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        CameraPath path = CameraPath.builder()
                .at(0, b.shopEye(-19, 6.3), b.shop(-19, 0.8, 10.5))
                .at(12, b.shopEye(-5, 6.3), b.shop(-5, 0.8, 10.5))
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }

    /** 5. 中二階の手すりに沿って横に歩き、かまぼこ形の加工場の全景を見渡す（向きは東のまま）。 */
    static Shot overlook(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        double eye = 5 + TrailerBase.EYE;
        CameraPath path = CameraPath.builder()
                .at(0, b.shop(-24.3, eye, -8), b.shop(10, 0.5, -3))
                .at(12, b.shop(-24.3, eye, 8), b.shop(10, 0.5, 3))
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }

    /** 6. 北の通路から、島の箱の間のすき間を抜けて、南の機械の列へまっすぐ進む。 */
    static Shot island(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        CameraPath path = CameraPath.builder()
                .at(0, b.shopEye(-9.5, -7), b.shop(-9.5, 0.9, 11))
                .at(9, b.shopEye(-9.5, 5), b.shop(-9.5, 0.9, 13))
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }

    // ------------------------------------------------------------------ 新しい棟

    /** 9. レイリー散乱パネルの空の下の部屋（外は夜）。夜の廊下から入口をくぐり、小道に沿って北へまっすぐ歩く（少し見上げたまま）。 */
    static Shot nature(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        int z0 = TrailerBase.NATURE_Z1 - 2, z1 = TrailerBase.NATURE_Z0 + 14;
        // 夜の廊下（暗い）から入口をくぐって、パネルの昼の空の部屋へ入る
        CameraPath path = CameraPath.builder()
                .at(0, b.eye(0.5, -26), b.at(0.5, 3.5, TrailerBase.NATURE_Z0 - 10))
                .at(4, b.eye(0.5, z0), b.at(0.5, 4.5, TrailerBase.NATURE_Z0 - 10))
                .at(14, b.eye(0.5, z1), b.at(0.5, 5.5, TrailerBase.NATURE_Z0 - 20))
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }

    /** 10. 組立棟の真ん中の通路を、司令台へ向かってまっすぐ進む。両側に作業台、壁ぎわに搬入・搬出口。 */
    static Shot assembly(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        CameraPath path = CameraPath.builder()
                .at(0, b.eye(0.5, TrailerBase.HALL_Z0 + 2), b.at(0.5, 1.0, TrailerBase.HALL_Z1))
                .at(12, b.eye(0.5, TrailerBase.HALL_Z1 - 10), b.at(0.5, 0.8, TrailerBase.HALL_Z1))
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }

    /** 11. 炉の脇の白いガラスの階段を、東から横に流して見る（階段の向こうに炉）。向きは階段の中ほどのまま。 */
    static Shot stairs(TrailerStage s) {
        TrailerBase b = TrailerBase.build(s);
        CameraPath path = CameraPath.builder()
                .at(0, b.at(14.0, 2.0, -4.5), b.at(9.0, 2.6, -9.5))
                .at(10, b.at(14.0, 3.4, -12.5), b.at(9.0, 4.6, -11.5))
                .build();
        return new Shot(path, b::upkeep, Shot.NOTHING);
    }
}
