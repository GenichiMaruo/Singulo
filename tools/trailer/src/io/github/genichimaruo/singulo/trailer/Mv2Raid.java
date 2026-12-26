package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.Mv2Combat;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.ScytheAndroid;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.raid.DefenseDeviceBlockEntity;
import io.github.genichimaruo.singulo.raid.DropPod;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.ruin.SecurityDrone;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 第2作の防衛戦。採掘場の北から南の塔へ攻める。装甲柩・橋・砲の時刻を同じ再生時計で合わせる。 */
final class Mv2Raid {
    private static final int FLOOR = 5, PAD = -14, EDGE = 14;
    private final TrailerStage s;
    private final TrailerStage.Built tower;
    private final LureBeaconBlockEntity beacon;
    private final List<Mob> actors = new ArrayList<>();
    private int age = -1;
    private record Beam(BlockPos mount, int target) {}
    private static volatile Beam pending;

    static List<TrailerScenes.Scene> scenes() {
        return List.of(
                scene("mv2_drop", "装甲柩が採掘場の上に降下する", 11900, Mv2Raid::drop),
                scene("mv2_bridge", "架橋係が空中に足場を伸ばす", 12100, Mv2Raid::bridge),
                scene("mv2_turret", "橋を渡る部隊を粒子ビーム砲台が迎え撃つ", 12400, Mv2Raid::turret),
                scene("mv2_laser", "対空レーザー塔がドローンを追う", 12800, Mv2Raid::laser),
                scene("mv2_eclipse", "橋のたもとでエクリプスが皆既を放つ", 13400, Mv2Raid::eclipse),
                scene("mv2_shield", "完成した塔からシールドが降りる", 14900, Mv2Raid::shield),
                scene("mv2_rest", "エクリプスが大鎌をしまって眠る", 16800, Mv2Raid::rest));
    }

    private static TrailerScenes.Scene scene(String name, String note, long time, Function<Mv2Raid, Shot> prepare) {
        // 装甲柩と砲身越しの遠景では採掘場の外の山まで描き終わるのを待つ。
        int warm = name.equals("mv2_drop") || name.equals("mv2_turret") ? 12 : 5;
        return new TrailerScenes.Scene(name, note, time, 56, 60, false, warm, s -> prepare.apply(new Mv2Raid(s)));
    }

    /** 監視室のカメラにも同じ景色を映す。 */
    static void deck(TrailerStage s) {
        new Mv2Raid(s);
    }

    private Mv2Raid(TrailerStage s) {
        this.s = s;
        tower = Mv2Pit.complete(s);
        // 採掘場の縁から、白い床を橋の方へ張り出す。赤と白の帯は建設時の目印と合わせる。
        for (int z = EDGE; z <= 26; z++) {
            for (int x = -9; x <= 9; x++) {
                int a = Math.abs(x);
                if (a > 7 + z - EDGE) continue;
                boolean border = a == 9 || z == EDGE || a == 7 + z - EDGE;
                Block floor = border ? SinguloBlocks.BLACK_REINFORCED_PANEL.get()
                        : a == 3 && z % 3 == 0 ? SinguloBlocks.WHITE_LIGHT_PANEL.get() : SinguloBlocks.WHITE_PANEL.get();
                put(x, -1, z, floor);
                if (border || z == 24) put(x, -2, z, SinguloBlocks.BLACK_REINFORCED_PANEL.get());
            }
            for (int side : new int[]{-1, 1}) {
                if (z == 24) {
                    for (int y = -FLOOR - 1; y <= -3; y++) put(side * 8, y, z, SinguloBlocks.BLACK_REINFORCED_PANEL.get());
                }
                if (z == 17 || z == 23) {
                    for (int y = 0; y < 4; y++) put(side * 9, y, z, y % 2 == 0 ? Blocks.RED_CONCRETE : SinguloBlocks.WHITE_LIGHT_PANEL.get());
                }
            }
        }
        put(-4, 0, EDGE, SinguloBlocks.BEAM_TURRET.get());
        put(4, 0, EDGE, SinguloBlocks.ANTI_AIR_LASER_TOWER.get());
        put(0, 0, 24, SinguloBlocks.LURE_BEACON.get());
        beacon = (LureBeaconBlockEntity) s.level.getBlockEntity(pos(0, 0, 24));
    }

