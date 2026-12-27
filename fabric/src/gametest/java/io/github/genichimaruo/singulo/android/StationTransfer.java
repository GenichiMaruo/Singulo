package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/** Server GameTest only. One station unit, one private box. Never expose kept stacks to automation. */
public final class StationTransfer {
    public interface Binding {
        StationTransfer singulo$transfer();
        UUID singulo$printerOwner();
    }
    public static final int SLOT = 2;
    static final String ID = "android_transfer_upgrade";
    static final String KEY = "kept0";
    // RC2 keys kept0.Items and android0 keep their original meanings after the old unit is forgotten.
    static final String SOURCE = "singulo:former_unit", OWNER = "singulo:former_owner";

    private final OwnedAndroidStation station;
    private final SimpleContainer kept = new SimpleContainer(GearHandoff.SIZE);
    private GearHandoff.Transfer ticket;
    private UUID source, owner, dismantling;
    private Tag unresolved;
    private RuinAndroid candidate;
    private boolean paying, broken;

    public StationTransfer(OwnedAndroidStation station) { this.station = station; }
    static StationTransfer of(OwnedAndroidStation s) { return ((Binding)s).singulo$transfer(); }
    private UUID printerOwner() { return ((Binding)station).singulo$printerOwner(); }

    static void supplyUpgrade() {
        var key = SinguloFabric.id(ID);
        if (!BuiltInRegistries.ITEM.containsKey(key))
            Registry.register(BuiltInRegistries.ITEM, key, new SinguloItem(new Item.Properties(),2,false));
    }

    public static boolean accepts(ItemStack stack) { return AndroidGear.named(stack,ID); }
    public boolean enabled() { return accepts(station.slots().getItem(SLOT)); }

    public static StationTransfer home(RuinAndroid u) {
        var pos = u.home();
        if (pos == null || !(u.level() instanceof ServerLevel level) || !level.isLoaded(pos)
                || !(level.getBlockEntity(pos) instanceof OwnedAndroidStation s)
                || s.isRemoved() || !s.serves(u)) return null;
        return of(s);
    }

    private boolean live(ServerLevel level) {
        return !broken && station.getLevel() == level && !station.isRemoved()
                && level.isLoaded(station.getBlockPos()) && level.getBlockEntity(station.getBlockPos()) == station;
    }

    // Called only through the existing crouch callback (reach, permissions and shield checks).
    public void insert(ServerPlayer player, ItemStack stack) {
        if (!live(player.serverLevel()) || !accepts(stack)) return;
        if (!station.mayOperate(player)) {
            player.displayClientMessage(Component.translatable("gui.singulo.android_station.locked"), true);
            return;
        }
        var name = stack.getHoverName();
        if (!station.slots().getItem(SLOT).isEmpty()) {
            player.displayClientMessage(Component.translatable("message.singulo.android_station.full", name), true);
            return;
        }
        station.slots().setItem(SLOT,stack.copyWithCount(1));
        if (!player.hasInfiniteMaterials()) stack.shrink(1);
        player.displayClientMessage(Component.translatable("message.singulo.android_station.inserted", name, 1), true);
        player.serverLevel().playSound(null, station.getBlockPos(), SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.8F, 1.2F);
    }

    /** Transfer can be requested by a live owner menu, or by the death hook for this exact linked unit. */
    public boolean deposit(RuinAndroid u, ServerPlayer player, FieldMenu menu) {
        if (home(u) != this || !enabled() || paying || broken || ticket != null || unresolved != null
                || !kept.isEmpty() || !u.owner().equals(printerOwner())) return false;
        var id = u.getUUID();
        var next = player == null ? GearHandoff.onLoss(u,station,kept)
                : GearHandoff.stage(player,menu,station,id,kept);
        if (next == null) return false;
        owner = u.owner();
        source = id;
        ticket = next;
        station.setChanged();
        return true;
    }

    public void dismantled(RuinAndroid actor) {
        if (station.serves(actor) && ((GearHandoff.Reverse)actor).singulo$reversing())
            dismantling = actor.getUUID();
    }

    public boolean released(UUID former) {
        if (!former.equals(dismantling) || station.linkedAndroid()!=null) return false;
        dismantling = null;
        return true;
    }

    public boolean busy() { return paying; }
    boolean pendingFor(UUID former) { return ticket != null && source.equals(former); }

