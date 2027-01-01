package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.RuinCaches;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class LeviathanOpeningGameTests implements FabricGameTest, ModInitializer {
    private static final String PHASE = System.getProperty("singulo.fabric.persistencePhase", "standard");

    @Override public void onInitialize() {
        if (Boolean.getBoolean("singulo.fabric.sunkenAntechamber")) {
            LeviathanEncounter.registerIsolated(SunkenAntechamberGameTests.stationOffsets());
        } else {
            LeviathanEncounter.registerIsolated();
        }
        // v0.30.1 GeneratedContent and SinguloItems.create, isolated from the ordinary registry.
        // Also a stage-five ordinary item in RC1. No other initializer owns this ID.
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("ergosphere_chapter"),
                new SinguloItem(new Item.Properties().rarity(Rarity.EPIC), 5, false));
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("jet_condensate"),
                new SinguloItem(new Item.Properties().rarity(Rarity.EPIC), 5, false));
    }

    private record Chamber(BlockPos home, BlockPos gate, BlockState closed, BlockPos vault, BlockPos spare,
                           ServerPlayer player, GuardianCoreBlockEntity core, EmbeddedChannel channel) {
        void enter() {
            player.setPos(home.getX() + 0.5, home.getY() + 1, home.getZ() + 3.5);
            player.setDeltaMovement(Vec3.ZERO);
        }

        void openRelay(GameTestHelper h) {
            var level = h.getLevel();
            var relayPos = gate.south(5);
            player.setPos(relayPos.getX() + 1.5, relayPos.getY(), relayPos.getZ() + 0.5);
            RuinRelayBlockEntity.RELAY.useWithoutItem(level.getBlockState(relayPos), level, relayPos, player,
                    new BlockHitResult(Vec3.atCenterOf(relayPos), Direction.UP, relayPos, false));
            h.assertTrue(((RuinRelayBlockEntity) level.getBlockEntity(relayPos)).active(), "Wired relay did not activate");
            enter();
        }

        void close(GameTestHelper h) { close(h, false); }

        void disconnect(GameTestHelper h) {
            h.getLevel().getServer().getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }

        void close(GameTestHelper h, boolean keepActor) {
            var level = h.getLevel();
            disconnect(h);
            var actor = core.activeLeviathan(level);
            if (!keepActor && actor != null) actor.discard();
            for (int x = -2; x <= 2; x++) for (int z = -1; z <= 1; z++) {
                level.setChunkForced((home.getX() >> 4) + x, (home.getZ() >> 4) + z, false);
            }
        }
    }

    private static Chamber chamber(GameTestHelper h, int offset, String name) {
        // Opening and retreat use fresh rooms even during a two-process run.
        var origin = h.absolutePos(BlockPos.ZERO);
        return chamber(h, new BlockPos((origin.getX() & ~15) + offset, h.getLevel().getMinBuildHeight() + 12,
                (origin.getZ() & ~15) + (PHASE.equals("reopen") ? 376 : 248)), name, false);
    }

    private static Chamber chamber(GameTestHelper h, BlockPos home, String name, boolean resume) {
        var level = h.getLevel();
        for (int x = -2; x <= 2; x++) for (int z = -1; z <= 1; z++) {
            int cx = (home.getX() >> 4) + x, cz = (home.getZ() >> 4) + z;
            level.setChunkForced(cx, cz, true);
            level.getChunk(cx, cz);
        }
        var gate = home.east(23).above();
        var closed = RuinRelayBlockEntity.BULKHEAD.defaultBlockState().setValue(BulkheadBlock.WIRED, true);
        var at = home.west(14).above(2);
        var wrong = home.west(3).above(2);
        if (!resume) placeRoom(h, home, gate, closed, at, wrong);
        h.assertTrue(level.getBlockEntity(home) instanceof GuardianCoreBlockEntity, "Missing original core");
        var profile = new GameProfile(UUID.randomUUID(), name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        var room = new Chamber(home, gate, closed, at, wrong, player,
                (GuardianCoreBlockEntity) level.getBlockEntity(home), channel);
        room.enter();
        return room;
    }

    private static void placeRoom(GameTestHelper h, BlockPos home, BlockPos gate, BlockState closed,
                                  BlockPos at, BlockPos wrong) {
        var level = h.getLevel();
        for (int x=-6; x<=6; x++) for (int z=-6; z<=6; z++)
            level.setBlockAndUpdate(home.offset(x, 0, z), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(home, GuardianCoreBlockEntity.BLOCK.defaultBlockState());
        level.setBlockAndUpdate(home.below(7), PressurePalette.HULL.defaultBlockState().setValue(PressureHullBlock.SEALED, true));
        for(int x=-1;x<=1;x++) for(int y=0;y<4;y++) level.setBlockAndUpdate(gate.south(x).above(y),closed);
        var relayPos = gate.south(5);
        var relayState = RuinRelayBlockEntity.RELAY.defaultBlockState().setValue(RuinRelayBlock.FORWARD, Direction.EAST);
        level.setBlockAndUpdate(relayPos, relayState);
        var relay = (RuinRelayBlockEntity) level.getBlockEntity(relayPos);
        var wired = new CompoundTag(); wired.putString("mode","plain"); wired.put("door",coord(5,0,0));
        var stations = new ListTag(); stations.add(coord(0,0,0)); wired.put("stations",stations);
        relay.loadWithComponents(wired, level.registryAccess());
        for(var p : new BlockPos[]{at,wrong}) {
            level.setBlockAndUpdate(p, RuinCaches.CACHE.defaultBlockState().setValue(RuinCacheBlock.SEALED,true));
            ((RuinCacheBlockEntity)level.getBlockEntity(p)).setRuin("sunken_reactor");
        }
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 475)
    public void leviathanOpeningRequiresAuthoredGateAndVault(GameTestHelper h) {
        var room = chamber(h, 248, "leviathan-entry");
        var level = h.getLevel();
        var home = room.home();
        var at = room.vault();
        var wrong = room.spare();
        var gate = room.gate();
        var closed = room.closed();
        var player = room.player();
        var core = room.core();
        var actorNbt = new java.util.concurrent.atomic.AtomicReference<CompoundTag>();
        var before = new java.util.concurrent.atomic.AtomicReference<Vec3>();
        h.startSequence().thenIdle(15).thenExecute(() -> {
            h.assertTrue(level.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(home))
                    && level.isPositionEntityTicking(home) && level.isLoaded(at) && level.isLoaded(gate),
                    "The chamber, actor spawn, and both ends must be live, not simply allocated");
            h.assertTrue(core.encounterId() == null && PressureRoomSeal.wiredRoute(level, home)==PressureRoomSeal.Route.CLOSED,
                    "Closed pressure door must block the ordinary Survival entry: " + PressureRoomSeal.wiredRoute(level,home) + ", core " + core.encounterId() + ", " + player.position());
            for(int x=-1;x<=1;x++) for(int y=0;y<4;y++) level.setBlockAndUpdate(gate.south(x).above(y),closed.setValue(BulkheadBlock.OPEN,true));
        }).thenIdle(15).thenExecute(() -> {
            h.assertTrue(core.encounterId() == null,"Manually open panels are not the original relay receipt");
            h.assertTrue(((RuinCacheBlockEntity) level.getBlockEntity(at)).isEmpty()
                    && ((RuinCacheBlockEntity) level.getBlockEntity(wrong)).isEmpty(),
                    "Core filled a vault before the wired relay was complete");
            for(int x=-1;x<=1;x++) for(int y=0;y<4;y++) level.setBlockAndUpdate(gate.south(x).above(y),closed);
            room.openRelay(h);
        }).thenIdle(15).thenExecute(() -> {
            var actor = core.activeLeviathan(level);
            h.assertTrue(actor!=null && actor.emergeTicks()>0 && at.equals(core.linkedVault()),
                    "Expected the original actor and authored primary vault, not the nearer duplicate");
            actorNbt.set(actor.saveWithoutId(new CompoundTag()));
            var replica = LeviathanEncounter.TYPE.create(level);
            replica.load(actorNbt.get());
            h.assertTrue(replica.home().equals(home) && replica.emergeTicks()==actor.emergeTicks(),"Lost persisted origin/appearance");
        }).thenIdle(235).thenExecute(() -> {
            var actor=core.activeLeviathan(level);
            h.assertTrue(actor!=null && actor.emergeTicks()==0,"Original emergence did not finish");
            before.set(actor.position());
        }).thenIdle(15).thenExecute(() -> {
            h.assertTrue(core.activeLeviathan(level).position().distanceTo(before.get())>1
                    && ((RuinCacheBlockEntity)level.getBlockEntity(at)).isSealed()
                    && ((RuinCacheBlockEntity)level.getBlockEntity(wrong)).isSealed(),"Expected first-form orbit with sealed caches");
        }).thenWaitUntil(() -> {
            h.assertTrue(core.activeLeviathan(level).state() == ErgosphereLeviathan.DIVE_WINDUP,
                    "Original autonomous windup never began for a Survival player");
        }).thenExecute(() -> {
            var ledge=home.south(3).above();
            level.setBlockAndUpdate(ledge,Blocks.STONE.defaultBlockState());
            player.setPos(ledge.getX()+0.5,ledge.getY()+1,ledge.getZ()+0.5);
            player.setDeltaMovement(Vec3.ZERO);
        }).thenWaitUntil(() -> {
            h.assertTrue(core.activeLeviathan(level).state() == ErgosphereLeviathan.DIVE,
                    "Expected the synchronized original dive state");
        }).thenWaitUntil(() -> {
            h.assertTrue(player.getHealth()<player.getMaxHealth()
                    && player.getLastDamageSource()!=null && player.getLastDamageSource().getEntity()==core.activeLeviathan(level),
                    "A real head dive must hit its Survival target through vanilla damage");
        }).thenExecute(() -> {
            room.close(h);
        }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 390)
    public void sunkenAbandonmentKeepsBothVaultsSealedAndAllowsRetry(GameTestHelper h) {
        var room = chamber(h, -248, "leviathan-reset");
        var level = h.getLevel();
        var core = room.core();
        var player = room.player();
        var vault = (RuinCacheBlockEntity) level.getBlockEntity(room.vault());
        var spare = (RuinCacheBlockEntity) level.getBlockEntity(room.spare());
        int xpBefore = player.totalExperience;
        var first = new java.util.concurrent.atomic.AtomicReference<ErgosphereLeviathan>();
        var before = new java.util.concurrent.atomic.AtomicReference<CompoundTag>();
        var spareBefore = spare.saveWithoutMetadata(level.registryAccess());
        h.startSequence().thenIdle(15).thenExecute(() -> room.openRelay(h)).thenWaitUntil(() -> {
            var actor = core.activeLeviathan(level);
            h.assertTrue(actor != null && actor.emergeTicks() == 0, "Waiting for the real emergence");
        }).thenExecute(() -> {
            var actor = core.activeLeviathan(level);
            first.set(actor);
            before.set(vault.saveWithoutMetadata(level.registryAccess()));
            h.assertTrue(actor.resetChecks() == 180 && room.vault().equals(core.linkedVault()),
                    "Expected the original three-minute grace and primary cache");
            // A detached NBT replica models an actor ticking across an unloaded core boundary.
            // Never register its duplicate UUID or move the actual arena or player.
            var replica = LeviathanEncounter.TYPE.create(level);
            replica.load(actor.saveWithoutId(new CompoundTag()));
            var unloaded = room.home().east(4096);
            h.assertTrue(!level.isLoaded(unloaded), "Need an unloaded home for the boundary check");
            replica.awaken(unloaded);
            replica.tickCount = 20;
            replica.skipResetGrace();
            replica.customServerAiStep();
            h.assertTrue(!replica.isRemoved() && !level.isLoaded(unloaded),
                    "An unavailable core lost its actor or forced a chunk load");

            // A returning Survival player must cancel an almost-expired grace period.
            actor.skipResetGrace();
            room.enter();
        }).thenIdle(22).thenExecute(() -> {
            h.assertTrue(core.activeLeviathan(level) == first.get(), "Reset despite a challenger");
            h.assertTrue(hit(h, room, first.get()), "Expected a hit before retreat");
            player.setGameMode(GameType.CREATIVE);
        }).thenIdle(22).thenExecute(() -> {
            h.assertTrue(core.activeLeviathan(level) == first.get(), "Grace did not restart on return");
            h.assertTrue(first.get().state() == ErgosphereLeviathan.MOLT, "Expected retreat during molt");
            player.setGameMode(GameType.SPECTATOR);
            first.get().skipResetGrace();
        }).thenIdle(22).thenExecute(() -> {
            if (RuinResetPolicy.enabled(level.getServer())) {
                h.assertTrue(first.get().isRemoved() && core.encounterId() == null,
                        "An abandoned Leviathan must release the exact core without a victory");
            } else {
                h.assertTrue(core.activeLeviathan(level) == first.get(), "Disabled reset discarded the actor");
            }
            System.out.println("SINGULO_SUNKEN_RESET wardenResetOnLeave=" + RuinResetPolicy.enabled(level.getServer()));
            var area = new AABB(room.home()).inflate(28);
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty()
                    && level.getEntitiesOfClass(ExperienceOrb.class, area).isEmpty(), "Abandonment paid a reward");
            player.setGameMode(GameType.SURVIVAL);
            room.enter();
        }).thenIdle(15).thenExecute(() -> {
            var current = core.activeLeviathan(level);
            if (RuinResetPolicy.enabled(level.getServer())) {
                h.assertTrue(current != null && !current.getUUID().equals(first.get().getUUID())
                        && current.form() == 1 && current.emergeTicks() > 0 && current.getHealth() == current.getMaxHealth(),
                        "The same wired chamber should start a fresh encounter");
                core.onBossReset(level, first.get());
                h.assertTrue(core.activeLeviathan(level) == current, "Stale reset cleared a later fight");
            } else {
                h.assertTrue(current == first.get(), "Reentry duplicated the existing fight");
            }
            h.assertTrue(room.vault().equals(core.linkedVault()) && vault.isSealed() && spare.isSealed()
                    && before.get().equals(vault.saveWithoutMetadata(level.registryAccess()))
                    && spareBefore.equals(spare.saveWithoutMetadata(level.registryAccess())),
                    "A reset or retry changed a cache or its binding");
            h.assertTrue(player.totalExperience == xpBefore, "Abandonment paid direct XP");
            current.discard();
            checkNoLooseRewards(h, room);
            h.assertTrue(player.totalExperience == xpBefore && vault.isSealed() && spare.isSealed(),
                    "Forced removal paid XP or opened a vault");
            room.close(h);
        }).thenSucceed();
    }

    private static int count(RuinCacheBlockEntity cache, String id) {
        int total = 0;
        for (int i = 0; i < cache.getContainerSize(); i++) {
            var stack = cache.getItem(i);
            if (BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(SinguloFabric.id(id))) total += stack.getCount();
        }
        return total;
    }

    private static void checkRoll(GameTestHelper h, RuinCacheBlockEntity vault) {
        int exotic = count(vault, "exotic_matter");
        int jet = count(vault, "jet_condensate");
        int hawking = count(vault, "hawking_condensate");
        int chips = count(vault, "overclock_chip");
        int memory = count(vault, "crystal_memory");
        int total = 0;
        for (int i = 0; i < vault.getContainerSize(); i++) total += vault.getItem(i).getCount();
        h.assertTrue(vault.getContainerSize() == 27 && exotic >= 3 && exotic <= 5 && jet >= 2 && jet <= 3
                && hawking >= 1 && hawking <= 2 && chips <= 1 && memory >= 2 && memory <= 3
                && total == exotic + jet + hawking + chips + memory,
                "Expected exactly one original Sunken roll at default balance");
        h.assertTrue(vault.regenTicks() == 14L * RuinCacheBlockEntity.TICKS_PER_DAY,
                "Unexpected Sunken regeneration period");
    }

    // Evidence only. Reopen never writes these values back to an actor, a core or a cache.
    private static void checkSnapshot(GameTestHelper h, CompoundTag snapshot) {
        var file = h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("singulo-sunken-vault.nbt");
        try {
            if (PHASE.equals("seed")) {
                try (var out = new DataOutputStream(Files.newOutputStream(file))) {
                    NbtIo.write(snapshot, out);
                }
            } else if (PHASE.equals("reopen")) {
                try (var in = new DataInputStream(Files.newInputStream(file))) {
                    h.assertTrue(snapshot.equals(NbtIo.read(in, NbtAccounter.create(1L << 20))),
                            "Restart changed the encounter, binding or exact contents of a vault");
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 400)
    public void sunkenVaultRollsOnceAndStaysSealedAcrossRestart(GameTestHelper h) {
        var level = h.getLevel();
        var home = new BlockPos(96_552, level.getMinBuildHeight() + 12, -96_504);
        boolean resume = PHASE.equals("reopen");
        var room = chamber(h, home, "leviathan-vault", resume);
        var core = room.core();
        var vault = (RuinCacheBlockEntity) level.getBlockEntity(room.vault());
        var spare = (RuinCacheBlockEntity) level.getBlockEntity(room.spare());
        var player = room.player();
        var sequence = h.startSequence().thenIdle(15);
        if (!resume) sequence.thenExecute(() -> {
            h.assertTrue(core.encounterId() == null && vault.isEmpty() && spare.isEmpty(), "Expected a fresh sealed room");
            room.openRelay(h);
        });
        sequence.thenWaitUntil(() -> {
            var actor = core.activeLeviathan(level);
            h.assertTrue(actor != null && actor.emergeTicks() == 0, "Waiting for the bound Leviathan");
        }).thenExecute(() -> {
            var actor = core.activeLeviathan(level);
            var registries = level.registryAccess();
            var saved = vault.saveWithoutMetadata(registries);
            var other = spare.saveWithoutMetadata(registries);
            var binding = core.saveWithoutMetadata(registries);
            h.assertTrue(room.vault().equals(core.linkedVault()) && saved.getBoolean("filled")
                    && saved.getLong("emptied_at") == -1 && vault.isSealed() && spare.isSealed()
                    && !other.getBoolean("filled") && spare.isEmpty()
                    && vault.hasGuardianVault(binding.getUUID("fabric_core_identity"), binding.getUUID("fabric_vault_identity"))
                    && level.getEntitiesOfClass(ErgosphereLeviathan.class, new AABB(home).inflate(40)).size() == 1,
                    "Expected only the authored cache to be populated and bound to one live actor");
            checkRoll(h, vault);
            var snapshot = new CompoundTag();
            snapshot.put("core", binding);
            snapshot.put("vault", saved);
            snapshot.put("spare", other);
            checkSnapshot(h, snapshot);

            player.setPos(room.vault().getX() + 0.5, room.vault().getY(), room.vault().getZ() + 2.5);
            for (int attempt = 0; attempt < 2; attempt++) {
                RuinCaches.CACHE.useWithoutItem(vault.getBlockState(), level, room.vault(), player,
                        new BlockHitResult(Vec3.atCenterOf(room.vault()), Direction.SOUTH, room.vault(), false));
                core.onBossDefeated(level, actor);  // A live actor is never a valid completion.
            }
            vault.refillIfDue(level, level.getGameTime() + vault.regenTicks());
            h.assertTrue(player.containerMenu == player.inventoryMenu && !vault.stillValid(player)
                    && !vault.canTakeItem(player.getInventory(), 0, vault.getItem(0))
                    && vault.getSlotsForFace(Direction.DOWN).length == 0
                    && core.activeLeviathan(level) == actor && vault.isSealed() && spare.isSealed()
                    && binding.equals(core.saveWithoutMetadata(registries))
                    && saved.equals(vault.saveWithoutMetadata(registries)) && other.equals(spare.saveWithoutMetadata(registries)),
                    "Sealed use, duplicate live notifications or elapsed time changed the original roll");
            System.out.println("SINGULO_SUNKEN_VAULT " + PHASE + " " + actor.getUUID());
            room.enter();
            if (resume) {
                checkParts(h, actor);
                checkFloor(h, actor, 2F / 3);
                h.assertTrue(actor.form() == 2 && !actor.transforming(), "Restart lost the skeletal form");
                finishFight(h, room, actor, true, 1, null);
            } else {
                molt(h, room, actor, () -> {
                    room.close(h, PHASE.equals("seed"));
                    h.succeed();
                });
            }
        });
    }

    // Accelerate only hit magnitude. Health, death, core notification and inventory transfer use the game paths.
    private static boolean hit(GameTestHelper h, Chamber room, ErgosphereLeviathan actor) {
        return actor.hurt(h.getLevel().damageSources().playerAttack(room.player()), 100_000);
    }

    private static void checkFloor(GameTestHelper h, ErgosphereLeviathan actor, float fraction) {
        h.assertTrue(actor.isAlive() && Math.abs(actor.getHealth() - (actor.getMaxHealth() * fraction - 0.01F)) < 0.001F,
                "Hit skipped a form or changed health on reload: " + actor.getHealth());
    }

    private static void atTick(GameTestHelper h, GameTestSequence sequence, ErgosphereLeviathan actor,
                               int tick, int state, int form, Chamber room) {
        sequence.thenWaitUntil(() -> h.assertTrue(actor.tickCount >= tick, "Waiting for transition tick " + tick))
                .thenExecute(() -> {
                    var level = h.getLevel();
                    h.assertTrue(actor.tickCount == tick && actor.state() == state && actor.form() == form,
                            "Wrong transition at " + actor.tickCount + ": state=" + actor.state() + " form=" + actor.form());
                    if (state != ErgosphereLeviathan.SWIM) {
                        float health = actor.getHealth();
                        h.assertTrue(actor.transforming() && !hit(h, room, actor)
                                && !actor.segment(4).hurt(level.damageSources().playerAttack(room.player()), 100_000)
                                && !actor.segment(11).hurt(level.damageSources().playerAttack(room.player()), 100_000)
                                && actor.getHealth() == health,
                                "Hit landed while transforming");
                    }
                    room.core().onBossDefeated(level, actor);
                    h.assertTrue(room.core().activeLeviathan(level) == actor
                            && ((RuinCacheBlockEntity) level.getBlockEntity(room.vault())).isSealed()
                            && ((RuinCacheBlockEntity) level.getBlockEntity(room.spare())).isSealed(),
                            "Transition or live callback released a vault");
                });
    }

    private static void molt(GameTestHelper h, Chamber room, ErgosphereLeviathan actor, Runnable next) {
        h.assertTrue(actor.form() == 1 && hit(h, room, actor), "Armored form did not take an ordinary hit");
        checkFloor(h, actor, 2F / 3);
        int start = actor.tickCount;
        var sequence = h.startSequence();
        atTick(h, sequence, actor, start + 1, ErgosphereLeviathan.MOLT, 1, room);
        atTick(h, sequence, actor, start + 41, ErgosphereLeviathan.MOLT, 1, room);
        atTick(h, sequence, actor, start + 42, ErgosphereLeviathan.MOLT, 2, room);
        atTick(h, sequence, actor, start + 80, ErgosphereLeviathan.MOLT, 2, room);
        atTick(h, sequence, actor, start + 81, ErgosphereLeviathan.SWIM, 2, room);
        sequence.thenExecute(next);
    }

    private static RuinCacheBlockEntity replaceVault(GameTestHelper h, BlockPos pos) {
        var level = h.getLevel();
        level.removeBlockEntity(pos);
        var cache = new RuinCacheBlockEntity(pos, level.getBlockState(pos));
        level.setBlockEntity(cache);
        cache.setRuin("sunken_reactor");
        return cache;
    }

    private static Item rewardItem(String id) {
        return BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(id)).orElseThrow();
    }

    // Collect only the independently rolled death drops before touching the cache.
    private static void checkDirectLoot(GameTestHelper h, Chamber room, int rolls) {
        var level = h.getLevel();
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(room.home()).inflate(40));
        var chapter = rewardItem("ergosphere_chapter");
        var matter = rewardItem("exotic_matter");
        var condensate = rewardItem("hawking_condensate");
        int first = 0, second = 0, third = 0;
        for (var drop : drops) {
            var stack = drop.getItem();
            h.assertTrue(drop.position().distanceTo(Vec3.atBottomCenterOf(room.home().above()).add(0, .2, 0)) < .01,
                    "Death reward missed the protected drop position");
            if (stack.is(chapter)) first += stack.getCount();
            else if (stack.is(matter)) second += stack.getCount();
            else if (stack.is(condensate)) third += stack.getCount();
            else h.assertTrue(false, "Unexpected direct drop");
        }
        h.assertTrue(first == rolls && second >= 4 * rolls && second <= 6 * rolls
                && third >= 2 * rolls && third <= 3 * rolls, "Incorrect direct loot roll count or range");
        // The unchanged vault-transfer checks below must see only the original cache contents.
        drops.forEach(ItemEntity::discard);
    }

    private static void checkNoLooseRewards(GameTestHelper h, Chamber room) {
        var area = new AABB(room.home()).inflate(40);
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, area).isEmpty()
                && h.getLevel().getEntitiesOfClass(ExperienceOrb.class, area).isEmpty(),
                "Loose reward outside the ordinary death payment");
    }

    private static void finishFight(GameTestHelper h, Chamber room, ErgosphereLeviathan actor,
                                    boolean delayVault, int rolls, Chamber partner) {
        int initialXp = room.player().totalExperience;
        int partnerXp = partner == null ? 0 : partner.player().totalExperience;
        int share = 2000 * rolls / (partner == null ? 1 : 2);
        Runnable checkXp = () -> h.assertTrue(room.player().totalExperience == initialXp + share
                && (partner == null || partner.player().totalExperience == partnerXp + share),
                "Incorrect ordinary XP total, recipient split or duplicate payment");
        var level = h.getLevel();
        var core = room.core();
        var vault = (RuinCacheBlockEntity) level.getBlockEntity(room.vault());
        var saved = vault.saveWithoutMetadata(level.registryAccess());
        if (delayVault) checkUnarmoredBody(h, actor);
        h.assertTrue(actor.form() == 2 && hit(h, room, actor), "Skeletal form did not take an ordinary hit");
        checkFloor(h, actor, 1F / 3);
        int start = actor.tickCount;
        var sequence = h.startSequence();
        atTick(h, sequence, actor, start + 1, ErgosphereLeviathan.SUBMERGE, 2, room);
        atTick(h, sequence, actor, start + 50, ErgosphereLeviathan.SUBMERGE, 2, room);
        atTick(h, sequence, actor, start + 51, ErgosphereLeviathan.ASCEND, 2, room);
        atTick(h, sequence, actor, start + 85, ErgosphereLeviathan.ASCEND, 2, room);
        atTick(h, sequence, actor, start + 86, ErgosphereLeviathan.ASCEND, 3, room);
        atTick(h, sequence, actor, start + 130, ErgosphereLeviathan.ASCEND, 3, room);
        atTick(h, sequence, actor, start + 131, ErgosphereLeviathan.SWIM, 3, room);
        sequence.thenExecute(() -> {
            h.assertTrue(actor.rewardParticipants() == rolls && !actor.hurt(level.damageSources().genericKill(), 100_000)
                    && actor.isAlive() && vault.isSealed(), "Bypass or late arrival changed victory eligibility");
            if (delayVault) {
                checkUnarmoredBody(h, actor);
                replaceVault(h, room.vault());
            }
            checkNoLooseRewards(h, room);
            h.assertTrue(room.player().totalExperience == initialXp
                    && (partner == null || partner.player().totalExperience == partnerXp),
                    "Early XP before defeat");
            boolean lethal = delayVault
                    ? actor.segment(11).hurt(level.damageSources().playerAttack(room.player()), 100_000)
                    : hit(h, room, actor);
            h.assertTrue(lethal && actor.isDeadOrDying(), "Last ordinary hit did not kill the wyrm");
            checkDirectLoot(h, room, rolls);
            checkXp.run();
            actor.die(level.damageSources().playerAttack(room.player()));
            core.onBossDefeated(level, actor);
            checkNoLooseRewards(h, room);
            checkXp.run();
            if (delayVault) {
                var pending = core.saveWithoutMetadata(level.registryAccess());
                h.assertTrue(pending.getBoolean("fabric_pending_victory")
                        && ((RuinCacheBlockEntity) level.getBlockEntity(room.vault())).isSealed(),
                        "Defeat opened a substitute or lost the pending victory");
                core.loadWithComponents(pending, level.registryAccess());
            }
        }).thenIdle(3).thenExecute(() -> {
            if (delayVault) {
                h.assertTrue(actor.getUUID().equals(core.encounterId())
                        && ((RuinCacheBlockEntity) level.getBlockEntity(room.vault())).isSealed(),
                        "Reload released a substitute cache");
                replaceVault(h, room.vault()).loadWithComponents(saved, level.registryAccess());
            }
        }).thenWaitUntil(() -> h.assertTrue(!((RuinCacheBlockEntity) level.getBlockEntity(room.vault())).isSealed(),
                "Original vault was never released")).thenExecute(() -> {
            var original = (RuinCacheBlockEntity) level.getBlockEntity(room.vault());
            h.assertTrue(core.encounterId() == null && original.saveWithoutMetadata(level.registryAccess()).equals(saved)
                    && ((RuinCacheBlockEntity) level.getBlockEntity(room.spare())).isSealed(),
                    "Defeat rerolled the cache, left an encounter or opened the decoy");
            var player = room.player();
            player.setPos(room.vault().getX() + 0.5, room.vault().getY(), room.vault().getZ() + 2.5);
            for (int attempt = 0; attempt < 2; attempt++) {
                core.onBossDefeated(level, actor);
                RuinCaches.CACHE.useWithoutItem(original.getBlockState(), level, room.vault(), player,
                        new BlockHitResult(Vec3.atCenterOf(room.vault()), Direction.SOUTH, room.vault(), false));
                h.assertTrue(player.containerMenu != player.inventoryMenu && original.stillValid(player),
                        "Released vault failed to open for Survival");
                for (int i = 0; i < original.getContainerSize(); i++) player.containerMenu.quickMoveStack(player, i);
                player.closeContainer();
            }
            var expected = new RuinCacheBlockEntity(room.vault(), original.getBlockState());
            expected.loadWithComponents(saved, level.registryAccess());
            for (String id : new String[]{"exotic_matter", "jet_condensate", "hawking_condensate", "overclock_chip", "crystal_memory"}) {
                h.assertTrue(player.getInventory().countItem(BuiltInRegistries.ITEM.get(SinguloFabric.id(id))) == count(expected, id),
                        "Wrong inventory transfer for " + id);
            }
            var area = new AABB(room.home()).inflate(40);
            h.assertTrue(original.isEmpty() && level.getEntitiesOfClass(ItemEntity.class, area).isEmpty()
                    && level.getEntitiesOfClass(ExperienceOrb.class, area).isEmpty(), "Unexpected extra reward");
            System.out.println("SINGULO_SUNKEN_DEFEAT " + PHASE + " delayed=" + delayVault + " " + actor.getUUID());
        }).thenIdle(120).thenExecute(() -> {
            h.assertTrue(actor.isRemoved() && core.encounterId() == null
                    && ((RuinCacheBlockEntity) level.getBlockEntity(room.vault())).isEmpty(),
                    "Death replayed a reward or failed to end");
            checkNoLooseRewards(h, room);
            checkXp.run();
            if (partner != null) partner.disconnect(h);
            room.close(h);
        }).thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 700)
    public void sunkenOrdinaryHeadDamageReleasesOnlyTheBoundVaultOnce(GameTestHelper h) {
        var level = h.getLevel();
        var home = new BlockPos(97_064, level.getMinBuildHeight() + 12, -96_504);
        boolean resume = PHASE.equals("reopen");
        var room = chamber(h, home, "leviathan-fight", resume);
        var core = room.core();
        if (resume) {
            h.runAfterDelay(30, () -> {
                var vault = (RuinCacheBlockEntity) level.getBlockEntity(room.vault());
                h.assertTrue(core.encounterId() == null && room.vault().equals(core.linkedVault()) && !vault.isSealed()
                        && vault.isEmpty() && vault.saveWithoutMetadata(level.registryAccess()).getLong("emptied_at") >= 0
                        && ((RuinCacheBlockEntity) level.getBlockEntity(room.spare())).isSealed()
                        && level.getEntitiesOfClass(ErgosphereLeviathan.class, new AABB(home).inflate(40)).isEmpty(),
                        "Consumed vault or completed encounter replayed after restart");
                checkNoLooseRewards(h, room);
                room.close(h);
                h.succeed();
            });
            return;
        }
        h.startSequence().thenIdle(15).thenExecute(() -> room.openRelay(h))
            .thenWaitUntil(() -> h.assertTrue(core.activeLeviathan(level) != null, "Missing encounter"))
            .thenExecute(() -> {
                var actor = core.activeLeviathan(level);
                h.assertTrue(!hit(h, room, actor)
                        && !actor.segment(11).hurt(level.damageSources().playerAttack(room.player()), 100_000),
                        "Emerging actor took damage");
            })
            .thenWaitUntil(() -> h.assertTrue(core.activeLeviathan(level).emergeTicks() == 0, "Still emerging"))
            .thenExecute(() -> {
                var actor = core.activeLeviathan(level);
                var late = chamber(h, home, "leviathan-late", true);
                late.player().setPos(home.getX() + 3.5, home.getY() + 1, home.getZ() + .5);
                h.startSequence().thenWaitUntil(() -> h.assertTrue(actor.participants() == 2, "Missing late challenger"))
                    .thenExecute(() -> {
                        h.assertTrue(actor.rewardParticipants() == 1, "Late entrant multiplied the roll");
                        // The late player shares XP but must not multiply the loot or XP budget.
                        molt(h, room, actor, () -> finishFight(h, room, actor, false, 1, late));
                    });
            });
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 700)
    public void sunkenTwoStartersReceiveTwoOrdinaryRolls(GameTestHelper h) {
        var room = chamber(h, 632, "sunken-pair-a");
        var partner = chamber(h, room.home(), "sunken-pair-b", true);
        partner.player().setPos(room.home().getX() + 3.5, room.home().getY() + 1, room.home().getZ() + .5);
        h.assertTrue(BossScaling.lootRolls(7) == 6 && BossScaling.xp(2000, 7) == 12000,
                "Original default reward cap changed");
        h.startSequence().thenIdle(15).thenExecute(() -> room.openRelay(h)).thenWaitUntil(() -> {
            var actor = room.core().activeLeviathan(h.getLevel());
            h.assertTrue(actor != null && actor.emergeTicks() == 0, "Waiting for two starters");
        }).thenExecute(() -> {
            var actor = room.core().activeLeviathan(h.getLevel());
            h.assertTrue(actor.rewardParticipants() == 2, "Missing second starter");
            molt(h, room, actor, () -> finishFight(h, room, actor, false, 2, partner));
        });
    }

    private static void checkParts(GameTestHelper h, ErgosphereLeviathan actor) {
        h.assertTrue(actor.hasTrail() && ErgosphereLeviathan.SEGMENTS == 12, "Missing twelve-part trail");
        for (int i = 0; i < 12; i++) {
            var part = actor.segment(i);
            double width = 2 * (1.15 - 0.62 * i / 11);
            var center = actor.alongTrail(1.9 + 1.7 * i);
            h.assertTrue(part.index == i && part.is(actor) && part.isPickable() && !part.shouldBeSaved()
                    && h.getLevel().getEntity(part.getId()) == null && Math.abs(part.getBbWidth() - width) < 0.0001
                    && Math.abs(part.getBbHeight() - width) < 0.0001
                    && part.getBoundingBox().getCenter().distanceTo(center) < 0.0001,
                    "Incorrect or independently tracked segment " + i);
        }
    }

    private static void checkUnarmoredBody(GameTestHelper h, ErgosphereLeviathan actor) {
        float before = actor.getHealth();
        h.assertTrue(actor.segment(4).hurt(h.getLevel().damageSources().magic(), 10)
                && Math.abs(before - actor.getHealth() - 9) < 0.01,
                "Skeletal or wyrm body did not forward 90% of pre-armor damage");
    }

    private record Shot(Arrow arrow, float before, Vec3 center) {}

    private static Shot shoot(GameTestHelper h, Chamber room, int index) {
        var level = h.getLevel();
        var actor = room.core().activeLeviathan(level);
        var target = actor.segment(index);
        var center = target.getBoundingBox().getCenter();
        var player = room.player();
        player.setPos(center.x, center.y + 3.1 - player.getEyeHeight(), center.z);
        var arrow = new Arrow(level, player, new ItemStack(Items.ARROW), null);
        arrow.setDeltaMovement(0, -3, 0);
        var start = arrow.position();
        var end = start.add(arrow.getDeltaMovement());
        var area = arrow.getBoundingBox().expandTowards(arrow.getDeltaMovement()).inflate(1);
        var pick = ProjectileUtil.getEntityHitResult(level, arrow, start, end, area,
                e -> e != player && e.canBeHitByProjectile());
        h.assertTrue(pick != null && pick.getEntity() == target
                && actor.getBoundingBox().inflate(0.3).clip(start, end).isEmpty()
                && ProjectileUtil.getEntityHitResult(level, arrow, start, end, area, e -> false) == null
                && ProjectileUtil.getEntityHitResult(level, arrow, start, start.add(0, -0.5, 0), area,
                        e -> e == target) == null, "Wrong box, predicate or ray length for arrow " + index);
        h.assertTrue(level.addFreshEntity(arrow), "Could not launch player arrow");
        return new Shot(arrow, actor.getHealth(), center);
    }

    private static void checkShot(GameTestHelper h, Chamber room, Shot shot, int index, double factor) {
        var actor = room.core().activeLeviathan(h.getLevel());
        // A noncritical vanilla arrow moving three blocks per tick deals six points before scaling and armor.
        double raw = 6 * factor;
        double expected = raw * (1 - (10 - raw / 2) / 25);
        var source = actor.getLastDamageSource();
        h.assertTrue(shot.arrow().isRemoved() && source != null && source.getDirectEntity() == shot.arrow()
                && source.getEntity() == room.player() && Math.abs(shot.before() - actor.getHealth() - expected) < 0.01
                && actor.segment(index).getBoundingBox().getCenter().distanceTo(shot.center()) > 0.01,
                "Moving segment " + index + " took " + (shot.before() - actor.getHealth()) + " instead of " + expected);
        room.enter();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 390)
    public void sunkenArrowFindsTheBodyAndSharesTheHeadDamageWindow(GameTestHelper h) {
        var room = chamber(h, -376, "leviathan-arrow");
        var level = h.getLevel();
        var core = room.core();
        var shot = new java.util.concurrent.atomic.AtomicReference<Shot>();
        h.startSequence().thenIdle(15).thenExecute(() -> room.openRelay(h))
            .thenWaitUntil(() -> h.assertTrue(core.activeLeviathan(level) != null
                    && core.activeLeviathan(level).emergeTicks() == 0, "Waiting for real emergence"))
            .thenIdle(20).thenExecute(() -> {
                var actor = core.activeLeviathan(level);
                checkParts(h, actor);
                var blocked = shoot(h, room, 4);
                shot.set(blocked);
                var wall = BlockPos.containing(blocked.center().add(0, 1.5, 0));
                h.assertTrue(level.getBlockState(wall).isAir(), "Need a clear arrow path");
                level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            }).thenIdle(2).thenExecute(() -> {
                var blocked = shot.get();
                h.assertTrue(core.activeLeviathan(level).getHealth() == blocked.before()
                        && !blocked.arrow().isRemoved(), "Arrow passed through a solid block");
                blocked.arrow().discard();
                level.setBlockAndUpdate(BlockPos.containing(blocked.center().add(0, 1.5, 0)), Blocks.AIR.defaultBlockState());
                shot.set(shoot(h, room, 4));
            }).thenIdle(2).thenExecute(() -> {
                checkShot(h, room, shot.get(), 4, 0.6);
                var actor = core.activeLeviathan(level);
                var attack = level.damageSources().playerAttack(room.player());
                h.assertTrue(!actor.hurt(attack, 3) && !actor.segment(11).hurt(attack, 2),
                        "Head or tail bypassed the arrow owner's immunity window");
            }).thenIdle(12).thenExecute(() -> shot.set(shoot(h, room, 11)))
            .thenIdle(2).thenExecute(() -> checkShot(h, room, shot.get(), 11, 1.6))
            .thenIdle(12).thenExecute(() -> checkWindows(h, room));
    }

    private static void checkWindows(GameTestHelper h, Chamber room) {
        var level = h.getLevel();
        var actor = room.core().activeLeviathan(level);
        var body = actor.segment(4);
        var tail = actor.segment(11);
        var attack = level.damageSources().playerAttack(room.player());
        var magic = level.damageSources().magic();
        float health = actor.getHealth();
        h.assertTrue(body.hurt(magic, 10) && Math.abs(health - actor.getHealth() - 6) < 0.01,
                "Armored body did not forward 60% before armor");
        health = actor.getHealth();
        h.assertTrue(body.hurt(attack, 10) && !actor.hurt(attack, 6) && tail.hurt(attack, 10)
                && Math.abs(health - actor.getHealth() - (6 * 0.72 + 10 * 0.8)) < 0.01,
                "Stronger tail hit did not apply only the difference in the shared window");
        var other = chamber(h, room.home(), "leviathan-other", true);
        h.assertTrue(body.hurt(level.damageSources().playerAttack(other.player()), 10),
                "A second Survival player inherited the first player's window");
        other.disconnect(h);
        int start = actor.tickCount;
        h.startSequence().thenWaitUntil(() -> h.assertTrue(actor.tickCount >= start + 9, "Waiting for tick nine"))
            .thenExecute(() -> h.assertTrue(actor.tickCount == start + 9 && !tail.hurt(attack, 10),
                    "Equal hit landed before tick ten"))
            .thenIdle(1).thenExecute(() -> {
                h.assertTrue(actor.tickCount == start + 10 && tail.hurt(attack, 10), "Tail failed to reopen at tick ten");
                h.assertTrue(actor.isAlive() && room.core().activeLeviathan(level) == actor
                        && ((RuinCacheBlockEntity) level.getBlockEntity(room.vault())).isSealed()
                        && ((RuinCacheBlockEntity) level.getBlockEntity(room.spare())).isSealed(),
                        "Part hits opened a vault early");
                room.close(h);
                h.assertTrue(!tail.hurt(magic, 100_000), "Detached segment still accepted damage");
            }).thenSucceed();
    }

    private static ListTag coord(int x,int y,int z) {
        var t=new ListTag(); t.add(IntTag.valueOf(x)); t.add(IntTag.valueOf(y)); t.add(IntTag.valueOf(z)); return t;
    }
}
