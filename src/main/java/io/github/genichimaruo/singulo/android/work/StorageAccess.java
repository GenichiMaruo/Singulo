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
        if (source instanceof WorkLinkedBlockEntity linked && linked.console() != null && console == null) return false;
        var owner = console == null ? null : console.owner();
        var actor = WorkConsoleBlockEntity.storageActor(server, owner);
        actor.moveTo(point.getX() + 0.5, point.getY(), point.getZ() + 0.5);
        if (!allowed(server, target, actor) || !LoadedChunks.at(level, point) || level.getBlockEntity(point) != source) return false;
        if (source instanceof WorkLinkedBlockEntity linked && linked.consoleEntity() != console) return false;
        return console == null || !console.isRemoved() && java.util.Objects.equals(owner, console.owner());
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
        if (!LoadedChunks.at(level, pos)) return false;
        var state = level.getBlockState(pos);
        var block = level.getBlockEntity(pos);
        if (!level.mayInteract(actor, pos) || ShieldTowerBlockEntity.locked(level, pos, actor)
                || block instanceof BaseContainerBlockEntity box && !box.canOpen(actor)) return false;
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var event = new PlayerInteractEvent.RightClickBlock(actor, InteractionHand.MAIN_HAND, pos, hit);
        // 権限の問い合わせ中にブロックを外す、または同じ種類に交換する連携がある。
        return !NeoForge.EVENT_BUS.post(event).isCanceled() && event.getUseBlock() != TriState.FALSE
                && LoadedChunks.at(level, pos) && level.getBlockState(pos) == state && level.getBlockEntity(pos) == block
                && (block == null || !block.isRemoved());
    }
}
