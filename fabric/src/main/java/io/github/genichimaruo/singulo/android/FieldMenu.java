package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.machine.GuiFrame;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;

/** One owner, one mining procedure and one destination. No client-provided coordinates or equipment. */
public final class FieldMenu extends AbstractContainerMenu {
    public enum Kind { CONSOLE, RACK, PORT, GEAR }
    private static final java.util.Map<Kind, MenuType<FieldMenu>> TYPES = new java.util.EnumMap<>(Kind.class);
    public static MenuType<FieldMenu> type(Kind k) { return TYPES.get(k); }
    static void register() {
        String[] ids = {"android_work_console", "android_recipe_rack", "android_delivery_port", "android"};
        for (var k : Kind.values()) TYPES.put(k, Registry.register(BuiltInRegistries.MENU,
                SinguloFabric.id(ids[k.ordinal()]), new ExtendedScreenHandlerType<FieldMenu, BlockPos>((id, inv, pos) ->
                        client(id, inv, k), BlockPos.STREAM_CODEC)));
    }

    static FieldMenu client(int id, Inventory inv, Kind kind) {
        return new FieldMenu(id, inv, kind, null, null);
    }

    static void open(ServerPlayer p, FieldWorkshop node, RuinAndroid unit) {
        if (unit != null ? !mayEquip(p, unit) : !node.local(p)) return;
        var kind = unit != null ? Kind.GEAR : node.getBlockState().is(FieldWorkshop.PORT) ? Kind.PORT
                : node.getBlockState().is(FieldWorkshop.RACK) ? Kind.RACK : Kind.CONSOLE;
        p.openMenu(new ExtendedScreenHandlerFactory<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer who) {
                return unit != null ? unit.blockPosition() : node.getBlockPos();
            }
            @Override public Component getDisplayName() {
                return unit != null ? unit.getDisplayName() : node.getBlockState().getBlock().getName();
            }
            @Override public FieldMenu createMenu(int id, Inventory inv, Player who) {
                return new FieldMenu(id, inv, kind, node, unit);
            }
        });
    }

    private final FieldWorkshop node;
    private final RuinAndroid unit;
    public final Kind kind;
    private final Player viewer;
    private final DataSlot readyCount = DataSlot.standalone();
    private int count = 1;
    private RuinAndroid chosen;
    private final DataSlot amount = DataSlot.standalone(), active = DataSlot.standalone();
    private final DataSlot low = DataSlot.standalone(), high = DataSlot.standalone();
    public int width() {
        return switch (kind) { case CONSOLE -> 248; case RACK, GEAR -> 212; case PORT -> 176; };
    }
    public int height() {
        return switch (kind) { case CONSOLE -> 221; case RACK -> 230; case PORT -> 184; case GEAR -> 168; };
    }
    public int amount() { return amount.get(); }
    public boolean active() { return active.get() != 0; }
    public boolean canStart() {
        return kind == Kind.CONSOLE && !active() && chosenId() != 0
                && readyCount.get() > 0 && readyCount.get() == amount();
    }
    public int chosenId() { return (low.get() & 65535) | (high.get() << 16); }

    private FieldMenu(int id, Inventory inv, Kind kind, FieldWorkshop node, RuinAndroid unit) {
        super(type(kind), id);
        this.node = node;
        this.unit = unit;
        this.kind = kind;
        this.viewer = inv.player;
        addDataSlot(amount);
        addDataSlot(active);
        addDataSlot(low);
        addDataSlot(high);
        if (kind == Kind.CONSOLE) addDataSlot(readyCount);
        amount.set(count);
        // An index in the real inventory, never a copy of a live delivery port.
        int size = switch (kind) { case GEAR -> 2; case PORT -> 27; case RACK -> 54; case CONSOLE -> 18; };
        var storage = new SimpleContainer(size) {
            @Override public ItemStack getItem(int i) { return node == null ? super.getItem(i) : node.items.get(i); }
            @Override public void setItem(int i, ItemStack stack) {
                if (node == null) super.setItem(i, stack);
                else { node.items.set(i, stack); node.setChanged(); }
            }
            @Override public ItemStack removeItem(int i, int n) {
                if (node == null) return super.removeItem(i, n);
                var result = ContainerHelper.removeItem(node.items, i, n);
                if (!result.isEmpty()) node.setChanged();
                return result;
            }
            @Override public void setChanged() { if (node != null) node.setChanged(); else super.setChanged(); }
        };
        if (kind == Kind.CONSOLE) {
            for (int i : new int[]{14,15,11,10}) addSlot(new Slot(storage, i, switch (i) {
                case 14, 11 -> 124; default -> 168;
            }, i >= 14 ? 24 : 46) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return i >= 14 ? stack.is(FieldWorkshop.LOCATION) && FieldLocationCard.pos(stack) != null
                            : i == 11 && blank(stack);
                }
            });
            addSlot(new Slot(storage, 9, 124, 68) {
                @Override public boolean mayPlace(ItemStack s) { return false; }
                @Override public boolean mayPickup(Player p) { return false; }
            });
        } else if (kind == Kind.GEAR) {
            for (int i = 0; i < 2; i++) {
                int raw = i == 0 ? 4 : 34;
                if (unit != null) storage.setItem(i, gear(unit, raw));
                addSlot(new Slot(storage, i, 10 + i * 20, 43) {
                    @Override public int getMaxStackSize() { return 1; }
                    @Override public boolean mayPlace(ItemStack stack) {
                        return stack.getItem() instanceof AndroidMiningUpgradeItem && !stack.isEnchanted()
                                && !FieldMiningGoal.miningTool(storage.getItem(0))
                                && !FieldMiningGoal.miningTool(storage.getItem(1))
                                && (unit == null || !FieldMiningGoal.equipped(unit));
                    }
                });
            }
            if (unit != null) storage.addListener(c -> {
                writeGear(unit, 4, c.getItem(0));
                writeGear(unit, 34, c.getItem(1));
            });
        } else for (int i = 0; i < size; i++) {
            int slot = i;
            int x = kind == Kind.RACK ? (i % 9 == 0 ? 21 : 47 + (i % 9 - 1) * 18)
                    : GuiFrame.inventoryX(width()) + i % 9 * 18;
            addSlot(new Slot(storage, slot, x, 22 + i / 9 * 18) {
                @Override public boolean mayPlace(ItemStack stack) {
                    return kind == Kind.RACK && slot % 9 != 0
                            && emptyRack(storage)
                            && stack.is(FieldWorkshop.CARD)
                            && stack.getCount() == 1 && stack.getOrDefault(DataComponents.CUSTOM_DATA,
                                    CustomData.EMPTY).copyTag().contains("android_recipe");
                }
            });
        }
        for (int i = 0; i < 36; i++) addSlot(new Slot(inv, (i + 9) % 36, GuiFrame.inventoryX(width()) + i % 9 * 18,
                i < 27 ? GuiFrame.inventoryY(height()) + i / 9 * 18 : GuiFrame.hotbarY(height())));
    }

    // Server reads the live rack through getItem, client reads its synchronized slot copies.
    private static boolean emptyRack(Container storage) {
        for (int i = 0; i < storage.getContainerSize(); i++) {
            if (!storage.getItem(i).isEmpty()) return false;
        }
        return true;
    }

    private static boolean blank(ItemStack s) {
        return s.is(FieldWorkshop.CARD) && !s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().contains("android_recipe");
    }

    private static ItemStack gear(RuinAndroid u, int index) {
        ItemStack found = ItemStack.EMPTY;
        for (var raw : FieldMiningGoal.inventory(u)) {
            var tag = (CompoundTag) raw;
            if (tag.getByte("Slot") != index) continue;
            if (!found.isEmpty()) return null;
            found = ItemStack.parse(u.registryAccess(), tag).orElse(ItemStack.EMPTY);
            if (!(found.getItem() instanceof AndroidMiningUpgradeItem) || found.getCount() != 1) return null;
        }
        return found;
    }

    private static void writeGear(RuinAndroid u, int index, ItemStack stack) {
        var data = u.work.assignment();
        var items = data.getCompound("items");
        var list = FieldMiningGoal.inventory(u);
        list.removeIf(t -> ((CompoundTag)t).getByte("Slot") == index);
        if (!stack.isEmpty()) {
            var saved = (CompoundTag) stack.save(u.registryAccess());
            saved.putByte("Slot", (byte) index);
            list.add(saved);
        }
        items.put("Items", list);
        data.put("items", items);
    }

    private static boolean mayEquip(ServerPlayer p, RuinAndroid u) {
        var inv = u.work.assignment().getCompound("items");
        return p.isAlive() && !p.isSpectator() && u.isAlive() && u.isGuard() && u.printed()
                && p.getUUID().equals(u.owner()) && p.level() == u.level() && p.distanceToSqr(u) < 64
                && u.level().getEntity(u.getId()) == u && !u.work.hasOtherWork() && !u.hasConstructionCargo()
                && u.constructionStation() == null && !u.hasPitAssignmentForGear()
                && (!u.work.assignment().contains("items") || u.work.assignment().contains("items", Tag.TAG_COMPOUND))
                && (!inv.contains("Items") || inv.contains("Items", Tag.TAG_LIST)
                        && inv.getList("Items", Tag.TAG_COMPOUND).size() == ((ListTag)inv.get("Items")).size())
                && gear(u, 4) != null && gear(u, 34) != null;
    }

    // A cancelled order returns only its own verified plain stone. Leave any opaque legacy cargo intact.
    static void recover(RuinAndroid u, UUID console, int id) {
        var data = u.work.assignment();
        var lease = data.getCompound("work_state");
        if (!lease.hasUUID("work_console_identity") || !console.equals(lease.getUUID("work_console_identity"))
                || data.getInt("work_order") != id) return;
        var cargo = FieldMiningGoal.cargo(u);
        if (cargo == null) return;
        if (!cargo.isEmpty()) {
            if (!u.isAlive()) {
                if (u.spawnAtLocation(cargo) == null) return;
            }
            else {
                if (u.owner() == null || !(u.level().getPlayerByUUID(u.owner()) instanceof ServerPlayer owner)
                        || !owner.isAlive() || owner.isSpectator()) return;
                int slot = owner.getInventory().getFreeSlot();
                if (slot < 0) return;
                owner.getInventory().setItem(slot, cargo.copy());
                owner.getInventory().setChanged();
            }
        }
        FieldMiningGoal.clearLease(u);
        u.workReturn().arrive();
    }

    static void onDeath(RuinAndroid u) {
        if (!u.isGuard() || u.owner() == null) return;
        for (int slot : new int[]{4, 34}) {
            var item = gear(u, slot);
            if (item != null && !item.isEmpty()) {
                if (u.spawnAtLocation(item) != null) writeGear(u, slot, ItemStack.EMPTY);
            }
        }
        var lease = u.work.assignment().getCompound("work_state");
        if (lease.hasUUID("work_console_identity"))
            recover(u, lease.getUUID("work_console_identity"), u.work.assignment().getInt("work_order"));
    }

    @Override public boolean stillValid(Player player) {
        return player.level().isClientSide || player instanceof ServerPlayer p && p.containerMenu == this
                && (unit != null ? mayEquip(p, unit) : node != null && node.local(p));
    }

    @Override public void broadcastChanges() {
        if (node != null) {
            active.set(node.empty() ? 0 : 1);
            if (kind == Kind.CONSOLE) {
                readyCount.set(chosen != null && viewer instanceof ServerPlayer player
                        && player.containerMenu == this && node.canOrder(player, chosen, count) ? count : 0);
            }
        }
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer p) || kind != Kind.CONSOLE || !stillValid(p)) return false;
        if (button == 0) return encode();
        if (button == 1) return node.stopOrder(p);
        if (button == 2 || button == 3) {
            count = Math.clamp(count + (button == 2 ? -1 : 1), 1, 64);
            amount.set(count);
            return true;
        }
        if (button == 4) {
            var available = node.workers(p);
            if (available.isEmpty()) return false;
            chosen = available.get((available.indexOf(chosen) + 1) % available.size());
            low.set(chosen.getId());
            high.set(chosen.getId() >>> 16);
            return true;
        }
        return button == 5 && node.order(p, chosen, count);
    }

    private boolean encode() {
        var level = node.getLevel();
        var stock = node.items.get(11);
        var a = FieldLocationCard.position(node.items.get(14), level);
        var b = FieldLocationCard.position(node.items.get(15), level);
        if (!ItemStack.matches(node.items.get(9), new ItemStack(Items.COBBLESTONE)) || !blank(stock) || !node.items.get(10).isEmpty() || a == null || b == null
                || Math.abs(a.getX() - b.getX()) >= 16 || Math.abs(a.getY() - b.getY()) >= 16
                || Math.abs(a.getZ() - b.getZ()) >= 16) return false;
        var recipe = new CompoundTag();
        recipe.putString("mode", "procedure");
        var grid = new ListTag();
        for (int i = 0; i < 9; i++) grid.add(new CompoundTag());
        recipe.put("grid", grid);
        recipe.put("extras", new ListTag());
        recipe.putInt("faces", 511);
        recipe.put("output", new ItemStack(Items.COBBLESTONE).save(level.registryAccess()));
        var step = new CompoundTag();
        step.putInt("kind", 2);
        step.putLong("pos", a.asLong());
        step.putLong("corner", b.asLong());
        step.putString("dimension", level.dimension().location().toString());
        step.putInt("option", 0);
        var steps = new ListTag();
        steps.add(step);
        recipe.put("steps", steps);
        var card = stock.split(1);
        CustomData.update(DataComponents.CUSTOM_DATA, card, tag -> tag.put("android_recipe", recipe));
        card.set(DataComponents.MAX_STACK_SIZE, 1);
        node.items.set(10, card);
        node.setChanged();
        return true;
    }

    // RC2 result sample is a ghost: no consumption and no extraction.
    @Override public void clicked(int slot, int button, ClickType click, Player p) {
        if (!stillValid(p)) return;
        if (kind == Kind.CONSOLE && slot == 4) {
            if (node != null && click == ClickType.PICKUP && (getCarried().isEmpty()
                    || ItemStack.isSameItemSameComponents(getCarried(), new ItemStack(Items.COBBLESTONE)))) {
                node.items.set(9, getCarried().copyWithCount(1));
                node.setChanged();
            }
            return;
        }
        super.clicked(slot, button, click, p);
    }

    @Override public ItemStack quickMoveStack(Player p, int index) {
        if (index >= slots.size() - 36 && kind == Kind.PORT) return ItemStack.EMPTY;
        if (!stillValid(p) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        int boundary = slots.size() - 36;
        var slot = slots.get(index);
        var stack = slot.getItem();
        if (stack.isEmpty() || !slot.mayPickup(p)) return ItemStack.EMPTY;
        var before = stack.copy();
        if (index >= boundary && kind == Kind.CONSOLE && !blank(stack) && !stack.is(FieldWorkshop.LOCATION))
            return ItemStack.EMPTY;
        if (!(index < boundary ? moveItemStackTo(stack, boundary, slots.size(), true)
                : moveItemStackTo(stack, 0, boundary, false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(p, stack);
        return before;
    }
}
