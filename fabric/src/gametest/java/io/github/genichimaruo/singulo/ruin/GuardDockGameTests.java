package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.github.genichimaruo.singulo.drone.DroneKind;
import io.github.genichimaruo.singulo.fabric.DockMaterials;
import io.github.genichimaruo.singulo.fabric.FacilityEntities;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

public final class GuardDockGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(3, 1, 3);

    @GameTest(template = EMPTY_STRUCTURE)
    public void dockCraftsOriginalKitAndKeepsMemoryTiers(GameTestHelper h) {
        var level = h.getLevel();
        var copper = new ItemStack(Items.COPPER_INGOT);
        var plate = stack("steel_plate");
        var grid = CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, plate, ItemStack.EMPTY,
                copper, stack("basic_circuit"), copper, ItemStack.EMPTY, new ItemStack(Items.REDSTONE), ItemStack.EMPTY));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        var output = recipe.value().assemble(grid, level.registryAccess());
        h.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/android_repair_kit"))
                && output.is(stack("android_repair_kit").getItem()) && output.getCount() == 4,
                "Original repair-kit recipe/result not registered");
        var random = RandomSource.create(7);
        var expected = List.of(EnumSet.of(DroneKind.ROTOR), EnumSet.of(DroneKind.ROTOR, DroneKind.JET), EnumSet.allOf(DroneKind.class));
        for (int tier = 1; tier <= 3; tier++) {
            var got = EnumSet.noneOf(DroneKind.class);
            for (int i = 0; i < 100; i++) got.add(DroneKind.rollMemory(tier, random));
            h.assertTrue(got.equals(expected.get(tier - 1)), "Incorrect memory availability for dock tier " + tier);
        }
        for (DroneKind kind : DroneKind.values()) {
            h.assertTrue(DroneKind.ofMemory(stack(kind.memoryId)) == kind, "Incorrect registered memory for " + kind);
        }
        h.assertTrue(DroneKind.memoryChance(1) == .4F && DroneKind.memoryChance(2) == .35F
                && DroneKind.memoryChance(3) == .25F, "Original memory drop chances changed");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void dockRetainsUnloadedWaveAndSingleKillReward(GameTestHelper h) {
        var level = h.getLevel();
        var dock = place(h);
        var player = testPlayer(h);
        BlockPos home = dock.getBlockPos();
        player.setPos(home.getX() + 2, home.getY(), home.getZ());
        dock.setMemoryChanceForTest(1);
        player.setGameMode(GameType.CREATIVE);
        dock.tick(level);
        h.assertTrue(dock.aliveDrones() == 0, "Creative visitor triggered a wave");
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(home.getX() + 18, home.getY(), home.getZ());
        dock.tick(level);
        h.assertTrue(dock.aliveDrones() == 0, "Distant visitor triggered a wave");
        player.setPos(home.getX() + 2, home.getY(), home.getZ());
        dock.tick(level);
        var wave = guards(h);
        h.assertTrue(wave.size() == 2 && wave.stream().allMatch(d -> d.tier() == 1 && d.facilitySpawned()
                && d.getRestrictCenter().equals(dock.getBlockPos())), "Original tier-one wave was not created");
        var paused = wave.getFirst();
        var dockNbt = dock.saveWithoutMetadata(level.registryAccess());
        var droneNbt = paused.saveWithoutId(new CompoundTag());
        paused.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        dock.loadWithComponents(dockNbt, level.registryAccess());
        dock.tick(level);
        dock.launch(level);
        h.assertTrue(dock.aliveDrones() == 2 && guards(h).size() == 1,
                "Unloaded drone was mistaken for a lost guard or allowed a duplicate wave");
        var reloaded = FacilityEntities.SECURITY_DRONE.create(level);
        reloaded.load(droneNbt);
        h.assertTrue(level.addFreshEntity(reloaded) && reloaded.getUUID().equals(paused.getUUID()),
                "Saved guard did not reappear with its original UUID");
        for (SecurityDrone drone : guards(h)) drone.hurt(level.damageSources().playerAttack(player), 1000);
        dock.tick(level);
        h.assertTrue(dock.aliveDrones() == 0 && memories(h).size() == 1
                && memories(h).getFirst().getItem().is(stack("drone_memory").getItem()),
                "Player defeats did not yield one original tier-one memory");
        var finished = dock.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(finished.getLong("next_wave") == level.getGameTime() + 24_000,
                "Original one-day cooldown did not start");
        dock.loadWithComponents(finished, level.registryAccess());
        dock.tick(level);
        dock.launch(level);
        h.assertTrue(dock.aliveDrones() == 0 && memories(h).size() == 1, "Reload duplicated a wave or its reward");
        memories(h).forEach(ItemEntity::discard);
        level.getServer().getPlayerList().remove(player);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void dockDiscardsWithoutRewardAndRetainsQueuedKills(GameTestHelper h) {
        var level = h.getLevel();
        var dock = place(h);
        dock.setTier(3);
        dock.setMemoryChanceForTest(1);
        dock.launch(level);
        var wave = guards(h);
        h.assertTrue(wave.size() == 3 && wave.stream().allMatch(d -> d.tier() == 3), "Missing tier-three wave");
        var queued = new GuardDockOutcomes();
        UUID id = wave.getFirst().getUUID();
        queued.record(dock.getBlockPos(), id, true);
        queued.record(dock.getBlockPos(), id, false);
        var restored = GuardDockOutcomes.load(queued.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
        var outcomes = restored.take(dock.getBlockPos());
        h.assertTrue(outcomes.size() == 1 && Boolean.TRUE.equals(outcomes.get(id))
                && restored.take(dock.getBlockPos()).isEmpty(), "Queued confirmed player kill was lost or counted twice");
        outcomes.forEach((drone, kill) -> GuardDockOutcomes.get(level).record(dock.getBlockPos(), drone, kill)); // delivered through the normal inbox below
        wave.getFirst().remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        wave.subList(1, 3).forEach(Entity::discard);
        dock.tick(level);
        h.assertTrue(dock.aliveDrones() == 0 && memories(h).isEmpty(), "Mixed player/removal wave granted a reward");
        h.succeed();
    }

    private static ServerPlayer testPlayer(GameTestHelper h) {
        // Vanilla's makeMockServerPlayerInLevel hardcodes isCreative() to true.
        var level = h.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "test-guard-dock");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static GuardDockBlockEntity place(GameTestHelper h) {
        h.setBlock(POS, DockMaterials.DOCK);
        return h.getBlockEntity(POS);
    }

    private static ItemStack stack(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)));
    }

    private static List<SecurityDrone> guards(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(SecurityDrone.class, new AABB(h.absolutePos(POS)).inflate(4),
                d -> d.isAlive() && d.getRestrictCenter().equals(h.absolutePos(POS)));
    }

    private static List<ItemEntity> memories(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(POS)).inflate(4),
                drop -> DroneKind.ofMemory(drop.getItem()) != null);
    }
}
