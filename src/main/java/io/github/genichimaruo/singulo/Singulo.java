package io.github.genichimaruo.singulo;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.data.SinguloReloadListeners;
import io.github.genichimaruo.singulo.generated.ClientConfig;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.item.MetricDriveItem;
import io.github.genichimaruo.singulo.machine.InertialStabilizerBlockEntity;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.machine.WorldlineAnchorBlockEntity;
import io.github.genichimaruo.singulo.recipe.ModpackRecipePacks;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloCapabilities;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloCreativeTab;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import io.github.genichimaruo.singulo.registry.SinguloRecipes;
import io.github.genichimaruo.singulo.ruin.RuinDiscovery;
import io.github.genichimaruo.singulo.ruin.RuinSelfCheck;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import org.slf4j.Logger;

@Mod(Singulo.MODID)
public final class Singulo {
    public static final String MODID = "singulo";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Singulo(IEventBus modBus, ModContainer container) {
        SinguloComponents.REGISTER.register(modBus);
        io.github.genichimaruo.singulo.registry.SinguloDataSerializers.REGISTER.register(modBus);
        io.github.genichimaruo.singulo.registry.SinguloTriggers.REGISTER.register(modBus);
        SinguloFluids.FLUID_TYPES.register(modBus);
        SinguloFluids.FLUIDS.register(modBus);
        io.github.genichimaruo.singulo.registry.LegacyIds.apply();   // 0.20.0 で改名した ID の引き継ぎ
        SinguloBlocks.BLOCKS.register(modBus);
        io.github.genichimaruo.singulo.registry.SinguloWorldgen.STRUCTURE_TYPES.register(modBus);
        io.github.genichimaruo.singulo.registry.SinguloWorldgen.PIECES.register(modBus);
        SinguloItems.ITEMS.register(modBus);
        SinguloBlockEntities.REGISTER.register(modBus);
        SinguloEntities.REGISTER.register(modBus);
        io.github.genichimaruo.singulo.registry.SinguloSounds.REGISTER.register(modBus);
        RuinDiscovery.REGISTER.register(modBus);
        io.github.genichimaruo.singulo.item.DimensionalPocketItem.REGISTER.register(modBus);
        io.github.genichimaruo.singulo.item.AfterglowWingsItem.init();      // 翼の鎧の素材を、登録より先に用意する
        SinguloMenus.REGISTER.register(modBus);
        SinguloRecipes.TYPES.register(modBus);
        SinguloRecipes.SERIALIZERS.register(modBus);
        SinguloCreativeTab.REGISTER.register(modBus);

        modBus.addListener(SinguloCapabilities::register);
        modBus.addListener(ModpackRecipePacks::register);
        modBus.addListener(io.github.genichimaruo.singulo.world.WorldRecord::onMismatch);
        modBus.addListener(io.github.genichimaruo.singulo.network.SinguloNetwork::register);
        java.util.Objects.requireNonNull(io.github.genichimaruo.singulo.ruin.PrototypeMemories.RECEIVED);  // 記録の登録先へ加える
        io.github.genichimaruo.singulo.ruin.AncientRecords.REGISTER.register(modBus);
        modBus.addListener(SinguloEntities::registerAttributes);
        modBus.addListener((RegisterTicketControllersEvent e) -> {
            e.register(WorldlineAnchorBlockEntity.TICKETS);
            e.register(io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity.TICKETS);
        });
        NeoForge.EVENT_BUS.addListener(SinguloReloadListeners::register);
        NeoForge.EVENT_BUS.addListener(Singulo::speedUpGameTests);
        NeoForge.EVENT_BUS.addListener(Singulo::syncRecipes);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.ArenaShield::onTeleport);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.ArenaShield::onBreak);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock::onBreak);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.ArenaShield::onExplosion);
        NeoForge.EVENT_BUS.addListener(InertialStabilizerBlockEntity::onExplosion);
        io.github.genichimaruo.singulo.android.PendingAndroidLosses.register();
        io.github.genichimaruo.singulo.ruin.PendingRuinFights.register();
        io.github.genichimaruo.singulo.ruin.PendingBrakeStops.register();
        io.github.genichimaruo.singulo.raid.PendingRaidReturns.register();
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.android.RuinAndroid::onChangeTarget);
        NeoForge.EVENT_BUS.addListener(ShieldTowerBlockEntity::onExplosionStart);
        NeoForge.EVENT_BUS.addListener(ShieldTowerBlockEntity::onExplosionDetonate);
        NeoForge.EVENT_BUS.addListener(ShieldTowerBlockEntity::onMobGriefing);
        NeoForge.EVENT_BUS.addListener(ShieldTowerBlockEntity::onSpawnCheck);
        io.github.genichimaruo.singulo.machine.ShieldPermits.register();
        NeoForge.EVENT_BUS.addListener(MetricDriveItem::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.item.GravityBootsItem::onFall);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.item.AfterglowWingsItem::onFall);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.item.AfterglowWingsItem::onEntityTick);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.item.GravitonManipulatorItem::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.multiblock.MultiblockInteraction::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.SealedContainerBlock::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.android.AndroidStationBlock::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.gravity.GravityEffects::onEntityTick);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.wormhole.WormholeTransit::onEntityTick);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.gravity.ZeroGravity::onFall);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.nature.Fulgurite::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.reactor.ChargeBlast::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.item.HandbookItem::onLogin);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.AncientRecords::onLogin);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.recipe.SecretRecipes::onLogin);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.recipe.SecretRecipes::onAdvancement);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.genesis.GenesisGalaxies::onLogin);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.command.SinguloCommands::register);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.world.WorldRecord::onLevelLoad);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.multiblock.FormationEffect::onServerTick);
        io.github.genichimaruo.singulo.cable.ConduitChunkBoundary.register();
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.lab.LabPower::tick);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.cable.EnergyNetwork::onServerTick);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.cable.EnergyNetwork::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.pipe.FluidPipeNetwork::onServerTick);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.pipe.FluidPipeNetwork::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.HorizonWarden::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.RuinBoss::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.android.AndroidWeaponModules::onIncoming);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.android.AndroidWeaponModules::onDamaged);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.raid.RaidEvents::onIncoming);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.raid.RaidEvents::onDamaged);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, io.github.genichimaruo.singulo.ruin.BossScaling::onDamage);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.BossCombatLog::onDamage);
        NeoForge.EVENT_BUS.addListener(io.github.genichimaruo.singulo.ruin.BossCombatLog::onDeath);
        if (RuinSelfCheck.enabled()) {
            NeoForge.EVENT_BUS.addListener(RuinSelfCheck::onServerStarted);
        }

        // 0.3.0 の設定ファイルに残った旧既定値を、新しい既定値へ一度だけ移す
        modBus.addListener((net.neoforged.fml.event.config.ModConfigEvent.Loading e) -> io.github.genichimaruo.singulo.data.ConfigMigration.onConfig(e));
        modBus.addListener((net.neoforged.fml.event.config.ModConfigEvent.Reloading e) -> io.github.genichimaruo.singulo.data.ConfigMigration.onConfig(e));
        container.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
    }

    /**
     * 自動テストのサーバーだけ、時計を速める（システムプロパティ singulo.gameTestTickRate。tick で数えるテストの結果は変わらない）。
     * 普通の遊びのサーバーには何もしない。
     */
    private static void speedUpGameTests(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        String rate = System.getProperty("singulo.gameTestTickRate");
        if (rate == null || !(event.getServer() instanceof net.minecraft.gametest.framework.GameTestServer)) {
            return;
        }
        try {
            float tps = Float.parseFloat(rate);
            if (tps > 20) {
                event.getServer().tickRateManager().setTickRate(tps);
                LOGGER.info("GameTest server tick rate: {}", tps);
            }
        } catch (NumberFormatException e) {
            LOGGER.warn("Bad singulo.gameTestTickRate: {}", rate);
        }
    }

    /** Sync the recipe types used by machine screens and JEI after login/reload. */
    private static void syncRecipes(net.neoforged.neoforge.event.OnDatapackSyncEvent event) {
        event.sendRecipes(SinguloRecipes.MACHINE.get(), SinguloRecipes.ATTIRE.get(),
                net.minecraft.world.item.crafting.RecipeType.CRAFTING,
                net.minecraft.world.item.crafting.RecipeType.SMELTING,
                net.minecraft.world.item.crafting.RecipeType.BLASTING,
                net.minecraft.world.item.crafting.RecipeType.SMOKING,
                net.minecraft.world.item.crafting.RecipeType.CAMPFIRE_COOKING,
                net.minecraft.world.item.crafting.RecipeType.STONECUTTING,
                net.minecraft.world.item.crafting.RecipeType.SMITHING);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }
}
