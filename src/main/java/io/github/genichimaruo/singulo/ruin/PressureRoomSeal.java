package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/**
 * 前室のあるボス部屋（最終実験施設のドーム・沈んだ炉心区画の球・機体格納庫の円筒）の形。ボス部屋は耐圧殻で包まれ、隔壁だけが
 * 出入口になる。封印コンソール（ドーム）・封印核（球・円筒）の位置から、部屋の中か、隔壁はどこか、隔壁が閉じているかを調べる。
 * 実際の隔壁の位置と開閉状態を使うので、向きや再起動に依存しない。中継器がそろう前に入り込まれたときの扱いは
 * {@link IntrusionAlarm}。
 */
public final class PressureRoomSeal {
    private PressureRoomSeal() {}

    /**
     * ボス部屋の形（tools/ruins.py・hangar_ruin.py の型紙と同じ寸法）。
     * reach は封印コンソール・封印核から隔壁まで、floor は床の段（封印コンソール・封印核から）、probe は前室のある部屋の印の
     * 耐圧殻の深さ、relays は前室の中継器の数、lightRadius・lightTop は警報の灯を替える範囲、ruin は遺構ID。
     */
    public enum Room {
        DOME(19, 3, 4, 3, 18, 20, "final_lab"),
        SPHERE(23, 0, 7, 4, 23, 28, "sunken_reactor"),
        CYLINDER(19, 0, 3, 3, 18, 26, "hangar");

        final int reach, floorOffset, probe, relays, lightRadius, lightTop;
        public final String ruin;

        Room(int reach, int floorOffset, int probe, int relays, int lightRadius, int lightTop, String ruin) {
            this.reach = reach;
            this.floorOffset = floorOffset;
            this.probe = probe;
            this.relays = relays;
            this.lightRadius = lightRadius;
            this.lightTop = lightTop;
            this.ruin = ruin;
        }

        /** core（封印コンソール・封印核）の部屋の形。封印核は、真下の耐圧殻の深さで球か円筒かを見分ける。 */
        public static Room of(Level level, BlockPos core) {
            var state = LoadedChunks.state(level, core);
            if (state == null) return SPHERE;
            if (state.is(SinguloBlocks.SEAL_CONSOLE.get())) {
                return DOME;
            }
            if (!hull(level, core, SPHERE) && hull(level, core, CYLINDER)) {
                return CYLINDER;
            }
            return SPHERE;
        }

        /** 部屋の中（床からの高さ y、中心からの水平の差 x・z）。 */
        boolean body(double x, double z, double y) {
            return switch (this) {
                case DOME -> y >= 0 && y <= 19 && ellipsoid(x, z, (y - 1) / 17, 16);
                case SPHERE -> y >= 0 && y <= 27 && ellipsoid(x, z, (y - 10) / 16, 21);
                case CYLINDER -> y >= 0 && y <= 25 && x * x + z * z <= 15.5 * 15.5;
            };
        }

        /** 部屋の殻（ランプなど）を含めた範囲。 */
        boolean hullBody(double x, double z, double y) {
            return switch (this) {
                case DOME -> ellipsoid(x, z, (y - 1) / 18.5, 17.5);
                case SPHERE -> ellipsoid(x, z, (y - 10) / 17.5, 22.5);
                case CYLINDER -> y >= -1 && y <= 26 && x * x + z * z <= 18 * 18;
            };
        }

        private static boolean ellipsoid(double x, double z, double vertical, double radius) {
            return (x * x + z * z) / (radius * radius) + vertical * vertical <= 1;
        }
    }

    private static boolean hull(Level level, BlockPos core, Room room) {
        var state = LoadedChunks.state(level, core.below(room.probe));
        return state != null && state.is(SinguloBlocks.PRESSURE_HULL.get());
    }

    /** 封印コンソール・封印核から隔壁までの距離。 */
    static int reach(Room room) {
        return room.reach;
    }

    static int floor(BlockPos core, Room room) {
        return core.getY() - room.floorOffset;
    }

    /** core の真下の耐圧殻で、前室のあるボス部屋かを見分ける（古い版の遺構や、ほかの遺構の封印核では false）。 */
    static boolean pressureRoom(Level level, BlockPos core, Room room) {
        return hull(level, core, room);
    }

    /** at（足もとの位置）がボス部屋の中か、部屋から隔壁までの通路の中か。 */
    static boolean inside(BlockPos core, Room room, Vec3 at) {
        double x = at.x - core.getX() - 0.5, z = at.z - core.getZ() - 0.5, y = at.y - floor(core, room);
        int reach = reach(room);
        if (Math.abs(x) > reach || Math.abs(z) > reach) return false;
        if (room.body(x, z, y)) return true;
        if (y < 0 || y >= 5) return false;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            double along = x * dir.getStepX() + z * dir.getStepZ();
            double across = x * dir.getStepZ() - z * dir.getStepX();
            if (along >= 0 && along < reach - 0.5 && Math.abs(across) < 1.5) return true;
        }
        return false;
    }

    /** pos がボス部屋の殻（ランプなど）を含めた範囲か（警報の灯を替える範囲）。 */
    static boolean shell(BlockPos core, Room room, BlockPos pos) {
        double x = pos.getX() - core.getX(), z = pos.getZ() - core.getZ(), y = pos.getY() - floor(core, room);
        return room.hullBody(x, z, y) || inside(core, room, Vec3.atBottomCenterOf(pos));
    }

    /** 隔壁の下の段の真ん中（四方から探す）。見つからなければ null。 */
    @Nullable
    static BlockPos gate(Level level, BlockPos core, Room room) {
        BlockPos base = core.atY(floor(core, room) + 1);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos gate = base.relative(dir, reach(room));
            var state = LoadedChunks.state(level, gate);
            if (state != null && state.is(SinguloBlocks.BULKHEAD.get())) return gate;
        }
        return null;
    }

    static boolean closed(Level level, BlockPos gate) {
        var state = LoadedChunks.state(level, gate);
        return state == null || state.is(SinguloBlocks.BULKHEAD.get()) && !state.getValue(BulkheadBlock.OPEN);
    }

    /** 隔壁（幅3×高さ4）を開け閉めする。変わった数を返す。 */
    static int setGate(Level level, BlockPos gate, boolean open) {
        if (!LoadedChunks.around(level, gate, 1)) return 0;
        int changed = 0;
        for (BlockPos p : BlockPos.betweenClosed(gate.offset(-1, 0, -1), gate.offset(1, 3, 1))) {
            var state = level.getBlockState(p);
            if (state.is(SinguloBlocks.BULKHEAD.get()) && state.getValue(BulkheadBlock.OPEN) != open
                    && level.setBlock(p.immutable(), state.setValue(BulkheadBlock.OPEN, open), Block.UPDATE_ALL)) changed++;
        }
        return changed;
    }

    /** 隔壁が見つからず、候補に未読込の場所がある間は、封印が解けたとは見なさない。 */
    static boolean locked(Level level, BlockPos core, Room room) {
        if (!LoadedChunks.at(level, core)) return true;
        if (!pressureRoom(level, core, room)) return false;
        BlockPos gate = gate(level, core, room);
        if (gate != null) return closed(level, gate);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (!LoadedChunks.at(level, core.relative(dir, reach(room)))) return true;
        }
        return false;
    }
}
