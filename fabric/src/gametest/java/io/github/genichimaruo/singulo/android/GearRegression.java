package io.github.genichimaruo.singulo.android;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import static io.github.genichimaruo.singulo.android.AndroidGear.*;

final class GearRegression {
    private final ServerLevel level;
    private final GameTestHelper h;
    private final java.util.List<EmbeddedChannel> connections = new java.util.ArrayList<>();
    private final BlockPos pos;
    private ServerPlayer owner, guest;
    private RuinAndroid unit;
    private FieldMenu menu;

    private GearRegression(GameTestHelper h, boolean advanced) {
        this.h = h;
        level = h.getLevel();
        pos = new BlockPos(12_334_008 + AndroidStationRestart.freshOffset() + (advanced ? 256 : 0), level.getMaxBuildHeight() - 36, 12_334_008);
    }

    ServerPlayer join(String name) {
        var profile = new GameProfile(UUID.randomUUID(), name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var viewer = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        connections.add(new EmbeddedChannel(connection));
        level.getServer().getPlayerList().placeNewPlayer(connection, viewer, cookie);
        viewer.setGameMode(GameType.SURVIVAL);
        return viewer;
    }


    private void check(boolean ok, String why) { h.assertTrue(ok, why); }
    private Item item(String id) { return BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(id)).orElseThrow(); }

    private void open() {
        owner.interactOn(unit, InteractionHand.MAIN_HAND);
        check(owner.containerMenu instanceof FieldMenu gear && gear.kind == FieldMenu.Kind.GEAR, "No gear menu");
        menu = (FieldMenu) owner.containerMenu;
    }

    // Only the input supply is staged. Rejected actions must leave the cursor unchanged.
    private void give(Item item, int count) {
        check(menu.getCarried().isEmpty(), "Unclaimed cursor");
        menu.setCarried(new ItemStack(item, count));
    }

    private void collect(Item item, int count) {
        var held = menu.getCarried();
        check(held.is(item) && held.getCount() == count, "Unexpected remainder");
        menu.setCarried(ItemStack.EMPTY);
        check(owner.getInventory().add(held), "Failed to stow returned stack");
    }

    private void act(int slot, boolean right, boolean expected) {
        var old = menu.getCarried().copy();
        check(click(owner, menu, slot, right) == expected, "Slot decision " + slot);
        if (!expected) check(ItemStack.matches(old, menu.getCarried()), "Rejected exchange mutated cursor");
    }

    private int drops(Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).stream()
                .map(ItemEntity::getItem).filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private void checkDrops(boolean advanced) {
        check(drops(item(CELL)) == 1 && drops(item("android_weapon_module")) == 1
                && drops(item("android_armor_plate")) == 1 && drops(Items.AMETHYST_SHARD) == 7
                && drops(item(LARGE)) == (advanced ? 0 : 1), "Missing or repeated return");
    }

