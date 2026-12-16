package io.github.genichimaruo.singulo.construction;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Original v0.29.0 blueprint components. Register data without exposing the unfinished construction items. */
public final class ConstructionComponents {
    private ConstructionComponents() { }

    public static final DataComponentType<String> KIND = add("construction_kind", Codec.STRING, ByteBufCodecs.STRING_UTF8);
    public static final DataComponentType<Integer> SIZE = add("construction_size", Codec.INT, ByteBufCodecs.VAR_INT);
    public static final DataComponentType<Integer> HOLO_SIZE = add("holo_size", Codec.INT, ByteBufCodecs.VAR_INT);
    public static final DataComponentType<Integer> TRANSFORM = add("construction_transform", Codec.intRange(0, 7), ByteBufCodecs.VAR_INT);
    public static final DataComponentType<GlobalPos> CORNER = add("construction_corner", GlobalPos.CODEC, GlobalPos.STREAM_CODEC);
    public static final DataComponentType<GlobalPos> END = add("construction_end", GlobalPos.CODEC, GlobalPos.STREAM_CODEC);
    public static final DataComponentType<Direction> BACK = add("construction_back", Direction.CODEC, Direction.STREAM_CODEC);
    public static final DataComponentType<RecordedStructure> RECORD =
            add("construction_record", RecordedStructure.CODEC, RecordedStructure.STREAM_CODEC);

    private static <T> DataComponentType<T> add(String id, Codec<T> codec, StreamCodec<? super ByteBuf, T> stream) {
        return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, SinguloFabric.id(id),
                DataComponentType.<T>builder().persistent(codec).networkSynchronized(stream).build());
    }

    public static void register() { } // Explicit loader-independent class initialization.
}
