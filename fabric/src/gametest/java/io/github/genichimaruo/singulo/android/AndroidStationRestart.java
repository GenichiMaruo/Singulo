package io.github.genichimaruo.singulo.android;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Extra tail of the paid-print test in the existing two-process persistence profile.
 * Leave the initial full set of assertions intact in both runs. Never seed the old site on reopen. */
final class AndroidStationRestart {
    private static final String PHASE = System.getProperty("singulo.fabric.persistencePhase", "standard");
    private static final int ORIGIN = 12_335_032;
    static final int PAID_SITE = 2;

    static int freshOffset() { return PHASE.equals("reopen") ? 8_192 : 0; }
    static BlockPos site(int area, int maxY) {
        return new BlockPos(ORIGIN + area * 256, maxY - 36, ORIGIN);
    }

    static void append(GameTestSequence sequence, StationTransferRegression t) {
        if (Boolean.getBoolean("singulo.fabric.tierFourLoot")) return;
        var proof = new AndroidStationRestart(t);
        if (PHASE.equals("seed")) {
            sequence.thenWaitUntil(() -> t.check(t.unit.printed(), "Paid guard not printed"))
                    .thenExecute(proof::storeAgain)
                    .thenWaitUntil(() -> t.check(t.unit.isRemoved() && t.station.linkedAndroid()==null, "Second departure"));
            for (int i=0;i<9;i++) sequence.thenIdle(1).thenExecute(() -> t.power(4000));
            sequence.thenIdle(1).thenExecute(() -> t.power(3999));
        } else if (PHASE.equals("reopen")) {
            sequence.thenExecute(() -> {
                var pos = proof.pos;
                t.check(!pos.equals(t.pos), "Reopen reused fresh test site");
                t.level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
                t.level.getChunkAt(pos);
                proof.logReadiness("requested");
            }).thenWaitUntil(() -> t.check(proof.tracked(), "Waiting for saved station entity tracking"))
                    .thenExecute(() -> proof.logReadiness("ready"));
        } else return;

        sequence.thenWaitUntil(() -> t.check(t.level.getGameTime()%10 == 0, "Expected print boundary"))
                .thenExecute(proof::inspectPending);
        if (PHASE.equals("reopen")) {
            sequence.thenExecute(proof::complete).thenIdle(10).thenExecute(() -> {
                proof.verifyRecipient();
                proof.marker();
                t.level.setChunkForced(proof.pos.getX() >> 4, proof.pos.getZ() >> 4, false);
            });
        } else sequence.thenExecute(proof::marker);
    }

    private final StationTransferRegression t;
    private final BlockPos pos;
    private final NonNullList<ItemStack> items = NonNullList.withSize(GearHandoff.SIZE,ItemStack.EMPTY);
    private OwnedAndroidStation dock;
    private UUID owner, previous, recipient;

    private AndroidStationRestart(StationTransferRegression t) {
        this.t = t;
        pos = site(PAID_SITE,t.level.getMaxBuildHeight());
    }

    private void storeAgain() {
        t.check(t.pos.equals(pos) && t.station.serves(t.unit) && t.station.powerInput().getAmount()==0
                && t.station.slots().getItem(OwnedAndroidStation.KIT).isEmpty(), "Wrong seed site or balance");
        // Only a fresh kit is supplied. Reuse all six stacks received from the actual first transfer.
        t.station.slots().setItem(OwnedAndroidStation.KIT,HandoffRegression.supply(AndroidUpgrades.KIT,1));
        t.former = t.unit.getUUID();
        t.unit.moveTo(Vec3.atBottomCenterOf(pos.north(2)));
        t.owner.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        t.owner.interactOn(t.unit,InteractionHand.MAIN_HAND);
        t.check(t.owner.containerMenu instanceof FieldMenu gear && gear.kind == FieldMenu.Kind.GEAR
                && gear.clickMenuButton(t.owner,0) && GearHandoff.emptyForResume(t.unit), "Re-store failed");
    }

