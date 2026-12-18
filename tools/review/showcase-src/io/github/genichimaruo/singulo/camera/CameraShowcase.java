package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock.Sky;
import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 0.30.0 体験棟。正面が監視室、西が人工空、東が全天球、南が画質と音の比較。 */
final class CameraShowcase {
    private static final BlockPos CAMERA = new BlockPos(-2, -55, -9);
    private static final BlockPos DOME = new BlockPos(0, -55, -9);
    private static final BlockPos CONTROL = new BlockPos(0, -59, 0);
    private static final BlockPos SKY_CONTROL = new BlockPos(9, -59, 6);
    private static final Direction NORTH = Direction.NORTH, SOUTH = Direction.SOUTH;
    private static final Block STEEL = Blocks.POLISHED_DEEPSLATE;

    private static void put(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }

    private static void set(ServerLevel level, int x, int y, int z, Block block) {
        put(level, new BlockPos(x, y, z), block.defaultBlockState());
    }

    private static void label(ServerLevel level, int x, int y, int z, Direction face, String text) {
        set(level, x, y, z, STEEL);
        BlockPos sign = new BlockPos(x, y, z).relative(face);
        put(level, sign, SinguloBlocks.HOLO_SIGN.get().defaultBlockState().setValue(HoloSignBlock.FACING, face));
        var be = (HoloSignBlockEntity) level.getBlockEntity(sign);
        be.setText(text);
        be.setMode(HoloSignBlockEntity.MODE_LABEL);
    }

    static void platform(ServerLevel level) {
        for (int z = -10; z <= 19; z++) {
            for (int x = -23; x <= 23; x++) {
                boolean edge = Math.abs(x) == 23 || z == -10 || z == 19;
                Block floor = edge || (x % 7 == 0 && z % 7 == 0) ? STEEL : Blocks.SMOOTH_STONE;
                if (edge && (x + z) % 5 == 0) floor = Blocks.SEA_LANTERN;
                if (z == 7 && Math.abs(x) > 1 && Math.abs(x) <= 14)
                    floor = x < 0 ? Blocks.CYAN_CONCRETE : Blocks.ORANGE_CONCRETE;
                if (Math.abs(x) == 1 && z >= 1 && z <= 6) floor = Blocks.BLUE_CONCRETE;
                if ((x == 6 || x == 13 || x == 20) && z == 11) floor = Blocks.OCHRE_FROGLIGHT;
                set(level, x, -60, z, floor);
            }
        }
        label(level, -5, -59, 3, SOUTH, "← 人工空・接続ケーブル");
        label(level, 5, -59, 3, SOUTH, "全天球シアター →");
        label(level, -4, -59, 9, NORTH, "音とガラスの比較 →");
        label(level, 4, -59, 9, NORTH, "← 全天球 3画質比較");
        // 予備の機材を渡す。入場時にプレイヤーの持ち物を変更しない。
        BlockPos supplies = new BlockPos(0, -59, 10);
        put(level, supplies, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(supplies);
        Block[] samples = {SinguloBlocks.SECURITY_CAMERA.get(), SinguloBlocks.CAMERA_CONTROLLER.get(),
                SinguloBlocks.CAMERA_MONITOR.get(), SinguloBlocks.PANORAMIC_CAMERA.get(), SinguloBlocks.SKY_PANEL_CONTROLLER.get(),
                SinguloBlocks.ARTIFICIAL_SKY_PANEL.get(), SinguloBlocks.SKY_PANEL_CABLE.get(),
                SinguloBlocks.GRAVITY_PANEL_RECEIVER.get(), SinguloBlocks.CREATIVE_ENERGY_SOURCE.get()};
        for (int i = 0; i < samples.length; i++) chest.setItem(i, new ItemStack(samples[i], i == 2 || i == 5 || i == 6 ? 32 : 1));
    }

    static void cameras(ServerLevel level) {
        for (int x : new int[] {-5, -2, 0, 5}) {
            for (int y = -59; y <= -53; y++) set(level, x, y, -8, y == -58 ? Blocks.SEA_LANTERN : STEEL);
        }
        for (int x = -5; x <= 5; x++) set(level, x, -53, -8, Blocks.SMOOTH_QUARTZ);
        camera(level, CAMERA, NORTH, false, 0);
        camera(level, DOME, NORTH, true, 0);
        // 床置きと天吊りはレンズを水平に振った状態で始める。
        for (int y = -59; y <= -57; y++) set(level, -4, y, -9, STEEL);
        set(level, 4, -53, -9, STEEL);
        camera(level, new BlockPos(-4, -56, -9), Direction.UP, false, 90);
        camera(level, new BlockPos(4, -54, -9), Direction.DOWN, false, -90);
        label(level, -3, -58, -8, SOUTH, "床・壁・天井のカメラ");
        label(level, 3, -58, -8, SOUTH, "奥が撮影セット");
    }

    private static void camera(ServerLevel level, BlockPos pos, Direction face, boolean dome, int pitch) {
        var block = dome ? SinguloBlocks.PANORAMIC_CAMERA.get() : SinguloBlocks.SECURITY_CAMERA.get();
        put(level, pos, block.defaultBlockState().setValue(DirectionalBlock.FACING, face));
        ((CameraBlockEntity) level.getBlockEntity(pos)).aim(0, pitch);
    }

    private static void controller(ServerLevel level, BlockPos pos, Direction face, BlockPos camera, int quality) {
        var block = camera.equals(DOME) ? SinguloBlocks.SKY_PANEL_CONTROLLER.get() : SinguloBlocks.CAMERA_CONTROLLER.get();
        put(level, pos, block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, face));
        ((CameraControllerBlockEntity) level.getBlockEntity(pos)).configure(camera, face == NORTH ? 180 : 0, 0, 0, quality);
    }

