package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock.Sky;
import io.github.genichimaruo.singulo.gravity.GravityReceiverBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** 雲海の庭。南だけを鋼の入口にし、他の5面には実際の人工空パネルを張る。 */
final class Mv2Garden {
    private final TrailerStage s;
    private final List<BlockPos> panels = new ArrayList<>();
    private final Block white = SinguloBlocks.WHITE_PANEL.get(), black = SinguloBlocks.BLACK_REINFORCED_PANEL.get();
    private final Block lamp = SinguloBlocks.WHITE_LIGHT_PANEL.get();
    private final Random random = new Random(20261226);
    private final GravityReceiverBlockEntity receiver;
    private int playing = -1;

    private Mv2Garden(TrailerStage stage, Sky sky) {
        s = stage;
        for (int x = -16; x <= 16; x++) {
            for (int z = -12; z <= 12; z++) {
                panel(x, -1, z, Direction.UP, sky);
                panel(x, 14, z, Direction.DOWN, sky);
            }
            for (int y = 0; y < 14; y++) {
                panel(x, y, -13, Direction.SOUTH, sky);
                put(x, y, 13, black);
            }
        }
        for (int side : new int[]{-1, 1}) {
            for (int z = -12; z <= 12; z++) {
                for (int y = 0; y < 14; y++) panel(side * 17, y, z, side < 0 ? Direction.EAST : Direction.WEST, sky);
            }
        }
        put(0, -2, 0, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        receiver = (GravityReceiverBlockEntity) s.level.getBlockEntity(s.origin.below(2));
        entrance();
        for (int z = 0; z <= 18; z++) for (int x = -1; x <= 1; x++) deck(x, z);
        for (int x = -12; x <= 0; x++) for (int z = -1; z <= 1; z++) deck(x, z);
        for (int z = -3; z <= 3; z++) for (int x = -3; x <= 3; x++) if (Math.abs(x) + Math.abs(z) <= 5) deck(x, z);
        for (int k = 1; k <= 5; k++) for (int offset = -1; offset <= 1; offset++) deck(k + offset, -k);
        for (int x = 4; x <= 8; x++) for (int z = -6; z <= -4; z++) deck(x, z);
        for (int sign : new int[]{-1, 1}) {
            for (int i = 4; i <= 12; i++) {
                put(sign * 2, 2, i, i % 4 == 1 ? lamp : black);
                put(-i, 2, sign * 2, i % 4 == 3 ? lamp : black);
            }
            for (int z : new int[]{-3, 5, 9}) put(2 * sign, 3, z, Blocks.LANTERN);
            put(-7, 3, sign * 2, Blocks.LANTERN);
        }
        for (int x = -2; x <= 0; x++) {
            state(x, 3, -2, Blocks.POLISHED_BLACKSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        }
        for (int x = -5; x <= -2; x++) for (int z = -3; z <= -2; z++) deck(x, z);
        island(-6, -4, 2);
        island(-8, 4, 1);
        island(8, 5, 1);
        island(10, -4, 4);
        cherry();
        eclipse();
    }

    private void panel(int x, int y, int z, Direction dir, Sky sky) {
        panels.add(s.origin.offset(x, y, z));
        state(x, y, z, SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                .setValue(ArtificialSkyPanelBlock.FACING, dir).setValue(ArtificialSkyPanelBlock.SKY, sky));
    }

    private void entrance() {
        for (int z = 13; z <= 19; z++) {
            for (int x = -5; x <= 5; x++) {
                put(x, 2, z, black);
                put(x, 9, z, z % 3 == 0 ? white : black);
                for (int y = 3; y < 9; y++) put(x, y, z, Math.abs(x) >= 5 ? black : Blocks.AIR);
            }
        }
        for (int sign : new int[]{-1, 1}) {
            for (int y = 0; y < 14; y++) {
                for (int x = 5; x < 17; x += 4) {
                    put(x * sign, y, 12, white);
                    put((x + 1) * sign, y, 13, y > 3 && y < 10 ? lamp : black);
                }
                put(4 * sign, y, 11, black);
                put(4 * sign, y, 12, y % 4 < 2 ? Blocks.RED_CONCRETE : white);
            }
        }
    }

    private void deck(int x, int z) {
        put(x, 1, z, black);
        put(x, 2, z, white);
    }

    private void island(int cx, int cz, int radius) {
        Block[] flowers = {Blocks.PINK_TULIP, Blocks.WHITE_TULIP, Blocks.OXEYE_DAISY, Blocks.ALLIUM, Blocks.SHORT_GRASS};
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            double r = Math.hypot(x, z);
            if (r > radius + 0.28) continue;
            put(cx+x, 0, cz+z, r > radius - 0.6 ? lamp : black);
            put(cx+x, 1, cz+z, white);
            put(cx+x, 2, cz+z, Blocks.MOSS_BLOCK);
            if (x != 0 || z != 0) put(cx+x, 3, cz+z, flowers[random.nextInt(flowers.length)]);
        }
    }

    private void cherry() {
        for (int y = 3; y <= 9; y++) put(10, y, -4, Blocks.CHERRY_LOG);
        for (int[] b : new int[][]{{-2, 8, 0}, {2, 8, 2}, {1, 9, -1}, {0, 10, 0}}) {
            int cx = 10+b[0], h = b[1], cz = -4+b[2];
            put(10+b[0]/2, h-2, -4+b[2]/2, Blocks.CHERRY_LOG);
            put(cx, h-1, cz, Blocks.CHERRY_LOG);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                double r = Math.hypot(x, z);
                if (r > 2.6) continue;
                for (int y = h - (random.nextInt(5) == 0 ? 1 : 0); y <= h+(r < 2 ? 1 : 0); y++) {
                    state(cx+x, y, cz+z, Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
                }
            }
        }
        for (int dx : new int[]{-2, 2}) put(10+dx, 3, -4, Blocks.SHROOMLIGHT);
    }

    private void eclipse() {
        var unit = SinguloEntities.SCYTHE_ANDROID.get().create(s.level);
        if (unit == null) throw new IllegalStateException("エクリプスを生成できません");
        Vec3 at = s.at(0, 3, 0);
        unit.moveTo(at.x, at.y, at.z, 180, -8);
        unit.setYBodyRot(180);
        unit.setYHeadRot(180);
        unit.makeGuard(s.player.getUUID(), s.origin, RuinAndroid.MODE_GUARD, 0);
        unit.setHome(null);
        unit.setNoAi(true);
        unit.setPersistenceRequired();
        s.level.addFreshEntity(unit);
    }

    private void put(int x, int y, int z, Block block) {
        state(x, y, z, block.defaultBlockState());
    }

    private void state(int x, int y, int z, BlockState state) {
        s.level.setBlock(s.origin.offset(x, y, z), state, TrailerStage.QUIET);
    }

    private void switchSky(Sky sky) {
        for (BlockPos p : panels) {
            s.level.setBlock(p, s.level.getBlockState(p).setValue(ArtificialSkyPanelBlock.SKY, sky), TrailerStage.QUIET);
        }
    }

    private Shot shot(CameraPath path, boolean switchAtDawn) {
        return new Shot(path, t -> {
            receiver.energy().receiveLong(100_000, false);
            if (playing >= 0 && playing++ == 160) switchSky(Sky.DAWN);
        }, () -> {
            if (receiver.activePanels() != panels.size()) {
                throw new IllegalStateException("雲海の庭の給電不足 " + receiver.activePanels() + "/" + panels.size());
            }
            if (switchAtDawn) {
                switchSky(Sky.BLACK_HOLE);
                playing = 0;
            }
        });
    }

    // 入口へ引くまで足元を画角に入れない。手のひらの日食と空の中心を揃える。
    static void lens(String scene, double t, net.neoforged.neoforge.client.event.ViewportEvent.ComputeFov event) {
        if (!scene.equals("mv2_open") && !scene.equals("mv2_garden")) return;
        double u = scene.equals("mv2_open") ? 0 : Math.clamp((t - 2) / 3.7, 0.0, 1.0);
        event.setFOV(40 + 35 * u * u * (3 - 2 * u));
    }

    static Shot open(TrailerStage s) {
        return new Mv2Garden(s, Sky.BLACK_HOLE).shot(CameraPath.builder()
                .at(0, s.at(0.5, 4.88, 1.92), s.at(0.5, 6.32, -8))
                .at(4.6, s.at(0.43, 4.78, 1.56), s.at(0.43, 6.22, -8)).build(), false);
    }

    static Shot reveal(TrailerStage s) {
        var path = CameraPath.builder().ramp(0)
                .at(0, s.at(0.43, 4.78, 1.56), s.at(0.43, 6.22, -8))
                .at(1.7, s.at(0.43, 4.78, 1.56), s.at(0.43, 6.22, -8))
                .at(2, s.at(0.43, 4.78, 1.56), s.at(0.43, 6.22, -8))
                .at(4, s.at(0.2, 5.65, 7.48), s.at(0.2, 6.6, -8))
                .at(6, s.at(0, 6.45, 13.66), s.at(0, 6.55, -8))
                .at(6.25, s.at(0, 6.45, 13.66), s.at(0, 6.55, -8))
                .at(12.7, s.at(0, 6.45, 13.66), s.at(0, 6.55, -8)).build();
        return new Mv2Garden(s, Sky.BLACK_HOLE).shot(path, true);
    }

    static Shot dawn(TrailerStage s) {
        return new Mv2Garden(s, Sky.DAWN).shot(CameraPath.builder().ramp(1)
                .at(0, s.at(-2, 6.6, 2.5), s.at(14, 8.35, -2.7))
                .at(4.5, s.at(-2, 6.6, 4.5), s.at(14, 8.35, -0.7))
                .at(6.7, s.at(-2, 6.6, 4.5), s.at(14, 8.35, -0.7)).build(), false);
    }
}
