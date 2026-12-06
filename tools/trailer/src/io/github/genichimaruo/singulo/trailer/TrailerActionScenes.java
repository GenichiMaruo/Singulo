package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;

/** 拠点防衛の場面（ボス戦は作者が撮るので、ここには置かない）。 */
final class TrailerActionScenes {
    private TrailerActionScenes() { }

    // ------------------------------------------------------------------ 拠点防衛

    static Shot defense(TrailerStage s) {
        BlockPos beacon = s.origin;
        s.level.setBlockAndUpdate(beacon, SinguloBlocks.LURE_BEACON.get().defaultBlockState());
        List<BlockPos> turrets = new ArrayList<>();
        for (int[] d : new int[][]{{5, 5}, {-5, 5}, {5, -5}, {-5, -5}}) {
            BlockPos p = beacon.offset(d[0], 0, d[1]);
            s.level.setBlockAndUpdate(p, SinguloBlocks.BEAM_TURRET.get().defaultBlockState());
            turrets.add(p);
        }
        // 半分だけ塀で囲み、外に重力井戸の罠
        for (int k = 0; k < 24; k++) {
            double a = Math.PI * 2 * k / 24;
            if (k % 6 == 0) {
                continue;
            }
            BlockPos p = beacon.offset((int) Math.round(Math.cos(a) * 9), 0, (int) Math.round(Math.sin(a) * 9));
            for (int y = 0; y < 2; y++) {
                s.level.setBlockAndUpdate(p.above(y), SinguloBlocks.REGENERATING_ARMOR_WALL.get().defaultBlockState());
            }
        }
        for (int[] d : new int[][]{{12, 0}, {-12, 0}, {0, 12}, {0, -12}}) {
            s.level.setBlockAndUpdate(beacon.offset(d[0], -1, d[1]), SinguloBlocks.GRAVITY_WELL_TRAP.get().defaultBlockState());
        }
        String[] friends = {"katana_android", "spark_android"};
        for (int i = 0; i < friends.length; i++) {
            if (spawn(s.level, friends[i], s.at(-2 + i * 4, 0, 3), 0) instanceof RuinAndroid a) {
                a.makeGuard(s.player.getUUID(), beacon, RuinAndroid.MODE_GUARD, 0);
            }
        }
        Vec3 center = s.at(0, 0, 0);
        CameraPath path = CameraPath.builder()
                .orbit(0, 20, center, center.add(0, 2.5, 0), 17, 11, 7, 2.5, 200, 290, 8)
                .build();
        return new Shot(path, tick -> {
            for (BlockPos p : turrets) {
                if (s.level.getBlockEntity(p) instanceof DefenseDeviceBlockEntity d) {
                    d.energy().setEnergy(d.energy().getMaxEnergyStored());
                }
            }
        }, () -> {
            if (s.level.getBlockEntity(beacon) instanceof LureBeaconBlockEntity be) {
                be.setStarterForTest(s.player.getUUID());
                be.start(s.level, 4, true);
                be.setWavesForTest(s.level, 240, true);
            }
        });
    }

    // ------------------------------------------------------------------ 共通

    static Entity spawn(ServerLevel level, String id, Vec3 at, float yaw) {
        var type = BuiltInRegistries.ENTITY_TYPE.get(Singulo.id(id));
        Entity e = type.create(level);
        if (e == null) {
            throw new IllegalStateException("実体を作れない: " + id);
        }
        e.moveTo(at.x, at.y, at.z, yaw, 0);
        if (e instanceof Mob mob) {
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), MobSpawnType.MOB_SUMMONED, null);
            mob.setPersistenceRequired();
            mob.setYHeadRot(yaw);
            mob.setYBodyRot(yaw);
        }
        level.addFreshEntity(e);
        return e;
    }
}
