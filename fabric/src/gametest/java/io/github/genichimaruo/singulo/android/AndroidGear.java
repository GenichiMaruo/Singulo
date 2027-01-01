package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Server GameTest only. Mutations use the live menu cursor and the existing work inventory. */
public final class AndroidGear {
    private AndroidGear() {}
    public static int capacity(RuinAndroid u, int base, boolean advanced) {
        if (advanced != (u instanceof AdvancedAndroid)) return base;
        return base + RuinAndroid.CHARGE_MAX / 2 * ((Cells)u).singulo$cells();
    }

    public interface Binding { RuinAndroid singulo$subject(); }
    public interface Cells {
        boolean singulo$canEquip();
        int singulo$cells();
        void singulo$cells(int count);
    }
    static final int PLATE=1, BATTERY=2, PACK=3, FIRST=10, END=34, WEAPON=41;
    static final String BASIC="android_backpack_upgrade", PLUS="android_reinforced_backpack_upgrade",
            LARGE="android_large_backpack_upgrade", CELL="android_battery_upgrade";

    static void supplyPacks() {
        for (String name : new String[]{PLUS, LARGE}) {
            var key = SinguloFabric.id(name);
            if (!BuiltInRegistries.ITEM.containsKey(key))
                Registry.register(BuiltInRegistries.ITEM, key, new SinguloItem(new Item.Properties(), name.equals(PLUS) ? 3 : 4, false));
        }
    }