    private BlockPos pos(int x, int y, int z) {
        return s.origin.offset(x, FLOOR + y, z);
    }

    private void put(int x, int y, int z, Block b) {
        s.level.setBlock(pos(x, y, z), b.defaultBlockState(), TrailerStage.QUIET);
    }

    private Vec3 at(double x, double y, double z) {
        return s.at(x, FLOOR + y, z);
    }

    private <T extends Mob> T actor(EntityType<T> type, Vec3 place, float yaw) {
        T mob = type.create(s.level);
        if (mob == null) throw new IllegalStateException("撮影用の機体を作れません: " + type);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.moveTo(place.x, place.y, place.z, yaw, 0);
        mob.setYHeadRot(yaw);
        mob.setYBodyRot(yaw);
        s.level.addFreshEntity(mob);
        actors.add(mob);
        return mob;
    }

    private ScytheAndroid heroine() {
        ScytheAndroid unit = actor(SinguloEntities.SCYTHE_ANDROID.get(), at(0, 0, 22), 180);
        unit.makeGuard(s.player.getUUID(), s.origin, RuinAndroid.MODE_GUARD, 0);
        unit.setHome(null);
        return unit;
    }

    private RuinAndroid soldier(int i, Vec3 where) {
        RuinAndroid unit = switch (i % 4) {
            case 0 -> actor(SinguloEntities.BIT_ANDROID.get(), where, 0);
            case 1 -> actor(SinguloEntities.AXE_ANDROID.get(), where, 0);
            case 2 -> actor(SinguloEntities.KATANA_ANDROID.get(), where, 0);
            default -> actor(SinguloEntities.BLADE_ANDROID.get(), where, 0);
        };
        beacon.adoptForTest(s.level, unit);
        unit.setRaidBuilder(i == 0);
        return unit;
    }

    /** 増援は別撮り。防衛戦の登録・足場の維持は誘引ビーコンが受け持つ。 */
    private void approach(int end) {
        beacon.setStarterForTest(s.player.getUUID());
        beacon.start(s.level, 4, true);
        beacon.setWavesForTest(s.level, 1200, false);
        for (int x = -3; x <= 3; x++) {
            for (int dz = -3; dz <= 3; dz++) put(x, -1, PAD + dz, SinguloBlocks.RAID_HOLOGRAM.get());
        }
        for (int z = PAD + 4; z < end; z++) put(0, -1, z, SinguloBlocks.RAID_HOLOGRAM.get());
    }

    private Shot play(CameraPath path, IntConsumer event) {
        return new Shot(path, ignored -> {
            if (age >= 0 && age <= path.duration() * 20) event.accept(age++);
        }, () -> age = 0);
    }

    // 13　落下は24 tick。上を向いて尾を捉え、扉の開く地上まで視線を下げる。
    private Shot drop() {
        approach(PAD);
        CameraPath path = CameraPath.builder().ramp(.12)
                .at(0, at(4, 3.6, -5), at(0, 26, PAD))
                .at(.6, at(3.6, 2.7, -6), at(0, 17, PAD))
                .at(1.28, at(3.1, 1.65, -7.3), at(0, 1.8, PAD))
                .at(1.6, at(2.8, 1.45, -7.8), at(0, 1.3, PAD))
                .at(3.6, at(1, 1.15, -10.25), at(0, 1.1, PAD + .6)).build();
        return play(path, t -> {
            if (t == 0) {
                DropPod pod = new DropPod(s.level, at(0, 0, PAD));
                pod.faceToward(Vec3.atCenterOf(beacon.getBlockPos()));
                s.level.addFreshEntity(pod);
            }
            if (t == 37 && actors.isEmpty()) soldier(0, at(0, .375, PAD + .43));
            if (t >= 37) {
                double front = Math.min(3, .43 + (t - 37) * .085);
                actors.getFirst().setPos(at(0, Math.max(0, .39 - front * .14), PAD + front));
            }
        });
    }

