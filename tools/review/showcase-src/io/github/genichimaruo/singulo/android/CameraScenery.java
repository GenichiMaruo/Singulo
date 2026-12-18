package io.github.genichimaruo.singulo.android;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** 北向きカメラ用の試験ヤード。奥の照準、左右のタンク、手前の羊で色・向き・奥行き・動きを見比べる。 */
public final class CameraScenery {
    private static final int FLOOR = -60;
    private static final Block STEEL = Blocks.POLISHED_DEEPSLATE;
    private static final Block LIGHT = Blocks.SEA_LANTERN;
    private static final Block[] BARS = {
            Blocks.WHITE_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.RED_CONCRETE,
            Blocks.MAGENTA_CONCRETE, Blocks.PURPLE_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE,
            Blocks.CYAN_CONCRETE, Blocks.LIME_CONCRETE, Blocks.GREEN_CONCRETE
    };

    private final ServerLevel level;

    private CameraScenery(ServerLevel level) {
        this.level = level;
    }

    public static void build(ServerLevel level) {
        var yard = new CameraScenery(level);
        yard.deck();
        yard.chart();
        yard.tank(-9, 10, Blocks.ORANGE_CONCRETE, Blocks.YELLOW_STAINED_GLASS);
        yard.tank(9, 8, Blocks.CYAN_CONCRETE, Blocks.LIGHT_BLUE_STAINED_GLASS);
        yard.stack(-5, 14);
        yard.stack(5, 12);
        yard.loadingBay(-1, Blocks.RED_CONCRETE);
        yard.loadingBay(1, Blocks.LIGHT_BLUE_CONCRETE);
        yard.pen();
    }

    private void set(int x, int height, int z, Block block) {
        var pos = new BlockPos(x, FLOOR + height, z);
        var state = block.defaultBlockState();
        if (block == Blocks.WARPED_FENCE || block == Blocks.IRON_BARS) {
            state = Block.updateFromNeighbourShapes(state, level, pos);
        }
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }

    private void deck() {
        for (int x = -14; x <= 14; x++) {
            int lane = Math.abs(x);
            for (int z = -31; z <= -11; z++) {
                Block surface = lane <= 4 ? Blocks.GRAY_CONCRETE : Blocks.SMOOTH_STONE;
                if (lane == 5) surface = z % 4 == 0 ? STEEL : Blocks.YELLOW_CONCRETE;
                if (lane == 13 || z == -30) surface = STEEL;
                if ((lane == 6 || lane == 13) && z % 4 == 0) surface = LIGHT;
                if (lane <= 4 && z == -13) surface = lane % 2 == 0 ? Blocks.WHITE_CONCRETE : STEEL;
                set(x, 0, z, surface);
            }
        }
    }

    private void chart() {
        // カメラの高さは床から5ブロック。3台分の光軸 (x = -4, 0, 4) を別の色で区別する。
        for (int x = -5; x <= 5; x++) {
            set(x, 1, -22, STEEL);
            set(x, 2, -22, x % 2 == 0 ? Blocks.YELLOW_CONCRETE : Blocks.BLACK_CONCRETE);
            for (int h = 3; h <= 7; h++) {
                Block pixel = BARS[x + 5];
                if (h < 5) pixel = (x + h) % 2 == 0 ? Blocks.WHITE_CONCRETE : Blocks.BLACK_CONCRETE;
                if (Math.abs(x) <= 1 && h >= 4 && h <= 6) {
                    pixel = x == 0 && h == 5 ? LIGHT : Blocks.BLACK_CONCRETE;
                }
                set(x, h, -22, pixel);
            }
            set(x, 8, -22, STEEL);
            set(x, 8, -21, x % 4 == 0 ? LIGHT : Blocks.SMOOTH_STONE_SLAB);
            set(x, 9, -22, Blocks.IRON_BARS);
        }
        for (int x : new int[]{-6, 6}) {
            for (int h = 1; h <= 9; h++) {
                set(x, h, -22, Blocks.IRON_BLOCK);
                set(x, h, -21, h == 3 || h == 7 ? LIGHT : STEEL);
            }
            set(x, 10, -22, Blocks.REDSTONE_TORCH);
        }
    }

