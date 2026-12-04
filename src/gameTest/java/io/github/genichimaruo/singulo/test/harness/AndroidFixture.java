package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** アンドロイドの組立ステーション、印刷された護衛、作業者の用意。 */
public final class AndroidFixture {
    private AndroidFixture() {}

    public static final BlockPos STATION = new BlockPos(2, 1, 2);

    public static Item item(String id) {
        return BuiltInRegistries.ITEM.get(Singulo.id(id));
    }

    /** 電力・設計メモリ・キットのあるステーションを置く。 */
    public static AndroidStationBlockEntity station(GameTestHelper helper, int kits) {
        return station(helper, STATION, kits);
    }

    public static AndroidStationBlockEntity station(GameTestHelper helper, BlockPos station, int kits) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(station);
        // Accelerated tests can outrun asynchronous ticket promotion. Wait for
        // the fixture's chunk to tick before starting its 40-tick print clock.
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
        level.getChunkAt(pos);
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        level.getServer().managedBlock(() -> {
            level.getChunkSource().pollTask();
            return level.isPositionEntityTicking(pos) || System.nanoTime() >= deadline;
        });
        helper.assertTrue(level.isPositionEntityTicking(pos), "Station fixture chunk did not become ticking");
        helper.setBlock(station, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity s = (AndroidStationBlockEntity) helper.getBlockEntity(station);
        s.energy().setEnergy(AndroidStationBlockEntity.CAPACITY);
        // 持ち主のいないステーションは、24ブロック以内の持ち主のいない身寄りのない護衛を見つけると、リンクを待って印刷しない。
        // となりで並んで動くテストが置いていった護衛で止まらないよう、テストの場所から決まる持ち主にする（置き直しても同じ）。
        s.setOwner(java.util.UUID.nameUUIDFromBytes(("android-station-test" + helper.absolutePos(BlockPos.ZERO))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, new ItemStack(item(AndroidKind.BLADE.memoryId())));
        s.items().setStackInSlot(AndroidStationBlockEntity.SLOT_KIT, new ItemStack(item("android_kit"), kits));
        return s;
    }

    /** ふつうの拠点と同じく、ステーション・階段の下の段まで床を張る（上の面へ1段で上がれるように）。 */
    public static void floor(GameTestHelper helper) {
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 7, 0, 7)) {
            helper.setBlock(p, net.minecraft.world.level.block.Blocks.STONE);
        }
    }

    /** このテストのステーションが印刷したアンドロイド（並んで動くほかのテストのものは数えない。少し離れていても数える）。 */
    public static List<RuinAndroid> androids(GameTestHelper helper) {
        BlockPos station = helper.absolutePos(STATION);
        return helper.getLevel().getEntitiesOfClass(RuinAndroid.class, new AABB(station).inflate(32), a -> station.equals(a.home()));
    }

    /** 作業を始めたアンドロイド（採掘アップグレードつきにもできる）。 */
    public static BladeAndroid worker(GameTestHelper helper, boolean miner) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(new BlockPos(2, 1, 4)), RuinAndroid.MODE_GUARD, 30);
        a.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))));
        if (miner) {
            a.inventory().setItem(RuinAndroid.SLOT_MINING, new ItemStack(item("android_mining_upgrade")));
        }
        helper.getLevel().addFreshEntity(a);
        return a;
    }
}
