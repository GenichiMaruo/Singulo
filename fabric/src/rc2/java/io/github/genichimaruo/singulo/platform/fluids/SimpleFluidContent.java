package io.github.genichimaruo.singulo.platform.fluids;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;

/** Value type for synced item components. Preserve the Fabric canister's exact droplet count. */
public record SimpleFluidContent(FluidVariant fluid, long droplets) {
    public static final SimpleFluidContent EMPTY = new SimpleFluidContent(FluidVariant.blank(), 0);
    private static final Codec<SimpleFluidContent> FABRIC_CODEC = RecordCodecBuilder.create(i -> i.group(
            FluidVariant.CODEC.fieldOf("fluid").forGetter(SimpleFluidContent::fluid),
            Codec.intRange(0, (int) FluidConstants.BUCKET).xmap(Integer::longValue, Long::intValue)
                    .fieldOf("droplets").forGetter(SimpleFluidContent::droplets)
    ).apply(i, SimpleFluidContent::new));
    /** Samples and drone tanks retain the RC2 optional FluidStack shape, including an empty compound. */
    public static final Codec<SimpleFluidContent> CODEC = ExtraCodecs.optionalEmptyMap(FluidStack.CODEC)
            .xmap(stack -> stack.map(SimpleFluidContent::copyOf).orElse(EMPTY),
                    content -> content.isEmpty() ? Optional.empty() : Optional.of(content.copy()));

    /** A Fabric canister can also hold a fraction of one mB. Keep that component in droplets. */
    public static final Codec<SimpleFluidContent> CANISTER_CODEC = Codec.withAlternative(FABRIC_CODEC, CODEC);
    public static final StreamCodec<RegistryFriendlyByteBuf, SimpleFluidContent> STREAM_CODEC = StreamCodec.composite(
            FluidVariant.PACKET_CODEC, SimpleFluidContent::fluid, ByteBufCodecs.VAR_LONG, SimpleFluidContent::droplets,
            SimpleFluidContent::new);

    public SimpleFluidContent {
        droplets = fluid.isBlank() ? 0 : Math.clamp(droplets, 0L, FluidStack.MB * Integer.MAX_VALUE);
        if (droplets == 0) fluid = FluidVariant.blank();
    }

    public static SimpleFluidContent copyOf(FluidStack stack) {
        return stack.isEmpty() ? EMPTY : new SimpleFluidContent(stack.variant(), stack.getAmount() * FluidStack.MB);
    }

    public boolean isEmpty() { return droplets == 0; }
    public int getAmount() { return (int) (droplets / FluidStack.MB); }
    public FluidStack copy() { return new FluidStack(fluid, getAmount()); }
}
