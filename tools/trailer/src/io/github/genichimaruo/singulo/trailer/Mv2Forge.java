package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.Mv2Feeds;
import io.github.genichimaruo.singulo.forge.JetForgeBlockEntity;
import io.github.genichimaruo.singulo.forge.JetForgeLayout;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.GravityReceiverBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** 第2作。坑底の鍛造炉の予告から収束へ、監視室の天井から屋外の誘引ビーコンへ。 */
final class Mv2Forge {
    static List<TrailerScenes.Scene> scenes() {
        return List.of(
                new TrailerScenes.Scene("mv2_warning", "照射室の警告灯と力場の奥に炉心を見る", 11800, 56, 28, false,
                        s -> forge(s, false)),
                new TrailerScenes.Scene("mv2_focus", "ジェットが3つのリングを順に通って収束する", 11800, 56, 28, false,
                        s -> forge(s, true)),
                new TrailerScenes.Scene("mv2_space", "監視卓の上の人工空パネルに環のある惑星が浮かぶ", 11900, 56, 28, false, 7,
                        s -> new Mv2Forge(s).space()),
                new TrailerScenes.Scene("mv2_monitor", "4台の監視カメラから、右下の誘引ビーコンへ寄る", 11900, 56, 28, false, 7,
                        s -> new Mv2Forge(s).monitor()));
    }