    private void tank(int cx, int top, Block paint, Block glass) {
        // 八角形の圧力容器。正面は目盛り付きの液面計、側面は銅の配管。
        for (int h = 1; h <= top; h++) {
            boolean belt = h == 2 || h == top - 1;
            Block shell = h == 1 || h == top ? STEEL : belt ? paint : Blocks.WHITE_CONCRETE;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) > 3) continue;
                    if (Math.max(Math.abs(dx), Math.abs(dz)) < 2 && h > 1 && h < top) continue;
                    set(cx + dx, h, -20 + dz, shell);
                }
            }
            if (h > 2 && h < top - 1) {
                set(cx, h, -19, LIGHT);
                set(cx, h, -18, glass);
                if (h % 2 == 0) set(cx - 1, h, -18, STEEL);
            }
            int pipe = cx + Integer.signum(cx) * 3;
            set(pipe, h, -20, belt ? STEEL : Blocks.WAXED_CUT_COPPER);
        }
        for (int dx = -1; dx <= 1; dx++) {
            set(cx + dx, top + 1, -19, Blocks.IRON_BARS);
        }
        set(cx, top + 1, -20, Blocks.IRON_BLOCK);
        set(cx, top + 2, -20, Blocks.END_ROD);
    }

    private void stack(int cx, int top) {
        for (int h = 1; h <= top; h++) {
            Block band = h == top ? STEEL : h % 4 < 2 ? Blocks.RED_CONCRETE : Blocks.WHITE_CONCRETE;
            for (int dx = 0; dx <= 1; dx++) {
                set(cx + dx, h, -25, band);
                set(cx + dx, h, -26, band);
            }
        }
        set(cx, top + 1, -25, Blocks.REDSTONE_TORCH);
    }

    private void loadingBay(int side, Block color) {
        // 視野の端を確かめるため、左右に色の違うコンテナと内向きの街灯を置く。
        for (int i = 7; i <= 11; i++) {
            for (int z = -15; z <= -13; z++) {
                set(i * side, 1, z, STEEL);
                set(i * side, 2, z, i == 7 || i == 11 ? Blocks.IRON_BLOCK : color);
                set(i * side, 3, z, i % 2 == 0 ? color : Blocks.SMOOTH_STONE_SLAB);
            }
        }
        for (int h = 1; h <= 7; h++) set(13 * side, h, -14, STEEL);
        for (int i = 10; i <= 12; i++) set(i * side, 7, -14, Blocks.IRON_BLOCK);
        set(10 * side, 6, -14, LIGHT);
        set(11 * side, 6, -14, LIGHT);
    }

    private void pen() {
        for (int x = -4; x <= 4; x++) {
            for (int z = -19; z <= -15; z++) {
                if (Math.abs(x) == 4 || z == -19 || z == -15) {
                    set(x, 0, z, Math.abs(x) == 4 && z != -17 ? LIGHT : Blocks.SMOOTH_STONE);
                    set(x, 1, z, Blocks.WARPED_FENCE);
                } else {
                    set(x, 0, z, Blocks.MOSS_BLOCK);
                }
            }
        }
        if (!level.getEntitiesOfClass(Sheep.class, new AABB(-4, FLOOR, -19, 5, FLOOR + 4, -14)).isEmpty()) return;
        for (int x : new int[]{-2, 2}) {
            var sheep = EntityType.SHEEP.create(level);
            if (sheep == null) continue;
            sheep.setColor(x < 0 ? DyeColor.PINK : DyeColor.YELLOW);
            sheep.setPersistenceRequired();
            sheep.moveTo(x + 0.5, FLOOR + 1, -16.5, x * 15.0F, 0);
            level.addFreshEntity(sheep);
        }
    }
}
