package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.world.PendingChunkDeliveries;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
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
    private static final net.minecraft.world.level.saveddata.SavedDataType<PendingRaidReturns> TYPE =
            io.github.genichimaruo.singulo.compat.LegacySavedDataTypes.create(KEY, PendingRaidReturns::new, PendingRaidReturns::load, PendingRaidReturns::save);

    public static void register() {
        register(TYPE);
    }

    record Return(BlockPos pos, UUID raider, long session, @Nullable UUID origin, @Nullable UUID killer, List<ItemStack> items,
                  RaidLog.@Nullable Killer credit, boolean commander) implements Delivery {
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
            tag.store("raider", net.minecraft.core.UUIDUtil.CODEC, raider);
            tag.putLong("session", session);
            if (origin != null) tag.store("origin", net.minecraft.core.UUIDUtil.CODEC, origin);
            if (killer != null) tag.store("killer", net.minecraft.core.UUIDUtil.CODEC, killer);
            var list = new ListTag();
            for (var stack : items) if (!stack.isEmpty()) list.add(io.github.genichimaruo.singulo.compat.NbtCompat.save(stack, registries));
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
        level.getDataStorage().computeIfAbsent(TYPE).keep(notice);
        loot.clear();
    }

    static PendingRaidReturns load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new PendingRaidReturns();
        for (Tag raw : tag.getListOrEmpty("pending")) {
            var entry = (CompoundTag) raw;
            if (!entry.read("raider", net.minecraft.core.UUIDUtil.CODEC).isPresent() || !entry.contains("pos") || !entry.contains("session")) continue;
            var items = new ArrayList<ItemStack>();
            for (Tag stack : entry.getListOrEmpty("items")) {
                io.github.genichimaruo.singulo.compat.NbtCompat.parse(registries, stack).ifPresent(items::add);
            }
            data.keep(new Return(BlockPos.of(entry.getLongOr("pos", 0L)), entry.read("raider", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), entry.getLongOr("session", 0L),
                    entry.read("origin", net.minecraft.core.UUIDUtil.CODEC).orElse(null), entry.read("killer", net.minecraft.core.UUIDUtil.CODEC).orElse(null),
                    items, entry.contains("credit") ? RaidLog.Killer.load(entry.getCompoundOrEmpty("credit"), registries) : null,
                    entry.getBooleanOr("commander", false)));
        }
        data.setDirty(false);
        return data;
    }
}
