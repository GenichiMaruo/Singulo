package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** アンドロイド用無線充電器 Mk1〜Mk3 の段ごとの性能と、Mk3 の給電。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ChargerGameTests {
    private ChargerGameTests() {}

    /** 上の段ほど多く蓄え、速く、遠くから充電する。給電は Mk3 だけ。 */
    @GameTest(template = "empty")
    public static void tiersGrowInCapacitySpeedAndReach(GameTestHelper helper) {
        AndroidChargerItem.Tier[] tiers = {
                AndroidChargerItem.tierOf(new ItemStack(SinguloItems.ANDROID_CHARGER.get())),
                AndroidChargerItem.tierOf(new ItemStack(SinguloItems.ANDROID_CHARGER_2.get())),
                AndroidChargerItem.tierOf(new ItemStack(SinguloItems.ANDROID_CHARGER_3.get())),
        };
        helper.assertTrue(tiers[0] == AndroidChargerItem.Tier.MK1 && tiers[1] == AndroidChargerItem.Tier.MK2
                && tiers[2] == AndroidChargerItem.Tier.MK3, "段が登録と合っていない");
        for (int i = 1; i < tiers.length; i++) {
            helper.assertTrue(tiers[i].capacity > tiers[i - 1].capacity && tiers[i].speed > tiers[i - 1].speed
                    && tiers[i].range > tiers[i - 1].range, "上の段が強くない: " + tiers[i]);
        }
        helper.assertTrue(!tiers[0].topUp && !tiers[1].topUp && tiers[2].topUp, "給電するのが Mk3 だけでない");
        ItemStack mk3 = new ItemStack(SinguloItems.ANDROID_CHARGER_3.get());
        helper.assertTrue(AndroidChargerItem.energy(mk3).getMaxEnergyStored() == AndroidChargerItem.Tier.MK3.capacity, "Mk3 の容量が違う");
        helper.succeed();
    }

    /** 持ち物にいくつあっても、いちばん上の段の充電器を使う。 */
    @GameTest(template = "empty")
    public static void ownerUsesTheBestCharger(GameTestHelper helper) {
        ServerPlayer player = TestScope.player(helper);
        try {
            ItemStack mk1 = new ItemStack(SinguloItems.ANDROID_CHARGER.get()), mk2 = new ItemStack(SinguloItems.ANDROID_CHARGER_2.get());
            AndroidChargerItem.energy(mk1).receiveEnergy(100_000, false);
            AndroidChargerItem.energy(mk2).receiveEnergy(100_000, false);
            player.getInventory().setItem(0, mk1);
            player.getInventory().setItem(1, mk2);
            helper.assertTrue(AndroidChargerItem.find(player) == mk2, "上の段の充電器を選ばない");
            helper.succeed();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /** Mk3 の給電: 範囲の自分のアンドロイドで、充電が半分を切ったものにだけ給電し、使った電力より多くは増やさない。 */
    @GameTest(template = "empty")
    public static void mk3TopsUpLowAndroidsWithoutCreatingPower(GameTestHelper helper) {
        ServerPlayer player = TestScope.player(helper);
        try {
            player.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))), 0, 0);
            ItemStack mk3 = new ItemStack(SinguloItems.ANDROID_CHARGER_3.get());
            AndroidChargerItem.energy(mk3).receiveEnergy(1_000_000, false);
            RuinAndroid low = android(helper, new BlockPos(4, 1, 4), player);
            RuinAndroid full = android(helper, new BlockPos(5, 1, 2), player);
            RuinAndroid stranger = android(helper, new BlockPos(2, 1, 5), null);
            low.setCharge(low.maxCharge() / 4);
            full.setCharge(full.maxCharge());
            stranger.setCharge(stranger.maxCharge() / 4);
            int lowBefore = low.charge(), strangerBefore = stranger.charge();
            int energyBefore = AndroidChargerItem.energy(mk3).getEnergyStored();
            int helped = AndroidChargerItem.topUp(helper.getLevel(), player, mk3);
            int gained = low.charge() - lowBefore;
            int spent = energyBefore - AndroidChargerItem.energy(mk3).getEnergyStored();
            helper.assertTrue(helped == 1 && gained > 0, "充電の少ない自分のアンドロイドに給電しない: " + helped + " " + gained);
            helper.assertTrue(stranger.charge() == strangerBefore, "ほかの人のアンドロイドに給電した");
            int rate = io.github.genichimaruo.singulo.data.PackBalance.value(io.github.genichimaruo.singulo.generated.ServerConfig.PORTABLE_CHARGE_PER_TICK);
            helper.assertTrue((long) gained * RuinAndroid.CHARGER_FE_PER_TICK <= (long) spent * rate, "使った電力より多く増えた");
            helper.assertTrue(low.state() == RuinAndroid.STATE_IDLE, "給電で今していることを止めた");
            helper.succeed();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /** 満タン近くでは、満タンを超える分を充電器から取らない。 */
    @GameTest(template = "empty")
    public static void wirelessChargeStopsAtFull(GameTestHelper helper) {
        ItemStack mk3 = new ItemStack(SinguloItems.ANDROID_CHARGER_3.get());
        AndroidChargerItem.energy(mk3).receiveEnergy(1_000_000, false);
        RuinAndroid a = android(helper, new BlockPos(2, 1, 2), null);
        a.setCharge(a.maxCharge() - 1);
        int before = AndroidChargerItem.energy(mk3).getEnergyStored();
        a.receiveWireless(mk3, 100, 4);
        int spent = before - AndroidChargerItem.energy(mk3).getEnergyStored();
        helper.assertTrue(a.charge() == a.maxCharge(), "満タンにならない");
        helper.assertTrue(spent <= RuinAndroid.CHARGER_FE_PER_TICK, "満タンを超える分まで充電器から取った: " + spent);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void portableChargingPaysOnlyForWholeChargeUnits(GameTestHelper h) {
        int old = ServerConfig.PORTABLE_CHARGE_PER_TICK.get();
        try {
            var guard = android(h, new BlockPos(2, 1, 2), null);
            var charger = new ItemStack(SinguloItems.ANDROID_CHARGER_3.get());
            var battery = AndroidChargerItem.energy(charger);
            for (int rate : new int[]{0, 28, 1, 17, 100, 101, Integer.MAX_VALUE}) {
                ServerConfig.PORTABLE_CHARGE_PER_TICK.set(rate);
                for (int stored : new int[]{0, 1, 3, 4, 6, 13, 99, 100, 399, 400, 405, 1001}) {
                    battery.extractEnergy(Integer.MAX_VALUE, false);
                    battery.receiveEnergy(stored, false);
                    int missing = Math.min(71, guard.maxCharge());
                    int before = guard.maxCharge() - missing;
                    guard.setCharge(before);
                    // 0 FE から順に試し、同じ充電量なら最小の支払いを採る。
                    int units = 0, cost = 0;
                    for (int fe = 1; fe <= Math.min(stored, 400); fe++) {
                        int gain = (int) Math.min(missing, (long) fe * rate / 100);
                        if (gain > units) {
                            cost = fe;
                            units = gain;
                        }
                    }
                    int gained = guard.receiveWireless(charger, 1, 4);
                    h.assertTrue(gained == units && guard.charge() == before + units && battery.getEnergyStored() == stored - cost,
                            "無線充電の端数が合わない rate=" + rate + " stored=" + stored + " 残量=" + battery.getEnergyStored());
                }
            }
        } finally {
            ServerConfig.PORTABLE_CHARGE_PER_TICK.set(old);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void oneChargeUnitKeepsAHighTierOffhandChargerUsable(GameTestHelper h) {
        int old = ServerConfig.PORTABLE_CHARGE_PER_TICK.get();
        try {
            ServerConfig.PORTABLE_CHARGE_PER_TICK.set(28);
            var player = TestScope.player(h);
            var first = new ItemStack(SinguloItems.ANDROID_CHARGER.get());
            var third = new ItemStack(SinguloItems.ANDROID_CHARGER_3.get());
            AndroidChargerItem.energy(first).receiveEnergy(500, false);
            var battery = AndroidChargerItem.energy(third);
            battery.receiveEnergy(3, false);
            player.getInventory().setItem(0, first);
            player.setItemInHand(InteractionHand.OFF_HAND, third);
            h.assertTrue(AndroidChargerItem.find(player) == first, "1単位に足りない充電器を選んだ");
            battery.receiveEnergy(1, false);
            h.assertTrue(AndroidChargerItem.find(player) == third, "1単位をまかなえる上位充電器を選べない");
            var guard = android(h, new BlockPos(2, 1, 2), player);
            guard.setCharge(0);
            h.assertTrue(guard.receiveWireless(third, 1, 4) == 1 && battery.getEnergyStored() == 0
                    && AndroidChargerItem.find(player) == first, "端数の使用後に次の充電器に戻らない");
            ServerConfig.PORTABLE_CHARGE_PER_TICK.set(0);
            h.assertTrue(AndroidChargerItem.find(player).isEmpty(), "充電無効でも充電器を選んだ");
        } finally {
            ServerConfig.PORTABLE_CHARGE_PER_TICK.set(old);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void wirelessTooltipCountsPartialFinalTicks(GameTestHelper h) {
        int oldRate = ServerConfig.PORTABLE_CHARGE_PER_TICK.get();
        int oldCapacity = ServerConfig.ANDROID_BATTERY_CAPACITY.get();
        try {
            // 100単位を毎tick 28ずつ入れる。最後の16単位は58 FEで足りる。
            ServerConfig.ANDROID_BATTERY_CAPACITY.set(100);
            ServerConfig.PORTABLE_CHARGE_PER_TICK.set(28);
            var stack = new ItemStack(SinguloItems.ANDROID_CHARGER.get());
            var battery = AndroidChargerItem.energy(stack);
            battery.receiveEnergy(358, false);
            var lines = new ArrayList<Component>();
            stack.getItem().appendHoverText(stack, Item.TooltipContext.of(h.getLevel()),
                    net.minecraft.world.item.component.TooltipDisplay.DEFAULT, lines::add, TooltipFlag.NORMAL);
            h.assertTrue(lines.stream().anyMatch(line -> line.getContents() instanceof TranslatableContents t
                    && t.getKey().equals("tooltip.singulo.android_charger.charges")
                    && t.getArgs()[0] instanceof Number count && count.longValue() == 1), "最後の端数を含めると1回分ある");
            var guard = android(h, new BlockPos(2, 1, 2), null);
            guard.setCharge(0);
            for (int i = 0; i < 4; i++) guard.receiveWireless(stack, 1, 1);
            h.assertTrue(guard.charge() == 100 && battery.getEnergyStored() == 0, "表示と実際の充電費用が違う");
        } finally {
            ServerConfig.ANDROID_BATTERY_CAPACITY.set(oldCapacity);
            ServerConfig.PORTABLE_CHARGE_PER_TICK.set(oldRate);
        }
        h.succeed();
    }

    private static RuinAndroid android(GameTestHelper helper, BlockPos at, ServerPlayer owner) {
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        a.setNoAi(true);
        a.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(at)), 0, 0);
        helper.getLevel().addFreshEntity(a);
        a.makeGuard(owner == null ? java.util.UUID.randomUUID() : owner.getUUID(), helper.absolutePos(at), RuinAndroid.MODE_FOLLOW, 0);
        return a;
    }
}