    static boolean named(ItemStack stack, String id) {
        return !stack.isEmpty() && SinguloFabric.id(id).equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    static int size(ItemStack stack) {
        return named(stack, BASIC) ? 12 : named(stack, PLUS) ? 18 : named(stack, LARGE) ? 24 : 0;
    }

    private static boolean builtIn(RuinAndroid u) {
        return u instanceof AdvancedAndroid a && a.builtInPack();
    }

    private static boolean managed(int slot) {
        return slot == BATTERY || slot == PACK || slot == PLATE || slot == WEAPON || slot >= FIRST && slot < END;
    }

    static int limit(int slot, ItemStack stack) {
        return switch (slot) {
            case BATTERY -> named(stack, CELL) ? 2 : 0;
            case PACK -> size(stack) > 0 ? 1 : 0;
            case PLATE -> stack.getItem() instanceof AndroidArmorPlateItem ? 1 : 0;
            case WEAPON -> stack.getItem() instanceof AndroidWeaponModuleItem ? 1 : 0;
            default -> slot >= FIRST && slot < END ? Math.min(64, stack.getMaxStackSize()) : 0;
        };
    }

    // Null means ambiguous or unreadable custody. Never silently normalize or overwrite it.
    static ItemStack read(RuinAndroid u, int slot) {
        var root = u.work.assignment();
        if (!managed(slot) || root.contains("items") && !root.contains("items", Tag.TAG_COMPOUND)) return null;
        var items = root.getCompound("items");
        if (items.contains("Items") && !items.contains("Items", Tag.TAG_LIST)) return null;
        var rows = items.getList("Items", Tag.TAG_COMPOUND);
        if (items.contains("Items") && ((ListTag) items.get("Items")).size() != rows.size()) return null;
        ItemStack value = ItemStack.EMPTY;
        for (var row : rows) {
            var saved = (CompoundTag) row;
            if (!saved.contains("Slot", Tag.TAG_BYTE)) return null;
            if (Byte.toUnsignedInt(saved.getByte("Slot")) != slot) continue;
            if (!value.isEmpty()) return null;
            value = ItemStack.parse(u.registryAccess(), saved).orElse(ItemStack.EMPTY);
            if (value.isEmpty() || value.getCount() > limit(slot, value)) return null;
        }
        return value;
    }

    private static void write(RuinAndroid u, int slot, ItemStack next) {
        var root = u.work.assignment();
        var items = root.getCompound("items");
        var rows = items.getList("Items", Tag.TAG_COMPOUND);
        var saved = next.isEmpty() ? null : (CompoundTag) next.save(u.registryAccess());
        rows.removeIf(x -> ((CompoundTag)x).getByte("Slot") == slot);
        if (saved != null) {
            saved.putByte("Slot", (byte) slot);
            rows.add(saved);
        }
        items.put("Items", rows);
        root.put("items", items);
    }

    static int slots(RuinAndroid u) {
        if (builtIn(u)) return 24;
        var pack = read(u, PACK);
        return pack == null ? 0 : size(pack);
    }

    private static boolean fits(RuinAndroid u, int capacity) {
        for (int i=FIRST; i<END; i++) {
            var item = read(u, i);
            if (item == null || i >= FIRST + capacity && !item.isEmpty()) return false;
        }
        return true;
    }

    private static EquipmentSlot mirror(int slot) {
        return slot == PLATE ? EquipmentSlot.CHEST : slot == WEAPON ? EquipmentSlot.MAINHAND : null;
    }

    private static boolean consistent(RuinAndroid u, int slot, ItemStack item) {
        var equip = mirror(slot);
        return equip == null || u.getItemBySlot(equip).isEmpty() || ItemStack.matches(u.getItemBySlot(equip), item);
    }

    private static void refresh(RuinAndroid u, int slot, ItemStack next) {
        var equip = mirror(slot);
        if (equip != null) u.setItemSlot(equip, next.copy());
        if (slot == BATTERY) {
            var cells = (Cells)u;
            int before = cells.singulo$cells();
            cells.singulo$cells(next.getCount());
            if (before > next.getCount() && u.charge() > u.maxCharge()) u.setCharge(u.maxCharge());
        }
    }

    public static void restored(RuinAndroid u, CompoundTag tag) {
        ((Cells)u).singulo$cells(0);
        if (!u.isGuard() || u.owner() == null || tag.getBoolean("dismantling")) return;
        var cells = read(u, BATTERY);
        if (cells != null && !cells.isEmpty()) {
            ((Cells)u).singulo$cells(cells.getCount());
            // AndroidLifecycle has already limited charge against the previous capacity.
            if (tag.contains("charge", Tag.TAG_ANY_NUMERIC)) u.setCharge(tag.getInt("charge"));
        }
        for (int slot : new int[]{PLATE,WEAPON}) {
            var stack = read(u, slot);
            if (stack != null && !stack.isEmpty() && consistent(u, slot, stack)) refresh(u, slot, stack);
        }
    }

    /** Left pickup or half pickup. No client-supplied entity, stack, or amount. */
    static boolean click(ServerPlayer p, FieldMenu menu, int slot, boolean right) {
        if (menu.kind != FieldMenu.Kind.GEAR || p.containerMenu != menu || !menu.stillValid(p) || !managed(slot)) return false;
        RuinAndroid u = ((Binding)(Object)menu).singulo$subject();
        if (u == null || !p.getUUID().equals(u.owner()) || u.isWorking() || !((Cells)u).singulo$canEquip()) return false;
        if (slot >= FIRST && slot < END && slot >= FIRST + slots(u)) return false;
        var old = read(u, slot);
        var cursor = menu.getCarried();
        if (old == null || !consistent(u, slot, old) || old.isEmpty() && cursor.isEmpty()) return false;
        if (slot == PACK && (builtIn(u) || !fits(u, right ? 0 : size(cursor)))) return false;
        ItemStack next, rest;
        if (cursor.isEmpty()) {
            int n = right ? (old.getCount()+1)/2 : old.getCount();
            next = old.copyWithCount(old.getCount()-n);
            rest = old.copyWithCount(n);
        } else {
            int cap = limit(slot, cursor);
            if (cap == 0 || cursor.getCount() > cursor.getMaxStackSize()) return false;
            if (old.isEmpty() || ItemStack.isSameItemSameComponents(old, cursor)) {
                int n = Math.min(cap-old.getCount(), right ? 1 : cursor.getCount());
                if (n <= 0) return false;
                next = cursor.copyWithCount(old.getCount()+n);
                rest = cursor.copyWithCount(cursor.getCount()-n);
            } else {
                if (cursor.getCount() > cap) return false;
                next = cursor.copy();
                rest = old;
            }
        }
        write(u, slot, next);
        refresh(u, slot, next);
        menu.setCarried(rest.isEmpty() ? ItemStack.EMPTY : rest);
        return true;
    }

    /** After FieldMenu's tool/order recovery. Never touch reserved cargo, base carry or unknown equipment. */
    public static void release(RuinAndroid u) {
        if (!u.isGuard() || u.owner() == null || u.isAlive()) return;
        var data = u.work.assignment();
        if (data.contains("escrow_request") || data.contains("escrow_owner") || data.contains("escrow_dimension")) return;
        for (int slot=PLATE; slot<=WEAPON; slot++) {
            if (!managed(slot)) continue;
            var item = read(u, slot);
            if (item == null || item.isEmpty() || !consistent(u, slot, item)) continue;
            write(u, slot, ItemStack.EMPTY);
            if (mirror(slot) != null) refresh(u, slot, ItemStack.EMPTY);
            if (u.spawnAtLocation(item.copy()) == null) {
                write(u, slot, item);
                if (mirror(slot) != null) refresh(u, slot, item);
            } else if (slot == BATTERY) {
                ((Cells)u).singulo$cells(0);
            }
        }
    }
}
