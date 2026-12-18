package io.github.genichimaruo.singulo.camera;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/** 撮影とサーバーの動体検知で共通の基準。レンズのローカル正面は北 (-Z)。 */
public final class CameraOptics {
    private CameraOptics() {}

    public static Quaternionf mount(Direction face) {
        return switch (face) {
            case NORTH -> new Quaternionf();
            case EAST -> new Quaternionf().rotationY(-Mth.HALF_PI);
            case SOUTH -> new Quaternionf().rotationY(Mth.PI);
            case WEST -> new Quaternionf().rotationY(Mth.HALF_PI);
            case UP -> new Quaternionf().rotationX(Mth.HALF_PI);
            case DOWN -> new Quaternionf().rotationX(-Mth.HALF_PI);
        };
    }

    public static Quaternionf turn(int yaw, int pitch, int roll) {
        return new Quaternionf().rotationYXZ(-yaw * Mth.DEG_TO_RAD, -pitch * Mth.DEG_TO_RAD, -roll * Mth.DEG_TO_RAD);
    }
}
