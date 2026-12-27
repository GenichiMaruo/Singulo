package io.github.genichimaruo.singulo.android;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import static io.github.genichimaruo.singulo.android.AndroidGear.*;

/** Server-test actor side only. No transfer slot, machine inventory, network or new persistence keys. */
public final class GearHandoff {
    private GearHandoff() {}
    static final int SIZE = WEAPON + 1;
    private static final Set<UUID> MOVING = new HashSet<>();

    public interface Reverse {
        boolean singulo$reversing();
        void singulo$reverse();
    }

    private static boolean idle(RuinAndroid u) {
        var data = u.work.assignment();
        return !u.busy() && !u.isPassenger() && !u.isVehicle() && !u.hasPitAssignmentForGear()
                && u.constructionStation() == null && !u.hasConstructionCargo()
                && !data.contains("work_state") && !data.contains("work_order")
                && !data.contains("work_personal") && !data.contains("mining_dimension");
    }

    private static RuinAndroid current(ServerPlayer p, FieldMenu menu) {
        if (p == null || menu == null || menu.kind != FieldMenu.Kind.GEAR || p.containerMenu != menu || !menu.stillValid(p)
                || !menu.getCarried().isEmpty()) return null;
        var u = ((Binding)(Object)menu).singulo$subject();
        if (u == null || !p.getUUID().equals(u.owner()) || !((Cells)u).singulo$canEquip()
                || ((Reverse)u).singulo$reversing() || !idle(u)) return null;
        return u;
    }

    private static boolean linked(OwnedAndroidStation station, RuinAndroid u) {
        return u.isAlive() && registered(station, u);
    }

    private static boolean registered(OwnedAndroidStation station, RuinAndroid u) {
        return u.level() instanceof ServerLevel level && level.getEntity(u.getUUID()) == u
                && !u.isRemoved() && station.serves(u) && !station.isRemoved()
                && level.isLoaded(station.getBlockPos()) && level.getBlockEntity(station.getBlockPos()) == station;
    }

    private static boolean fitsBody(RuinAndroid u, ItemStack[] contents) {
        boolean builtIn = u instanceof AdvancedAndroid a && a.builtInPack();
        if (builtIn && !contents[PACK].isEmpty()) return false;
        int count = builtIn ? END - FIRST : size(contents[PACK]);
        for (int i=FIRST+count; i<END; i++) if (!contents[i].isEmpty()) return false;
        return true;
    }

    // Validate the entire inventory before taking anything. Unsupported custody stops disassembly.
    private static ItemStack[] inspect(RuinAndroid u) {
        var root = u.work.assignment();
        if (root.contains("items") && !root.contains("items", Tag.TAG_COMPOUND)) return null;
        var items = root.getCompound("items");
        if (items.contains("Items") && !items.contains("Items", Tag.TAG_LIST)) return null;
        var rows = items.getList("Items", Tag.TAG_COMPOUND);
        if (items.contains("Items") && rows.size() != ((ListTag)items.get("Items")).size()) return null;
        var stacks = new ItemStack[SIZE];
        java.util.Arrays.fill(stacks, ItemStack.EMPTY);
        for (int i=0; i<rows.size(); i++) {
            var row = rows.getCompound(i);
            if (!row.contains("Slot", Tag.TAG_BYTE)) return null;
            int slot = Byte.toUnsignedInt(row.getByte("Slot"));
            if (slot >= SIZE || !stacks[slot].isEmpty()) return null;
            ItemStack stack;
            if ((slot >= 4 && slot < FIRST) || slot == 34) {
                stack = ItemStack.parse(u.registryAccess(), row).orElse(ItemStack.EMPTY);
                if ((slot == 4 || slot == 34) && !FieldMiningGoal.miningTool(stack)) return null;
            } else stack = read(u, slot);
            if (stack == null || stack.isEmpty() || stack.getCount() > Math.min(stack.getMaxStackSize(), 64)) return null;
            stacks[slot] = stack;
        }
        if (!fitsBody(u, stacks) || !ItemStack.matches(stacks[PLATE], u.getItemBySlot(EquipmentSlot.CHEST))
                || !ItemStack.matches(stacks[WEAPON], u.getMainHandItem())
                || stacks[BATTERY].getCount() != ((Cells)u).singulo$cells()) return null;
        return stacks;
    }

    public static boolean emptyForResume(RuinAndroid u) {
        if (!u.isGuard() || u.owner() == null || !idle(u)) return false;
        var all = inspect(u);
        if (all == null) return false;
        for (var stack : all) if (!stack.isEmpty()) return false;
        return true;
    }

    // The station must reserve an empty, non-exposed kept(unit) and authorize the current sender.
    static Transfer stage(ServerPlayer p, FieldMenu menu, OwnedAndroidStation station, UUID old, SimpleContainer kept) {
        var u = current(p, menu);
        if (u == null || station == null || kept == null || !u.getUUID().equals(old) || !linked(station,u)
                || kept.getClass() != SimpleContainer.class || kept.getContainerSize() != SIZE || !kept.isEmpty()) return null;
        return reserve(p, menu, u, station, kept);
    }

    static Transfer onLoss(RuinAndroid u, OwnedAndroidStation station, SimpleContainer kept) {
        if (u.isAlive() || !registered(station,u) || !idle(u) || ((Reverse)u).singulo$reversing()
                || kept.getContainerSize()!=SIZE || !kept.isEmpty()) return null;
        return reserve(null, null, u, station, kept);
    }

