package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.world.PendingChunkDeliveries;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;

/** 26.1.2 のリストは別の型の要素も持てる。壊れた通知の後に置いた正常な1件だけが戻ることを確かめる。 */
public final class PendingNoticeCheck {
    private PendingNoticeCheck() {}

    public static void check(GameTestHelper h, PendingChunkDeliveries.Delivery notice,
            BiFunction<CompoundTag, HolderLookup.Provider, ? extends PendingChunkDeliveries<?>> load, String... fields) {
        var registry = h.getLevel().registryAccess();
        check(h, notice.save(registry), tag -> load.apply(tag, registry).save(new CompoundTag(), registry), fields);
    }

    public static void check(GameTestHelper h, CompoundTag valid, UnaryOperator<CompoundTag> roundTrip, String... fields) {
        var saved = new CompoundTag();
        var incoming = new ListTag();
        incoming.add(IntTag.valueOf(0));
        for (var key : fields) {
            var damaged = valid.copy();
            damaged.putString(key, "broken");
            incoming.add(damaged);
        }
        incoming.add(valid.copy());
        saved.put("pending", incoming);
        var restored = roundTrip.apply(saved).getListOrEmpty("pending");
        h.assertTrue(restored.size() == 1 && valid.equals(restored.getFirst()), "正常な1件だけを取り出せない " + restored);
    }
}