    private void exercise(boolean advanced) {
        String id = advanced ? "gunner" : "axe";
        owner = join("Gear" + id);
        guest = join("GuestGear" + id);
        owner.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        guest.setPos(Vec3.atBottomCenterOf(pos.east(2)));
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(SinguloFabric.id(id + "_android")).orElseThrow();
        unit = (RuinAndroid) type.create(level);
        unit.assignOwner(owner.getUUID(), net.minecraft.core.GlobalPos.of(level.dimension(), pos));
        unit.setPos(Vec3.atBottomCenterOf(pos));
        check(level.addFreshEntity(unit), "Cannot spawn test actor");
        check(level.getEntity(unit.getId()) == unit, "Gear target not indexed by server");
        guest.interactOn(unit, InteractionHand.MAIN_HAND);
        check(!(guest.containerMenu instanceof FieldMenu), "Guest opened gear");
        open();
        int base = advanced ? 4200 : 2800;
        check(unit.maxCharge() == base && slots(unit) == (advanced ? 24 : 0), "Base stats");
        int charge = unit.charge();
        give(item(CELL), 3);
        check(!click(guest, menu, BATTERY, false), "Guest changed owner's menu");
        owner.setPos(Vec3.atBottomCenterOf(pos.south(8)));
        act(BATTERY, false, false);
        owner.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        unit.work.assignment().putUUID("escrow_owner", owner.getUUID());
        act(BATTERY, false, false);
        unit.work.assignment().remove("escrow_owner");
        act(BATTERY, true, true);
        check(unit.maxCharge() == base + 1400 && unit.charge() == charge, "First cell created charge");
        act(BATTERY, false, true);
        act(BATTERY, false, false);
        var records = FieldMiningGoal.inventory(unit);
        int end = records.size();
        records.add(records.get(0).copy());
        check(read(unit, BATTERY) == null, "Duplicate slot accepted");
        act(BATTERY, false, false);
        check(records.size() == end + 1, "Ambiguous legacy data rewritten");
        records.remove(end);
        collect(item(CELL), 1);
        check(unit.maxCharge() == base + 2800 && unit.charge() == charge, "Cell cap / addition");
        unit.setCharge(9999);
        give(item(BASIC), 1);
        act(BATTERY, false, false);
        act(PACK, false, !advanced);
        if (advanced) collect(item(BASIC), 1);
        else {
            check(slots(unit) == 12, "Basic capacity");
            give(Items.AMETHYST_SHARD, 7);
            act(22, false, false);
            act(21, false, true);
            act(PACK, false, false);
            give(item(PLUS), 1);
            act(PACK, true, false);
            act(PACK, false, true);
            collect(item(BASIC), 1);
            check(slots(unit) == 18, "Reinforced capacity");
            act(21, false, true);
            act(27, false, true);
            give(item(BASIC), 1);
            act(PACK, false, false);
            collect(item(BASIC), 1);
            give(item(LARGE), 1);
            act(PACK, false, true);
            collect(item(PLUS), 1);
            act(27, false, true);
        }
        if (advanced) give(Items.AMETHYST_SHARD, 7);
        act(34, false, false);
        act(33, false, true);
        give(item("android_armor_plate"), 1);
        act(PLATE, false, true);
        give(item("android_weapon_module"), 1);
        act(WEAPON, false, true);
        var old = menu;
        owner.closeContainer();
        var tag = new CompoundTag();
        check(unit.save(tag), "Cannot serialize");
        var uuid = unit.getUUID();
        unit.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        unit = (RuinAndroid) EntityType.loadEntityRecursive(tag, level, e -> e);
        check(unit != null && level.addFreshEntity(unit) && uuid.equals(unit.getUUID()), "Actor replaced");
        check(unit.maxCharge() == base + 2800 && unit.charge() == base + 2800 && slots(unit) == 24
                && read(unit, 33).getCount() == 7 && unit.getMainHandItem().is(item("android_weapon_module"))
                && unit.getItemBySlot(EquipmentSlot.CHEST).is(item("android_armor_plate")), "Lost charge, pack or equipment");
        open();
        check(!click(owner, old, BATTERY, false), "Stale menu");
        act(BATTERY, true, true);
        collect(item(CELL), 1);
        check(unit.charge() == base + 1400 && unit.maxCharge() == base + 1400, "Cell removal clamp");
        unit.setCharge(0);
        act(BATTERY, false, true);
        check(unit.charge() == 0 && unit.maxCharge() == base, "Empty battery removal");
        act(BATTERY, false, true);
        check(unit.charge() == 0 && unit.maxCharge() == base + 1400, "Empty battery installation");
        owner.closeContainer();
        check(unit.hurt(level.damageSources().genericKill(), Float.MAX_VALUE) && !unit.isAlive(), "Death path");
        checkDrops(advanced);
        FieldMenu.onDeath(unit);
        checkDrops(advanced);
        check(read(unit, BATTERY).isEmpty() && read(unit, PLATE).isEmpty() && read(unit, WEAPON).isEmpty()
                && read(unit, PACK).isEmpty() && read(unit, 33).isEmpty(), "Custody still held");
    }

    static void run(GameTestHelper h, boolean advanced) {
        var t = new GearRegression(h, advanced);
        t.level.setChunkForced(t.pos.getX() >> 4, t.pos.getZ() >> 4, true);
        t.level.getChunkAt(t.pos);
        // FieldMenu requires the exact live entity in the server's tracking index.
        // getChunkAt alone does not guarantee this for a newly forced site.
        var chunk = new net.minecraft.world.level.ChunkPos(t.pos);
        h.startSequence().thenWaitUntil(() -> t.check(t.level.areEntitiesLoaded(chunk.toLong())
                && t.level.isPositionEntityTicking(t.pos), "Waiting for gear target tracking"))
                .thenExecute(() -> t.exerciseAndClose(advanced)).thenSucceed();
    }

    private void exerciseAndClose(boolean advanced) {
        try {
            exercise(advanced);
        } finally {
            if (unit != null) unit.discard();
            for (var e : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3))) e.discard();
            for (var p : new ServerPlayer[]{owner,guest}) if (p != null) level.getServer().getPlayerList().remove(p);
            connections.forEach(EmbeddedChannel::finishAndReleaseAll);
            level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, false);
        }
    }
}