    private static Transfer reserve(ServerPlayer p, FieldMenu menu, RuinAndroid u,
                                    OwnedAndroidStation station, SimpleContainer kept) {
        var all = inspect(u);
        if (all == null || java.util.Arrays.stream(all).allMatch(ItemStack::isEmpty)) return null;
        var transfer = new Transfer(u, station, all, kept);
        return move(p, menu, u, all, transfer) ? transfer : null;
    }

    /** RC2 AndroidMenu.BUTTON_DISMANTLE, scoped strictly to FieldMenu.GEAR. */
    public static boolean dismantle(ServerPlayer p, FieldMenu menu) {
        var u = current(p, menu);
        if (u == null) return false;
        var all = inspect(u);
        if (all == null) return false;
        if (u.home() != null && !u.level().isLoaded(u.home())) return false;
        var destination = StationTransfer.home(u);
        if (u.home() != null && destination == null) return false;
        if (destination != null && destination.enabled() && !emptyForResume(u))
            return destination.deposit(u, p, menu);
        return move(p, menu, u, all, null);
    }

    private static boolean move(ServerPlayer p, FieldMenu menu, RuinAndroid u, ItemStack[] all, Transfer transfer) {
        if (!MOVING.add(u.getUUID())) return false;
        var spawned = new ArrayList<ItemEntity>();
        boolean committed = false;
        try {
            for (int i=0; i<SIZE; i++) {
                if (all[i].isEmpty()) continue;
                if (transfer != null) transfer.kept.setItem(i, all[i].copy());
                else {
                    var item = u.spawnAtLocation(all[i].copy());
                    if (item == null || item.isRemoved()) return false;
                    spawned.add(item);
                }
            }
            int released = 0;
            if (transfer == null) for (var stack : all) {
                if (stack.isEmpty()) continue;
                var drop = spawned.get(released++);
                if (drop.isRemoved() || p.serverLevel().getEntity(drop.getUUID()) != drop
                        || !ItemStack.matches(stack, drop.getItem())) return false;
            }
            if (!same(all, inspect(u))) return false;
            if (p == null) {
                if (transfer == null || u.isAlive() || !idle(u)) return false;
            } else if (current(p,menu) != u) return false;
            if (transfer != null && (!registered(transfer.station,u) || !transfer.intact())) return false;
            var data = u.work.assignment();
            if (data.contains("items")) data.getCompound("items").put("Items", new ListTag());
            u.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            u.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            ((Cells)u).singulo$cells(0);
            if (u.charge() > u.maxCharge()) u.setCharge(u.maxCharge());
            u.work.personalMask = 0;
            u.setTarget(null);
            u.getNavigation().stop();
            if (p != null) ((Reverse)u).singulo$reverse();
            committed = true;
            if (p != null) p.closeContainer();
            return true;
        } finally {
            if (!committed) {
                for (var item : spawned) item.discard();
                if (transfer != null) transfer.kept.clearContent();
            }
            MOVING.remove(u.getUUID());
        }
    }

    private static boolean same(ItemStack[] a, ItemStack[] b) {
        if (b == null) return false;
        for (int i=0;i<SIZE;i++) if (!ItemStack.matches(a[i],b[i])) return false;
        return true;
    }

    /** A single reserved equipment delivery. The machine must hold the box until print is paid.
     * No Fabric upgrade or persistence is assumed. This object is not a second source of stacks. */
    static final class Transfer {
        private final UUID sender, owner;
        private final OwnedAndroidStation station;
        private final ItemStack[] expected;
        private final SimpleContainer kept;
        private boolean used;
        private Transfer(RuinAndroid u, OwnedAndroidStation station, ItemStack[] expected, SimpleContainer kept) {
            this(u.getUUID(), u.owner(), station, expected, kept);
        }

        private Transfer(UUID sender, UUID owner, OwnedAndroidStation station, ItemStack[] expected, SimpleContainer kept) {
            this.sender = sender;
            this.owner = owner;
            this.station = station;
            this.expected = expected;
            this.kept = kept;
        }

        private boolean intact() {
            for (int i=0;i<SIZE;i++) if (!ItemStack.matches(expected[i],kept.getItem(i))) return false;
            return true;
        }

        static Transfer restore(UUID sender, UUID owner, OwnedAndroidStation station, SimpleContainer kept) {
            var expected = new ItemStack[SIZE];
            for (int i=0; i<SIZE; i++) expected[i] = kept.getItem(i).copy();
            return new Transfer(sender, owner, station, expected, kept);
        }

        boolean compatible(UUID old, RuinAndroid next) {
            return !used && next != null && sender.equals(old) && !sender.equals(next.getUUID())
                    && owner.equals(next.owner()) && !next.printed() && next.printProgress(0)==0
                    && !((Reverse)next).singulo$reversing() && emptyForResume(next)
                    && fitsBody(next,expected) && intact();
        }

        boolean receive(UUID old, RuinAndroid next) {
            if (!compatible(old,next) || !linked(station, next)) return false;
            // Prepare all serialized values before consuming any slot. Preserve stack components and counts.
            var rows = new ListTag();
            for (int i=0;i<SIZE;i++) {
                var item = kept.getItem(i);
                if (item.isEmpty()) continue;
                var tag = (CompoundTag)item.save(next.registryAccess());
                tag.putByte("Slot",(byte)i);
                rows.add(tag);
            }
            used = true;
            for (int i=0;i<SIZE;i++) kept.removeItemNoUpdate(i);
            var data = next.work.assignment();
            var items = data.getCompound("items");
            items.put("Items",rows);
            data.put("items",items);
            next.work.personalMask = next.work.occupiedBaseMask();
            AndroidGear.restored(next, new CompoundTag());
            next.setCharge(next.maxCharge());
            return true;
        }
    }
}
