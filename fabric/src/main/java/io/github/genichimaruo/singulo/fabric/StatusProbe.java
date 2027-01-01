package io.github.genichimaruo.singulo.fabric;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;

/** Fabric adapter for the original lamp's state, light and comparator outputs. */
public final class StatusProbe {
    private StatusProbe() {}

    public enum Status implements StringRepresentable {
        NONE(0, 0), RUN(9, 3), IDLE(6, 2), STOP(4, 1), WARN(11, 4);

        private final int light;
        private final int signal;

        Status(int light, int signal) {
            this.light = light;
            this.signal = signal;
        }

        public int light() { return light; }
        public int signal() { return signal; }
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public static Status read(Level level, BlockPos target) {
        if (!level.isLoaded(target)) return Status.NONE;
        if (level.getBlockEntity(target) instanceof ProcessingMachine machine) {
            return switch (machine.state()) {
                case ProcessingMachine.RUNNING -> Status.RUN;
                case ProcessingMachine.IDLE -> Status.IDLE;
                case ProcessingMachine.OFF -> Status.STOP;
                default -> Status.WARN;
            };
        }
        return Status.NONE;
    }
}
