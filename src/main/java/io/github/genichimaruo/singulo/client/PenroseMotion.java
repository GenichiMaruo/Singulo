package io.github.genichimaruo.singulo.client;

/** 炉心ごとの表示状態。速度が変わった分は、そのフレームの経過時間だけに掛ける。 */
final class PenroseMotion {
    private double previous = Double.NaN;
    private boolean igniting;
    private double dt;
    double formedAt = Double.NEGATIVE_INFINITY;
    double disk, streaks, injection, pulse, rings;

    boolean advance(double time, boolean ignition, boolean running, double spin) {
        dt = Double.isNaN(previous) ? 0 : io.github.genichimaruo.singulo.compat.Legacy.clamp(time - previous, 0, 5);
        previous = time;
        boolean formed = igniting && running;
        if (formed) formedAt = Math.floor(time);
        igniting = ignition;
        if (running) disk = (disk + dt * (0.5 + 4 * spin)) % 360;
        return formed;
    }

    void ignite(float power, float inject, float collapse) {
        streaks = (streaks + dt * (1.5 + 30 * power * power + 90 * collapse)) % 360;
        injection = (injection + dt * (0.03 + 0.08 * inject + 0.2 * collapse)) % 1;
        pulse = (pulse + dt * (0.3 + 1.4 * power + 4 * collapse)) % (2 * Math.PI);
        // gyroRings は3、4.7、6.4度ずつ進むので全軸の共通周期で折り返す。
        rings = (rings + dt * (1 + 4 * collapse)) % 3600;
    }
}
