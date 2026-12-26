package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.command.SinguloCommands;
import io.github.genichimaruo.singulo.forge.JetForgeBlockEntity;
import io.github.genichimaruo.singulo.forge.JetForgeLayout;
import io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.wormhole.WormholeData;
import io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 紹介動画の場面。並びは絵コンテ（docs/trailer/README.md）の順。
 * 時刻は Minecraft の1日の tick（6000 が昼、13000 が夕暮れ、18000 が真夜中）。
 */
public final class TrailerScenes {
    /**
     * @param id      コマンドで使う名前
     * @param note    場面の説明（一覧に出す）
     * @param dayTime 時刻
     * @param radius  平らにする半径
     * @param height  空ける高さ
     * @param clouds  雲を描くか（夜空を見上げる場面では消す）
     * @param warm    建ててから撮り始めるまで待つ秒数（アンドロイドが散らばって働き始めるまで）
     */
    public record Scene(String id, String note, long dayTime, int radius, int height, boolean clouds, double warm,
            Function<TrailerStage, Shot> prepare) {
        public Scene(String id, String note, long dayTime, int radius, int height, boolean clouds, Function<TrailerStage, Shot> prepare) {
            this(id, note, dayTime, radius, height, clouds, 5, prepare);
        }
    }

    /** いつもの工場（TrailerBase）を平らにする半径（西の加工場から東の大型機械棟まで入る）。 */
    private static final int BASE_RADIUS = 104;

    public static final List<Scene> ALL = Boolean.getBoolean("singulo.trailerMv2") ? Mv2Scenes.all() : List.of(
            // いつもの工場（プレイヤーの目の高さ。電力をたどる順）
            new Scene("base_reactor", "炉のまわりを低い目線で回る。足もとから四方へ幹線が伸びる", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::reactor),
            new Scene("base_tube", "炉から西の幹線をたどって、ちくわの廊下を抜け加工場へ", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::tube),
            new Scene("base_hall", "加工場の北の通路をまっすぐ歩く。左に島、右に機械の列", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::hall),
            new Scene("base_row", "南の機械の列を真横から見たまま横に流す。材料を入れるアンドロイド", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::row),
            new Scene("base_island", "島の箱の間のすき間を抜けて、南の列へまっすぐ進む", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::island),
            new Scene("base_overlook", "中二階の手すりに沿って横に歩き、加工場の全景を見渡す", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::overlook),
            new Scene("base_heavy", "大型装置が連なる棟の通路を東へまっすぐ。少しずつ見上げる", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::heavy),
            new Scene("base_gallery", "制御室を、ブラックホールを見たまま回る", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::gallery),
            new Scene("base_nature", "レイリー散乱パネルの空の下の部屋を、小道に沿って北へ歩く（外は夜）", 18000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::nature),
            new Scene("base_assembly", "組立棟の通路を、アンドロイド司令台へまっすぐ進む", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::assembly),
            new Scene("base_stairs", "炉の脇のガラスの階段を、東から横に流して見る", 6000, BASE_RADIUS, 36, true, 25, TrailerBaseScenes::stairs),
            // 大型装置の見せ場（必要なら挟む）
            new Scene("blackhole", "Pリアクターのブラックホールへ寄る", 6000, 36, 40, true, TrailerScenes::blackHole),
            new Scene("machines", "大型装置の列を横に流す", 6000, 48, 40, true, TrailerScenes::machines),
            new Scene("ruin", "地表観測拠点を空から回り込む", 5000, 48, 48, true, TrailerScenes::ruin),
            new Scene("defense", "誘引ビーコンに部隊が降下し、砲台と護衛が迎え撃つ", 8000, 40, 32, true, TrailerActionScenes::defense),
            new Scene("shield", "シールド発生塔がドームを張る（再生で張り始める）", 10500, 56, 48, true, TrailerScenes::shield),
            new Scene("wormhole", "ワームホールの口へ近づく", 6000, 24, 16, true, TrailerScenes::wormhole),
            new Scene("jetforge", "黒い部屋の降着ジェット鍛造炉を、見学用の通路から見る", 6000, 48, 40, true, TrailerScenes::jetForge),
            // ボス部屋（ボスは映さない。世界の生成で建った遺構の中）
            new Scene("arena_research", "研究棟のボス部屋", 6000, 56, 48, true, TrailerArenas.entering("research_building", 28.0, 10.0, 35.5, 10.5)),
            new Scene("arena_culture", "培養施設（重力の淀み）のボス部屋を下から見上げる", 6000, 56, 48, true, TrailerArenas.of("culture_facility", true)),
            new Scene("arena_sunken", "沈んだ炉のボス部屋", 6000, 56, 48, true, TrailerArenas.entering("sunken_reactor_antechamber", 31.5, 49.0, 31.5, 41.0)),
            new Scene("arena_hangar", "機体格納庫のボス部屋", 6000, 56, 48, true, TrailerArenas.entering("hangar_antechamber", 29.5, 43.0, 29.5, 35.5)),
            new Scene("genesis", "施設の広場の創世炉で宇宙が生まれ、銀河が夜空へ昇る（30秒）", 18000, 56, 48, false, TrailerScenes::genesis));

