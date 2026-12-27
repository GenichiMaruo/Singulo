package io.github.genichimaruo.singulo.reactor;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.drone.FluidCapsuleItem;
import io.github.genichimaruo.singulo.drone.FluidDronePortBlockEntity;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.advancements.critereon.BlockPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AdventureModePredicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class InteractionProtectionGameTests implements FabricGameTest {
    private static final Map<Player, List<BlockPos>> DENIALS = new IdentityHashMap<>();
    private static final Map<Player, List<BlockPos>> DENIED_USES = new IdentityHashMap<>();

    static {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
            var attempts = DENIALS.get(player);
            if (attempts == null) return true;
            attempts.add(pos.immutable());
            return false;
        });
        // This claim registers after Singulo, so an early SUCCESS would bypass it.
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            var attempts = DENIED_USES.get(player);
            if (attempts == null) return InteractionResult.PASS;
            attempts.add(hit.getBlockPos().immutable());
            return InteractionResult.FAIL;
        });
    }

    private static ServerPlayer player(GameTestHelper h) {
        var level = h.getLevel();
        return new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "ClaimMiner"),
                ClientInformation.createDefault());
    }

    private static InteractionResult click(ServerPlayer actor, InteractionHand hand, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
        return actor.gameMode.useItemOn(actor, actor.level(), actor.getItemInHand(hand), hand, hit);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void claimsPrecedeResealingAndOffhandStationRestock(GameTestHelper h) {
        var level = h.getLevel();
        var actor = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "UseClaim"));
        GameType.SURVIVAL.updatePlayerAbilities(actor.getAbilities());
        var boxPos = h.absolutePos(new BlockPos(2, 2, 2));
        var stationPos = h.absolutePos(new BlockPos(4, 2, 2));
        level.setBlockAndUpdate(boxPos, SinguloBlocks.SEALED_CONTAINERS.getFirst().get().defaultBlockState());
        level.setBlockAndUpdate(stationPos, SinguloBlocks.ANDROID_STATION.get().defaultBlockState());
        var box = (SealedContainerBlockEntity) level.getBlockEntity(boxPos);
        var station = (AndroidStationBlockEntity) level.getBlockEntity(stationPos);
        var main = InteractionHand.MAIN_HAND;
        var off = InteractionHand.OFF_HAND;
        var key = new ItemStack(SealedContainerBlockEntity.keyItem(box.tier()));
        var armor = new ItemStack(SinguloItems.ANDROID_ARMOR_PLATE.get());
        actor.setItemInHand(main, key.copy());
        actor.setItemInHand(off, armor.copy());
        actor.setShiftKeyDown(true);
        var attempts = new ArrayList<BlockPos>();
        DENIED_USES.put(actor, attempts);
        try {
            h.assertTrue(click(actor, main, boxPos) == InteractionResult.FAIL
                    && click(actor, off, stationPos) == InteractionResult.FAIL
                    && attempts.equals(List.of(boxPos, stationPos)), "A later claim was skipped or called twice");
        } finally {
            DENIED_USES.remove(actor);
        }
        int slot = AndroidStationBlockEntity.SLOT_PLATE;
        h.assertTrue(box.phase() == SealedContainerBlockEntity.Phase.OPEN && ItemStack.matches(actor.getMainHandItem(), key)
                && station.owner() == null && station.items().getStackInSlot(slot).isEmpty()
                && ItemStack.matches(actor.getOffhandItem(), armor), "Denied use consumed an item or claimed the station");
        var hit = new BlockHitResult(stationPos.getCenter(), Direction.UP, stationPos, false);
        h.assertTrue(UseBlockCallback.EVENT.invoker().interact(actor, level, off, hit) == InteractionResult.PASS
                && station.owner() == null && station.items().getStackInSlot(slot).isEmpty()
                && ItemStack.matches(actor.getOffhandItem(), armor), "Permission-only query performed the restock");
        h.assertTrue(click(actor, main, boxPos).consumesAction() && actor.getMainHandItem().isEmpty()
                && box.phase() == SealedContainerBlockEntity.Phase.SEALING && ItemStack.matches(actor.getOffhandItem(), armor),
                "Allowed reseal failed or touched the wrong hand");
        h.assertTrue(click(actor, off, stationPos).consumesAction() && actor.getOffhandItem().isEmpty()
                && actor.getUUID().equals(station.owner()) && ItemStack.matches(station.items().getStackInSlot(slot), armor),
                "Allowed offhand restock did not insert exactly one plate");
        actor.setShiftKeyDown(false);
        var base = boxPos.south();
        level.setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
        actor.setItemInHand(main, new ItemStack(Blocks.COBBLESTONE, 2));
        h.assertTrue(click(actor, main, base).consumesAction() && level.getBlockState(base.above()).is(Blocks.COBBLESTONE)
                && actor.getMainHandItem().getCount() == 1, "A passed click did not reach vanilla placement exactly once");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void deniedBreakPreservesCoverAndArmedTrap(GameTestHelper h) {
        var level = h.getLevel();
        // Fabric sends block updates to the miner when a claim denies a break.
        var miner = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "ClaimMiner"));
        var wire = h.absolutePos(new BlockPos(2, 2, 2));
        var device = h.absolutePos(new BlockPos(4, 2, 2));
        var covered = SinguloBlocks.COPPER_WIRE.get().defaultBlockState()
                .setValue(ConduitCover.PROPERTY, ConduitCover.State.FRAME);
        level.setBlockAndUpdate(wire, covered);
        level.setBlockAndUpdate(device, SinguloBlocks.BLACK_HOLE_CHARGE.get().defaultBlockState());
        var charge = (BlackHoleChargeBlockEntity) level.getBlockEntity(device);
        charge.toggleGuarded(miner);
        var attempts = new ArrayList<BlockPos>();
        DENIALS.put(miner, attempts);
        try {
            h.assertTrue(charge.mayUse(miner) && charge.trapped(), "Owner's guard was not set");
            h.assertTrue(!miner.gameMode.destroyBlock(wire), "Denied removal consumed a cover");
            h.assertTrue(!miner.gameMode.destroyBlock(device), "Denied removal broke the charge");
            h.assertTrue(attempts.equals(List.of(wire, device)), "Break callbacks were skipped or repeated");
            h.assertTrue(ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.FRAME
                    && level.getEntitiesOfClass(ItemEntity.class, new AABB(wire)).isEmpty(), "Denied cover dropped");
            h.assertTrue(level.getBlockEntity(device) == charge && charge.trapped(), "Denied charge was disarmed");
        } finally {
            DENIALS.remove(miner);
            charge.release();
        }
        h.assertTrue(miner.gameMode.destroyBlock(wire) && level.getBlockState(wire).is(SinguloBlocks.COPPER_WIRE.get())
                && ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.NONE,
                "Allowed cover removal failed or broke the wire");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(wire));
        h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(SinguloItems.COVER_FRAME.get())
                && drops.getFirst().getItem().getCount() == 1, "Allowed removal must drop exactly one frame");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void coverMiningWearsPickOnlyOnAllowedSurvivalBreak(GameTestHelper h) {
        var level = h.getLevel();
        var miner = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "CoverMiner"));
        miner.setGameMode(GameType.SURVIVAL);
        var pick = new ItemStack(Items.IRON_PICKAXE);
        miner.setItemInHand(InteractionHand.MAIN_HAND, pick);
        var wire = h.absolutePos(new BlockPos(2, 2, 2));
        var copper = SinguloBlocks.COPPER_WIRE.get();
        level.setBlockAndUpdate(wire, copper.defaultBlockState().setValue(ConduitCover.PROPERTY, ConduitCover.State.FRAME));
        var holder = (ConduitCover.Holder) level.getBlockEntity(wire);
        holder.setCoverState(Blocks.STONE.defaultBlockState());
        ConduitCover.settle(level.getBlockState(wire), level, wire);
        var attempts = new ArrayList<BlockPos>();
        DENIALS.put(miner, attempts);
        try {
            h.assertTrue(!miner.gameMode.destroyBlock(wire) && attempts.equals(List.of(wire))
                    && pick.getDamageValue() == 0 && holder.coverState() == Blocks.STONE.defaultBlockState()
                    && ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.BLOCK
                    && level.getEntitiesOfClass(ItemEntity.class, new AABB(wire)).isEmpty(),
                    "Denied mining damaged the pick, changed the stone cover or dropped an item");
        } finally {
            DENIALS.remove(miner);
        }
        var worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 1);
        miner.setItemInHand(InteractionHand.MAIN_HAND, worn);
        h.assertTrue(miner.gameMode.destroyBlock(wire) && worn.isEmpty()
                && holder.coverState() == Blocks.STONE.defaultBlockState()
                && level.getEntitiesOfClass(ItemEntity.class, new AABB(wire)).isEmpty(),
                "The cover must check its tool after the last point of durability is consumed");
        miner.setItemInHand(InteractionHand.MAIN_HAND, pick);
        h.assertTrue(!miner.gameMode.isCreative() && miner.gameMode.destroyBlock(wire) && pick.getDamageValue() == 1
                && level.getBlockState(wire).is(copper) && holder.coverState() == null
                && ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.FRAME,
                "Survival mining must remove just the stone and wear the pick once");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(wire));
        h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(Items.STONE)
                && drops.getFirst().getItem().getCount() == 1, "Expected exactly one stone cover drop");
        miner.setGameMode(GameType.CREATIVE);
        h.assertTrue(miner.gameMode.isCreative() && miner.gameMode.destroyBlock(wire) && pick.getDamageValue() == 1
                && level.getBlockState(wire).is(copper) && ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.NONE
                && level.getEntitiesOfClass(ItemEntity.class, new AABB(wire)).equals(drops),
                "Creative frame removal damaged the pick, broke the wire or changed the drops");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void capsuleRespectsAdventurePredicateAndAwardsOneUse(GameTestHelper h) {
        var level = h.getLevel();
        var actor = player(h);
        GameType.ADVENTURE.updatePlayerAbilities(actor.getAbilities());
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var block = SinguloBlocks.FLUID_DRONE_PORT.get();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var port = (FluidDronePortBlockEntity) level.getBlockEntity(pos);
        port.setOwner(actor.getUUID());
        var capsule = FluidCapsuleItem.pack(new ItemStack(SinguloItems.FLUID_CAPSULE.get()), new FluidStack(Fluids.WATER, 1_000));
        var stat = Stats.ITEM_USED.get(capsule.getItem());
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var hand = InteractionHand.MAIN_HAND;
        actor.setItemInHand(hand, capsule);
        h.assertTrue(UseBlockCallback.EVENT.invoker().interact(actor, level, hand, hit) == InteractionResult.PASS
                && port.sendTank().getFluidAmount() == 0 && FluidCapsuleItem.fluid(capsule).getAmount() == 1_000
                && actor.getStats().getValue(stat) == 0, "Adventure player poured without a placement predicate");
        capsule.set(DataComponents.CAN_PLACE_ON, new AdventureModePredicate(
                List.of(BlockPredicate.Builder.block().of(block).build()), false));
        var attempts = new ArrayList<BlockPos>();
        DENIED_USES.put(actor, attempts);
        try {
            h.assertTrue(actor.gameMode.useItemOn(actor, level, capsule, hand, hit) == InteractionResult.FAIL
                    && attempts.equals(List.of(pos)) && port.sendTank().getFluidAmount() == 0
                    && FluidCapsuleItem.fluid(capsule).getAmount() == 1_000 && actor.getStats().getValue(stat) == 0,
                    "A denied early use transferred fluid or awarded the item-use stat");
        } finally {
            DENIED_USES.remove(actor);
        }
        var result = actor.gameMode.useItemOn(actor, level, capsule, hand, hit);
        h.assertTrue(result.consumesAction() && port.sendTank().getFluidAmount() == 1_000
                && FluidCapsuleItem.fluid(actor.getMainHandItem()).isEmpty()
                && actor.getStats().getValue(stat) == 1, "Allowed early use must pour and count exactly once");
        h.succeed();
    }
}
