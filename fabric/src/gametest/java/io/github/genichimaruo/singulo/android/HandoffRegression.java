package io.github.genichimaruo.singulo.android;

import java.util.UUID;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static io.github.genichimaruo.singulo.android.AndroidGear.*;

/** Actual station print and owner menu. A detached kept(0) buffer exercises just the handoff boundary. */
class HandoffRegression {
    final GameTestHelper h;
    final ServerLevel level;
    final BlockPos pos;
    final ServerPlayer owner, guest;
    private final boolean send;
    OwnedAndroidStation station;
    private final SimpleContainer kept = new SimpleContainer(GearHandoff.SIZE);
    private GearHandoff.Transfer delivery;
    UUID former;
    RuinAndroid unit;
    FieldMenu menu;
    private final ItemStack cargo = new ItemStack(Items.AMETHYST_SHARD, 7);

    private final ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
    private final java.util.List<EmbeddedChannel> connections = new java.util.ArrayList<>();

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

    void check(boolean value, String message) { h.assertTrue(value, message); }

    static ItemStack supply(String name, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(name)).orElseThrow(), count);
    }

    private HandoffRegression(GameTestHelper h, boolean send) { this(h,send,send ? 1 : 0); }

    HandoffRegression(GameTestHelper h, boolean send, int area) {
        this.h = h;
        this.send = send;
        level = h.getLevel();
        pos = AndroidStationRestart.site(area,level.getMaxBuildHeight()).offset(AndroidStationRestart.freshOffset(),0,0);
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
        level.getChunkAt(pos);
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++)
            level.setBlock(pos.offset(x,-1,z), Blocks.STONE.defaultBlockState(), 2);
        owner = join("GearOwner" + area);
        guest = join("GearGuest" + area);
        owner.setPos(Vec3.atBottomCenterOf(pos.south(4)));
        guest.setPos(Vec3.atBottomCenterOf(pos.east(4)));
        var block = OwnedAndroidStationMenus.block();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, level.getBlockState(pos), owner, new ItemStack(block));
        station = (OwnedAndroidStation)level.getBlockEntity(pos);
        check(station != null && station.mayEditPermit(owner) && !station.mayEditPermit(guest), "Station owner");
        // Supplied ordinary kit and test memory. No fixture-supplied replacement actor.
        station.slots().setItem(OwnedAndroidStation.MEMORY, supply(FoundryUnits.AXE.memoryId(),1));
        station.slots().setItem(OwnedAndroidStation.KIT, supply(AndroidUpgrades.KIT,2));
        worn.setDamageValue(117);
        cargo.set(DataComponents.CUSTOM_NAME, Component.literal("seven"));
    }

    void power(int amount) {
        try (var tx = Transaction.openOuter()) {
            check(station.powerInput().insert(amount,tx) == amount, "Power admission");
            tx.commit();
        }
    }

    private void equip(int slot, ItemStack item) {
        menu.setCarried(item);
        check(click(owner, menu, slot, false) && menu.getCarried().isEmpty(), "Equipment slot " + slot);
    }

    void prepare() {
        former = station.linkedAndroid();
        check(former != null && level.getEntity(former) instanceof AxeAndroid, "Station print");
        unit = (RuinAndroid)level.getEntity(former);
        check(unit.printed() && station.serves(unit) && station.powerInput().getAmount() == 0
                && station.slots().getItem(OwnedAndroidStation.KIT).getCount() == 1, "First payment");
        unit.moveTo(Vec3.atBottomCenterOf(pos.north(2)));
        owner.interactOn(unit, InteractionHand.MAIN_HAND);
        check(owner.containerMenu instanceof FieldMenu gear && gear.kind == FieldMenu.Kind.GEAR, "Open gear");
        menu = (FieldMenu)owner.containerMenu;
        equip(PLATE,supply("android_armor_plate",1));
        equip(WEAPON,supply("android_weapon_module",1));
        equip(BATTERY,supply(CELL,2));
        equip(PACK,supply(LARGE,1));
        equip(FIRST,worn.copy());
        equip(33,cargo.copy());
        unit.setCharge(4321);
        var before = unit.work.assignment().copy();
        check(!menu.clickMenuButton(guest,0) && GearHandoff.stage(guest,menu,station,former,kept) == null,
                "Foreign dismantle or handoff");
        owner.setPos(unit.position().add(8,0,0));
        check(!menu.clickMenuButton(owner,0), "Out-of-reach dismantle");
        owner.setPos(Vec3.atBottomCenterOf(pos.south(4)));
        menu.setCarried(new ItemStack(Items.COAL));
        check(!menu.clickMenuButton(owner,0) && menu.getCarried().is(Items.COAL), "Cursor lost");
        menu.setCarried(ItemStack.EMPTY);
        unit.work.assignment().putUUID("escrow_owner", owner.getUUID());
        check(!menu.clickMenuButton(owner,0) && GearHandoff.stage(owner,menu,station,former,kept) == null,
                "Outstanding custody accepted");
        unit.work.assignment().remove("escrow_owner");
        var rows = FieldMiningGoal.inventory(unit);
        int index = rows.size();
        rows.add(rows.get(0).copy());
        var ambiguous = unit.work.assignment().copy();
        check(!menu.clickMenuButton(owner,0) && GearHandoff.stage(owner,menu,station,former,kept) == null
                && ambiguous.equals(unit.work.assignment()) && kept.isEmpty(), "Duplicate slot touched");
        rows.remove(index);
        check(GearHandoff.stage(owner, menu, station, UUID.randomUUID(), kept) == null, "Wrong sender");
        kept.setItem(33,new ItemStack(Items.DIRT));
        check(GearHandoff.stage(owner, menu, station, former, kept) == null && kept.getItem(33).is(Items.DIRT),
                "Conflicting reservation lost");
        kept.clearContent();
        check(before.equals(unit.work.assignment()) && unit.charge() == 4321 && unit.maxCharge() == 5600
                && named(unit.getMainHandItem(),"android_weapon_module") && owner.containerMenu == menu,
                "Refusal changed source");
    }

    private void begin() {
        prepare();
        if (send) {
            delivery = GearHandoff.stage(owner,menu,station,former,kept);
            check(delivery != null && !delivery.receive(former,unit), "Sender cannot receive");
            check(GearHandoff.stage(owner,menu,station,former,kept) == null, "Already staged");
            checkBuffer();
        } else check(menu.clickMenuButton(owner,0), "Gear button 0");
        check(owner.containerMenu != menu && !menu.clickMenuButton(owner,0) && GearHandoff.emptyForResume(unit)
                && unit.charge() == 2800 && unit.maxCharge() == 2800, "Stale menu or duplicate custody");
        checkDrops();
    }

    private void checkBuffer() { checkBuffer(kept); }

    void checkBuffer(SimpleContainer kept) {
        check(ItemStack.matches(worn,kept.getItem(FIRST)) && ItemStack.matches(cargo,kept.getItem(33)) && kept.getItem(BATTERY).getCount()==2
                && named(kept.getItem(PACK),LARGE) && named(kept.getItem(PLATE),"android_armor_plate")
                && named(kept.getItem(WEAPON),"android_weapon_module"), "Incomplete kept equipment");
    }

    private void checkDrops() { checkDrops(send); }

    void checkDrops(boolean send) {
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(7));
        var wanted = java.util.List.of(worn,cargo,supply(CELL,2),supply(LARGE,1),supply("android_armor_plate",1),
                supply("android_weapon_module",1));
        for (var expected : wanted) {
            long count = drops.stream().filter(e -> ItemStack.matches(expected,e.getItem())).count();
            int total = drops.stream().map(ItemEntity::getItem).filter(s -> s.is(expected.getItem()))
                    .mapToInt(ItemStack::getCount).sum();
            check(count == (send ? 0 : 1) && total == (send ? 0 : expected.getCount()),
                    "Drop or transfer count " + expected);
        }
    }

    void reloadSender() {
        var save = new CompoundTag();
        check(unit.save(save) && save.getBoolean("dismantling") && save.getInt("print") > 0
                && save.getInt("print") < RuinAndroid.PRINT_TICKS, "Reverse progress not persisted");
        unit.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        unit = (RuinAndroid)EntityType.loadEntityRecursive(save,level,e -> e);
        check(unit != null && former.equals(unit.getUUID()) && level.addFreshEntity(unit)
                && station.serves(unit) && GearHandoff.emptyForResume(unit)
                && ((GearHandoff.Reverse)unit).singulo$reversing(), "Resumed wrong actor");
        check(unit.saveWithoutId(new CompoundTag()).getInt("print") == save.getInt("print"), "Lost reverse ticks");
    }

    private void roundTrip() {
        reloadSender();
        if (send) {
            // RC2 format only. This is NOT a claim about Fabric station persistence.
            var entries = NonNullList.withSize(GearHandoff.SIZE, ItemStack.EMPTY);
            for (int i=0;i<entries.size();i++) entries.set(i,kept.getItem(i));
            var tag = new CompoundTag();
            tag.put("kept0",ContainerHelper.saveAllItems(new CompoundTag(),entries,level.registryAccess()));
            kept.clearContent();
            var restored = NonNullList.withSize(GearHandoff.SIZE, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag.getCompound("kept0"),restored,level.registryAccess());
            for (int i=0;i<restored.size();i++) kept.setItem(i,restored.get(i));
            checkBuffer();
        }
        checkDrops();
    }

    private void departed() {
        check(unit.isRemoved() && station.linkedAndroid() == null, "Old UUID not released");
        checkDrops();
    }

    private void receive() {
        check(station.menuDelay() == 0 && level.getGameTime()%10 == 0, "Next print window");
        check(station.powerInput().getAmount()==39999 && station.linkedAndroid()==null, "One FE short");
        checkBuffer();
        power(1);
        station.tick(level);
        var fresh = station.linkedAndroid();
        check(fresh != null && !fresh.equals(former) && level.getEntity(fresh) instanceof AxeAndroid
                && station.powerInput().getAmount()==0 && station.slots().getItem(OwnedAndroidStation.KIT).isEmpty(),
                "Replacement not paid once");
        unit = (RuinAndroid)level.getEntity(fresh);
        check(!delivery.receive(UUID.randomUUID(),unit) && unit.maxCharge()==2800, "Wrong prior UUID");
        checkBuffer();
        kept.getItem(FIRST).setDamageValue(118);
        check(!delivery.receive(former,unit) && kept.getItem(FIRST).getDamageValue()==118
                && GearHandoff.emptyForResume(unit), "Changed item components accepted or lost");
        kept.getItem(FIRST).setDamageValue(117);
        check(delivery.receive(former,unit) && kept.isEmpty() && !delivery.receive(former,unit), "Repeated delivery");
        verifyNew();
    }

    void verifyEquipment() {
        check(station.serves(unit) && owner.getUUID().equals(unit.owner()) && unit.maxCharge()==5600
                && unit.charge()==5600 && slots(unit)==24 && ItemStack.matches(read(unit,33),cargo)
                && read(unit,BATTERY).getCount()==2 && named(read(unit,PACK),LARGE)
                && ItemStack.matches(read(unit,FIRST),worn)
                && named(unit.getMainHandItem(),"android_weapon_module")
                && named(unit.getItemBySlot(EquipmentSlot.CHEST),"android_armor_plate"), "Equipment before full charge");
        checkDrops();
    }

    private void verifyNew() {
        check(kept.isEmpty() && !delivery.receive(former,unit), "Duplicate receipt");
        verifyEquipment();
    }

    private void reloadNew() {
        var id = unit.getUUID();
        var tag = new CompoundTag();
        check(unit.save(tag) && !tag.getBoolean("dismantling"), "Replacement save");
        unit.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        unit = (RuinAndroid)EntityType.loadEntityRecursive(tag,level,e -> e);
        check(unit != null && id.equals(unit.getUUID()) && level.addFreshEntity(unit)
                && station.powerInput().getAmount()==0 && station.slots().getItem(OwnedAndroidStation.KIT).isEmpty(),
                "Reload changed payment or identity");
        verifyNew();
    }

    void finish() {
        for (var viewer : java.util.List.of(owner, guest)) level.getServer().getPlayerList().remove(viewer);
        connections.forEach(EmbeddedChannel::finishAndReleaseAll);
        if (unit != null && !unit.isRemoved()) unit.discard();
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, false);
    }

    static void run(GameTestHelper h, boolean send) {
        var t = new HandoffRegression(h,send);
        var seq = h.startSequence();
        for (int i=0;i<10;i++) seq.thenIdle(1).thenExecute(() -> t.power(4000));
        seq.thenWaitUntil(() -> t.check(t.station.linkedAndroid()!=null &&
                t.level.getEntity(t.station.linkedAndroid()) instanceof RuinAndroid a && a.printed(), "Initial print"))
                .thenExecute(t::begin).thenIdle(8).thenExecute(t::roundTrip)
                .thenWaitUntil(() -> t.check(t.unit.isRemoved() && t.station.linkedAndroid()==null, "Reverse printing"))
                .thenExecute(t::departed);
        if (send) {
            for (int i=0;i<9;i++) seq.thenIdle(1).thenExecute(() -> t.power(4000));
            seq.thenIdle(1).thenExecute(() -> t.power(3999)).thenIdle(1)
                    .thenWaitUntil(() -> t.check(t.station.menuDelay()==0 && t.level.getGameTime()%10==0, "Print delay"))
                    .thenExecute(t::receive).thenIdle(5).thenExecute(t::reloadNew).thenIdle(2).thenExecute(t::verifyNew);
        }
        seq.thenExecute(t::finish).thenSucceed();
    }
}
