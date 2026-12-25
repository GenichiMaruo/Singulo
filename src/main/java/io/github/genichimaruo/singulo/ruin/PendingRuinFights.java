package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.world.PendingChunkDeliveries;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;

/** 遺構の戦闘終了を、呼び出した設備の再読込後にも届ける。別の個体の戦闘には触れない。 */
public final class PendingRuinFights extends PendingChunkDeliveries<PendingRuinFights.Notice> {
    private static final String KEY = "singulo_pending_ruin_fights";
    private static final net.minecraft.world.level.saveddata.SavedDataType<PendingRuinFights> TYPE =
            io.github.genichimaruo.singulo.compat.LegacySavedDataTypes.create(KEY, PendingRuinFights::new, PendingRuinFights::load, PendingRuinFights::save);

    public static void register() {
        register(TYPE);
    }

    enum End { DEFEATED, ABANDONED, REMOVED }

    record Notice(BlockPos pos, UUID id, End end, @Nullable Item refund) implements Delivery {
        @Override
        public CompoundTag save(HolderLookup.Provider registries) {
            var tag = new CompoundTag();
            tag.putLong("pos", pos.asLong());
            tag.store("boss", net.minecraft.core.UUIDUtil.CODEC, id);
            tag.putString("end", end.name());
            if (refund != null) tag.putString("refund", BuiltInRegistries.ITEM.getKey(refund).toString());
            return tag;
        }

        @Override
        public void deliver(ServerLevel level, LevelChunk chunk) {
            var device = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
            if (device == null || device.isRemoved()) return;
            if (device instanceof RuinRelayBlockEntity relay && id.equals(relay.guardId())) {
                if (end == End.DEFEATED) relay.onGuardDefeated(level);
                else relay.onGuardReset(level);
                return;
            }
            if (device instanceof GuardianCoreBlockEntity core && core.manages(id)) {
                switch (end) {
                    case DEFEATED -> core.onBossDefeated(level);
                    case ABANDONED -> core.onBossReset(level, refund != null);
                    case REMOVED -> core.forgetBoss();
                }
            } else if (!(device instanceof SealConsoleBlockEntity console) || !console.finish(level, id, end)) {
                return;
            }
            if (end == End.ABANDONED && refund != null) Block.popResource(level, pos.above(), new ItemStack(refund));
        }
    }

    static void send(ServerLevel level, @Nullable BlockPos pos, UUID id, End end, @Nullable Item refund) {
        if (pos == null || !level.isInWorldBounds(pos)) return;
        var notice = new Notice(pos.immutable(), id, end, refund);
        var chunk = LoadedChunks.get(level, pos);
        if (chunk != null) notice.deliver(level, chunk);
        else level.getDataStorage().computeIfAbsent(TYPE).keep(notice);
    }

    static PendingRuinFights load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new PendingRuinFights();
        for (var raw : tag.getListOrEmpty("pending")) {
            var entry = (CompoundTag) raw;
            if (!entry.contains("pos") || !entry.read("boss", net.minecraft.core.UUIDUtil.CODEC).isPresent()) continue;
            End end;
            try {
                end = End.valueOf(entry.getStringOr("end", ""));
            } catch (IllegalArgumentException unknown) {
                continue;
            }
            Item refund = null;
            if (end == End.ABANDONED && entry.contains("refund")) {
                var id = Identifier.tryParse(entry.getStringOr("refund", ""));
                if (id == null) continue;
                refund = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
                if (refund == null || refund != SealConsoleBlockEntity.terminusRecord() && refund != SealConsoleBlockEntity.awakeningCore()
                        && !GuardianCoreBlockEntity.isAwakeningCore(new ItemStack(refund))) continue;
            }
            data.keep(new Notice(BlockPos.of(entry.getLongOr("pos", 0L)), entry.read("boss", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), end, refund));
        }
        data.setDirty(false);
        return data;
    }
}
