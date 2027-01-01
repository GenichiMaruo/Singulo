package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.ShieldTower;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Saved device settings; the server is the sole authority for access and steering. */
public class CameraBlockEntity extends BlockEntity {
    public enum Access {
        PUBLIC, TEAM, PERMIT, PRIVATE;

        static Access read(String key) {
            for (Access access : values()) if (access.name().equals(key)) return access;
            return PRIVATE;
        }
    }
    private static final Set<Integer> RANGES = Set.of(8, 16, 32, 64, 128);
    private UUID owner;
    private String ownerName = "", displayName = "";
    private Access viewing = Access.PUBLIC, operating = Access.PUBLIC;
    private Set<UUID> members = Set.of();
    private int memberCount, yaw, pitch, range = 64;

    public static CameraBlockEntity create(BlockPos pos, BlockState state) {
        return state.getBlock() instanceof MotionCameraBlock
                ? new MotionCameraBlockEntity(pos, state) : new CameraBlockEntity(pos, state);
    }

    public CameraBlockEntity(BlockPos pos, BlockState state) {
        this(SinguloFabric.CAMERA_ENTITY, pos, state);
    }

    protected CameraBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public Direction facing() { return getBlockState().getValue(CameraBlock.FACING); }
    public boolean panoramic() { return getBlockState().getBlock() instanceof CameraBlock camera && camera.panoramic(); }
    public int yaw() { return yaw; }
    public int pitch() { return pitch; }
    public int range() { return range; }
    public String displayName() { return displayName; }
    public String ownerName() { return ownerName; }
    public Access viewing() { return viewing; }
    public Access operating() { return operating; }
    public int memberCount() { return memberCount; }
    public boolean canManage(Player player) { return owner == null || owns(player); }
    public boolean owns(Player player) { return player != null && player.getUUID().equals(owner); }

    public boolean canView(Player player) { return allows(viewing, player); }
    public boolean canOperate(Player player) { return allows(operating, player); }

    private boolean availableTo(Player player) {
        return player != null && level instanceof ServerLevel && player.level() == level
                && level.isLoaded(worldPosition) && !isRemoved() && level.getBlockEntity(worldPosition) == this;
    }

    private boolean allows(Access access, Player player) {
        if (!availableTo(player)) return false;
        if (access == Access.PUBLIC || owns(player)) return true;
        if (access == Access.PERMIT) return members.contains(player.getUUID());
        if (access != Access.TEAM || owner == null || player.getTeam() == null) return false;
        var server = ((ServerLevel) level).getServer();
        var online = server.getPlayerList().getPlayer(owner);
        var cache = server.getProfileCache();
        String name = online != null ? online.getScoreboardName()
                : cache == null ? null : cache.get(owner).map(com.mojang.authlib.GameProfile::getName).orElse(null);
        return name != null && player.getTeam().getPlayers().contains(name);
    }

    final boolean editableBy(ServerPlayer player) {
        return availableTo(player) && player.isAlive() && !player.isSpectator() && player.mayBuild()
                && player.canInteractWithBlock(worldPosition, 1.0)
                && ((ServerLevel) level).mayInteract(player, worldPosition)
                && !ShieldTower.locked(level, worldPosition, player);
    }

    void assignOwner(Player player) {
        if (owner != null || !availableTo(player)) return;
        owner = player.getUUID();
        ownerName = player.getGameProfile().getName();
        operating = Access.PRIVATE;
        sync();
    }

    boolean canEditAccess(ServerPlayer actor) {
        return !panoramic() && canManage(actor) && editableBy(actor);
    }

    boolean applyAccess(ServerPlayer actor, CameraTransportWire.Settings edit) {
        if (!canEditAccess(actor) || this instanceof CameraControllerBlockEntity && edit.range() != range) return false;
        // Keep old restrictions on unrelated edits. This screen cannot grant new permits or change a roster.
        if (edit.view() == Access.PERMIT && viewing != Access.PERMIT
                || edit.operate() == Access.PERMIT && operating != Access.PERMIT) return false;
        return configure(actor, edit.name(), edit.range(), edit.view(), edit.operate(), members);
    }

    /** The permit UUIDs must come from trusted server state, never unvalidated client data. */
    public boolean configure(ServerPlayer player, String name, int distance, Access view, Access operate, Set<UUID> permit) {
        if (!editableBy(player) || !canManage(player) || !RANGES.contains(distance)
                || name.length() > 24 || name.codePoints().anyMatch(c -> Character.isISOControl(c) || c == 167)) return false;
        owner = player.getUUID();
        ownerName = player.getGameProfile().getName();
        displayName = name.strip();
        range = distance;
        viewing = view;
        operating = operate;
        members = Set.copyOf(permit);
        memberCount = members.size();
        sync();
        return true;
    }

    /** Local steering. A future remote controller needs its own verified network path. */
    public boolean steerLocally(ServerPlayer player, int targetYaw, int targetPitch) {
        if (!(getBlockState().getBlock() instanceof CameraBlock) || !editableBy(player) || !canOperate(player) || panoramic()
                || targetYaw < -90 || targetYaw > 90 || targetPitch < -90 || targetPitch > 90) return false;
        aim(targetYaw, targetPitch);
        return true;
    }

    void aim(int targetYaw, int targetPitch) {
        if (yaw != targetYaw || pitch != targetPitch) {
            yaw = targetYaw;
            pitch = targetPitch;
            sync();
        }
    }

    protected void sync() {
        setChanged();
        if (level != null && level.isLoaded(worldPosition)) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Yaw", yaw);
        tag.putInt("Pitch", pitch);
        if (owner != null) {
            tag.putUUID("CameraOwner", owner);
            tag.putString("CameraOwnerName", ownerName);
            tag.putString("CameraName", displayName);
            tag.putInt("CameraRange", range);
            tag.putString("CameraView", viewing.name());
            tag.putString("CameraOperate", operating.name());
            ListTag permit = new ListTag();
            for (UUID uuid : members) permit.add(NbtUtils.createUUID(uuid));
            tag.put("CameraMembers", permit);
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        yaw = Mth.clamp(tag.getInt("Yaw"), -90, 90);
        pitch = Mth.clamp(tag.getInt("Pitch"), -90, 90);
        owner = tag.hasUUID("CameraOwner") ? tag.getUUID("CameraOwner") : null;
        ownerName = tag.getString("CameraOwnerName");
        displayName = tag.getString("CameraName");
        range = RANGES.contains(tag.getInt("CameraRange")) ? tag.getInt("CameraRange") : 64;
        viewing = owner == null ? Access.PUBLIC : Access.read(tag.getString("CameraView"));
        operating = owner == null ? Access.PUBLIC : Access.read(tag.getString("CameraOperate"));
        var listed = new HashSet<UUID>();
        var saved = tag.getList("CameraMembers", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < saved.size(); i++) {
            if (saved.getIntArray(i).length == 4) listed.add(NbtUtils.loadUUID(saved.get(i)));
        }
        members = Set.copyOf(listed);
        memberCount = tag.contains("CameraMemberCount", Tag.TAG_INT) ? tag.getInt("CameraMemberCount") : members.size();
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        tag.remove("CameraMembers");
        tag.putInt("CameraMemberCount", memberCount);
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
