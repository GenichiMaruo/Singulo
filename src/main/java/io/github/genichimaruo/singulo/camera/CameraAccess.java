package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraSettingsBlockEntity.Access;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 設置者専用の設定。名簿は画面で選択された持ち物の許可証からサーバー側で読み取る。 */
public record CameraAccess(BlockPos origin, String name, int range, Access view, Access operate,
                           Permit permit, int slot, long fingerprint, List<BlockPos> targets) implements CustomPacketPayload {
    public static final List<Integer> RANGES = List.of(8, 16, 32, 64, 128);
    public static final int MAX_TARGETS = 64, MAX_NAME = 24;
    public enum Permit { KEEP, READ, CLEAR }
    public static final Type<CameraAccess> TYPE = new Type<>(Singulo.id("camera_access"));
    public static final StreamCodec<FriendlyByteBuf, CameraAccess> STREAM_CODEC =
            StreamCodec.ofMember(CameraAccess::encode, CameraAccess::decode);

    @Override public Type<CameraAccess> type() { return TYPE; }

    private void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(origin);
        buf.writeUtf(name, MAX_NAME);
        buf.writeVarInt(range);
        buf.writeEnum(view);
        buf.writeEnum(operate);
        buf.writeEnum(permit);
        buf.writeVarInt(slot);
        buf.writeLong(fingerprint);
        buf.writeCollection(targets, (b, pos) -> b.writeBlockPos(pos));
    }

    private static CameraAccess decode(FriendlyByteBuf buf) {
        return new CameraAccess(buf.readBlockPos(), buf.readUtf(MAX_NAME), buf.readVarInt(),
                buf.readEnum(Access.class), buf.readEnum(Access.class), buf.readEnum(Permit.class),
                buf.readVarInt(), buf.readLong(),
                buf.readCollection(FriendlyByteBuf.limitValue(ArrayList<BlockPos>::new, MAX_TARGETS), b -> b.readBlockPos()));
    }

    public static void open(Player player, BlockPos pos) {
        if (player.level().isClientSide && player.level().getBlockEntity(pos) instanceof CameraSettingsBlockEntity be) {
            if (be.canManage(player) && player.mayBuild() && !player.isSpectator()) {
                io.github.genichimaruo.singulo.client.CameraAccessScreen.open(be);
            } else player.displayClientMessage(Component.translatable("gui.singulo.camera.owner_only"), true);
        }
    }

    public static boolean allowed(ServerLevel level, BlockPos pos, ServerPlayer player) {
        return LoadedChunks.at(level, pos) && level.mayInteract(player, pos) && !ShieldTowerBlockEntity.locked(level, pos, player);
    }

    public static void handle(CameraAccess payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!payload.apply(player)) player.displayClientMessage(Component.translatable("gui.singulo.camera.rejected"), true);
            else player.displayClientMessage(Component.translatable("gui.singulo.camera.saved", Math.max(1, payload.targets.size())), true);
        });
    }

    public boolean apply(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!player.isAlive() || player.isSpectator() || !player.mayBuild() || !player.canInteractWithBlock(origin, 1.0)
                || !allowed(level, origin, player) || !(level.getBlockEntity(origin) instanceof CameraSettingsBlockEntity device)
                || !device.canManage(player) || !RANGES.contains(range) || targets.size() > MAX_TARGETS
                || name.length() > MAX_NAME || name.codePoints().anyMatch(c -> Character.isISOControl(c) || c == 167)) return false;

        Set<UUID> members = switch (permit) {
            case KEEP -> device.members();
            case CLEAR -> Set.of();
            case READ -> {
                var stack = ShieldPermitItem.slot(player, slot);
                if (stack.isEmpty() || ShieldPermitItem.fingerprint(stack) != fingerprint) yield Set.of();
                yield ShieldPermitItem.members(stack).stream()
                        .map(ShieldPermitItem.Member::id).collect(Collectors.toUnmodifiableSet());
            }
        };
        if (permit == Permit.READ && members.isEmpty()) return false;
        var selected = new ArrayList<CameraBlockEntity>();
        if (!targets.isEmpty()) {
            if (!(device instanceof SurveillanceServerBlockEntity)) return false;
            var requested = new HashSet<>(targets);
            if (requested.size() != targets.size()) return false;
            for (CameraBlockEntity camera : CameraNetwork.discover(level, origin)) {
                if (!requested.remove(camera.getBlockPos())) continue;
                if (!camera.owns(player) || !allowed(level, camera.getBlockPos(), player)) return false;
                selected.add(camera);
            }
            // 途中で外れた1台でもあれば、他の設定も変えずに一覧の更新を待つ。
            if (!requested.isEmpty()) return false;
        }
        device.setAccess(player, name.strip(), range, view, operate, members);
        for (var camera : selected) {
            camera.setAccess(player, camera.displayName(), range, view, operate, members);
        }
        return true;
    }
}