    // 14　横から先頭と後続を追う。足を踏み出す直前に架橋係が次の一枚を置く。
    private Shot bridge() {
        approach(PAD + 4);
        for (int i = 0; i < 4; i++) soldier(i, at(0, 0, PAD + 3 - i * 1.55));
        CameraPath path = CameraPath.builder().ramp(.15)
                .at(0, at(6.7, 3.6, PAD + 4), at(0, .45, PAD + 2))
                .at(5.6, at(5.7, 1.8, 3.3), at(0, .55, 1.05)).build();
        return play(path, t -> {
            double z = PAD + 3 + t / 8.0;
            if (t % 8 == 0 && !beacon.placeHologram(s.level, (RuinAndroid) actors.getFirst(), pos(0, -1, (int) z + 1))) {
                Singulo.LOGGER.warn("MV2 bridge: 足場を置けませんでした z={}", (int) z + 1);
            }
            for (int i = 0; i < actors.size(); i++) actors.get(i).setPos(at(0, 0, z - i * 1.55));
        });
    }

    private void power(int x) {
        BlockPos mount = pos(x, 0, EDGE);
        if (!(s.level.getBlockEntity(mount) instanceof DefenseDeviceBlockEntity gun)) return;
        var charge = gun.energy();
        // 減ったエネルギーから実際の発砲を拾い、撮影用の統合サーバーから標的を引き継ぐ。
        if (charge.getEnergyStored() < charge.getMaxEnergyStored() && gun.clientTarget() >= 0) {
            pending = new Beam(mount, gun.clientTarget());
        }
        charge.setEnergy(charge.getMaxEnergyStored());
    }

    // 通信でブロックイベントの引数が下位8ビットになる。通知が実際に届いたフレームで
    // 一度だけ標的の番号を補い、本編と同じ7 tick の余韻を描く。
    static void frame() {
        Beam shot = pending;
        if (shot == null) return;
        var level = Minecraft.getInstance().level;
        if (level == null || !(level.getBlockEntity(shot.mount()) instanceof DefenseDeviceBlockEntity gun)
                || gun.clientShotAt() == Long.MIN_VALUE || level.getGameTime() - gun.clientShotAt() > 4
                || level.getEntity(shot.target()) == null) return;
        if (gun.clientShotTo() == null || gun.clientTarget() != shot.target()) {
            gun.triggerEvent(DefenseDeviceBlockEntity.EVENT_FIRE, shot.target());
        }
        pending = null;
    }

    // 15　砲の照準と射撃は設備自身が行う。橋の先頭、砲口が同じ画角に残るように寄る。
    private Shot turret() {
        approach(EDGE);
        for (int i = 0; i < 5; i++) {
            var enemy = soldier(i, at(0, 0, .5 - i * 1.7));
            enemy.setHealth(i == 0 ? 17 : 19);
        }
        CameraPath path = CameraPath.builder().ramp(.5)
                .at(0, at(-5.7, 1.4, 15.55), at(-3.6, .7, 13.4))
                .at(4.6, at(-3.9, 1.65, 15.65), at(-2.6, .7, 12.5)).build();
        return play(path, t -> {
            if (t >= 6) power(-4);
            for (int i = 0; i < actors.size(); i++) {
                Mob unit = actors.get(i);
                if (unit.isAlive()) unit.setPos(at(0, 0, .5 + t * .118 - i * 1.7));
            }
        });
    }

    // 16　旋回する2機を追う。真下の採掘場に引きずられないよう飛行経路だけを決めておく。
    private Shot laser() {
        approach(EDGE);
        for (int i = 0; i < 2; i++) {
            SecurityDrone d = actor(SinguloEntities.SECURITY_DRONE.get(), flight(i, 0), 0);
            d.setTier(3);
            d.setNoGravity(true);
            d.setInvulnerable(true);
            beacon.adoptForTest(s.level, d);
            d.setRaidRole(false);
        }
        CameraPath path = CameraPath.builder().ramp(.45)
                .at(0, at(5.4, .46, 15.35), at(3.45, 1.9, 12.45))
                .at(4.6, at(3.1, .55, 15.9), at(4.5, 1.95, 12.2)).build();
        return play(path, t -> {
            if (t >= 5) power(4);
            for (int i = 0; i < actors.size(); i++) {
                Mob d = actors.get(i);
                if (!d.isAlive()) continue;
                d.setDeltaMovement(Vec3.ZERO);
                d.setPos(flight(i, t));
                if (t == 22 + i * 32) d.setInvulnerable(false);
            }
        });
    }

