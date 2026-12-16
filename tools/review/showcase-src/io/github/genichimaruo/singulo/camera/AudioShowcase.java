package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;

/** 南を向いて、同じ高さ・距離・音程のベルを床の目印から聴き比べる。 */
final class AudioShowcase {
    private AudioShowcase() {}

    static void build(ServerLevel level) {
        for (int x = -21; x <= -6; x++) {
            put(level, x, 4, 14, x % 4 == 0 ? Blocks.SEA_LANTERN : Blocks.POLISHED_DEEPSLATE);
            put(level, x, 1, 17, Blocks.POLISHED_DEEPSLATE);
            put(level, x, 2, 17, x % 4 == 0 ? Blocks.SEA_LANTERN : Blocks.WHITE_CONCRETE);
        }
        for (int x : new int[]{-21, -16, -9, -6}) {
            for (int h = 1; h <= 4; h++) {
                put(level, x, h, 15, h == 3 ? Blocks.SEA_LANTERN : Blocks.POLISHED_DEEPSLATE);
            }
        }
        bell(level, -7, false);
        bell(level, -11, true);
        lock(level);
        glass(level);
    }

    private static BlockPos at(int x, int height, int z) {
        return new BlockPos(x, -60 + height, z);
    }

    private static void put(ServerLevel level, int x, int height, int z, Block block) {
        level.setBlockAndUpdate(at(x, height, z), block.defaultBlockState());
    }

    private static void label(ServerLevel level, int x, String text) {
        var pos = at(x, 4, 13);
        level.setBlockAndUpdate(pos, SinguloBlocks.HOLO_SIGN.get().defaultBlockState()
                .setValue(HoloSignBlock.FACING, Direction.NORTH));
        if (level.getBlockEntity(pos) instanceof HoloSignBlockEntity sign) {
            sign.setText(text);
            sign.setMode(HoloSignBlockEntity.MODE_LABEL);
        }
    }

    private static void bell(ServerLevel level, int x, boolean shielded) {
        var accent = shielded ? Blocks.CYAN_CONCRETE : Blocks.ORANGE_CONCRETE;
        put(level, x, 0, 11, accent);
        put(level, x, 1, 14, accent);
        put(level, x, 1, 15, Blocks.GOLD_BLOCK);
        // 音符ブロックの上は空ける。ボタンは直接、または通電する防音パネル越しに隣のベルを鳴らす。
        var note = at(x, 2, 15);
        var state = Block.updateFromNeighbourShapes(Blocks.NOTE_BLOCK.defaultBlockState(), level, note);
        level.setBlockAndUpdate(note, state.setValue(NoteBlock.NOTE, 12));
        if (shielded) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx != 0) put(level, x + dx, 1, 14, Blocks.POLISHED_DEEPSLATE);
                for (int h = 2; h <= 3; h++) put(level, x + dx, h, 14, SinguloBlocks.SOUNDPROOF_PANEL.get());
            }
        }
        level.setBlockAndUpdate(at(x, 2, shielded ? 13 : 14), Blocks.STONE_BUTTON.defaultBlockState()
                .setValue(ButtonBlock.FACE, shielded ? AttachFace.WALL : AttachFace.FLOOR)
                .setValue(ButtonBlock.FACING, Direction.NORTH));
        label(level, x, shielded ? "防音あり　音量1/4" : "防音なし　原音");
    }

    private static void lock(ServerLevel level) {
        label(level, -15, "磁気錠　素手→鍵");
        put(level, -15, 1, 14, Blocks.YELLOW_CONCRETE);
        put(level, -14, 1, 14, Blocks.POLISHED_DEEPSLATE);
        put(level, -15, 2, 14, SinguloBlocks.SEALED_CONTAINERS.getFirst().get());
        if (level.getBlockEntity(at(-15, 2, 14)) instanceof SealedContainerBlockEntity box) box.sealWithLoot();
        var chest = at(-14, 2, 14);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH));
        if (level.getBlockEntity(chest) instanceof ChestBlockEntity keys && keys.isEmpty()) {
            keys.setItem(13, new ItemStack(SealedContainerBlockEntity.keyItem(1)));
        }
    }

    private static void glass(ServerLevel level) {
        label(level, -19, "ガラスパネルと塀");
        var wall = SinguloBlocks.VARIANTS.get("white_glass_panel_wall").get();
        for (int x = -21; x <= -17; x++) {
            put(level, x, 1, 14, SinguloBlocks.WHITE_GLASS_PANEL.get());
            var pos = at(x, 2, 14);
            level.setBlockAndUpdate(pos, Block.updateFromNeighbourShapes(wall.defaultBlockState(), level, pos));
            put(level, x, 1, 16, x % 2 == 0 ? Blocks.BLUE_CONCRETE : Blocks.LIGHT_BLUE_CONCRETE);
        }
    }
}
