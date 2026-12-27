package io.github.genichimaruo.singulo.platform.client;

/** Accumulates small camera offsets contributed by nearby machines and explosions. */
public final class CameraAngles {
    private final float partialTick;
    private float yaw, pitch, roll;

    public CameraAngles(float partialTick, float yaw, float pitch) {
        this.partialTick = partialTick;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public float getPartialTick() { return partialTick; }
    public float getYaw() { return yaw; }
    public float getPitch() { return pitch; }
    public float getRoll() { return roll; }
    public void setYaw(float yaw) { this.yaw = yaw; }
    public void setPitch(float pitch) { this.pitch = pitch; }
    public void setRoll(float roll) { this.roll = roll; }
}
