package io.github.genichimaruo.singulo.platform.event;

import io.github.genichimaruo.singulo.android.PendingAndroidLosses;
import io.github.genichimaruo.singulo.android.PendingConstructionCargo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.cable.ConduitChunkBoundary;
import io.github.genichimaruo.singulo.cable.EnergyNetwork;
import io.github.genichimaruo.singulo.camera.CameraPreviewPayload;
import io.github.genichimaruo.singulo.data.RuntimeLifecycle;
import io.github.genichimaruo.singulo.drone.CargoDrone;
import io.github.genichimaruo.singulo.genesis.GenesisGalaxies;
import io.github.genichimaruo.singulo.gravity.PanelTopology;
import io.github.genichimaruo.singulo.item.GravitonManipulatorItem;
import io.github.genichimaruo.singulo.item.HandbookItem;
import io.github.genichimaruo.singulo.item.MetricDriveItem;
import io.github.genichimaruo.singulo.machine.InertialStabilizerBlockEntity;
import io.github.genichimaruo.singulo.machine.ShieldPermits;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.FormationEffect;
import io.github.genichimaruo.singulo.pipe.FluidPipeNetwork;
import io.github.genichimaruo.singulo.platform.entity.LeviathanParts;
import io.github.genichimaruo.singulo.raid.PendingRaidReturns;
import io.github.genichimaruo.singulo.recipe.SecretRecipes;
import io.github.genichimaruo.singulo.registry.PendingMilestones;
import io.github.genichimaruo.singulo.ruin.AncientRecords;
import io.github.genichimaruo.singulo.ruin.ArenaShield;
import io.github.genichimaruo.singulo.ruin.BossCombatLog;
import io.github.genichimaruo.singulo.ruin.PendingBrakeStops;
import io.github.genichimaruo.singulo.ruin.PendingRuinFights;
import io.github.genichimaruo.singulo.ruin.RuinRelayBlock;
import io.github.genichimaruo.singulo.ruin.RuinSelfCheck;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import io.github.genichimaruo.singulo.ruin.lab.LabPower;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import io.github.genichimaruo.singulo.world.WorldRecord;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Fabric entry points for the shared world, interaction and combat logic. */
public final class GameEvents {
    private static Supplier<Level> tooltipLevel = () -> null;

    private GameEvents() {}

    /** Vanilla TooltipContext carries registry access but has no reference to the client level. */
    public static void setTooltipLevel(Supplier<Level> supplier) {
        tooltipLevel = supplier;
    }

    @Nullable
    public static Level tooltipLevel() {
        return tooltipLevel.get();
    }

