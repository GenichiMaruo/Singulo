package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class StorageAccess {
    private StorageAccess() {}

    static boolean adjacent(Level level, BlockPos point, BlockPos target) {
        if (!(level instanceof ServerLevel server) || !LoadedChunks.at(level, point)) return false;
        var source = level.getBlockEntity(point);
        var console = source instanceof WorkConsoleBlockEntity c ? c
                : source instanceof WorkLinkedBlockEntity linked ? linked.consoleEntity() : null;
        var actor = WorkConsoleBlockEntity.storageActor(server, console == null ? null : console.owner());
        actor.moveTo(point.getX() + 0.5, point.getY(), point.getZ() + 0.5);
        return allowed(server, target, actor);
    }

    public static boolean allowed(ServerLevel level, BlockPos pos, Player actor) {
        if (!part(level, pos, actor)) return false;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
            return part(level, pos.relative(ChestBlock.getConnectedDirection(state)), actor);
        if (level.getBlockEntity(pos) instanceof io.github.genichimaruo.singulo.multiblock.PortBlockEntity port
                && port.controllerPos() != null) return part(level, port.controllerPos(), actor);
        return true;
    }

    private static boolean part(ServerLevel level, BlockPos pos, Player actor) {
        if (!LoadedChunks.at(level, pos) || !level.mayInteract(actor, pos) || ShieldTowerBlockEntity.locked(level, pos, actor)
                || level.getBlockEntity(pos) instanceof BaseContainerBlockEntity box && !box.canOpen(actor)) return false;
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var event = new PlayerInteractEvent.RightClickBlock(actor, InteractionHand.MAIN_HAND, pos, hit);
        return !NeoForge.EVENT_BUS.post(event).isCanceled() && event.getUseBlock() != TriState.FALSE;
    }
}
