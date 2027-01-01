package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.CultureRestoration;
import io.github.genichimaruo.singulo.fabric.RuinCaches;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Server-only original encounter, independent of structure registration and natural placement. */
public final class CultureGameTests implements ModInitializer, FabricGameTest {
    static EntityType<GravityDebris> DEBRIS;
    private static final String PHASE = System.getProperty("singulo.fabric.persistencePhase", "standard");

    @Override public void onInitialize() {
        var id = SinguloFabric.id("gravity_remnant");
        var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, id, EntityType.Builder.of(GravityRemnant::new, MobCategory.MONSTER)
                .sized(1.8F, 1.8F).clientTrackingRange(10).fireImmune().build(id.toString()));
        FabricDefaultAttributeRegistry.register(type, GravityRemnant.createAttributes());
        GuardianCoreBlockEntity.cultureType = type;
        GuardianCoreBlockEntity.tankFactory = CultureTank::new;
        var debris = SinguloFabric.id("gravity_debris");
        DEBRIS = Registry.register(BuiltInRegistries.ENTITY_TYPE, debris, EntityType.Builder.<GravityDebris>of(
                GravityDebris::new, MobCategory.MISC).sized(0.6F, 0.6F).clientTrackingRange(6).updateInterval(2).build(debris.toString()));
        Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("culture_data"), new SinguloItem(new Item.Properties(), 3, false));
        for (var cue : List.of("gravity_remnant.emerge", "gravity_remnant.slam", "gravity_remnant.debris_launch",
                "gravity_remnant.shell_regrow", "gravity_remnant.lift", "gravity_remnant.death_collapse",
                "gravity_remnant.pulse", "gravity_remnant.death_implode", "gravity_remnant.hurt", "gravity_debris.impact",
                "containment_tank.crack", "containment_tank.shatter")) {
            var key = SinguloFabric.id(cue);
            if (!BuiltInRegistries.SOUND_EVENT.containsKey(key))
                Registry.register(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(key));
        }
    }

    static SoundEvent sound(String path) { return BuiltInRegistries.SOUND_EVENT.getOptional(SinguloFabric.id(path)).orElseThrow(); }
    static Block block(String path) { return BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id(path)).orElseThrow(); }
    private static Item item(String path) { return BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(path)).orElseThrow(); }

    @GameTest(template = "singulo:jet_forge_bay", timeoutTicks = 29_000)
    public void cultureGuardianUnsealsAndRestoresOnce(GameTestHelper h) {
        new Arena(h).run();
    }

    private static final class Arena {
        final GameTestHelper h;
        final ServerLevel level;
        final BlockPos home, vault, spare, glass, barrel;
        final Item degraded = item("degraded_time_crystal_seed");
        ServerPlayer player;
        Tag rolled;
        GravityRemnant boss;
        int quantity, pressureLeft;
        long downstreamStart;

        Arena(GameTestHelper h) {
            this.h = h;
            level = h.getLevel();
            // A single persistent chunk outside the framework's cleared test rooms.
            home = new BlockPos(12_700_002, level.getMinBuildHeight() + 8, 12_700_008);
            vault = home.offset(10, 2, 0); // tools/ruins.py, core at y=0
            spare = home.offset(11, 2, 2);
            glass = home.offset(2, 3, 0);
            barrel = home.offset(12, 1, -3);
        }

        GuardianCoreBlockEntity core() { return (GuardianCoreBlockEntity) level.getBlockEntity(home); }
        RuinCacheBlockEntity cache(BlockPos at) { return (RuinCacheBlockEntity) level.getBlockEntity(at); }
        CompoundTag snapshot(BlockPos at) { return level.getBlockEntity(at).saveWithoutMetadata(level.registryAccess()); }

        void reload(BlockPos at) {
            var saved = snapshot(at);
            var state = level.getBlockState(at);
            level.removeBlockEntity(at);
            var next = ((EntityBlock) state.getBlock()).newBlockEntity(at, state);
            level.setBlockEntity(next);
            next.loadWithComponents(saved, level.registryAccess());
            h.assertTrue(saved.equals(snapshot(at)), "Reload changed " + at);
        }

        void build() {
            for (int x = -2; x <= 13; x++) for (int z = -5; z <= 5; z++)
                level.setBlockAndUpdate(home.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(home, GuardianCoreBlockEntity.BLOCK.defaultBlockState());
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                if (x*x + z*z < 3 || x*x + z*z > 6) continue;
                for (int y = 2; y <= 8; y++) level.setBlockAndUpdate(home.offset(x, y, z), Blocks.PURPLE_STAINED_GLASS.defaultBlockState());
            }
            for (var at : List.of(vault, spare)) {
                level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(at, RuinCaches.CACHE.defaultBlockState().setValue(RuinCacheBlock.SEALED, true));
                cache(at).setRuin("culture_facility");
            }
        }

        void join() {
            var profile = new GameProfile(UUID.randomUUID(), "culture-player");
            var cookie = CommonListenerCookie.createInitial(profile, false);
            player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            approachVault();
        }

        void approachVault() { player.setPos(vault.getX() + 1.5, vault.getY(), vault.getZ() + 0.5); }

        void use(boolean allowed) {
            var container = cache(vault);
            h.assertTrue(player.canInteractWithBlock(vault, 1) && RuinBoss.challenger(player), "Vault challenger out of reach");
            ((RuinCacheBlock) RuinCaches.CACHE).useWithoutItem(container.getBlockState(), level, vault, player,
                    new BlockHitResult(Vec3.atCenterOf(vault), Direction.EAST, vault, false));
            h.assertTrue(container.isSealed() != allowed && container.stillValid(player) == allowed
                    && (player.containerMenu != player.inventoryMenu) == allowed, "Unexpected vault access");
        }

        int drops(String path) {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(home).inflate(3)).stream()
                    .map(ItemEntity::getItem).filter(s -> s.is(item(path))).mapToInt(ItemStack::getCount).sum();
        }

        Container stock() { return (Container) level.getBlockEntity(barrel); }

        // Move the dropped stacks themselves through a Survival inventory to a saved vanilla barrel.
        void collect() {
            var inv = player.getInventory();
            var nucleus = item("degenerate_nucleus");
            var pressure = item("pressure_crystal");
            int crystals = drops("pressure_crystal");
            h.assertTrue(crystals >= 2 && crystals <= 4 && inv.countItem(nucleus) == 0 && inv.countItem(pressure) == 0,
                    "Unexpected stock before pickup");
            player.setPos(home.getX() + .5, home.getY() + 1, home.getZ() + .5);
            for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(home).inflate(3))) {
                if (drop.getItem().is(nucleus) || drop.getItem().is(pressure)) drop.playerTouch(player);
            }
            h.assertTrue(inv.countItem(nucleus) == 3 && inv.countItem(pressure) == crystals
                    && level.isEmptyBlock(barrel) && level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState()),
                    "Direct rewards did not reach the player");
            for (int i = 0; i < inv.getContainerSize(); i++) {
                var stack = inv.getItem(i);
                if (stack.is(nucleus) || stack.is(pressure)) {
                    int slot = stack.is(nucleus) ? 0 : 1;
                    h.assertTrue(stock().getItem(slot).isEmpty(), "Unexpected second reward stack");
                    stock().setItem(slot, inv.removeItem(i, stack.getCount()));
                }
            }
            approachVault();
            h.assertTrue(inv.countItem(nucleus) == 0 && inv.countItem(pressure) == 0 && stock().countItem(nucleus) == 3
                    && stock().countItem(pressure) == crystals, "Rewards duplicated in transit");
        }

        ItemStack withdraw(int slot, String path, int amount) {
            var stack = stock().removeItem(slot, amount);
            h.assertTrue(stack.is(item(path)) && stack.getCount() == amount && stack.getComponentsPatch().isEmpty(),
                    "Missing original " + path);
            return stack;
        }

        void checkRoll() {
            var c = cache(vault);
            quantity = c.countItem(degraded);
            int data = c.countItem(item("culture_data")), memory = c.countItem(item("crystal_memory"));
            h.assertTrue(quantity >= 8 && quantity <= 12 && data >= 2 && data <= 3 && memory >= 2 && memory <= 3,
                    "Original vault pools missing or altered: " + quantity + "/" + data + "/" + memory);
        }

        void encounter(GameTestSequence seq) {
            seq.thenExecute(() -> {
                build();
                join();
                use(false);
                checkRoll();
                rolled = snapshot(vault).get("Items");
            }).thenIdle(12).thenExecute(() -> {
                h.assertTrue(core().encounterId() == null, "Outside challenger awakened the guardian");
                player.setPos(home.getX() + 0.5, home.getY() + 1, home.getZ() + 4.5);
            }).thenWaitUntil(() -> h.assertTrue(core().encounterId() != null && level.getEntity(core().encounterId()) instanceof GravityRemnant,
                    "Core did not wake the real guardian")).thenExecute(() -> {
                boss = (GravityRemnant) level.getEntity(core().encounterId());
                h.assertTrue(vault.equals(core().linkedVault()) && boss.emergeTicks() > 0
                        && !boss.hurt(level.damageSources().playerAttack(player), 100_000), "Emergence was not protected");
                // A different real boss dies at the same anchor. It never owned this core.
                var other = EchoEncounter.TYPE.create(level);
                other.awaken(home);
                other.moveTo(home.getX() + 0.5, home.getY() + 1, home.getZ() - 3.5, 0, 0);
                h.assertTrue(level.addFreshEntity(other) && other.hurt(level.damageSources().playerAttack(player), 100_000)
                        && other.isDeadOrDying() && cache(vault).isSealed() && boss.getUUID().equals(core().encounterId()),
                        "Unrelated death released the vault");
            }).thenWaitUntil(() -> h.assertTrue(level.getBlockState(glass).is(block("broken_ruin_glass")), "Tank did not crack"))
            .thenExecute(() -> {
                reload(home);
                reload(vault);
                approachVault();
                use(false);
                h.assertTrue(boss.getUUID().equals(core().encounterId()) && vault.equals(core().linkedVault())
                        && rolled.equals(snapshot(vault).get("Items")), "Lost live owner or rerolled sealed loot");
            }).thenWaitUntil(() -> h.assertTrue(boss.emergeTicks() == 0 && boss.shell() == 8
                    && level.isEmptyBlock(glass), "Incomplete tank emergence")).thenExecute(() -> {
                player.setGameMode(GameType.CREATIVE);
                boss.skipResetGrace(); // Shorten only the existing grace period. The real challenger check must reset it.
            }).thenWaitUntil(() -> h.assertTrue(boss.isRemoved() && core().encounterId() == null, "No abandonment reset"))
            .thenExecute(() -> {
                h.assertTrue(level.getBlockState(glass).is(Blocks.PURPLE_STAINED_GLASS) && cache(vault).isSealed()
                        && drops("degenerate_nucleus") == 0 && rolled.equals(snapshot(vault).get("Items")), "Abandonment rewarded or rerolled");
                player.setGameMode(GameType.SURVIVAL);
                player.setPos(home.getX() + 0.5, home.getY() + 1, home.getZ() + 4.5);
            }).thenWaitUntil(() -> h.assertTrue(core().encounterId() != null
                    && level.getEntity(core().encounterId()) instanceof GravityRemnant next && next != boss
                    && next.emergeTicks() == 0 && next.shell() == 8 && level.isEmptyBlock(glass), "Second emergence"))
            .thenExecute(() -> {
                boss = (GravityRemnant) level.getEntity(core().encounterId());
                h.assertTrue(cache(vault).isSealed() && drops("degenerate_nucleus") == 0 && boss.rewardParticipants() == 1,
                        "Early victory or incorrect party");
                player.setPos(home.getX() + 0.5, home.getY() + 1, home.getZ() + 3.5);
                h.assertTrue(boss.hurt(level.damageSources().playerAttack(player), 100_000) && boss.isDeadOrDying(),
                        "Emerged guardian rejected real player damage");
                int crystals = drops("pressure_crystal");
                h.assertTrue(drops("degenerate_nucleus") == 3 && crystals >= 2 && crystals <= 4,
                        "Unexpected single participant direct loot: " + drops("degenerate_nucleus") + "/" + crystals);
                approachVault();
            }).thenWaitUntil(() -> h.assertTrue(level.getEntity(boss.getUUID()) == null, "Dead actor not removed"))
            .thenExecute(() -> {
                verifyVictory();
                h.assertTrue(rolled.equals(snapshot(vault).get("Items")) && drops("degenerate_nucleus") == 3,
                        "Victory rerolled the vault or repeated the direct drop");
                collect();
                System.out.println("SINGULO_CULTURE_VICTORY_OK " + PHASE + " sealed wrong-actor tank reload reset drops vault=" + quantity);
            });
        }

        void verifyVictory() {
            h.assertTrue(vault.equals(core().linkedVault()) && core().encounterId() == null && !cache(vault).isSealed()
                    && cache(spare).isSealed() && level.getEntitiesOfClass(GravityRemnant.class, new AABB(home).inflate(12)).isEmpty(),
                    "Wrong vault released or guardian returned");
        }

        // An independent comparison only. Never hydrate a block from this side file.
        void compareSnapshot() {
            var file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("singulo-culture.nbt");
            var current = new CompoundTag();
            h.assertTrue(drops("degenerate_nucleus") == 0 && drops("pressure_crystal") == 0,
                    "Ground rewards survived pickup");
            current.put("stock", snapshot(barrel));
            current.put("collector", snapshot(collector()));
            current.put("cooler", snapshot(CultureRestoration.coolerSite(collector())));
            current.put("core", snapshot(home));
            current.put("vault", snapshot(vault));
            current.put("spare", snapshot(spare));
            try {
                if (PHASE.equals("seed")) {
                    try (var out = new DataOutputStream(Files.newOutputStream(file))) { NbtIo.write(current, out); }
                } else if (PHASE.equals("reopen")) {
                    try (var in = new DataInputStream(Files.newInputStream(file))) {
                        h.assertTrue(current.equals(NbtIo.read(in, NbtAccounter.create(1L << 20))), "Victory changed across server restart");
                    }
                }
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }

        ItemStack claim() {
            verifyVictory();
            checkRoll();
            approachVault();
            use(true);
            var c = cache(vault);
            h.assertTrue(c.countItem(degraded) == quantity, "Opening changed the persisted roll");
            for (int i = 0; i < c.getContainerSize(); i++)
                if (c.getItem(i).is(degraded)) player.containerMenu.quickMoveStack(player, i);
            player.closeContainer();
            var inv = player.getInventory();
            h.assertTrue(inv.countItem(degraded) == quantity && c.countItem(degraded) == 0, "Incomplete transfer");
            reload(vault);
            var after = snapshot(vault);
            use(true);
            player.closeContainer();
            h.assertTrue(after.equals(snapshot(vault)) && inv.countItem(degraded) == quantity, "Vault rerolled on reopen");
            for (int i = 0; i < inv.getContainerSize(); i++)
                if (inv.getItem(i).is(degraded)) return inv.removeItem(i, 1);
            throw new AssertionError("No seed transferred");
        }

        // Outside the tank, chest interaction and entry radius, within the same persistent chunk.
        BlockPos collector() { return home.offset(12, 1, 5); }

        void run() {
            int cx = home.getX() >> 4, cz = home.getZ() >> 4;
            level.setChunkForced(cx, cz, true);
            level.getChunk(cx, cz);
            var seq = h.startSequence();
            seq.thenWaitUntil(() -> h.assertTrue(level.areEntitiesLoaded(ChunkPos.asLong(home))
                    && level.isPositionEntityTicking(home), "Arena not ticking"));
            if (PHASE.equals("reopen")) seq.thenExecute(() -> {
                compareSnapshot();
                join();
            });
            else {
                encounter(seq);
                CultureRestoration.prepare(h, seq, collector(), this::stock);
                seq.thenExecute(() -> {
                    h.assertTrue(h.getTick() <= 7_000, "Upstream batch exceeded its tick budget");
                    compareSnapshot();
                });
            }
            if (!PHASE.equals("seed")) {
                seq.thenExecute(() -> {
                    downstreamStart = h.getTick();
                    pressureLeft = stock().countItem(item("pressure_crystal")) - 2;
                });
                CultureRestoration.append(h, seq, collector(), this::stock, this::claim,
                        () -> withdraw(0, "degenerate_nucleus", 1));
                seq.thenExecute(() -> {
                    verifyVictory();
                    h.assertTrue(player.getInventory().countItem(degraded) == quantity - 1 && cache(vault).countItem(degraded) == 0,
                            "Seed duplicated after restoration");
                    reload(barrel);
                    h.assertTrue(h.getTick() - downstreamStart <= 22_000, "Original downstream tick budget exceeded");
                    CultureRestoration.verifySpent(h, stock(), collector());
                    h.assertTrue(stock().countItem(item("degenerate_nucleus")) == 1
                            && stock().countItem(item("pressure_crystal")) == pressureLeft
                            && drops("degenerate_nucleus") == 0 && drops("pressure_crystal") == 0
                            && player.getInventory().countItem(item("degenerate_nucleus")) == 0,
                            "Two boards must spend exactly two of the three saved nuclei");
                    System.out.println("SINGULO_CULTURE_INGOT_OK " + PHASE + " nuclei=3 spent=2 left=1 seed_left=7 ingot=1");
                    System.out.println("SINGULO_CULTURE_RESTORE_OK " + PHASE + " claim=" + quantity + " paid=24000000 uses=8");
                });
            }
            seq.thenExecute(() -> {
                level.getServer().getPlayerList().remove(player);
                level.setChunkForced(cx, cz, false);
            }).thenSucceed();
        }
    }
}
