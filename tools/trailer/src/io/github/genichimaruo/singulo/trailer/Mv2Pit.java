package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.android.Mv2Workers;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.client.HologramRenderer;
import io.github.genichimaruo.singulo.construction.ConstructionPlan;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlock;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import io.github.genichimaruo.singulo.construction.Mv2Scaffolds;
import io.github.genichimaruo.singulo.construction.OpenPitPlan;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlock;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import io.github.genichimaruo.singulo.drone.CargoDrone;
import io.github.genichimaruo.singulo.drone.DroneKind;
import io.github.genichimaruo.singulo.drone.DroneNetwork;
import io.github.genichimaruo.singulo.forge.JetForgeLayout;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.trailer.TrailerScenes.Scene;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** 第2作の採掘場。工程を切り替えても四隅の標識と俯瞰のカメラ位置は動かさない。 */
final class Mv2Pit {
    private static final int DEPTH = 20;
    private static final int STATION_X = -27;

    private Mv2Pit() {}

    static List<Scene> scenes() {
        return List.of(
                new Scene("mv2_rim", "露天採掘場の角からステーションへ", 4600, 56, 28, true, 3, Mv2Pit::rim),
                new Scene("mv2_miners", "宙に浮いて岩を削る採掘班を追う", 4900, 56, 28, true, 3, Mv2Pit::miners),
                new Scene("mv2_pit", "定点・最初の段", 5000, 56, 28, true, 3, s -> survey(s, 4)),
                new Scene("mv2_pit_mid", "定点・中腹", 5300, 56, 28, true, 3, s -> survey(s, 12)),
                new Scene("mv2_pit_deep", "定点・掘り終わり", 5600, 56, 28, true, 3, s -> survey(s, DEPTH)),
                new Scene("mv2_plan", "建設ステーションで塔の設計図を開く", 5900, 56, 28, true, 3, Mv2Pit::plan),
                new Scene("mv2_build", "部材を据えて一段上の足場へ", 6200, 56, 28, true, 3, Mv2Pit::build),
                // 単独撮影でも離陸直後のカメラに映る遠景まで準備してから始める。
                new Scene("mv2_flight", "足場へ荷箱を運ぶドローン", 6500, 56, 28, true, 16, Mv2Pit::flight),
                new Scene("mv2_site", "定点・足場に囲まれた塔", 6800, 56, 28, true, 3, s -> {
                    construction(s, 6);
                    return overview(s);
                }),
                new Scene("mv2_site_done", "定点・完成した塔と坑底の鍛造炉", 7100, 56, 28, true, 4, s -> {
                    complete(s);
                    return overview(s);
                }));
    }

    /** 準備中も開始位置を保ち、再生が始まってから振り付けを進める。 */
    private static Shot timed(CameraPath path, IntConsumer animation) {
        int[] clock = {-1};
        return new Shot(path, ignored -> {
            animation.accept(clock[0]);
            if (clock[0] >= 0) clock[0]++;
        }, () -> clock[0] = 0);
    }

    private static void put(TrailerStage s, int x, int y, int z, Block block) {
        var pos = s.origin.offset(x, y, z);
        if (!s.level.getBlockState(pos).is(block)) s.level.setBlock(pos, block.defaultBlockState(), TrailerStage.QUIET);
    }

