package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.android.work.WorkLocationCardItem;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 紹介動画の撮影用（tools/trailer）: プログラムで働くアンドロイドを、ステーションごと用意する。
 * 充電を満たす {@code setCharge} がこのパッケージの中でしか呼べないので、ここに置く。
 */
public final class TrailerCrew {
    /** 名前の付いた場所（作業位置カードにして、ステーションの巡回路の枠に入れる）。 */
    public record Point(String name, BlockPos pos) { }

    private TrailerCrew() { }

    /**
     * stationPos にステーションを置き、プログラム source で動くアンドロイドを spawns の数（2体まで）だけつける。
     * 印刷したときと同じ登録をステーションに読み込ませる（AndroidProgramGameTests と同じ手順）。
     */
    public static List<RuinAndroid> station(ServerLevel level, BlockPos stationPos, UUID owner, String source, List<Point> points,
            List<EntityType<? extends RuinAndroid>> types, List<Vec3> spawns, Consumer<RuinAndroid> dress) {
        level.setBlock(stationPos, SinguloBlocks.ANDROID_STATION.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(stationPos) instanceof AndroidStationBlockEntity station)) {
            throw new IllegalStateException("No android station at " + stationPos);
        }
        List<RuinAndroid> crew = new ArrayList<>();
        var saved = station.saveWithoutMetadata(level.registryAccess());
        for (int i = 0; i < Math.min(spawns.size(), AndroidStationBlockEntity.MAX_UNITS); i++) {
            RuinAndroid a = types.get(i % types.size()).create(level);
            if (a == null) {
                continue;
            }
            saved.putUUID("android" + i, a.getUUID());
            crew.add(a);
        }
        station.loadWithComponents(saved, level.registryAccess());
        station.setOwner(owner);
        ItemStack card = new ItemStack(SinguloItems.PROGRAM_CARD.get());
        ProgramCardItem.setSource(card, source);
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PROGRAM, card);
        for (int i = 0; i < Math.min(points.size(), AndroidStationBlockEntity.ROUTE_SLOTS); i++) {
            Point point = points.get(i);
            ItemStack location = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
            WorkLocationCardItem.record(location, level, point.pos(), level.getBlockState(point.pos()).getBlock());
            location.set(DataComponents.CUSTOM_NAME, Component.literal(point.name()));
            station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_ROUTE + i, location);
        }
        station.press(AndroidStationBlockEntity.BUTTON_MODE_PROGRAM);
        station.energy().setEnergy(station.energy().getMaxEnergyStored());
        for (int i = 0; i < crew.size(); i++) {
            RuinAndroid a = crew.get(i);
            Vec3 at = spawns.get(i);
            a.moveTo(at.x, at.y, at.z, (float) (level.random.nextDouble() * 360), 0);
            a.makeGuard(owner, stationPos, RuinAndroid.MODE_PROGRAM, 0);
            a.setCharge(a.maxCharge());
            dress.accept(a);
            level.addFreshEntity(a);
        }
        return crew;
    }

    /** 充電を満たす（撮影の間、充電に帰らないように）。 */
    public static void recharge(RuinAndroid a) {
        if (a.isAlive() && a.charge() < a.maxCharge()) {
            a.setCharge(a.maxCharge());
        }
    }

    /** ステーションの電力を満たす。 */
    public static void refill(ServerLevel level, BlockPos stationPos) {
        if (level.getBlockEntity(stationPos) instanceof AndroidStationBlockEntity station) {
            station.energy().setEnergy(station.energy().getMaxEnergyStored());
        }
    }
}