    static void monitors(ServerLevel level) {
        for (int x = -4; x <= 4; x++) {
            for (int y = -59; y <= -54; y++) {
                if (Math.abs(x) == 4 || y == -59 || y == -54) {
                    set(level, x, y, 0, Math.abs(x) == 4 && y == -55 ? Blocks.SEA_LANTERN : STEEL);
                } else {
                    put(level, new BlockPos(x, y, 0), SinguloBlocks.CAMERA_MONITOR.get().defaultBlockState()
                            .setValue(DirectionalBlock.FACING, SOUTH));
                }
            }
        }
        controller(level, CONTROL, SOUTH, CAMERA, 0);
        label(level, 0, -54, 0, SOUTH, "監視モニター 7×4　下の制御盤を素手で右クリック");
        label(level, 0, -56, -1, NORTH, "制御盤は裏側");
    }

    private static void panel(ServerLevel level, int x, int y, int z, Direction face, Sky sky) {
        put(level, new BlockPos(x, y, z), SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                .setValue(ArtificialSkyPanelBlock.FACING, face).setValue(ArtificialSkyPanelBlock.SKY, sky));
    }

    private static void power(ServerLevel level, int x, int z, Direction back) {
        BlockPos receiver = new BlockPos(x, -59, z).relative(back);
        put(level, receiver, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get().defaultBlockState());
        put(level, receiver.below(), SinguloBlocks.CREATIVE_ENERGY_SOURCE.get().defaultBlockState());
    }

