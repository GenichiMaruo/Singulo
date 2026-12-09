package io.github.genichimaruo.singulo.trailer;

import java.util.function.IntConsumer;

/**
 * 建て終えた場面。
 *
 * @param path    カメラの道筋
 * @param upkeep  場面を出している間、サーバーの tick ごとに呼ぶ（引数は場面を建ててからの tick）。電力の補充など
 * @param onPlay  再生を始めるときにサーバーで呼ぶ。演出の始まりを再生に合わせる
 */
public record Shot(CameraPath path, IntConsumer upkeep, Runnable onPlay) {
    static final IntConsumer NO_UPKEEP = t -> { };
    static final Runnable NOTHING = () -> { };

    public Shot(CameraPath path) {
        this(path, NO_UPKEEP, NOTHING);
    }
}