    /** 待機中は各工程の冒頭に止める。再生中の収束と照射への移行は炉自身の時計で進む。 */
    private static Shot forge(TrailerStage s, boolean focus) {
        BlockPos controller = Mv2Pit.basin(s).controller();
        var forge = (JetForgeBlockEntity) s.level.getBlockEntity(controller);
        forge.forceBlackHole();
        var registry = s.level.registryAccess();
        var tag = forge.saveWithoutMetadata(registry);
        tag.putInt("energy_per_tick", 0);
        tag.putInt("irradiate_ticks", 1200);
        tag.put("working", new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("collapsar_billet"))).save(registry));
        tag.put("result", new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("collapsar_ingot"))).save(registry));
        forge.loadWithComponents(tag, registry);
        int phase = focus ? JetForgeBlockEntity.FOCUS : JetForgeBlockEntity.PRIME;
        forge.forcePhase(phase, 0);
        Vec3 core = JetForgeLayout.core(controller, Direction.NORTH);
        Vec3 target = JetForgeLayout.target(controller, Direction.NORTH);
        CameraPath path = focus ? CameraPath.builder().ramp(.45)
                .at(0, s.at(-10, -5, 18), core.add(11, 0, 0))
                .at(5.35, s.at(2, -8.2, 17), core.add(13, 0, 0)).build()
                : CameraPath.builder().ramp(.35)
                .at(0, target.add(6, 4.7, 7.5), target.add(-3, 1.3, 0))
                .at(3.35, target.add(1.8, 2.3, 9.7), target.add(-4.7, 1.2, 0)).build();
        int[] age = {-1};
        return new Shot(path, tick -> {
            if (age[0] < 0) forge.forcePhase(phase, 0);
            else if (++age[0] == forge.duration(phase) + 1 && forge.phase() != phase + 1) {
                Singulo.LOGGER.warn("鍛造炉の工程が予定の時刻に進んでいません。工程 {}、経過 {}、停止理由 {}",
                        forge.phase(), forge.phaseTicks(), forge.hold());
            }
        }, () -> {
            forge.forcePhase(phase, 0);
            age[0] = 0;
        });
    }

    private final TrailerStage room;
    private final GravityReceiverBlockEntity receiver;
    private final Vec3 screen;
    private final Block black = SinguloBlocks.BLACK_REINFORCED_PANEL.get();
    private final Block lamp = SinguloBlocks.WHITE_LIGHT_PANEL.get();
    private int age = -1;

    private Mv2Forge(TrailerStage site) {
        Mv2Raid.deck(site);
        room = new TrailerStage(site.level, site.player, site.origin.offset(20, 0, 32));
        walls();
        put(0, 3, -9, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        receiver = (GravityReceiverBlockEntity) room.level.getBlockEntity(room.origin.offset(0, 3, -9));
        desk();
        BlockPos monitor = room.origin.offset(0, 1, -2);
        place(0, 1, -2, SinguloBlocks.SPLIT_MONITOR.get().defaultBlockState()
                .setValue(DirectionalBlock.FACING, Direction.SOUTH));
        screen = monitor.getCenter().add(0, 0, .503);
        // 遠くの坑壁は監視カメラの描画範囲外。リングの軸に沿って坑底まで見下ろす。
        // 監視映像では砲身は描かれない。砲座を正面から見て、足元の縞模様と赤白の標識も入れる。
        Mv2Feeds.connect(site.level, monitor,
                camera(site, 10, -8, 6, Direction.WEST, 30, 35), camera(site, 3, 6, 41, Direction.NORTH, -17, 9),
                camera(site, -5, 6, 11, Direction.SOUTH, -16, 22), camera(site, 0, 6, 26, Direction.NORTH, 0, 25));
    }

    private BlockPos camera(TrailerStage s, int x, int y, int z, Direction face, int yaw, int pitch) {
        BlockPos p = s.origin.offset(x, y, z);
        s.level.setBlock(p.relative(face.getOpposite()), black.defaultBlockState(), TrailerStage.QUIET);
        s.level.setBlock(p, SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState()
                .setValue(DirectionalBlock.FACING, face), TrailerStage.QUIET);
        Mv2Feeds.aim(s.level, p, yaw, pitch);
        return p;
    }

    private void walls() {
        for (int x = -9; x <= 9; x++) {
            for (int z = -7; z <= 7; z++) {
                put(x, -1, z, Math.abs(x) == 7 && z % 4 == 0 ? lamp : black);
                sky(x, 10, z, Direction.DOWN);
            }
            for (int y = 0; y < 10; y++) {
                put(x, y, 8, black);
                if (y >= 2) sky(x, y, -8, Direction.SOUTH);
                else put(x, y, -8, y == 1 && x % 5 == 0 ? lamp : black);
            }
        }
        for (int z = -7; z <= 7; z++) {
            for (int y = 0; y < 10; y++) {
                put(-10, y, z, black);
                if (y >= 2) sky(10, y, z, Direction.WEST);
                else put(10, y, z, y == 1 && z % 5 == 0 ? lamp : black);
            }
        }
        // 天井の梁は惑星を挟む左右にだけ通し、北東の隅は空ける。
        for (int i = -7; i <= 7; i++) {
            put(-7, 9, i, i % 5 == 0 ? lamp : black);
            put(i, 9, 6, i % 5 == 0 ? lamp : black);
        }
        for (int y = 0; y < 9; y++) {
            put(-7, y, -7, y == 6 ? lamp : black);
            put(8, y, 6, y == 6 ? lamp : black);
        }
    }

    private void desk() {
        for (int x = -5; x <= 5; x++) {
            put(x, 0, -2, SinguloBlocks.CONTROL_CABINET.get());
            if (x == -5) {
                for (int y = 1; y <= 3; y++) {
                    place(x, y, -2, facing(SinguloBlocks.SERVER_RACK.get()).setValue(BlockStateProperties.POWERED, true));
                }
            } else {
                if (x != 0) {
                    Block dial = switch (Math.abs(x)) {
                        case 1 -> SinguloBlocks.MIMIC_PANEL.get();
                        case 2 -> SinguloBlocks.DIAL_PANEL.get();
                        default -> SinguloBlocks.ANNUNCIATOR_PANEL.get();
                    };
                    place(x, 1, -2, facing(dial));
                }
                place(x, 0, -1, facing(SinguloBlocks.OPERATOR_DESK.get()));
            }
        }
    }

    private BlockState facing(Block b) {
        return b.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH);
    }

    private void sky(int x, int y, int z, Direction direction) {
        place(x, y, z, SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                .setValue(ArtificialSkyPanelBlock.FACING, direction)
                .setValue(ArtificialSkyPanelBlock.SKY, ArtificialSkyPanelBlock.Sky.SPACE));
    }

    private void put(int x, int y, int z, Block block) {
        place(x, y, z, block.defaultBlockState());
    }

    private void place(int x, int y, int z, BlockState state) {
        room.level.setBlock(room.origin.offset(x, y, z), state, TrailerStage.QUIET);
    }

    private Shot space() {
        // 惑星の環は北東の壁から天頂の左まで伸びる。視野角75度で両端と卓の上部を残す。
        Vec3 eye = room.at(-.2, .5, .7);
        Vec3 look = eye.add(1.39, 16.98, -9.9);
        CameraPath path = CameraPath.builder().at(0, eye, look).at(4.35, eye, look).build();
        return new Shot(path, tick -> {
            // 給電の翌 tick に各パネルが点く。再生開始からちょうど1秒。
            if (age >= 0 && ++age >= 19) receiver.energy().receiveLong(100_000, false);
            if (age == 21 && receiver.activePanels() != 19 * 15 + (19 + 15) * 8) {
                Singulo.LOGGER.warn("監視室の人工空パネルが一部消灯しています。接続 {}、点灯 {}", receiver.panels(), receiver.activePanels());
            }
        }, () -> age = 0);
    }

    private Shot monitor() {
        // 分割画面は内幅14/16、隙間1/128、各映像16:9。正対したまま右下の枠内まで寄る。
        var path = CameraPath.builder().ramp(.55);
        frame(path, 0, 0, .06, 1.25);
        frame(path, 1.55, 0, 0, .44);
        frame(path, 2.45, 0, 0, .35);
        frame(path, 4.12, .215, -.123, .15);
        frame(path, 4.35, .2207, -.1259, .148);
        return new Shot(path.build(), tick -> receiver.energy().receiveLong(100_000, false), Shot.NOTHING);
    }

    private void frame(CameraPath.Builder b, double t, double x, double y, double distance) {
        Vec3 eye = screen.add(x, y, distance);
        b.at(t, eye, eye.add(0, 0, -1));
    }
}
