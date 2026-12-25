package io.github.genichimaruo.singulo.ruin;

/**
 * 警備ドローンと修理機の輪・回転翼。速度を変えるたびに、それまでに回った角度を引き継ぐ。
 * 速度が0の間は両方ともその位置で止める。通信・保存は不要で、描画の回数にも依存しない。
 */
public final class DroneRotation {
    private final double rotorSpeed;
    private double ringSpeed;
    private int start;
    private double ringAngle;
    private double rotorAngle;

    DroneRotation(double ringSpeed, double rotorSpeed) {
        this.ringSpeed = ringSpeed;
        this.rotorSpeed = rotorSpeed;
    }

    void changeSpeed(int tick, double speed) {
        if (ringSpeed == speed) return;
        ringAngle = ring(tick, 0);
        rotorAngle = rotor(tick, 0);
        start = tick;
        ringSpeed = speed;
    }

    // 長く飛んでいても小数tickを落とさないよう、1周未満に収めてからfloatにする。
    public float ring(int tick, float partialTick) {
        return (float) ((ringAngle + (tick - start + (double) partialTick) * ringSpeed) % (2 * Math.PI));
    }

    public float rotor(int tick, float partialTick) {
        double elapsed = ringSpeed == 0 ? 0 : tick - start + (double) partialTick;
        return (float) ((rotorAngle + elapsed * rotorSpeed) % (2 * Math.PI));
    }
}
