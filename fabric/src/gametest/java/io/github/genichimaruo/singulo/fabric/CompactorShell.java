package io.github.genichimaruo.singulo.fabric;

import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Shared test build plan, independent of the controller's match predicate. */
final class CompactorShell {
    static void build(BlockPos pos, Direction back, BiConsumer<Block, BlockPos> place) {
        String[][] layers = {
                {"FFFFF", "FPPPF", "FPAPF", "FPPPF", "FFFFF"},
                {"FPCPF", "P   P", "P   P", "P   P", "FPPPF"},
                {"FPWPF", "P   P", "W   W", "P   P", "FPWPF"},
                {"FVVVF", "V   V", "V   V", "V   V", "FVVVF"},
                {"FFFFF", "FPPPF", "FPRPF", "FPPPF", "FFFFF"}
        };
        for (int y = 0; y < 5; y++) for (int z = 0; z < 5; z++) for (int x = 0; x < 5; x++) {
            var part = switch (layers[y][z].charAt(x)) {
                case 'F' -> DegenerateCompactor.frame;
                case 'P' -> DegenerateCompactor.plate;
                case 'A' -> DegenerateCompactor.anvil;
                case 'R' -> DegenerateCompactor.ram;
                case 'W' -> DegenerateCompactor.window;
                case 'V' -> DegenerateCompactor.vent;
                case 'C' -> DegenerateCompactor.controller;
                default -> Blocks.AIR;
            };
            var target = pos.relative(back, z).relative(back.getCounterClockWise(), 2 - x).above(y - 1);
            place.accept(part, target);
        }
    }
}
