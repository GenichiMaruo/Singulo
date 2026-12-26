package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.world.PendingChunkDeliveries;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.LevelChunk;

/** ビーコンのチャンクが戻るまで、部隊が持ち去った現物と撃破の記録を次元ごとに預かる。 */
public final class PendingRaidReturns extends PendingChunkDeliveries<PendingRaidReturns.Return> {
    private static final String KEY = "singulo_pending_raid_returns";
    private static final Factory<PendingRaidReturns> FACTORY = new Factory<>(PendingRaidReturns::new, PendingRaidReturns::load, null);

    public static void register() {
        register(KEY, FACTORY);
    }

    record Return(BlockPos pos, UUID raider, long session, @Nullable UUID origin, @Nullable UUID killer, List<ItemStack> items,
                  @Nullable RaidLog.Killer credit, boolean commander) implements Delivery {
        @Override
        public void deliver(ServerLevel level, LevelChunk chunk) {
            var target = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
            var beacon = target instanceof LureBeaconBlockEntity b && !b.isRemoved() ? b : null;
            var player = killer != null && level.getPlayerByUUID(killer) instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() ? p : null;
            LureBeaconBlockEntity.returnItems(level, pos, beacon, session, origin, player, items);
            if (beacon != null && beacon.active() && !beacon.isRemoved() && beacon.session() == session) {
                beacon.registerKill(level, credit, commander);
            }
        }

        @Override
        public CompoundTag save(HolderLookup.Provider registries) {
            var tag = new CompoundTag();
            tag.putLong("pos", pos.asLong());
            tag.putUUID("raider", raider);
            tag.putLong("session", session);
            if (origin != null) tag.putUUID("origin", origin);
            if (killer != null) tag.putUUID("killer", killer);
            var list = new ListTag();
            for (var stack : items) if (!stack.isEmpty()) list.add(stack.save(registries));
            tag.put("items", list);
            if (credit != null) tag.put("credit", credit.save(registries));
            tag.putBoolean("commander", commander);
            return tag;
        }
    }

    static void defer(ServerLevel level, BlockPos pos, Raider r, @Nullable ServerPlayer killer, @Nullable DamageSource death) {
        var loot = r.raidLoot();
        var credit = death == null ? null : LureBeaconBlockEntity.killCredit(r, death);
        boolean commander = death != null && r.raidCommander();
        if (loot.isEmpty() && credit == null && !commander) return;
        var notice = new Return(pos.immutable(), r.raidSelf().getUUID(), r.raidSession(),
                loot.isEmpty() ? null : LureBeaconBlockEntity.lootSource(r), killer == null ? null : killer.getUUID(),
                List.copyOf(loot), credit, commander);
        level.getDataStorage().computeIfAbsent(FACTORY, KEY).keep(notice);
        loot.clear();
    }

    static PendingRaidReturns load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new PendingRaidReturns();
        for (Tag raw : tag.getList("pending", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            if (!entry.hasUUID("raider") || !entry.contains("pos", Tag.TAG_LONG) || !entry.contains("session", Tag.TAG_LONG)) continue;
            var items = new ArrayList<ItemStack>();
            for (Tag stack : entry.getList("items", Tag.TAG_COMPOUND)) {
                ItemStack.parse(registries, stack).ifPresent(items::add);
            }
            data.keep(new Return(BlockPos.of(entry.getLong("pos")), entry.getUUID("raider"), entry.getLong("session"),
                    entry.hasUUID("origin") ? entry.getUUID("origin") : null, entry.hasUUID("killer") ? entry.getUUID("killer") : null,
                    items, entry.contains("credit", Tag.TAG_COMPOUND) ? RaidLog.Killer.load(entry.getCompound("credit"), registries) : null,
                    entry.getBoolean("commander")));
        }
        data.setDirty(false);
        return data;
    }
}