    private void inspectPending() {
        t.check(t.level.getBlockEntity(pos) instanceof OwnedAndroidStation, "No saved transfer station");
        dock = (OwnedAndroidStation)t.level.getBlockEntity(pos);
        var saved = dock.saveWithFullMetadata(t.level.registryAccess());
        var box = saved.getCompound(StationTransfer.KEY);
        t.check(box.hasUUID(StationTransfer.OWNER) && box.hasUUID(StationTransfer.SOURCE)
                && saved.hasUUID("owner"), "Missing restart receipt");
        owner = box.getUUID(StationTransfer.OWNER);
        previous = box.getUUID(StationTransfer.SOURCE);
        if (PHASE.equals("seed"))
            t.check(t.former.equals(previous) && t.owner.getUUID().equals(owner), "Wrong original identity");
        t.check(owner.equals(saved.getUUID("owner")) && StationTransfer.of(dock).pendingFor(previous)
                && StationTransfer.of(dock).enabled() && dock.linkedAndroid()==null && dock.menuDelay()==0
                && dock.slots().getItem(OwnedAndroidStation.KIT).getCount()==1
                && dock.powerInput().getAmount()==39_999 && t.level.getEntity(previous)==null
                && t.level.getEntitiesOfClass(RuinAndroid.class,new AABB(pos).inflate(8)).isEmpty()
                && t.level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(8)).isEmpty(),
                "Receipt, charge, kit or vacancy changed before last FE");
        ContainerHelper.loadAllItems(box,items,t.level.registryAccess());
        var buffer = new SimpleContainer(items.size());
        for (int i=0;i<items.size();i++) buffer.setItem(i,items.get(i));
        t.checkBuffer(buffer);
        t.check(items.stream().filter(s -> !s.isEmpty()).count()==6, "Additional cargo");
    }

    // The paid spawn requires level.getEntity(uuid) to resolve the actor it just added.
    // Check the actual server condition before supplying the final FE, never retry the payment.
    private boolean tracked() {
        return t.level.areEntitiesLoaded(new net.minecraft.world.level.ChunkPos(pos).toLong())
                && t.level.isPositionEntityTicking(pos);
    }

    private void logReadiness(String point) {
        org.slf4j.LoggerFactory.getLogger("SinguloAndroidTest").info(
                "AndroidTransferTracking point={} tick={} tracked={}", point, t.level.getGameTime(), tracked());
    }

    private void complete() {
        t.check(tracked(), "Saved station lost entity tracking before payment");
        try (var tx = Transaction.openOuter()) {
            t.check(dock.powerInput().insert(1,tx)==1, "Last FE refused");
            tx.commit();
        }
        dock.tick(t.level);
        recipient = dock.linkedAndroid();
        verifyRecipient();
    }

    private void verifyRecipient() {
        t.check(recipient!=null && !recipient.equals(previous) && recipient.equals(dock.linkedAndroid()),
                "Missing or incorrect recipient link, FE=" + dock.powerInput().getAmount());
        t.check(t.level.getEntity(recipient) instanceof AxeAndroid, "Linked actor not tracked");
        t.check(dock.powerInput().getAmount()==0 && dock.slots().getItem(OwnedAndroidStation.KIT).isEmpty(),
                "Final payment or kit not consumed exactly once");
        t.check(!dock.saveWithFullMetadata(t.level.registryAccess()).contains(StationTransfer.KEY),
                "Custody still held after payment");
        t.check(t.level.getEntitiesOfClass(RuinAndroid.class,new AABB(pos).inflate(8)).size()==1,
                "Missing or duplicate recipient");
        t.check(t.level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(8)).isEmpty(),
                "Unexpected items near the paid station");
        var actor = (AxeAndroid)t.level.getEntity(recipient);
        t.check(dock.serves(actor) && owner.equals(actor.owner()) && actor.maxCharge()==5600
                && actor.charge()==5600 && AndroidGear.slots(actor)==24, "Reopened recipient");
        for (int i=0;i<items.size();i++) {
            if (items.get(i).isEmpty()) continue;
            var received = AndroidGear.read(actor,i);
            t.check(received!=null && ItemStack.matches(received,items.get(i)), "Changed cargo slot " + i);
        }
        t.check(FieldMiningGoal.inventory(actor).size()==6, "Repeated or extra delivery");
    }

    private void marker() {
        // Compare the two independent logs as well as the in-game assertions. No UUIDs or proof
        // items need to be added to the world, and a same-process reload is not a passing pair.
        UUID receipt = UUID.nameUUIDFromBytes((owner + "/" + previous).getBytes(StandardCharsets.UTF_8));
        org.slf4j.LoggerFactory.getLogger("SinguloAndroidTest").info(
                "AndroidTransferCheckpoint phase={} jvm={} receipt={} fe={} actors={}",
                PHASE, java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime(),
                receipt, dock.powerInput().getAmount(), recipient==null ? 0 : 1);
    }
}