    /** 前面と左右、床と天井の5面を入り隅で連結する。南に開いた入口を残す。 */
    private static void theater(ServerLevel level, int x, Sky sky, Block trim) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int y = -59; y <= -55; y++) panel(level, x + dx, y, 0, SOUTH, sky);
            for (int z = 1; z <= 5; z++) {
                panel(level, x + dx, -60, z, Direction.UP, sky);
                panel(level, x + dx, -54, z, Direction.DOWN, sky);
            }
            set(level, x + dx, -54, 6, trim);
        }
        for (int side : new int[] {-1, 1}) {
            for (int y = -59; y <= -55; y++) {
                for (int z = 1; z <= 5; z++)
                    panel(level, x + 4 * side, y, z, side < 0 ? Direction.EAST : Direction.WEST, sky);
                set(level, x + 4 * side, y, 6, y == -55 ? Blocks.SEA_LANTERN : trim);
            }
        }
        power(level, x, 0, NORTH);
    }

    static void projection(ServerLevel level) {
        theater(level, 13, Sky.DAWN, Blocks.ORANGE_CONCRETE);
        controller(level, SKY_CONTROL, SOUTH, DOME, 1);
        label(level, 13, -54, 6, SOUTH, "全天球シアター　左下で角度・画質を調整");
        String[] names = {"標準  512×256", "高画質  1024×512", "最高画質  2048×1024"};
        for (int q = 0; q < names.length; q++) {
            int x = 6 + 7 * q;
            for (int dx = -3; dx <= 3; dx++) {
                for (int y = -59; y <= -56; y++) {
                    if (Math.abs(dx) == 3 || y == -56) set(level, x + dx, y, 15, STEEL);
                    else panel(level, x + dx, y, 15, NORTH, Sky.DAWN);
                }
            }
            controller(level, new BlockPos(x - 3, -59, 15), NORTH, DOME, q);
            power(level, x, 15, SOUTH);
            label(level, x, -56, 15, NORTH, names[q]);
        }
    }

    static void panels(ServerLevel level) {
        theater(level, -13, Sky.SUNSET, Blocks.CYAN_CONCRETE);
        label(level, -13, -54, 6, SOUTH, "人工空　素手で景色を切り替え");
        for (int x = -22; x <= -20; x++)
            for (int y = -59; y <= -57; y++) panel(level, x, y, 3, SOUTH, Sky.SUNSET);
        for (int x = -19; x <= -18; x++) {
            BlockPos pos = new BlockPos(x, -59, 3);
            BlockState cable = SinguloBlocks.SKY_PANEL_CABLE.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.PipeBlock.EAST, true)
                    .setValue(net.minecraft.world.level.block.PipeBlock.WEST, true);
            put(level, pos, io.github.genichimaruo.singulo.cable.CableBlock.withStraight(cable));
        }
        label(level, -21, -56, 3, SOUTH, "1台の受電器で連動");
    }

    static void acoustic(ServerLevel level) {
        AudioShowcase.build(level);
    }

    static void verify(ServerLevel level) {
        checkLink(level, CONTROL, CAMERA, 0);
        checkLink(level, SKY_CONTROL, DOME, 1);
        for (int q = 0; q < 3; q++) checkLink(level, new BlockPos(3 + q * 7, -59, 15), DOME, q);
        int monitors = 0, lit = 0;
        for (BlockPos pos : BlockPos.betweenClosed(-23, -60, 0, 23, -54, 16)) {
            var state = level.getBlockState(pos);
            if (state.is(SinguloBlocks.CAMERA_MONITOR.get())) monitors++;
            if (state.is(SinguloBlocks.ARTIFICIAL_SKY_PANEL.get()) && state.getValue(ArtificialSkyPanelBlock.LIT)) lit++;
        }
        // 5面155枚ずつ、連動する9枚、比較画面3組各15枚。
        if (monitors != 28 || lit != 364) throw new IllegalStateException("Showcase monitors=" + monitors + ", lit panels=" + lit);
    }

    private static void checkLink(ServerLevel level, BlockPos pos, BlockPos source, int quality) {
        if (!(level.getBlockEntity(pos) instanceof CameraControllerBlockEntity controller)
                || !source.equals(controller.cameraPos()) || controller.quality() != quality
                || !(level.getBlockEntity(source) instanceof CameraBlockEntity))
            throw new IllegalStateException("Invalid showcase link at " + pos);
    }
}
