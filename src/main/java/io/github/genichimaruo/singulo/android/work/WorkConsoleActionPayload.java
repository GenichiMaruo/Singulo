package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.data.SavedUuids;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * クライアント → サーバー: 作業指令台の画面の操作（計算・注文・取り消し・つながりを外す）。中身は NBT。
 * 開いている画面の指令台にしか効かず、操作できる人（許可証）でなければ何もしない。
 */
public record WorkConsoleActionPayload(int containerId, CompoundTag action) implements CustomPacketPayload {
    public static final Type<WorkConsoleActionPayload> TYPE = new Type<>(Singulo.id("work_console_action"));
    public static final StreamCodec<ByteBuf, WorkConsoleActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WorkConsoleActionPayload::containerId,
            ByteBufCodecs.COMPOUND_TAG, WorkConsoleActionPayload::action,
            WorkConsoleActionPayload::new);

    public static final String PLAN = "plan", START = "start", CANCEL = "cancel", UNLINK = "unlink", GRID = "grid", PROCESS = "process",
            REGISTER = "register", UNREGISTER = "unregister", REBUILD = "rebuild";

    /** 建て直しの注文を出す（0.26.0）。 */
    public static CompoundTag rebuild() {
        CompoundTag t = new CompoundTag();
        t.putString("type", REBUILD);
        return t;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static CompoundTag plan(ItemStack item, long count, net.minecraft.core.HolderLookup.Provider reg) {
        return plan(item, count, false, reg);
    }

    /** 計算を頼む。fresh: 完成品の在庫は使わず、新しく作る。 */
    public static CompoundTag plan(ItemStack item, long count, boolean fresh, net.minecraft.core.HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        t.putString("type", PLAN);
        t.put("item", io.github.genichimaruo.singulo.compat.NbtCompat.save(item.copyWithCount(1), reg));
        t.putLong("count", count);
        t.putBoolean("fresh", fresh);
        return t;
    }

    /** 注文する。auto: アンドロイドを選ばなかった（androids は選べる候補。指令台が、そのうち作業量に見合う人数だけを招集する）。 */
    public static CompoundTag start(ItemStack item, long count, List<UUID> androids, boolean auto, BlockPos destination,
                                    net.minecraft.core.HolderLookup.Provider reg) {
        return start(item, count, androids, auto, destination, false, reg);
    }

    /** 注文する（fresh: 完成品の在庫は使わず、新しく作る）。 */
    public static CompoundTag start(ItemStack item, long count, List<UUID> androids, boolean auto, BlockPos destination, boolean fresh,
                                    net.minecraft.core.HolderLookup.Provider reg) {
        CompoundTag t = plan(item, count, fresh, reg);
        t.putString("type", START);
        t.putBoolean("auto", auto);
        t.putLong("destination", destination.asLong());
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (UUID id : androids) {
            list.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(id));
        }
        t.put("androids", list);
        return t;
    }

    /** 注文を登録する（trigger は {@link StandingOrder#KEEP} など）。 */
    public static CompoundTag register(ItemStack item, long count, int trigger, List<UUID> androids, BlockPos destination,
                                       net.minecraft.core.HolderLookup.Provider reg) {
        CompoundTag t = start(item, count, androids, false, destination, reg);
        t.putString("type", REGISTER);
        t.putInt("trigger", trigger);
        return t;
    }

    public static CompoundTag unregister(int id) {
        CompoundTag t = new CompoundTag();
        t.putString("type", UNREGISTER);
        t.putInt("id", id);
        return t;
    }

    public static CompoundTag cancel(int id) {
        CompoundTag t = new CompoundTag();
        t.putString("type", CANCEL);
        t.putInt("id", id);
        return t;
    }

    /** 記録の見本を置き換える（JEI の自動配置）。 */
    public static CompoundTag grid(List<ItemStack> grid, net.minecraft.core.HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        t.putString("type", GRID);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (ItemStack s : grid) {
            list.add(s.isEmpty() ? new CompoundTag() : io.github.genichimaruo.singulo.compat.NbtCompat.save(s.copyWithCount(1), reg));
        }
        t.put("grid", list);
        return t;
    }

    /** 加工モードの見本を置き換える（JEI の自動配置。入れる物は数つき）。 */
    public static CompoundTag process(List<ItemStack> inputs, List<ItemStack> outputs, net.minecraft.core.HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        t.putString("type", PROCESS);
        t.put("inputs", items(inputs, reg));
        t.put("outputs", items(outputs, reg));
        return t;
    }

    private static net.minecraft.nbt.ListTag items(List<ItemStack> items, net.minecraft.core.HolderLookup.Provider reg) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (ItemStack s : items) {
            if (!s.isEmpty()) {
                list.add(io.github.genichimaruo.singulo.compat.NbtCompat.save(s, reg));
            }
        }
        return list;
    }

    private static List<ItemStack> items(net.minecraft.nbt.ListTag list, net.minecraft.core.HolderLookup.Provider reg) {
        List<ItemStack> out = new ArrayList<>();
        for (Tag t : list) {
            ItemStack s = io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(reg, (CompoundTag) t);
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    public static CompoundTag unlink(BlockPos pos) {
        CompoundTag t = new CompoundTag();
        t.putString("type", UNLINK);
        t.putLong("pos", pos.asLong());
        return t;
    }

    public static void handle(WorkConsoleActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator() || !(player.containerMenu instanceof WorkConsoleMenu menu)
                    || menu.containerId != payload.containerId() || !menu.stillValid(player)
                    || !(player.level().getBlockEntity(menu.pos()) instanceof WorkConsoleBlockEntity console) || !console.mayOperate(player)) {
                return;
            }
            CompoundTag a = payload.action();
            if (a.getListOrEmpty("androids").size() > 256
                    || a.getListOrEmpty("grid").size() > WorkConsoleBlockEntity.GRID
                    || a.getListOrEmpty("inputs").size() > 64
                    || a.getListOrEmpty("outputs").size() > WorkConsoleBlockEntity.EXTRAS + 1) return;
            var reg = player.level().registryAccess();
            ItemStack item = io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(reg, a.getCompoundOrEmpty("item"));
            long count = Math.max(1, Math.min(WorkConsoleBlockEntity.MAX_COUNT, a.getLongOr("count", 0L)));
            CompoundTag plan = null;
            switch (a.getStringOr("type", "")) {
                case PLAN -> {
                    if (!item.isEmpty()) {
                        plan = WorkConsoleView.plan(console, console.preview(player, item, count, a.getBooleanOr("fresh", false)), reg);
                    }
                }
                case START -> {
                    List<UUID> ids = io.github.genichimaruo.singulo.data.SavedUuids.readList(a, "androids");
                    if (ids == null) return;
                    BlockPos destination = a.contains("destination") ? BlockPos.of(a.getLongOr("destination", 0L)) : null;
                    Component error = item.isEmpty() ? Component.literal("?")
                            : console.start(player, item, count, ids, a.getBooleanOr("auto", false), destination, a.getBooleanOr("fresh", false));
                    plan = new CompoundTag();
                    plan.putBoolean("started", error == null);
                    if (error != null) {
                        plan.putString("error", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(error, reg));
                    }
                }
                case REGISTER -> {
                    List<UUID> ids = io.github.genichimaruo.singulo.data.SavedUuids.readList(a, "androids");
                    if (ids == null) return;
                    BlockPos destination = a.contains("destination") ? BlockPos.of(a.getLongOr("destination", 0L)) : null;
                    Component error = item.isEmpty() ? Component.literal("?")
                            : console.register(player, item, count, a.getIntOr("trigger", 0), destination, ids);
                    plan = new CompoundTag();
                    plan.putBoolean("started", error == null);
                    if (error != null) {
                        plan.putString("error", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(error, reg));
                    }
                }
                case UNREGISTER -> {
                    if (console.mayOperate(player)) {
                        console.unregister(a.getIntOr("id", 0));
                    }
                }
                case CANCEL -> console.cancel(a.getIntOr("id", 0), null);
                case REBUILD -> {
                    // 印を全部見て予約するので、指令台ごとに1秒に1回まで
                    if (!console.rebuildAllowed(player.level().getGameTime())) return;
                    Component result = console.orderRebuild(player);
                    plan = new CompoundTag();
                    plan.putString("rebuild", io.github.genichimaruo.singulo.compat.JsonComponents.toJson(result, reg));
                }
                case UNLINK -> console.unlink(BlockPos.of(a.getLongOr("pos", 0L)));
                case GRID -> {
                    List<ItemStack> grid = new ArrayList<>();
                    for (Tag t : a.getListOrEmpty("grid")) {
                        grid.add(((CompoundTag) t).isEmpty() ? ItemStack.EMPTY : io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(reg, (CompoundTag) t));
                    }
                    menu.setGrid(player, grid);
                    return;
                }
                case PROCESS -> {
                    var inputs = items(a.getListOrEmpty("inputs"), reg);
                    if (a.contains("machine_recipe")) {
                        var id = net.minecraft.resources.Identifier.tryParse(a.getStringOr("machine_recipe", ""));
                        if (id != null) player.level().recipeAccess().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, id)).ifPresent(holder -> {
                            if (holder.value() instanceof io.github.genichimaruo.singulo.recipe.MachineRecipe machine) {
                                var recipe = io.github.genichimaruo.singulo.recipe.RecipeTweaks.adjust(id, machine);
                                if (recipe != null) {
                                    console.setMachineProcess(recipe, inputs);
                                    menu.broadcastChanges();
                                }
                            }
                        });
                    } else {
                        menu.setProcess(player, inputs, items(a.getListOrEmpty("outputs"), reg));
                    }
                    return;
                }
                default -> {
                    return;
                }
            }
            console.sendView(player, menu.containerId, plan);
        });
    }
}