    // Called only at the station's actual spawn site, before the normal payment. Do not create a second unit.
    public boolean spawn(ServerLevel level, Entity entity) {
        if (ticket == null) return !broken && unresolved == null && level.addFreshEntity(entity);
        if (!(entity instanceof RuinAndroid next) || paying || !ready(level,next)) return false;
        var memory = station.slots().getItem(OwnedAndroidStation.MEMORY).copy();
        var kit = station.slots().getItem(OwnedAndroidStation.KIT).copy();
        long power = station.powerInput().getAmount();
        paying = true;
        try {
            if (!level.addFreshEntity(next)) return false;
            if (ticket == null || !ready(level,next) || level.getEntity(next.getUUID()) != next
                    || !ItemStack.matches(memory,station.slots().getItem(OwnedAndroidStation.MEMORY))
                    || !ItemStack.matches(kit,station.slots().getItem(OwnedAndroidStation.KIT))
                    || station.powerInput().getAmount() < power) {
                next.discard();
                return false;
            }
            candidate = next;
            return true;
        } finally {
            if (candidate == null) paying = false;
        }
    }

    private boolean ready(ServerLevel level, RuinAndroid next) {
        return live(level) && station.linkedAndroid() == null && owner.equals(printerOwner())
                && next.isAlive() && next.level()==level && station.getBlockPos().equals(next.home())
                && ticket.compatible(source,next);
    }

    // Called at the return of the original tick. Only the successful print branch assigns the new UUID.
    public void afterTick(ServerLevel level) {
        var next = candidate;
        if (next == null) return;
        candidate = null;
        paying = false;
        if (live(level) && ticket != null && owner.equals(printerOwner()) && ticket.receive(source,next)) {
            ticket = null;
            owner = source = null;
            station.setChanged();
        }
    }

    public void save(CompoundTag tag, HolderLookup.Provider regs) {
        if (unresolved != null) {
            tag.put(KEY,unresolved.copy());
            return;
        }
        if (ticket == null || kept.isEmpty()) {
            tag.remove(KEY);
            return;
        }
        var list = NonNullList.withSize(GearHandoff.SIZE, ItemStack.EMPTY);
        for (int i=0; i<list.size(); i++) list.set(i,kept.getItem(i));
        var box = ContainerHelper.saveAllItems(new CompoundTag(),list,regs);
        box.putUUID(SOURCE,source);
        box.putUUID(OWNER,owner);
        tag.put(KEY,box);
    }

    private static boolean valid(int slot, ItemStack stack) {
        if (slot==4 || slot==34) return FieldMiningGoal.miningTool(stack);
        if (slot>=5 && slot<AndroidGear.FIRST) return true;
        return stack.getCount() <= AndroidGear.limit(slot,stack);
    }

    public void load(CompoundTag tag, HolderLookup.Provider regs) {
        ticket = null;
        candidate = null;
        source = owner = dismantling = null;
        paying = false;
        kept.clearContent();
        unresolved = null;
        if (!tag.contains(KEY)) return;
        // Preserve unresolved data verbatim. Never infer a source UUID from an unbound legacy box.
        unresolved = tag.get(KEY).copy();
        if (!(unresolved instanceof CompoundTag box)) return;
        if (box.isEmpty()) { unresolved = null; return; }
        if (!box.contains("Items", Tag.TAG_LIST)) return;
        var rows = box.getList("Items",Tag.TAG_COMPOUND);
        if (((ListTag)box.get("Items")).size()!=rows.size()) return;
        if (rows.isEmpty()) { unresolved = null; return; }
        var entries = NonNullList.withSize(GearHandoff.SIZE, ItemStack.EMPTY);
        boolean supported = true;
        for (int i=0; i<rows.size(); i++) {
            var row = rows.getCompound(i);
            if (!row.contains("Slot",Tag.TAG_BYTE)) return;
            int slot = Byte.toUnsignedInt(row.getByte("Slot"));
            if (slot>=entries.size() || !entries.get(slot).isEmpty()) return;
            var item = ItemStack.parse(regs,row).orElse(ItemStack.EMPTY);
            if (item.isEmpty() || item.getCount()>Math.min(64,item.getMaxStackSize())) return;
            if (!valid(slot,item)) supported = false;
            entries.set(slot,item);
        }
        for (int i=0; i<entries.size(); i++) kept.setItem(i,entries.get(i));
        // Valid but unbound inventory can be recovered on a physical break, never on a paid print.
        if (!supported || !box.hasUUID(OWNER) || !box.hasUUID(SOURCE) || !box.getUUID(OWNER).equals(printerOwner())
                || station.linkedAndroid()!=null && !station.linkedAndroid().equals(box.getUUID(SOURCE))) return;
        source = box.getUUID(SOURCE);
        owner = box.getUUID(OWNER);
        ticket = GearHandoff.Transfer.restore(source,owner,station,kept);
        unresolved = null;
    }

    /** Invoked before vanilla releases the public inventory. Never add its upgrade to this drop list. */
    public void onBreak(ServerLevel level) {
        if (!live(level)) return;
        broken = true;
        if (!kept.isEmpty()) unresolved = null;
        ticket = null;
        source = owner = dismantling = null;
        for (int i=0; i<kept.getContainerSize(); i++) {
            var item = kept.removeItemNoUpdate(i);
            if (!item.isEmpty()) Block.popResource(level,station.getBlockPos(),item);
        }
    }
}
