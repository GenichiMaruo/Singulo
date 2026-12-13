package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;

/** 建設現場で回収先を失った建材を、持ち主の荷物に空きができるまで保管する。 */
@EventBusSubscriber(modid = Singulo.MODID)
public final class PendingConstructionCargo extends SavedData {
    private final Map<UUID, List<ItemStack>> pending = new HashMap<>();

    public static PendingConstructionCargo get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(PendingConstructionCargo::new, PendingConstructionCargo::load, null),
                "singulo_pending_construction_cargo");
    }

    /** 出庫後に行き先を失った現物を預かる。元のスタックは変更しない。 */
    public void keep(@Nullable UUID owner, ItemStack stack) {
        // 持ち主の記録が壊れた設備からは受け取らない。null を預かるとワールド保存が失敗する。
        if (owner == null || stack.isEmpty()) return;
        List<ItemStack> cargo = pending.computeIfAbsent(owner, id -> new ArrayList<>());
        ItemStack rest = stack.copy();
        while (!rest.isEmpty()) cargo.add(rest.split(rest.getMaxStackSize()));
        setDirty();
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 40 == 0
                && player.isAlive() && !player.isSpectator()) get(player.server).deliver(player);
    }

    void deliver(ServerPlayer player) {
        List<ItemStack> cargo = pending.get(player.getUUID());
        if (cargo == null) return;
        var inventory = new PlayerMainInvWrapper(player.getInventory());
        for (var it = cargo.listIterator(); it.hasNext();) {
            ItemStack stack = it.next();
            ItemStack rest = ItemHandlerHelper.insertItemStacked(inventory, stack.copy(), false);
            if (rest.getCount() == stack.getCount()) continue;
            if (rest.isEmpty()) it.remove();
            else it.set(rest);
            setDirty();
        }
        if (cargo.isEmpty()) pending.remove(player.getUUID());
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag entries = new ListTag();
        pending.forEach((owner, stacks) -> stacks.forEach(stack -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("owner", owner);
            entry.put("stack", stack.save(registries));
            entries.add(entry);
        }));
        tag.put("pending", entries);
        return tag;
    }

    static PendingConstructionCargo load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new PendingConstructionCargo();
        for (Tag raw : tag.getList("pending", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            ItemStack stack = ItemStack.parseOptional(registries, entry.getCompound("stack"));
            if (entry.hasUUID("owner") && !stack.isEmpty()) {
                data.pending.computeIfAbsent(entry.getUUID("owner"), id -> new ArrayList<>()).add(stack);
            }
        }
        return data;
    }
}
