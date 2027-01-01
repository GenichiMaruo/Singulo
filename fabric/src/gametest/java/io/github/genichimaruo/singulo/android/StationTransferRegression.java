package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A fresh station/actor pair each time. No direct transfer calls on the two success paths. */
final class StationTransferRegression extends HandoffRegression {
    private final boolean breakDock;
    private final ItemStack chips = supply(StationTransfer.ID,2);

    private StationTransferRegression(GameTestHelper h, boolean breakDock) {
        super(h,true,breakDock ? 3 : AndroidStationRestart.PAID_SITE);
        this.breakDock = breakDock;
    }

    private void useUpgrade(net.minecraft.server.level.ServerPlayer owner) {
        var from = owner.position();
        owner.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        owner.setShiftKeyDown(true);
        owner.setItemInHand(InteractionHand.MAIN_HAND,chips);
        try {
            check(UseBlockCallback.EVENT.invoker().interact(owner,level,InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false)).consumesAction(),
                    "Transfer upgrade bypassed station callback");
        } finally {
            owner.setShiftKeyDown(false);
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            owner.setPos(from);
        }
    }

    private void install() {
        check(OwnedAndroidStation.quickSlot(chips)==StationTransfer.SLOT
                && !OwnedAndroidStation.accepts(StationTransfer.SLOT,supply(AndroidGear.CELL,1)),
                "Wrong upgrade slot");
        var port = ItemStorage.SIDED.find(level,pos,Direction.DOWN);
        var variant = ItemVariant.of(chips);
        check(port != null && !port.supportsExtraction(), "Supply port");
        try (var tx = Transaction.openOuter()) {
            check(port.insert(variant,2,tx)==1, "Upgrade limit");
        }
        check(station.slots().getItem(StationTransfer.SLOT).isEmpty(), "Aborted intake consumed the upgrade");
        var permit = supply("shield_permit",1);
        check(ShieldPermitItem.add(permit,owner), "Cannot configure actual permit");
        station.slots().setItem(OwnedAndroidStation.PERMIT,permit);
        check(station.mayOperate(owner) && !station.mayOperate(guest), "Permit did not restrict operation");
        useUpgrade(guest);
        check(chips.getCount()==2 && !StationTransfer.of(station).enabled(), "Rejected upgrade consumed");
        if (breakDock) {
            try (var tx = Transaction.openOuter()) {
                long moved = port.insert(variant,chips.getCount(),tx);
                check(moved==1, "Automated admission");
                tx.commit();
                chips.shrink((int)moved);
            }
        } else useUpgrade(owner);
        useUpgrade(owner);
        check(chips.getCount()==1 && StationTransfer.of(station).enabled()
                && station.slots().getItem(StationTransfer.SLOT).getCount()==1
                && owner.containerMenu==owner.inventoryMenu, "Second upgrade consumed or menu opened");
        try (var tx = Transaction.openOuter()) {
            check(port.insert(variant,1,tx)==0 && port.extract(variant,1,tx)==0, "Full slot or extraction");
            tx.commit();
        }
    }

    private CompoundTag saved() { return station.saveWithFullMetadata(level.registryAccess()); }

    private void inspectBox() {
        check(StationTransfer.of(station).pendingFor(former), "Missing or stale receipt");
        var box = saved().getCompound(StationTransfer.KEY);
        check(box.hasUUID(StationTransfer.OWNER) && box.getUUID(StationTransfer.OWNER).equals(owner.getUUID())
                && box.hasUUID(StationTransfer.SOURCE) && box.getUUID(StationTransfer.SOURCE).equals(former),
                "Lost source/owner");
        var entries = NonNullList.withSize(GearHandoff.SIZE,ItemStack.EMPTY);
        ContainerHelper.loadAllItems(box,entries,level.registryAccess());
        var decoded = new SimpleContainer(entries.size());
        for (int i=0;i<entries.size();i++) decoded.setItem(i,entries.get(i));
        checkBuffer(decoded);
        check(entries.stream().filter(s -> !s.isEmpty()).count()==6, "Extra or missing slot");
        for (var face : Direction.values()) {
            var port = ItemStorage.SIDED.find(level,pos,face);
            check(port != null, "No supply side");
            try (var tx = Transaction.openOuter()) {
                int upgrades = 0;
                for (var view : port) {
                    if (view.isResourceBlank()) continue;
                    var item = view.getResource();
                    if (StationTransfer.accepts(item.toStack())) upgrades += (int)view.getAmount();
                    check(OwnedAndroidStation.quickSlot(item.toStack()) >= 0 && view.extract(item,1,tx)==0,
                            "Hidden inventory exposed through side");
                }
                check(upgrades==1 && port.extract(ItemVariant.of(entries.get(33)),7,tx)==0, "Upgrade view or cargo extraction");
            }
        }
        checkDrops(true);
    }

    private void handOver() {
        prepare();
        if (breakDock) {
            owner.closeContainer();
            check(unit.hurt(level.damageSources().genericKill(),Float.MAX_VALUE) && !unit.isAlive(), "Guard death");
            FieldMenu.onDeath(unit);
        } else {
            check(menu.clickMenuButton(owner,0) && !menu.clickMenuButton(owner,0)
                    && ((GearHandoff.Reverse)unit).singulo$reversing(), "Dismantle button or stale access");
        }
        check(GearHandoff.emptyForResume(unit) && !StationTransfer.of(station).deposit(unit,owner,menu),
                "Source still holds gear or delivered twice");
        inspectBox();
    }

    private void replaceDock(CompoundTag data) {
        var old = station;
        var state = level.getBlockState(pos);
        level.removeBlockEntity(pos);
        station = (OwnedAndroidStation)OwnedAndroidStationMenus.block().newBlockEntity(pos,state);
        station.loadWithComponents(data,level.registryAccess());
        level.setBlockEntity(station);
        check(station != old && station.mayEditPermit(owner) && !station.mayEditPermit(guest)
                && !old.mayOperate(owner) && StationTransfer.of(station).enabled(), "Stale or lost station");
        StationTransfer.of(old).onBreak(level);
        checkDrops(true);
    }

    private void midDismantle() {
        var tag = saved();
        check(former.equals(station.linkedAndroid()), "Early unlink");
        var wrong = tag.copy();
        wrong.getCompound(StationTransfer.KEY).putUUID(StationTransfer.SOURCE,guest.getUUID());
        replaceDock(wrong);
        check(!StationTransfer.of(station).pendingFor(guest.getUUID())
                && saved().getCompound(StationTransfer.KEY).equals(wrong.getCompound(StationTransfer.KEY)),
                "Stale source accepted or custody deleted");
        replaceDock(tag);
        reloadSender();
        inspectBox();
    }

    private void afterDeparture() {
        check(station.linkedAndroid()==null && unit.isRemoved(), "Old UUID retained");
        check(station.menuDelay() >= 0 && station.menuDelay() <= (breakDock ? OwnedAndroidStation.REPRINT_DELAY : 10),
                "Disassembly delay");
        var tag = saved();
        check(!tag.hasUUID("android0"), "Unexpected active unit");
        replaceDock(tag);
        inspectBox();
    }

    private void blockedThenPaid() {
        check(station.powerInput().getAmount()==39_999 && station.linkedAndroid()==null, "FE shortage");
        power(1);
        var tag = saved();
        var mismatch = tag.copy();
        mismatch.getCompound(StationTransfer.KEY).putUUID(StationTransfer.OWNER, guest.getUUID());
        replaceDock(mismatch);
        station.tick(level);
        check(station.linkedAndroid()==null && station.powerInput().getAmount()==40_000
                && saved().getCompound(StationTransfer.KEY).equals(mismatch.getCompound(StationTransfer.KEY)),
                "Unverified owner paid or received");
        // Resume the genuine unchanged snapshot, never grant a disowned box to a new owner.
        replaceDock(tag);
        level.setBlockAndUpdate(pos.above(),Blocks.STONE.defaultBlockState());
        station.tick(level);
        check(station.linkedAndroid()==null && station.powerInput().getAmount()==40_000
                && station.slots().getItem(OwnedAndroidStation.KIT).getCount()==1, "Blocked spawn paid");
        inspectBox();
        level.setBlockAndUpdate(pos.above(),Blocks.AIR.defaultBlockState());
        station.tick(level);
        var id = station.linkedAndroid();
        check(id != null && !id.equals(former) && level.getEntity(id) instanceof AxeAndroid, "No replacement");
        unit = (RuinAndroid)level.getEntity(id);
        checkPaid();
    }

    private void checkPaid() {
        check(!StationTransfer.of(station).pendingFor(former) && !saved().contains(StationTransfer.KEY)
                && station.powerInput().getAmount()==0
                && station.slots().getItem(OwnedAndroidStation.KIT).isEmpty(), "Unconsumed custody or wrong payment");
        check(!menu.clickMenuButton(owner,0), "Previous menu still live");
        verifyEquipment();
        check(level.getEntitiesOfClass(RuinAndroid.class,new AABB(pos).inflate(8)).size()==1, "Duplicate actor");
    }

    private void reopen() {
        var actor = new CompoundTag();
        var id = unit.getUUID();
        check(unit.save(actor), "Cannot save recipient");
        unit.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        replaceDock(saved());
        unit = (RuinAndroid)EntityType.loadEntityRecursive(actor,level,e -> e);
        check(unit != null && unit.getUUID().equals(id) && level.addFreshEntity(unit), "Recipient reload");
        station.tick(level);
        checkPaid();
    }

    private void breakOnce() {
        check(level.destroyBlock(pos,false), "Station removal");
        check(level.getBlockEntity(pos)==null && !saved().contains(StationTransfer.KEY), "Orphan box");
        checkDrops(false);
        // Replayed cleanup on the detached, already emptied block must not issue a second copy.
        station.unbindOnBreak(level);
        checkDrops(false);
        int count = level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(5)).stream()
                .map(ItemEntity::getItem).filter(StationTransfer::accepts).mapToInt(ItemStack::getCount).sum();
        check(count==1 && chips.getCount()==1, "Duplicate upgrade or loss");
    }

    static void run(GameTestHelper h, boolean breakDock) {
        var t = new StationTransferRegression(h,breakDock);
        var seq = h.startSequence();
        seq.thenExecute(t::install);
        for (int i=0;i<10;i++) seq.thenIdle(1).thenExecute(() -> t.power(4000));
        seq.thenWaitUntil(() -> t.check(t.station.linkedAndroid()!=null
                && t.level.getEntity(t.station.linkedAndroid()) instanceof AxeAndroid actor && actor.printed(), "Initial print"))
                .thenExecute(t::handOver);
        if (!breakDock) seq.thenIdle(8).thenExecute(t::midDismantle);
        seq.thenWaitUntil(() -> t.check(t.unit.isRemoved() && t.station.linkedAndroid()==null, "Departure"))
                .thenExecute(t::afterDeparture);
        if (breakDock) seq.thenExecute(t::breakOnce);
        else {
            for (int i=0;i<9;i++) seq.thenIdle(1).thenExecute(() -> t.power(4000));
            seq.thenIdle(1).thenExecute(() -> t.power(3999)).thenIdle(1)
                    .thenWaitUntil(() -> t.check(t.station.menuDelay()==0 && t.level.getGameTime()%10==0, "Print window"))
                    .thenExecute(t::blockedThenPaid).thenIdle(5).thenExecute(t::reopen).thenIdle(2).thenExecute(t::checkPaid);
        }
        if (!breakDock) AndroidStationRestart.append(seq,t);
        seq.thenExecute(t::finish).thenSucceed();
    }
}