    public static void register() {
        PendingAndroidLosses.register();
        PendingRuinFights.register();
        PendingBrakeStops.register();
        PendingRaidReturns.register();
        ConduitChunkBoundary.register();
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> RuntimeLifecycle.tagsUpdated());
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            speedUpGameTests(server);
            if (RuinSelfCheck.enabled()) RuinSelfCheck.onServerStarted(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            CameraPreviewPayload.stopped();
            RuntimeLifecycle.stopped();
        });
        ServerWorldEvents.LOAD.register(WorldRecord::onLevelLoad);
        ServerWorldEvents.UNLOAD.register((server, level) -> {
            EnergyNetwork.onLevelUnload(level);
            FluidPipeNetwork.onLevelUnload(level);
            PanelTopology.closed(level);
            RuntimeLifecycle.unload(level);
        });
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> PanelTopology.chunkChanged(level, chunk.getPos()));
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            PanelTopology.chunkChanged(level, chunk.getPos());
            RuntimeLifecycle.chunkUnloaded(level, chunk);
        });
        ServerTickEvents.END_WORLD_TICK.register(LabPower::tick);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            FormationEffect.onServerTick();
            EnergyNetwork.onServerTick(server);
            FluidPipeNetwork.onServerTick(server);
            CameraPreviewPayload.tick();
            RuntimeLifecycle.tick();
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            LeviathanParts.load(entity, level);
            if (entity instanceof RuinAndroid android) android.restoreLegacyFabricData(level);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            LeviathanParts.unload(entity, level);
            if (entity instanceof RuinAndroid android) android.onRemovedFromLevel();
            if (entity instanceof CargoDrone drone) drone.onRemovedFromLevel();
        });
        ServerLivingEntityEvents.AFTER_DEATH.register(BossCombatLog::onDeath);
        ServerPlayerEvents.JOIN.register(player -> {
            PendingMilestones.onLogin(player);
            HandbookItem.onLogin(player);
            AncientRecords.onLogin(player);
            SecretRecipes.onLogin(player);
            GenesisGalaxies.onLogin(player);
        });
        // Reload rebuilds advancement progress without award/revoke callbacks. Refresh
        // visibility before the recipe packet rebuilds JEI. JOIN handles initial login.
        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> {
            if (!joined) SecretRecipes.onLogin(player);
        });
        ServerPlayerEvents.LEAVE.register(RuntimeLifecycle::forget);
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, player, alive) -> RuntimeLifecycle.forget(oldPlayer));
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register(
                (player, origin, destination) -> RuntimeLifecycle.forget(player));
        registerInteractions();
    }

    /** Called at the end of Player.tick, before ServerPlayer synchronizes inventory and stats. */
    public static void afterPlayerTick(ServerPlayer player) {
        PendingConstructionCargo.tick(player);
        MetricDriveItem.onPlayerTick(player);
        GravitonManipulatorItem.onPlayerTick(player);
    }

    private static void registerInteractions() {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                (ShieldTowerBlockEntity.isActiveCrown(level, pos) || !ShieldPermits.deny(level, pos, player))
                        && !ArenaShield.denyBreak(level, pos, player) && !PressureHullBlock.denyBreak(state, player));
        // A cancelled break (or automation's permission probe) must not deactivate a shield.
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (ShieldTowerBlockEntity.isActiveCrown(level, pos)) ShieldTowerBlockEntity.onCrownBroken(level, pos);
        });
        // Keep permission checks available to automation. ItemInteractions runs only
        // after every use-block callback, including claims registered after Singulo.
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player.isSpectator()) return InteractionResult.PASS;
            BlockPos pos = hit.getBlockPos();
            var held = player.getItemInHand(hand);
            return !level.mayInteract(player, pos) || ShieldPermits.denyUse(level, pos, player, held)
                    ? InteractionResult.FAIL : InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register((player, level, hand, target, hit) ->
                ShieldPermits.denyEntity(player, target) ? InteractionResult.FAIL : InteractionResult.PASS);
        AttackEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
            if (ShieldPermits.denyEntity(player, target)) return InteractionResult.FAIL;
            var held = player.getItemInHand(hand);
            if (!Automation.checking() && held.getItem() instanceof GravitonManipulatorItem manipulator
                    && manipulator.onLeftClickEntity(held, player, target)) return InteractionResult.FAIL;
            return InteractionResult.PASS;
        });
    }

    public static boolean protectedStructure(BlockState state) {
        return PressureHullBlock.isSealed(state) || state.getBlock() instanceof RuinRelayBlock
                || state.getBlock() instanceof BulkheadBlock;
    }

    public static boolean canGrief(Entity entity) {
        return entity.level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                && !ShieldTowerBlockEntity.denyGriefing(entity);
    }

    public static boolean cancelExplosion(Level level, Explosion explosion) {
        return ShieldTowerBlockEntity.cancelExplosion(level, explosion.center());
    }

    public static void filterExplosion(Level level, List<BlockPos> blocks, List<Entity> entities) {
        ArenaShield.onExplosion(level, blocks);
        InertialStabilizerBlockEntity.onExplosion(level, blocks);
        ShieldTowerBlockEntity.onExplosionDetonate(level, blocks, entities);
    }

    private static void speedUpGameTests(MinecraftServer server) {
        String rate = System.getProperty("singulo.gameTestTickRate");
        if (rate == null || !(server instanceof GameTestServer)) return;
        try {
            float tps = Float.parseFloat(rate);
            if (Float.isFinite(tps) && tps > 20) server.tickRateManager().setTickRate(tps);
        } catch (NumberFormatException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Bad singulo.gameTestTickRate: {}", rate);
        }
    }
}
