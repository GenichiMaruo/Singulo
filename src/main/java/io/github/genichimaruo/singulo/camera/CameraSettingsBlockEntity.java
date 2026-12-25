package io.github.genichimaruo.singulo.camera;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.item.TeamSharing;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** 監視カメラ本体と人工空パネルの制御盤で共通の角度（度）と同期処理。 */
public abstract class CameraSettingsBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity {
    public enum Access {
        PUBLIC, TEAM, PERMIT, PRIVATE;

        static Access read(String value) {
            for (var mode : values()) if (mode.name().equals(value)) return mode;
            return PRIVATE;
        }
    }

    @Nullable private UUID owner;
    private String ownerName = "", displayName = "";
    private Access viewing = Access.PUBLIC, operating = Access.PUBLIC;
    private int range = CameraControllerBlockEntity.RANGE;
    private Set<UUID> members = Set.of();
    private int memberCount;
    // 許可通知がブロック更新より先に届いても、同じ版の権限にだけ効く。
    private static final AtomicLong NEXT_REVISION = new AtomicLong(1);
    private long revision = NEXT_REVISION.getAndIncrement(), granted;

    public void assignOwner(Player player) {
        if (owner != null || level == null || level.isClientSide()) return;
        owner = player.getUUID();
        ownerName = player.getGameProfile().name();
        operating = Access.PRIVATE;
        sync();
    }

    public String ownerName() { return ownerName; }
    public String displayName() { return displayName; }
    public int range() { return range; }
    public Access viewing() { return viewing; }
    public Access operating() { return operating; }
    public int memberCount() { return memberCount; }
    long revision() { return revision; }
    void grant(long version) { granted = version; }
    public boolean owns(Player player) { return player != null && player.getUUID().equals(owner); }
    public boolean canManage(Player player) { return owns(player) || owner == null; }
    public boolean canView(Player player) { return allows(viewing, player); }
    public boolean canOperate(Player player) { return allows(operating, player); }

    private boolean allows(Access mode, Player player) {
        if (player == null || isRemoved()) return false;
        if (mode == Access.PUBLIC || owns(player)) return true;
        if (mode == Access.PERMIT) return level != null && level.isClientSide()
                ? granted != 0 && granted == revision : members.contains(player.getUUID());
        if (mode != Access.TEAM || level == null || owner == null) return false;
        if (!level.isClientSide()) return TeamSharing.sameTeam(level, owner, player);
        if (player.getTeam() == null || ServerConfig.SPEC.isLoaded() && !ServerConfig.SHARE_WITH_TEAM.get()) return false;
        // 同期後に改名した持ち主がログインしたら、描画距離外でも新しい名前を覚える。
        var current = ClientNames.online(owner);
        if (current != null) ownerName = current;
        return !ownerName.isEmpty() && player.getTeam().getPlayers().contains(ownerName);
    }

    private static final class ClientNames {
        @Nullable static String online(UUID id) {
            var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
            var info = connection == null ? null : connection.getPlayerInfo(id);
            return info == null ? null : info.getProfile().name();
        }
    }

    void setAccess(Player player, String name, int distance, Access view, Access operate, Set<UUID> permit) {
        CameraPreviewPayload.invalidate(this);
        owner = player.getUUID();
        ownerName = player.getGameProfile().name();
        displayName = name;
        range = distance;
        viewing = view;
        operating = operate;
        members = Set.copyOf(permit);
        memberCount = members.size();
        revision = NEXT_REVISION.getAndIncrement();
        sync();
        if (level instanceof ServerLevel server) CameraPermitGrant.changed(server, this);
    }

    Set<UUID> members() { return members; }
    protected int yaw;
    protected int pitch;
    // 操作中の値はクライアントへ同期するが、ワールドの保存用データには入れない。
    @Nullable protected CameraPreviewPayload preview;

    CameraSettingsBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public int yaw() { return preview == null ? yaw : preview.yaw(); }
    public int pitch() { return preview == null ? pitch : preview.pitch(); }

    void preview(@Nullable CameraPreviewPayload value) {
        if (Objects.equals(preview, value)) return;
        preview = value;
        if (level != null && !isRemoved() && LoadedChunks.at(level, worldPosition)) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    protected void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Yaw", yaw);
        tag.putInt("Pitch", pitch);
        if (owner != null) {
            tag.store("CameraOwner", net.minecraft.core.UUIDUtil.CODEC, owner);
            tag.putString("CameraOwnerName", ownerName);
            tag.putString("CameraName", displayName);
            tag.putInt("CameraRange", range);
            tag.putString("CameraView", viewing.name());
            tag.putString("CameraOperate", operating.name());
            ListTag permit = new ListTag();
            for (UUID uuid : members) net.minecraft.core.UUIDUtil.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, uuid).result().ifPresent(permit::add);
            tag.put("CameraMembers", permit);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int limit = this instanceof CameraBlockEntity ? 90 : 180;
        yaw = Mth.clamp(tag.getIntOr("Yaw", 0), -limit, limit);
        pitch = Mth.clamp(tag.getIntOr("Pitch", 0), -90, 90);
        owner = tag.read("CameraOwner", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        ownerName = tag.getStringOr("CameraOwnerName", "");
        displayName = tag.getStringOr("CameraName", "");
        int saved = tag.getIntOr("CameraRange", 0);
        range = CameraAccess.RANGES.contains(saved) ? saved : CameraControllerBlockEntity.RANGE;
        viewing = owner == null ? Access.PUBLIC : Access.read(tag.getStringOr("CameraView", ""));
        operating = owner == null ? Access.PUBLIC : Access.read(tag.getStringOr("CameraOperate", ""));
        var ids = new HashSet<UUID>();
        var permit = tag.getListOrEmpty("CameraMembers");
        for (int i = 0; i < permit.size(); i++) {
            net.minecraft.core.UUIDUtil.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, permit.get(i)).result().ifPresent(ids::add);
        }
        members = Set.copyOf(ids);
        memberCount = members.size();
        if (tag.getLong("CameraRevision").isPresent()) {
            revision = tag.getLongOr("CameraRevision", 0L);
            memberCount = tag.getIntOr("CameraMemberCount", 0);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        if (owner != null && level instanceof ServerLevel world && (viewing == Access.TEAM || operating == Access.TEAM)) {
            // 設置時の旧名で別チームに公開しない。現在の名前が不明なら TeamSharing と同じく許可しない。
            String name = TeamSharing.ownerName(world, owner);
            tag.putString("CameraOwnerName", name == null ? "" : name);
        }
        tag.remove("CameraMembers");
        tag.putInt("CameraMemberCount", memberCount);
        tag.putLong("CameraRevision", revision);
        if (preview != null) {
            tag.putInt("Yaw", yaw());
            tag.putInt("Pitch", pitch());
            if (this instanceof CameraControllerBlockEntity controller) {
                tag.putLong("Camera", preview.camera().asLong());
                tag.putInt("Roll", controller.roll());
            }
        }
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