    private Vec3 flight(int i, int t) {
        double f = t / 80.0;
        return at(-2 + 14 * f - 3 * i, 6.7 + Math.sin(5 * f + i) + i, 2.5 + 5 * f - i * 3.2);
    }

    // 17　北を向いたエクリプスと、黒い太陽へ集まる敵を横から見せる。
    private Shot eclipse() {
        approach(EDGE);
        ScytheAndroid hero = heroine();
        for (int i = 0; i < 5; i++) {
            var enemy = soldier(i, at((i - 2) * 1.7, 0, 15 + (i % 2) * 1.4));
            enemy.setHealth(12);
        }
        CameraPath path = CameraPath.builder().ramp(.55)
                .at(0, at(1.6, 1.15, 20.1), at(0, 1.1, 22))
                .at(1.7, at(4.1, 1.9, 19.2), at(0, 1.15, 20.3))
                .at(3.7, at(4.45, 1.45, 21.3), at(0, 1.1, 20.1))
                .at(5.5, at(4.8, 1, 23.3), at(0, 1.1, 20)).build();
        return play(path, t -> {
            int elapsed = t - 25;
            Mv2Combat.totality(s.level, hero, elapsed);
            // AIを止めた機体は速度が付いても移動しない。皆既の引力で得た速度で床に沿って動かす。
            if (elapsed >= ScytheAndroid.TOTALITY_OPEN && elapsed < hero.totalityTicks()) {
                for (Mob unit : actors) {
                    if (unit == hero || !unit.isAlive()) continue;
                    unit.move(MoverType.SELF, unit.getDeltaMovement());
                    unit.setDeltaMovement(Vec3.ZERO);
                }
            }
        });
    }

    // 18　塔の足元から外へ。1.5秒で光柱、2.25秒から球が降り、5.25秒で衝撃波。
    private Shot shield() {
        var be = (ShieldTowerBlockEntity) s.level.getBlockEntity(tower.controller());
        ItemStack catalyst = new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("time_crystal_catalyst")));
        Vec3 ground = s.at(0, 0, 31);
        CameraPath path = CameraPath.builder().ramp(.6)
                .orbit(0, 7.6, ground, ground.add(0, 7, 0), 37, 64, 11, 27, 150, 181, 7).build();
        return new Shot(path, t -> {
            be.energy().setEnergy(be.energy().getMaxEnergyStored());
            if (age >= 0 && be.catalystSlot().getStackInSlot(0).isEmpty() && be.protectionLevel() == 0) {
                be.catalystSlot().insertItem(0, catalyst.copy(), false);
            }
        }, () -> {
            age = 0;
            be.catalystSlot().insertItem(0, catalyst.copy(), false);
        });
    }

    // 19　手のひらの日食から冒頭の空へ切れるよう、右手の位置で止まる。
    private Shot rest() {
        ScytheAndroid hero = heroine();
        CameraPath path = CameraPath.builder().ramp(.55)
                .at(0, at(1.05, 1.3, 20.15), at(.15, 1.15, 22))
                .at(2.6, at(.81, 1.13, 20.48), at(.22, 1.08, 21.9))
                .at(4, at(.53, 1.01, 21.18), at(.34, .94, 21.78))
                .at(4.6, at(.52, 1.01, 21.2), at(.34, .94, 21.78)).build();
        return play(path, t -> {
            // 大鎌は1 tickに4.5%ずつしまう。16 tick後、柄が消えて日食がまだ閉じないところで切る。
            if (t == 0 || t == 64) Mv2Combat.nap(hero, t != 0);
        });
    }
}
