package io.github.genichimaruo.singulo.fabric;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class CoolingTower {
    static final int MIN_HEIGHT = 7, MAX_HEIGHT = 15;
    private static final String PREFIX = "cooling_tower_";
    static final Map<String, Block> PARTS = new LinkedHashMap<>();
    public static final Block BASE = part("base"), CASING = part("casing"), GLASS = part("glass"),
            CORE = part("heat_exchange_core"), BAND = part("coolant_band"), RIM = part("rim"), GRATE = part("grate");

    private CoolingTower() {}

    private static Block part(String name) {
        var props = BlockBehaviour.Properties.of().requiresCorrectToolForDrops().strength(3.5F, 6.0F).sound(SoundType.METAL);
        if (name.equals("glass") || name.equals("grate")) props = props.noOcclusion().sound(SoundType.GLASS);
        Block block = net.minecraft.core.Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id(PREFIX + name), new Block(props));
        PARTS.put(PREFIX + name, block);
        return block;
    }

    static BlockPos position(BlockPos controller, Direction back, int x, int y, int z) {
        return controller.relative(back.getClockWise(), x - 2).above(y - 1).relative(back, z);
    }

    /** Null means outside the waist; air within the shell is an actual requirement. */
    static Block expected(int x, int y, int z, int height, Block controller) {
        int dx = Math.abs(x - 2), dz = Math.abs(z - 2), ring = Math.max(dx, dz);
        if (y == 0) return BASE;
        if (y == height - 1) return ring == 2 ? RIM : GRATE;
        if (ring == 0) return CORE;
        if (y >= 3 && y <= height - 3) {
            if (ring == 2) return null;
            if ((y - 3) % 3 == 1) return BAND;
            return dx == 1 && dz == 1 ? CASING : GLASS;
        }
        if (ring == 1) return net.minecraft.world.level.block.Blocks.AIR;
        if (y == 1 && x == 2 && z == 0) return controller;
        return CASING;
    }

    /** Use the same authentic tower cells as the operating multiblock recognizer. */
    public static Map<BlockPos, net.minecraft.world.level.block.state.BlockState> blueprint(
            BlockPos controller, Direction back, int height) {
        if (!back.getAxis().isHorizontal() || height < MIN_HEIGHT || height > MAX_HEIGHT)
            throw new IllegalArgumentException("Invalid cooling tower size or orientation");
        var controllerBlock = BuiltInRegistries.BLOCK.get(SinguloFabric.id("cooling_tower_controller"));
        if (!(controllerBlock instanceof ProcessingMachineBlock))
            throw new IllegalStateException("The actual Cooling Tower controller is not registered");
        var drawing = new LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        for (int y = 0; y < height; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            var block = expected(x, y, z, height, controllerBlock);
            if (block == null) continue;
            var state = block.defaultBlockState();
            if (block == controllerBlock) state = state.setValue(ProcessingMachineBlock.FACING, back.getOpposite());
            drawing.put(position(controller, back, x, y, z), state);
        }
        return drawing;
    }

    /** Fabric's real generic machines, not arbitrary block entities under the namespace. */
    public static boolean isPortedMachine(Block block) { return block instanceof ProcessingMachineBlock; }

    static int recognize(Level level, BlockPos controller, Block block) {
        for (int height = MAX_HEIGHT; height >= MIN_HEIGHT; height--) {
            for (Direction back : Direction.Plane.HORIZONTAL) {
                var roof = position(controller, back, 2, height - 1, 2);
                if (level.isLoaded(roof) && level.getBlockState(roof).is(GRATE)
                        && matches(level, controller, back, height, block)) return height;
            }
        }
        return 0;
    }

    private static boolean matches(Level level, BlockPos controller, Direction back, int height, Block block) {
        for (int y = 0; y < height; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            Block expected = expected(x, y, z, height, block);
            if (expected == null) continue;
            BlockPos at = position(controller, back, x, y, z);
            if (!level.isLoaded(at)) return false;
            var state = level.getBlockState(at);
            if (expected == net.minecraft.world.level.block.Blocks.AIR ? !state.isAir() : !state.is(expected)) return false;
        }
        return true;
    }
}
