package io.github.genichimaruo.singulo;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.platform.common.util.RecipeMatcher;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.ruin.ArenaShield;
import io.github.genichimaruo.singulo.ruin.LeviathanSegment;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.BlockPredicate;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.advancements.critereon.ItemUsedOnLocationTrigger;
import net.minecraft.advancements.critereon.LocationPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Exercise the same callbacks and vanilla invocation sites used by a live server. */
public final class WorldGameTests implements FabricGameTest {
    private static final BlockPos CELL = new BlockPos(2, 2, 2);

    @GameTest(template = EMPTY_STRUCTURE)
    public void crouchingBlockActionsTriggerAdvancementsWithTheOriginalStack(GameTestHelper h) {
        var level = h.getLevel();
        // Fabric suppresses advancement grants to FakePlayer. Only skip the outgoing action bar.
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "SneakUse"),
                ClientInformation.createDefault()) {
            @Override public void displayClientMessage(Component message, boolean overlay) {}
        };
        GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
        player.setShiftKeyDown(true);
        h.setBlock(CELL, SinguloBlocks.SEALED_CONTAINERS.getFirst().get());
        h.setBlock(CELL.east(2), SinguloBlocks.ANDROID_STATION.get());
        SealedContainerBlockEntity box = h.getBlockEntity(CELL);
        AndroidStationBlockEntity station = h.getBlockEntity(CELL.east(2));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SealedContainerBlockEntity.keyItem(box.tier())));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SinguloItems.ANDROID_ARMOR_PLATE.get()));
        try {
            for (var hand : InteractionHand.values()) {
                var pos = hand == InteractionHand.MAIN_HAND ? box.getBlockPos() : station.getBlockPos();
                var held = player.getItemInHand(hand);
                // Each click consumes the last item in its hand, so only the pre-use copy matches.
                var criterion = ItemUsedOnLocationTrigger.TriggerInstance.itemUsedOnBlock(
                        LocationPredicate.Builder.location().setBlock(BlockPredicate.Builder.block().of(level.getBlockState(pos).getBlock())),
                        ItemPredicate.Builder.item().of(held.getItem()));
                var advancement = Advancement.Builder.advancement().addCriterion("use", criterion)
                        .build(Singulo.id("test/use_" + hand.ordinal()));
                var listener = new CriterionTrigger.Listener<>(criterion.triggerInstance(), advancement, "use");
                criterion.trigger().addPlayerListener(player.getAdvancements(), listener);
                var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
                var result = player.gameMode.useItemOn(player, level, held, hand, hit);
                h.assertTrue(result.consumesAction() && player.getItemInHand(hand).isEmpty()
                                && player.getAdvancements().getOrStartProgress(advancement).isDone(),
                        "Missing item_used_on_block or wrong pre-use stack for " + hand);
            }
            h.assertTrue(box.phase() == SealedContainerBlockEntity.Phase.SEALING
                            && station.items().getStackInSlot(AndroidStationBlockEntity.SLOT_PLATE)
                                    .is(SinguloItems.ANDROID_ARMOR_PLATE.get()),
                    "Sneaking did not reach both block handlers");
        } finally {
            player.getAdvancements().stopListening();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ruinGenerationAndLootResolveFromLiveRegistries(GameTestHelper h) {
        var level = h.getLevel();
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var placements = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        var pools = level.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
        var ruins = TagKey.create(Registries.STRUCTURE, Singulo.id("ruins"));
        var loot = level.getServer().reloadableRegistries();
        for (String name : List.of("meteor_crater", "orbital_drop_pod", "android_lab", "observation_post",
                "research_building", "culture_facility", "final_lab", "sunken_reactor", "hangar")) {
            var id = Singulo.id(name);
            var holder = structures.getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, id));
            var set = placements.get(id);
            h.assertTrue(holder.value().biomes().size() > 0, "No eligible biomes for " + id);
            h.assertTrue(set != null && set.placement() instanceof RandomSpreadStructurePlacement
                            && set.structures().stream().anyMatch(e -> e.structure().value() == holder.value()),
                    "Missing natural placement for " + id);
            if (name.equals("meteor_crater")) continue;
            var table = ResourceKey.create(Registries.LOOT_TABLE, Singulo.id("ruins/" + name));
            h.assertTrue(loot.getLootTable(table) != LootTable.EMPTY, "Missing cache loot for " + id);
            if (name.equals("orbital_drop_pod")) continue;
            h.assertTrue(holder.is(ruins), "Scanner tag does not include " + id);
            if (!name.equals("android_lab")) {
                var pool = pools.get(Singulo.id("ruins/" + name));
                h.assertTrue(pool != null && pool.size() > 0, "Missing jigsaw pool for " + id);
            }
        }
        for (String template : List.of("ruins/final_lab_antechamber", "ruins/hangar_antechamber",
                "ruins/sunken_reactor_antechamber", "ruins/observation_post", "ruins/research_building",
                "ruins/culture_facility", "lab/freight_lift", "craters/meteor_crater_a")) {
            var structure = level.getStructureManager().get(Singulo.id(template));
            h.assertTrue(structure.isPresent() && structure.get().getSize().getY() > 0, "Unreadable template " + template);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void leviathanTailIsHittableWithoutTheHeadInRange(GameTestHelper h) {
        var level = h.getLevel();
        var boss = SinguloEntities.ERGOSPHERE_LEVIATHAN.get().create(level);
        var head = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 2, 2)));
        var target = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 2, 2)));
        boss.setPos(head);
        for (var part : boss.segments()) part.setPos(head);
        var tail = boss.segments()[boss.segments().length - 1];
        tail.setPos(target);
        var area = tail.getBoundingBox().inflate(0.1);
        try {
            h.assertTrue(level.addFreshEntity(boss), "Could not spawn Leviathan");
            h.assertTrue(!area.intersects(boss.getBoundingBox()) && !tail.shouldBeSaved(), "Bad multipart setup");
            h.assertTrue(level.getEntityOrPart(tail.getId()) == tail, "Player attack cannot find the segment ID");
            h.assertTrue(level.getEntitiesOfClass(LeviathanSegment.class, area).equals(List.of(tail)),
                    "Typed search did not find exactly the tail");
            h.assertTrue(level.getEntities(boss, area, entity -> entity == tail).isEmpty(), "Owner hit itself");
            var arrow = EntityType.ARROW.create(level);
            var center = area.getCenter();
            var hit = ProjectileUtil.getEntityHitResult(level, arrow, center.add(0, 0, -1), center.add(0, 0, 1),
                    area, Entity::isPickable);
            h.assertTrue(hit != null && hit.getEntity() == tail, "Projectile skipped the tail");
            var attacker = h.makeMockPlayer(GameType.SURVIVAL);
            attacker.setPos(target.add(0, 0, 1));
            var sword = new ItemStack(Items.IRON_SWORD);
            attacker.setItemSlot(EquipmentSlot.MAINHAND, sword);
            float health = boss.getHealth();
            attacker.attack(tail);
            h.assertTrue(boss.getHealth() < health && sword.getDamageValue() == 1,
                    "Melee hit did not damage the parent and wear the weapon exactly once");
        } finally {
            boss.discard();
        }
        h.assertTrue(level.getEntityOrPart(tail.getId()) == null
                && level.getEntitiesOfClass(LeviathanSegment.class, area).isEmpty(), "Unloaded tail stayed hittable");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void arenaAndPressureHullRouteThroughFabricProtection(GameTestHelper h) {
        var level = h.getLevel();
        var cell = h.absolutePos(CELL);
        var actor = h.makeMockPlayer(GameType.SURVIVAL);
        var before = PlayerBlockBreakEvents.BEFORE.invoker();
        var sealed = SinguloBlocks.PRESSURE_HULL.get().defaultBlockState().setValue(PressureHullBlock.SEALED, true);
        level.setBlockAndUpdate(cell, sealed);
        h.assertTrue(!before.beforeBlockBreak(level, actor, cell, sealed, null), "Sealed hull was mineable");
        var mob = EntityType.RAVAGER.create(level);
        h.assertTrue(!level.destroyBlock(cell, false, mob) && level.getBlockState(cell) == sealed, "Mob destroyed a sealed hull");
        var floor = Blocks.STONE.defaultBlockState();
        level.setBlockAndUpdate(cell, floor);
        var center = Vec3.atBottomCenterOf(cell.above());
        UUID owner = actor.getUUID();
        ArenaShield.raise(owner, level, center, 1.5, cell.getY(), 1.5);
        try {
            h.assertTrue(!before.beforeBlockBreak(level, actor, cell, floor, null), "Arena floor was mineable");
            h.assertTrue(before.beforeBlockBreak(level, h.makeMockPlayer(GameType.CREATIVE), cell, floor, null),
                    "Creative operator could not repair the arena");
            // Seed both sides of the boundary, then invoke the real detonation path without
            // finalizing the explosion. This avoids random ray strength and collateral damage.
            var outside = cell.east(3);
            var blast = new Explosion(level, null, center.x, center.y, center.z, 0.1F, false, Explosion.BlockInteraction.DESTROY);
            blast.getToBlow().add(cell);
            blast.getToBlow().add(outside);
            blast.explode();
            h.assertTrue(!blast.getToBlow().contains(cell) && blast.getToBlow().contains(outside),
                    "Explosion did not respect the arena boundary");
            level.setBlockAndUpdate(outside, floor);
            actor.setPos(center);
            h.assertTrue(!actor.randomTeleport(outside.getX() + 0.5, outside.getY() + 1, outside.getZ() + 0.5, false),
                    "Chorus fruit crossed the active arena boundary");
        } finally {
            ArenaShield.lower(owner);
        }
        h.assertTrue(before.beforeBlockBreak(level, actor, cell, floor, null), "Arena protection survived teardown");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void forbiddenChorusTargetEndsSearchWithoutCooldown(GameTestHelper h) {
        var level = h.getLevel();
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var origin = Vec3.atBottomCenterOf(h.absolutePos(CELL));
        player.setPos(origin);
        player.getRandom().setSeed(41L);
        var fruit = new ItemStack(Items.CHORUS_FRUIT, 2);
        var id = UUID.randomUUID();
        ArenaShield.raise(id, level, origin.add(0, player.getBbHeight() / 2, 0), 0.5, (int) origin.y - 1, 0.5);
        try {
            var remaining = fruit.finishUsingItem(level, player);
            h.assertTrue(remaining.is(Items.CHORUS_FRUIT) && remaining.getCount() == 1,
                    "Cancelling the teleport must still consume exactly one fruit");
            h.assertTrue(player.position().equals(origin) && !player.getCooldowns().isOnCooldown(Items.CHORUS_FRUIT),
                    "The denied fruit retried a teleport or applied the normal cooldown");
        } finally {
            ArenaShield.lower(id);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void raidCombatGuardTargetAndGravityBoots(GameTestHelper h) {
        var level = h.getLevel();
        var cell = h.absolutePos(CELL);
        var raider = SinguloEntities.BLADE_ANDROID.get().create(level);
        var victim = EntityType.COW.create(level);
        raider.setPos(Vec3.atBottomCenterOf(cell));
        victim.setPos(Vec3.atBottomCenterOf(cell.east()));
        raider.joinRaid(GlobalPos.of(level.dimension(), cell), 1, 2F, false);
        float before = victim.getHealth();
        victim.hurt(level.damageSources().mobAttack(raider), 2F);
        h.assertTrue(before - victim.getHealth() == 4F, "Raid damage was skipped or multiplied twice");
        var guard = SinguloEntities.BLADE_ANDROID.get().create(level);
        guard.makeGuard(null, cell, 0, 20);
        var golem = EntityType.IRON_GOLEM.create(level);
        golem.setTarget(raider);
        golem.setTarget(guard);
        h.assertTrue(golem.getTarget() == raider, "Golem switched to a guard");
        var wearer = EntityType.COW.create(level);
        wearer.setPos(Vec3.atBottomCenterOf(cell.south()));
        wearer.setItemSlot(EquipmentSlot.FEET, new ItemStack(SinguloItems.GRAVITY_BOOTS.get()));
        h.assertTrue(!wearer.causeFallDamage(8F, 1F, level.damageSources().fall()), "Gravity boots did not prevent fall damage");
        wearer.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        h.assertTrue(wearer.causeFallDamage(8F, 1F, level.damageSources().fall()), "Fall protection remained after unequipping");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void lightningCreatesFulguriteOnce(GameTestHelper h) {
        var level = h.getLevel();
        var sand = h.absolutePos(CELL);
        level.setBlockAndUpdate(sand, Blocks.SAND.defaultBlockState());
        var bolt = EntityType.LIGHTNING_BOLT.create(level);
        bolt.setVisualOnly(true);
        bolt.setPos(Vec3.atBottomCenterOf(sand.above()));
        try {
            h.assertTrue(level.addFreshEntity(bolt), "Lightning was rejected");
            h.assertTrue(level.getBlockState(sand).is(SinguloBlocks.FULGURITE_BLOCK.get()), "Lightning missed exposed sand");
        } finally {
            bolt.discard();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void shapelessWorkCardDistinguishesOverlappingInputs(GameTestHelper h) {
        var inputs = List.of(new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.BIRCH_PLANKS));
        var oak = Ingredient.of(Items.OAK_PLANKS);
        var either = Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS);
        var slots = RecipeMatcher.findMatches(inputs, List.of(either, oak));
        h.assertTrue(slots != null && slots[0] == 1 && slots[1] == 0, "Broad ingredient stole the only oak slot");
        h.assertTrue(RecipeMatcher.findMatches(inputs, List.of(oak, oak)) == null, "Recipe reused a physical slot");
        h.succeed();
    }
}
