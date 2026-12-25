package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Bounded metadata only. Live image rendering and player screen registration are separate. */
public final class CameraTransportWire {
    private static final int MAX_NAME = 24;

    public record AccessOpen(long token, BlockPos device) implements CustomPacketPayload {
        public static final Type<AccessOpen> TYPE = new Type<>(SinguloFabric.id("fabric_camera_access_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AccessOpen> CODEC = codec((buf, packet) -> {
            buf.writeLong(packet.token());
            buf.writeBlockPos(packet.device());
        }, buf -> new AccessOpen(readToken(buf), buf.readBlockPos()));
        @Override public Type<AccessOpen> type() { return TYPE; }
    }

    public record Settings(String name, int range, CameraBlockEntity.Access view, CameraBlockEntity.Access operate) {}

    /** A null edit cancels the pending screen. The server already knows the exact device. */
    public record AccessRequest(long token, Settings edit) implements CustomPacketPayload {
        public static final Type<AccessRequest> TYPE = new Type<>(SinguloFabric.id("fabric_camera_access"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AccessRequest> CODEC = codec((buf, request) -> {
            buf.writeLong(request.token());
            var edit = request.edit();
            buf.writeBoolean(edit != null);
            if (edit == null) return;
            buf.writeUtf(edit.name(), MAX_NAME);
            buf.writeVarInt(edit.range());
            buf.writeByte(edit.view().ordinal());
            buf.writeByte(edit.operate().ordinal());
        }, buf -> new AccessRequest(readToken(buf), !buf.readBoolean() ? null : new Settings(
                buf.readUtf(MAX_NAME), buf.readVarInt(), readEnum(buf, CameraBlockEntity.Access.values()),
                readEnum(buf, CameraBlockEntity.Access.values()))));
        @Override public Type<AccessRequest> type() { return TYPE; }
    }

    public enum ControlAction { QUERY, APPLY, CLOSE }
    public enum ViewAction { REFRESH, CLOSE }
    public enum ControlStatus { OPEN, SNAPSHOT, APPLIED, REJECTED, CLOSED }
    public enum ViewStatus { OPEN, FRAME, CLOSED }

    public record ControlRequest(long token, ControlAction action, CameraControlSession.Selection selection)
            implements CustomPacketPayload {
        public static final Type<ControlRequest> TYPE = new Type<>(SinguloFabric.id("fabric_camera_control_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlRequest> CODEC = codec((buf, request) -> {
            buf.writeLong(request.token());
            buf.writeByte(request.action().ordinal());
            if (request.action() == ControlAction.APPLY) writeSelection(buf, request.selection());
        }, buf -> {
            long token = readToken(buf);
            var action = readEnum(buf, ControlAction.values());
            return new ControlRequest(token, action, action == ControlAction.APPLY ? readSelection(buf) : null);
        });
        @Override public Type<ControlRequest> type() { return TYPE; }
    }

    public record ViewRequest(long token, ViewAction action) implements CustomPacketPayload {
        public static final Type<ViewRequest> TYPE = new Type<>(SinguloFabric.id("fabric_camera_view_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ViewRequest> CODEC = codec((buf, request) -> {
            buf.writeLong(request.token());
            buf.writeByte(request.action().ordinal());
        }, buf -> new ViewRequest(readToken(buf), readEnum(buf, ViewAction.values())));
        @Override public Type<ViewRequest> type() { return TYPE; }
    }

    public record ControlReply(long token, ControlStatus status, BlockPos device, CameraControlSession.Snapshot snapshot)
            implements CustomPacketPayload {
        public static final Type<ControlReply> TYPE = new Type<>(SinguloFabric.id("fabric_camera_control_reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlReply> CODEC = codec((buf, reply) -> {
            buf.writeLong(reply.token());
            buf.writeByte(reply.status().ordinal());
            if (reply.status() == ControlStatus.OPEN) buf.writeBlockPos(reply.device());
            if (reply.status() == ControlStatus.OPEN || reply.status() == ControlStatus.SNAPSHOT) writeSnapshot(buf, reply.snapshot());
        }, buf -> {
            long token = readToken(buf);
            var status = readEnum(buf, ControlStatus.values());
            var device = status == ControlStatus.OPEN ? buf.readBlockPos() : null;
            var snapshot = status == ControlStatus.OPEN || status == ControlStatus.SNAPSHOT ? readSnapshot(buf) : null;
            return new ControlReply(token, status, device, snapshot);
        });
        @Override public Type<ControlReply> type() { return TYPE; }
    }

    public record ViewReply(long token, ViewStatus status, BlockPos monitor, CameraViewSession.Frame frame)
            implements CustomPacketPayload {
        public static final Type<ViewReply> TYPE = new Type<>(SinguloFabric.id("fabric_camera_view_reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ViewReply> CODEC = codec((buf, reply) -> {
            buf.writeLong(reply.token());
            buf.writeByte(reply.status().ordinal());
            if (reply.status() == ViewStatus.OPEN) buf.writeBlockPos(reply.monitor());
            if (reply.status() == ViewStatus.FRAME) {
                var frame = reply.frame();
                buf.writeBlockPos(frame.source());
                buf.writeShort(frame.yaw());
                buf.writeShort(frame.pitch());
            }
        }, buf -> {
            long token = readToken(buf);
            var status = readEnum(buf, ViewStatus.values());
            var monitor = status == ViewStatus.OPEN ? buf.readBlockPos() : null;
            var frame = status == ViewStatus.FRAME
                    ? new CameraViewSession.Frame(buf.readBlockPos(), readAngle(buf, 90), readAngle(buf, 90)) : null;
            return new ViewReply(token, status, monitor, frame);
        });
        @Override public Type<ViewReply> type() { return TYPE; }
    }

    private static <T> StreamCodec<RegistryFriendlyByteBuf, T> codec(BiConsumer<RegistryFriendlyByteBuf, T> write,
                                                                     Function<RegistryFriendlyByteBuf, T> read) {
        return new StreamCodec<>() {
            @Override public T decode(RegistryFriendlyByteBuf buf) { return read.apply(buf); }
            @Override public void encode(RegistryFriendlyByteBuf buf, T value) { write.accept(buf, value); }
        };
    }

    private static long readToken(RegistryFriendlyByteBuf buf) {
        long token = buf.readLong();
        if (token <= 0) throw new DecoderException("Invalid camera session token");
        return token;
    }

    private static <T extends Enum<T>> T readEnum(RegistryFriendlyByteBuf buf, T[] values) {
        int code = buf.readUnsignedByte();
        if (code >= values.length) throw new DecoderException("Unknown camera packet action or status");
        return values[code];
    }

    private static int readAngle(RegistryFriendlyByteBuf buf, int limit) {
        int angle = buf.readShort();
        if (angle < -limit || angle > limit) throw new DecoderException("Invalid camera angle");
        return angle;
    }

    private static void writeSelection(RegistryFriendlyByteBuf buf, CameraControlSession.Selection selection) {
        buf.writeBoolean(selection != null);
        if (selection == null) return;
        buf.writeBlockPos(selection.source());
        buf.writeShort(selection.yaw());
        buf.writeShort(selection.pitch());
        buf.writeShort(selection.roll());
        buf.writeByte(selection.quality());
    }

    private static CameraControlSession.Selection readSelection(RegistryFriendlyByteBuf buf) {
        if (!buf.readBoolean()) return null;
        var position = buf.readBlockPos();
        int yaw = readAngle(buf, 180), pitch = readAngle(buf, 90), roll = readAngle(buf, 180);
        int quality = buf.readUnsignedByte();
        if (quality > 2) throw new DecoderException("Invalid camera quality");
        return new CameraControlSession.Selection(position, yaw, pitch, roll, quality);
    }

    private static void writeSnapshot(RegistryFriendlyByteBuf buf, CameraControlSession.Snapshot snapshot) {
        buf.writeBoolean(snapshot.panoramic());
        buf.writeBoolean(snapshot.linked());
        writeSelection(buf, snapshot.selection());
        var sources = snapshot.sources();
        if (sources.size() > CameraControlSession.MAX_SOURCES) throw new IllegalArgumentException("Too many camera sources");
        buf.writeVarInt(sources.size());
        for (var source : sources) {
            buf.writeBlockPos(source.position());
            buf.writeUtf(source.name().length() <= MAX_NAME ? source.name() : "", MAX_NAME);
            buf.writeShort(source.yaw());
            buf.writeShort(source.pitch());
            buf.writeShort(source.range());
        }
    }

    private static CameraControlSession.Snapshot readSnapshot(RegistryFriendlyByteBuf buf) {
        boolean panoramic = buf.readBoolean(), linked = buf.readBoolean();
        var selection = readSelection(buf);
        if (selection != null && (!linked || !panoramic
                && (Math.abs(selection.yaw()) > 90 || selection.roll() != 0 || selection.quality() != 0))) {
            throw new DecoderException("Invalid stored camera selection");
        }
        int count = buf.readVarInt();
        if (count < 0 || count > CameraControlSession.MAX_SOURCES) throw new DecoderException("Invalid camera list size");
        var sources = new ArrayList<CameraControlSession.Source>(count);
        for (int i = 0; i < count; i++) {
            var position = buf.readBlockPos();
            var name = buf.readUtf(MAX_NAME);
            int yaw = readAngle(buf, 90), pitch = readAngle(buf, 90), range = buf.readUnsignedShort();
            if (range != 8 && range != 16 && range != 32 && range != 64 && range != 128)
                throw new DecoderException("Invalid camera range");
            sources.add(new CameraControlSession.Source(position, name, yaw, pitch, range));
        }
        return new CameraControlSession.Snapshot(panoramic, linked, selection, List.copyOf(sources));
    }

    private CameraTransportWire() {}
}
