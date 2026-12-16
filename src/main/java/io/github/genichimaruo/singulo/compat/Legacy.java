package io.github.genichimaruo.singulo.compat;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.fluids.FluidStack;

public final class Legacy {
    public static Optional<BlockPos> readBlockPos(CompoundTag tag, String key) {
        return tag.contains(key, 10) ? Optional.of(net.minecraft.nbt.NbtUtils.readBlockPos(tag.getCompound(key))) : Optional.empty();
    }
    public static FluidStack copyWithAmount(FluidStack stack, int amount) {
        FluidStack copy = stack.copy(); copy.setAmount(amount); return copy;
    }
    public static java.util.UUID uuid(net.minecraft.resources.ResourceLocation id) {
        return java.util.UUID.nameUUIDFromBytes(id.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    public static boolean sameFluid(net.minecraftforge.fluids.FluidStack a, net.minecraftforge.fluids.FluidStack b) { return a.isFluidEqual(b); }
    public static int clamp(long value, int min, int max) {
        return (int) Math.max(min, Math.min(max, value));
    }
    public static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }
    public static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
    public static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
    public static int ceilDivPositiveInt(int x, int y) { return (int) ceilDiv(x, y); }
    public static long ceilDiv(long x, long y) {
        long quotient = Math.floorDiv(x, y);
        return quotient + (x % y == 0 ? 0 : 1);
    }
    public static BlockPos min(BlockPos a, BlockPos b) {
        return new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
    }
    public static BlockPos max(BlockPos a, BlockPos b) {
        return new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
    }
    public static net.minecraft.world.phys.AABB fullBlocks(BlockPos a, BlockPos b) {
        var min=min(a,b); var max=max(a,b);
        return new net.minecraft.world.phys.AABB(min.getX(),min.getY(),min.getZ(),max.getX()+1,max.getY()+1,max.getZ()+1);
    }
    public static <T> T last(java.util.List<T> values) {
        return values.get(values.size() - 1);
    }
    /** The legacy boolean restore overload cannot keep both no-shape-update and no-drop flags. */
    public static void restorePlacement(ServerLevel level, BlockSnapshot snapshot) {
        var pos = snapshot.getPos();
        var old = snapshot.getReplacedBlock();
        boolean restoring = level.restoringBlockSnapshots;
        level.restoringBlockSnapshots = true;
        try {
            if (level.getBlockState(pos) != old && !level.setBlock(pos, old,
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)) return;
            var data = snapshot.getTag();
            var be = level.getBlockEntity(pos);
            if (data != null && be != null) {
                be.load(data);
                be.setChanged();
            }
        } finally {
            level.restoringBlockSnapshots = restoring;
        }
    }
    private Legacy() {}
}