    private TrailerScenes() { }

    // ------------------------------------------------------------------ Pリアクター

    private static Shot blackHole(TrailerStage s) {
        TrailerStage.Built b = s.build(Blueprints.Kind.PENROSE_REACTOR, 13, Direction.NORTH, 0, 0);
        Vec3 focus = b.center();
        double span = Math.max(b.size().x, b.size().z);
        CameraPath path = CameraPath.builder()
                .orbit(0, 14, new Vec3(focus.x, s.origin.getY(), focus.z), focus,
                        span * 1.5, span * 0.85, 1.5, span * 0.45, -35, 25, 6)
                .build();
        return new Shot(path, tick -> {
            if (tick % 10 == 0 && s.level.getBlockEntity(b.controller()) instanceof PenroseReactorBlockEntity r
                    && r.isFormed() && r.state() != PenroseReactorBlockEntity.State.RUNNING) {
                r.forceCore(2000, 0.9);
                r.setChanged();
            }
        }, Shot.NOTHING);
    }

    // ------------------------------------------------------------------ 大型装置の列

    private static Shot machines(TrailerStage s) {
        record Entry(Blueprints.Kind kind, int size) { }
        List<Entry> row = List.of(
                new Entry(Blueprints.Kind.DEGENERATE_COMPACTOR, 5),
                new Entry(Blueprints.Kind.COOLING_TOWER, 11),
                new Entry(Blueprints.Kind.PARTICLE_ACCELERATOR, 8),
                new Entry(Blueprints.Kind.DEGENERATE_FURNACE, 7),
                new Entry(Blueprints.Kind.CASIMIR_CAVITY, 5));
        int gap = 5;
        int total = -gap;
        int[] widths = new int[row.size()];
        for (int i = 0; i < row.size(); i++) {
            widths[i] = (int) TrailerStage.measure(row.get(i).kind(), row.get(i).size(), Direction.NORTH).x;
            total += widths[i] + gap;
        }
        int x = -total / 2;
        double top = 0;
        for (int i = 0; i < row.size(); i++) {
            TrailerStage.Built b = s.build(row.get(i).kind(), row.get(i).size(), Direction.NORTH, x + widths[i] / 2, 0);
            top = Math.max(top, b.size().y);
            x += widths[i] + gap;
        }
        double half = total / 2.0;
        CameraPath path = CameraPath.builder()
                .at(0, s.at(-half - 2, 1.8, 12), s.at(-half + 6, 3, 0))
                .at(7, s.at(0, top * 0.5, 14), s.at(3, top * 0.45, 0))
                .at(14, s.at(half + 1, top * 0.9, 12), s.at(half - 5, top * 0.3, 0))
                .build();
        return new Shot(path);
    }

