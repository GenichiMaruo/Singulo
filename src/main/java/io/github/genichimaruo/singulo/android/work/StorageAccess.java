package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.multiblock.PortBlockEntity;
import java.util.Objects;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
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
        return allowed(level, pos, actor, other -> true);
    }

    /** ラージチェストの反対側や、ポートが実際に操作する本体にも許可と到達範囲を適用する。 */
    public static boolean allowed(ServerLevel level, BlockPos pos, Player actor, Predicate<BlockPos> inRange) {
        var state = LoadedChunks.state(level, pos);
        if (state == null) return false;
        var block = level.getBlockEntity(pos);
        BlockPos other = null;
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            other = pos.relative(ChestBlock.getConnectedDirection(state));
        } else if (block instanceof PortBlockEntity port) {
            other = port.controllerPos();
        }
        if (!part(level, pos, actor, state, block)) return false;
        if (other != null) {
            if (!inRange.test(other)) return false;
            var second = LoadedChunks.state(level, other);
            if (second == null || !part(level, other, actor, second, level.getBlockEntity(other))) return false;
            // 反対側の問い合わせ中に、先に確認した方が変わっていないか。
            if (!unchanged(level, pos, state, block)) return false;
        }
        return !(block instanceof PortBlockEntity port) || Objects.equals(other, port.controllerPos());
    }

    private static boolean part(ServerLevel level, BlockPos pos, Player actor, BlockState state, @Nullable BlockEntity block) {
        if (!level.mayInteract(actor, pos) || ShieldTowerBlockEntity.locked(level, pos, actor)
                || block instanceof BaseContainerBlockEntity box && !box.canOpen(actor)) return false;
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var event = new PlayerInteractEvent.RightClickBlock(actor, InteractionHand.MAIN_HAND, pos, hit);
        return !NeoForge.EVENT_BUS.post(event).isCanceled() && event.getUseBlock() != TriState.FALSE
                && unchanged(level, pos, state, block);
    }

    private static boolean unchanged(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity block) {
        return LoadedChunks.state(level, pos) == state && level.getBlockEntity(pos) == block && (block == null || !block.isRemoved());
    }
}
