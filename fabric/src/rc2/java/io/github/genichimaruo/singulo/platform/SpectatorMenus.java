package io.github.genichimaruo.singulo.platform;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.platform.event.Automation;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Vanilla's spectator branch opens the raw block entity, without the data required
 * by an extended Fabric menu. Use the real opener, including its access checks,
 * but never dispatch the held item or claim a machine while observing it.
 */
public final class SpectatorMenus {
    private SpectatorMenus() {}

    /** Null leaves vanilla containers (including the sealed container) and other mods alone. */
    @Nullable
    public static InteractionResult open(ServerPlayer player, Level level, BlockState state, BlockHitResult hit) {
        if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(Singulo.MODID)) return null;
        var part = hit.getBlockPos();
        var pos = part;
        var provider = state.getMenuProvider(level, pos);
        if (provider != null && !(provider instanceof SinguloBlockEntity)) return null;
        if (!player.isSpectator() || !player.isAlive() || player.level() != level || player instanceof FakePlayer
                || Automation.checking() || !level.mayInteract(player, part)) return InteractionResult.PASS;
        if (provider == null) {
            if (player.isSecondaryUseActive()) return null;
            pos = Blueprints.controllerOf(level, part);
            if (pos == null || pos.equals(part)) return null;
            var target = LoadedChunks.target(level, pos);
            if (target == null || !(target.entity() instanceof AbstractMachineBlock.MenuOpener)) return null;
            provider = target.state().getMenuProvider(level, pos);
            if (provider == null || provider != target.entity()) return null;
            // A claim at the controller may differ from the claim at the clicked port.
            var controllerHit = new BlockHitResult(pos.getCenter(), hit.getDirection(), pos, false);
            if (!Automation.mayUse(player, controllerHit) || !player.isSpectator() || !player.isAlive()
                    || !target.connected() || LoadedChunks.state(level, part) != state
                    || !pos.equals(Blueprints.controllerOf(level, part))) {
                return InteractionResult.PASS;
            }
        }
        if (!(provider instanceof SinguloBlockEntity be) || be.isRemoved() || be != LoadedChunks.blockEntity(level, pos)
                || !Blueprints.withinMenuReach(player, pos) || ShieldTowerBlockEntity.locked(level, pos, player)) {
            return InteractionResult.PASS;
        }
        var previous = player.containerMenu;
        if (be instanceof AbstractMachineBlock.MenuOpener opener) {
            opener.openMenu(player);
        } else if (be instanceof BlackHoleChargeBlockEntity charge && charge.mayUse(player)) {
            Menus.open(player, charge, pos);
        }
        // Construction stations and scanners explicitly disallow spectators.
        return player.containerMenu != previous ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }
}