    // ------------------------------------------------------------------ 遺構

    private static Shot ruin(TrailerStage s) {
        var size = SinguloCommands.placeRuin(s.level, "observation_post", s.origin);
        if (size == null) {
            throw new IllegalStateException("遺構の型紙がない: observation_post");
        }
        double span = Math.max(size.getX(), size.getZ());
        Vec3 look = s.at(0, size.getY() * 0.35, 0);
        CameraPath path = CameraPath.builder()
                .orbit(0, 14, s.at(0, 0, 0), look, span * 0.75 + 8, span * 0.5 + 5, size.getY() + 10, size.getY() * 0.5 + 2, 140, 220, 8)
                .build();
        return new Shot(path);
    }

    // ------------------------------------------------------------------ シールド

    private static Shot shield(TrailerStage s) {
        TrailerStage.Built b = s.build(Blueprints.Kind.SHIELD_TOWER, 9, Direction.NORTH, 0, 0);
        Vec3 focus = b.center();
        // ドームは半径32。外から、塔を中心に全体が入るように回る
        Vec3 ground = new Vec3(focus.x, s.origin.getY(), focus.z);
        CameraPath path = CameraPath.builder()
                .orbit(0, 14, ground, ground.add(0, 10, 0), 62, 54, 6, 20, -50, 10, 6)
                .build();
        ItemStack catalyst = new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("time_crystal_catalyst")));
        boolean[] armed = {false};
        return new Shot(path, tick -> {
            if (s.level.getBlockEntity(b.controller()) instanceof ShieldTowerBlockEntity shield) {
                shield.energy().setEnergy(shield.energy().getMaxEnergyStored());
                if (armed[0] && shield.catalystSlot().getStackInSlot(0).isEmpty() && shield.protectionLevel() == 0) {
                    shield.catalystSlot().insertItem(0, catalyst.copy(), false);
                }
            }
        }, () -> {
            // 再生と同時に触媒を入れ、光の柱からドームが広がる所を撮る
            armed[0] = true;
            if (s.level.getBlockEntity(b.controller()) instanceof ShieldTowerBlockEntity shield) {
                shield.catalystSlot().setStackInSlot(0, ItemStack.EMPTY);
                shield.catalystSlot().insertItem(0, catalyst.copy(), false);
            }
        });
    }

    // ------------------------------------------------------------------ ワームホール

    private static Shot wormhole(TrailerStage s) {
        for (int dx : new int[]{-5, 5}) {
            BlockPos p = s.origin.offset(dx, 1, 0);
            s.level.setBlockAndUpdate(p.below(), Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            s.level.setBlockAndUpdate(p, SinguloBlocks.WORMHOLE_MOUTH.get().defaultBlockState()
                    .setValue(AbstractMachineBlock.FACING, Direction.SOUTH));
            if (s.level.getBlockEntity(p) instanceof WormholeMouthBlockEntity mouth) {
                mouth.setData(new WormholeData(917_000, 0));
                CompoundTag tag = mouth.saveWithoutMetadata(s.level.registryAccess());
                tag.putBoolean("traversable", true);
                tag.putInt("size", 3);
                tag.putInt("target", 3);
                tag.putInt("grace", 24000);
                mouth.loadWithComponents(tag, s.level.registryAccess());
                resync(mouth);
            }
        }
        Vec3 mouth = s.at(-5, 1.5, 0);
        CameraPath path = CameraPath.builder()
                .at(0, s.at(2, 2.6, 16), mouth)
                .at(8, s.at(-4.2, 1.9, 3.2), mouth)
                .build();
        return new Shot(path);
    }

    // ------------------------------------------------------------------ 降着ジェット鍛造炉

    /**
     * 黒を基調にした筒の部屋の中の鍛造炉。見学用の通路（壁ぎわ、高さ 5）を、入口から奥へ歩きながら、
     * 炉心からジェットの先へ目を流す。床には黒いガラスで覆った幹線が、入口の壁から炉の搬入出ポートまで埋まっている。
     */
    private static Shot jetForge(TrailerStage s) {
        Direction back = Direction.NORTH;
        TrailerBase room = TrailerBase.site(s);
        Vec3 size = TrailerStage.measure(Blueprints.Kind.JET_FORGE, JetForgeLayout.H, back);
        boolean ns = room.jetRoom(size);                               // 部屋が先（部屋は中を空ける）
        TrailerStage.Built b = s.build(Blueprints.Kind.JET_FORGE, JetForgeLayout.H, back, 0, 0);
        room.jetPower(b, ns, size);
        if (s.level.getBlockEntity(b.controller()) instanceof JetForgeBlockEntity forge) {
            forge.forceBlackHole();
            CompoundTag tag = forge.saveWithoutMetadata(s.level.registryAccess());
            tag.putBoolean("parallel_upgrade", true);
            tag.putInt("batch_size", 4);
            tag.putInt("phase", JetForgeBlockEntity.IRRADIATE);
            tag.putInt("phase_ticks", 400);
            tag.putInt("irradiate_ticks", 12000);
            tag.putInt("energy_per_tick", 0);
            tag.put("working", new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("collapsar_billet"))).save(s.level.registryAccess()));
            tag.put("result", new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("collapsar_ingot")), 4).save(s.level.registryAccess()));
            forge.loadWithComponents(tag, s.level.registryAccess());
            resync(forge);
        }
        Vec3 core = JetForgeLayout.core(b.controller(), back), target = JetForgeLayout.target(b.controller(), back);
        int half = room.jetHalf();
        CameraPath path = CameraPath.builder()
                .at(0, room.jetWalk(-half + 4, 0, TrailerBase.EYE), core)
                .at(12, room.jetWalk(half / 3.0, 0, TrailerBase.EYE), target)
                .build();
        return new Shot(path);
    }

    // ------------------------------------------------------------------ 創世炉

    private static Shot genesis(TrailerStage s) {
        TrailerStage.Built b = s.build(Blueprints.Kind.GENESIS_ENGINE, 7, Direction.NORTH, 0, 0);
        TrailerBase.site(s).genesisPlaza(b);                           // 炉のまわりの広場と、外の大型装置
        BlockPos corePos = b.controller();
        Vec3 lens = Vec3.atBottomCenterOf(corePos).add(0, GenesisCoreBlockEntity.LENS_Y, 0);
        double endAngle = Math.toRadians(50);
        Vec3 end = lens.add(Math.sin(endAngle) * 19, 4, Math.cos(endAngle) * 19);
        Vec3 sky = end.add(-10, 60, -34);
        CameraPath path = CameraPath.builder()
                .orbit(0, 20, lens, lens, 12, 19, -1, 4, -20, 50, 8)
                .at(25, end.add(0, 0.5, 0), sky)
                .at(30, end.add(0, 1, 0), sky.add(0, 4, 0))
                .ramp(2)
                .build();
        return new Shot(path, Shot.NO_UPKEEP, () -> {
            if (s.level.getBlockEntity(corePos) instanceof GenesisCoreBlockEntity core) {
                CompoundTag tag = core.saveWithoutMetadata(s.level.registryAccess());
                tag.putBoolean("formed", true);
                tag.putInt("stage", GenesisCoreBlockEntity.BIRTH);
                tag.putInt("birth", 0);
                tag.putInt("surge", 0);
                // やり直した炉として扱い、最後の画面（エピローグ）を出さない
                tag.putBoolean("reborn", true);
                tag.putLong("galaxy", corePos.asLong() * 31 + s.level.getGameTime());
                core.loadWithComponents(tag, s.level.registryAccess());
                resync(core);
            }
        });
    }

    private static void resync(BlockEntity be) {
        be.setChanged();
        var level = be.getLevel();
        if (level != null) {
            level.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 3);
        }
    }
}