    private static void restore(TrailerStage s, BlockEntity be, CompoundTag tag) {
        be.loadWithComponents(tag, s.level.registryAccess());
        be.setChanged();
        s.level.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void mast(TrailerStage s, int x, int z) {
        for (int y = 0; y < 4; y++) put(s, x, y, z, y % 2 == 0 ? Blocks.RED_CONCRETE : SinguloBlocks.WHITE_PANEL.get());
        put(s, x, 4, z, SinguloBlocks.RUIN_LAMP_CRIMSON.get());
    }

    /** 近い位置では同じ岩に寄せて鉱脈を作る。別のカットでも段の断面がつながる。 */
    private static Block stone(int x, int y, int z) {
        int vein = Math.floorMod(197 * (x >> 1) + 299 * (z >> 1) + 79 * (y >> 1), 97);
        if (vein == 0 || vein == 3) return y < -13 ? Blocks.DEEPSLATE_GOLD_ORE : Blocks.COPPER_ORE;
        if (vein == 17) return y < -13 ? Blocks.DEEPSLATE_REDSTONE_ORE : Blocks.IRON_ORE;
        int band = y + (int) Math.round(1.4 * Math.sin(x * 0.2) + Math.cos(z * 0.31));
        if (band < -16) return vein < 13 ? Blocks.TUFF : Blocks.DEEPSLATE;
        if (band < -13) return Blocks.TUFF;
        if (band == -10 || band == -9) return Blocks.GRANITE;
        if (y >= -2) return Blocks.DIRT;
        return vein < 21 ? Blocks.ANDESITE : Blocks.STONE;
    }

    /** 64×48、4層ごとに一周1マスずつ狭まる。深いカットの後も底と両側は必ず塞ぐ。 */
    private static void pit(TrailerStage s, int depth) {
        for (int x = -33; x <= 32; x++) {
            for (int z = -25; z <= 24; z++) {
                int edge = Math.min(Math.min(x + 32, 31 - x), Math.min(z + 24, 23 - z));
                int bottom = Math.min(depth, (edge + 1) * OpenPitPlan.BENCH);
                for (int i = 1; i <= depth + 1; i++) {
                    if (i == 1 && (edge < 0 || depth == 0)) continue;
                    put(s, x, -i, z, i <= bottom ? Blocks.AIR : stone(x, -i, z));
                }
            }
        }
        for (int x : new int[]{-33, 33}) {
            mast(s, x, -25);
            mast(s, x, 25);
        }
        for (int x : new int[]{-6, 6}) mast(s, x, 26);
        for (int x = -30; x <= -23; x++) {
            for (int z = 24; z <= 27; z++) {
                put(s, x, -1, z, z == 27 && (x & 1) == 0 ? SinguloBlocks.RUIN_LAMP_AMBER.get()
                        : SinguloBlocks.BLACK_REINFORCED_PANEL.get());
            }
        }
        var pos = s.origin.offset(STATION_X, 0, 25);
        s.level.setBlock(pos, SinguloBlocks.OPEN_PIT_STATION.get().defaultBlockState()
                .setValue(OpenPitStationBlock.FACING, Direction.SOUTH), TrailerStage.QUIET);
        var be = (OpenPitStationBlockEntity) s.level.getBlockEntity(pos);
        be.setOwner(s.player.getUUID());
        be.modules().setStackInSlot(0, new ItemStack(SinguloItems.ANTIGRAVITY_MODULE.get()));
        var tag = be.saveWithoutMetadata(s.level.registryAccess());
        tag.putInt("width", 64);
        tag.putInt("length", 48);
        tag.putInt("depth", DEPTH);
        tag.putInt("step", 1);
        tag.putInt("offset", -STATION_X);
        tag.putBoolean("outline", depth < DEPTH);
        tag.putInt("energy", OpenPitStationBlockEntity.CAPACITY);
        if (depth > 0 && depth < DEPTH) {
            tag.putBoolean("running", true);
            tag.putBoolean("paused", true);
            tag.putBoolean("flight", true);
            tag.putInt("lift", depth / OpenPitPlan.BENCH);
            tag.putInt("top", s.origin.getY() - 1);
            tag.putInt("layer", s.origin.getY() - depth - 1);
        }
        restore(s, be, tag);
    }

    private static Shot rim(TrailerStage s) {
        pit(s, 0);
        return new Shot(CameraPath.builder()
                .at(0, s.at(-31.97, 2.82, 24.47), s.at(-32.56, 2.71, 23.56))
                .at(1.8, s.at(-29.6, 2.2, 26.2), s.at(-29.35, 1.33, 23.4))
                .at(4.6, s.at(-26.25, 1.45, 27.05), s.at(-26.85, 0.92, 24.85))
                .ramp(.48).build());
    }

    private static Shot survey(TrailerStage s, int depth) {
        pit(s, depth);
        return overview(s);
    }

    private static Shot overview(TrailerStage s) {
        Vec3 eye = s.at(11, 34, 40), target = s.at(0, -4, 5);
        return new Shot(CameraPath.builder().at(0, eye, target).at(2.6, eye, target).build());
    }

    /** 外周の灯り、坑底の整備路と塔の基壇。鍛造・襲撃の場面も同じ座標を使う。 */
    private static void deck(TrailerStage s) {
        pit(s, DEPTH);
        var black = SinguloBlocks.BLACK_REINFORCED_PANEL.get();
        var lamp = SinguloBlocks.WHITE_LIGHT_PANEL.get();
        for (int x = -10; x <= 10; x++) {
            for (int z = 24; z <= 40; z++) {
                int r = Math.max(Math.abs(x), Math.abs(z - 32) + 2);
                put(s, x, -1, z, r == 10 ? black : r == 9 ? lamp : Math.abs(x) == 4 || z == 27 || z == 36
                        ? black : SinguloBlocks.WHITE_PANEL.get());
            }
        }
        for (int x = -28; x <= 27; x++) {
            for (int z = -20; z <= 19; z++) {
                int dx = Math.abs(x), dz = Math.abs(z);
                Block surface = black;
                if (dx == 26 || dz == 17 || (dx == 22 && dz < 10)) surface = lamp;
                else if ((dx == 24 && dz <= 12 || dz == 12 && dx < 24) && ((x + z) & 1) == 0) {
                    surface = Blocks.YELLOW_CONCRETE;
                } else if (dx <= 24 && dz >= 14 && dz <= 15) {
                    surface = SinguloBlocks.WHITE_PANEL.get();
                }
                put(s, x, -DEPTH - 1, z, surface);
            }
        }
        for (int x : new int[]{-28, 27}) {
            for (int z = -15; z <= 15; z += 5) {
                for (int y = -DEPTH; y < -16; y++) {
                    put(s, x, y, z, y == -17 ? SinguloBlocks.RUIN_LAMP.get() : black);
                }
            }
        }
    }

    static TrailerStage.Built basin(TrailerStage s) {
        deck(s);
        var lower = new TrailerStage(s.level, s.player, s.origin.below(DEPTH));
        return lower.build(Blueprints.Kind.JET_FORGE, JetForgeLayout.H, Direction.NORTH, 0, 0);
    }

    static TrailerStage.Built complete(TrailerStage s) {
        basin(s);
        return s.build(Blueprints.Kind.SHIELD_TOWER, 9, Direction.NORTH, 0, 31);
    }

    private static RuinAndroid worker(TrailerStage s, RuinAndroid actor, Vec3 feet, float yaw, boolean mine) {
        actor.setPersistenceRequired();
        actor.setNoAi(true);
        actor.setNoGravity(true);
        actor.setInvulnerable(true);
        actor.makeGuard(s.player.getUUID(), null, RuinAndroid.MODE_GUARD, 0);
        actor.moveTo(feet.x, feet.y, feet.z, yaw, mine ? 34 : 19);
        actor.yBodyRot = actor.yHeadRot = yaw;
        Mv2Workers.pose(actor, mine ? s.origin.offset(STATION_X, 0, 25) : null);
        s.level.addFreshEntity(actor);
        return actor;
    }

    private static void move(RuinAndroid actor, Vec3 feet) {
        actor.setPos(feet);
        actor.setDeltaMovement(Vec3.ZERO);
    }

    private static Shot miners(TrailerStage s) {
        pit(s, 4);
        // 採掘面の奥は掘り上げ済み。手前に残った鉱脈を一列ずつ落とす。
        int[] row = {0, -5, -8};
        for (int z = -10; z <= 2; z++) {
            for (int x = -11; x <= 14; x++) {
                for (int y = -5; y >= -8; y--) {
                    Block b = y <= -7 ? stone(x, y, z) : Blocks.AIR;
                    if ((z == 0 || z == -5 || z == -8) && x >= -4 && x <= 9) {
                        b = y == -5 && x % 3 == 0 ? Blocks.COPPER_ORE : stone(x, y, z);
                    }
                    put(s, x, y, z, b);
                }
            }
        }
        RuinAndroid[] miners = {
                worker(s, SinguloEntities.BIT_ANDROID.get().create(s.level), s.at(-4.4, -3.6, 0), -90, true),
                worker(s, SinguloEntities.SPARK_ANDROID.get().create(s.level), s.at(4.4, -3.6, -5), 90, true),
                worker(s, SinguloEntities.BLADE_ANDROID.get().create(s.level), s.at(-3.6, -3.6, -8), -90, true)
        };
        var path = CameraPath.builder()
                .at(0, s.at(-3.3, -2.47, 2.95), s.at(-4.05, -3.05, 0))
                .at(4.6, s.at(5.8, -2.97, 2.5), s.at(5.1, -3.2, 0))
                .build();
        return timed(path, t -> {
            if (t < 0 || t > 96) return;
            for (int i = 0; i < miners.length; i++) {
                var actor = miners[i];
                int dir = i == 1 ? -1 : 1;
                double x = dir * (t * .1 - 4.4) + (i == 2 ? .8 : 0);
                var feet = s.at(x, -3.56 + .095 * Math.sin(t * .19 + i), row[i]);
                move(actor, feet);
                if (t % 2 == 0) {
                    s.level.sendParticles(ParticleTypes.END_ROD, feet.x, feet.y, feet.z, 1, .11, .04, .11, .015);
                }
                if (t % 10 == 1) actor.swing(InteractionHand.MAIN_HAND);
                if (t % 10 == 5) {
                    var pos = s.origin.offset(dir * (t / 10 - 4) + (i == 2 ? 1 : 0), -5, row[i]);
                    s.level.levelEvent(2001, pos, Block.getId(s.level.getBlockState(pos)));
                    s.level.setBlock(pos, Blocks.AIR.defaultBlockState(), TrailerStage.QUIET);
                }
            }
        });
    }

    private record Site(ConstructionStationBlockEntity station, ConstructionPlan plan, ItemStack card) {}

    private static Site construction(TrailerStage s, int layer) {
        Minecraft.getInstance().execute(HologramRenderer::clear);
        deck(s);
        var pos = s.origin.offset(0, 0, 35);
        s.level.setBlock(pos, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.SOUTH), TrailerStage.QUIET);
        var station = (ConstructionStationBlockEntity) s.level.getBlockEntity(pos);
        station.setOwner(s.player.getUUID());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.SHIELD_TOWER.id());
        var site = new Site(station, new ConstructionPlan(pos, Direction.NORTH, card), card);
        if (layer > 0) {
            station.inventory().setStackInSlot(0, card.copy());
            site.plan.drawing().forEach((p, state) -> {
                if (p.getY() < pos.getY() + layer && !state.isAir()) s.level.setBlock(p, state, TrailerStage.QUIET);
            });
            raise(s, site, layer);
        }
        return site;
    }

    /** 段、昇降口、受取場所は本番のステーションの同期情報を使う。 */
    private static void raise(TrailerStage s, Site site, int layer) {
        var station = site.station;
        var floor = Mv2Scaffolds.raise(s.level, station.getBlockPos(), site.plan, layer);
        var tag = station.saveWithoutMetadata(s.level.registryAccess());
        tag.putBoolean("running", true);
        tag.putBoolean("paused", true);
        tag.putBoolean("stopped", false);
        tag.putInt("energy", ConstructionStationBlockEntity.CAPACITY);
        tag.putInt("layer", layer);
        tag.putInt("height", 9);
        tag.putLongArray("floor", floor.stream().mapToLong(BlockPos::asLong).toArray());
        restore(s, station, tag);
    }

    private static Shot plan(TrailerStage s) {
        var site = construction(s, 0);
        var path = CameraPath.builder()
                .at(0, s.at(1.15, 1.53, 37.24), s.at(0, .86, 34.8))
                .at(2.2, s.at(3.36, 2.9, 38.55), s.at(0, 3.3, 32))
                .at(4.6, s.at(5.8, 4.45, 38.3), s.at(0, 4.05, 31.3))
                .ramp(.48).build();
        return timed(path, t -> {
            if (t == 17) {
                site.station.inventory().setStackInSlot(0, site.card.copy());
                var pos = site.station.getBlockPos();
                Minecraft.getInstance().execute(() -> HologramRenderer.preview(pos, site.card.copy(), 0, false));
            }
        });
    }

    private static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static Shot build(TrailerStage s) {
        var site = construction(s, 3);
        var lead = worker(s, SinguloEntities.BLADE_ANDROID.get().create(s.level), s.at(2, 3, 30), 90, false);
        var second = worker(s, SinguloEntities.SPARK_ANDROID.get().create(s.level), s.at(-2, 3, 32), -90, false);
        // 手すりの内側で手元を追い、段替えと一緒に浮上して足場の外へ出る。
        var path = CameraPath.builder()
                .at(0, s.at(3.04, 4.48, 32.82), s.at(1.61, 3.73, 30.21))
                .at(2.12, s.at(3.12, 4.38, 34.13), s.at(1.45, 3.62, 31.74))
                .at(3.38, s.at(3.08, 5.59, 34.15), s.at(1.43, 4.52, 31.71))
                .at(5.6, s.at(4.22, 6.39, 32.64), s.at(1.42, 4.37, 30.44))
                .ramp(.52).build();
        // 左右の作業員が塔を半周ずつ担当する。
        int[][] half = {{1, -1}, {1, 0}, {1, 1}, {0, 1}};
        return timed(path, t -> {
            if (t < 0 || t > 112) return;
            double lift = smooth((t - 48) / 15.0);
            double offset = 2 * smooth((t - 5) / 29.0) - 1 - 2 * smooth((t - 66) / 35.0);
            move(lead, s.at(2, 3 + lift, 31 + offset));
            move(second, s.at(-2, 3 + lift, 31 - offset));
            if (t == 59) raise(s, site, 4);
            int local = t < 59 ? t : t - 60;
            if (local >= 0 && local < 48) {
                if (local % 12 == 4) {
                    lead.swing(InteractionHand.MAIN_HAND);
                    second.swing(InteractionHand.MAIN_HAND);
                }
                if (local % 12 == 8) {
                    var part = half[t < 59 ? local / 12 : 3 - local / 12];
                    for (int dir : new int[]{-1, 1}) {
                        var pos = s.origin.offset(dir * part[0], t < 59 ? 3 : 4, 31 + dir * part[1]);
                        s.level.setBlock(pos, site.plan.part(pos), TrailerStage.QUIET);
                        s.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + .5, pos.getY() + 1,
                                pos.getZ() + .5, 9, .3, .08, .3, .03);
                    }
                }
            }
        });
    }

    private static Shot flight(TrailerStage s) {
        var stationPos = construction(s, 5).station.getBlockPos();
        var network = DroneNetwork.get(s.level);
        var home = s.origin.offset(12, 0, 38);
        var start = s.at(11, 2.5, 37);
        // ドローンの横から足場の内側へ回り、受取場所を手すり越しに見ないようにする。
        var path = CameraPath.builder()
                .at(0, s.at(11.84, 2.36, 39.35), s.at(10.9, 2.52, 37))
                .at(1.55, s.at(8.02, 5.5, 37.42), s.at(5.72, 5.55, 35.4))
                .at(2.35, s.at(4.75, 7.31, 34.57), s.at(2.32, 6.73, 34.38))
                .at(3.12, s.at(3.16, 7.59, 32.75), s.at(1.03, 5.91, 34))
                .at(3.86, s.at(2.86, 7.52, 32.43), s.at(1, 5.51, 34))
                .at(5.6, s.at(2.27, 6.88, 32.56), s.at(1, 5.24, 34))
                .ramp(.28).build();
        // 単独撮影時は移動直後にチャンクが読み直される。実体が動くようになってから便を出し、
        // 撮影中も便の UUID で現在の機体を引く。
        DroneNetwork.Flight[] flight = new DroneNetwork.Flight[1];
        return timed(path, t -> {
            if (t > 98) return;
            var route = flight[0];
            if (route == null) {
                if (!s.level.isPositionEntityTicking(BlockPos.containing(start))) {
                    if (t < 0) return;
                    throw new IllegalStateException("空輸の出発地点が読み込まれていません");
                }
                var unit = CargoDrone.spawn(s.level, home, 0, DroneKind.GRAVITY, start, false);
                if (unit == null) throw new IllegalStateException("輸送ドローンを生成できません");
                route = network.create(home, 0, s.player.getUUID(), home, s.origin.offset(-14, 6, 31));
                route.stage = DroneNetwork.DELIVER;
                route.kind = DroneKind.GRAVITY;
                route.crate = new ItemStack(SinguloItems.PACKING_CRATE.get());
                route.drone = unit.getUUID();
                flight[0] = route;
            }
            if (route.drone == null || !(s.level.getEntity(route.drone) instanceof CargoDrone drone)) {
                if (t < 0) return;
                throw new IllegalStateException("撮影中の輸送ドローンが見つかりません");
            }
            if (t == 98) {
                network.remove(route);
                drone.discard();
                return;
            }
            double fly = smooth(t / 59.0), drop = smooth((t - 49) / 14.0), leave = smooth((t - 76) / 22.0);
            drone.setPos(s.at(11 - 10 * fly + 6 * leave, 2.5 + 4.35 * smooth(t / 48.0) - .85 * drop + 5 * leave,
                    37 - 3 * fly + 5 * leave));
            drone.setDeltaMovement(Vec3.ZERO);
            if (t == 68) {
                route.crate = ItemStack.EMPTY;
                var delivered = new ListTag();
                var delivery = new CompoundTag();
                delivery.putLong("pos", s.origin.offset(1, 5, 32).asLong());
                delivered.add(delivery);
                var station = (ConstructionStationBlockEntity) s.level.getBlockEntity(stationPos);
                var tag = station.saveWithoutMetadata(s.level.registryAccess());
                tag.put("delivered", delivered);
                restore(s, station, tag);
            }
        });
    }
}
