package io.github.genichimaruo.singulo.platform.fluids;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Machine recipes, NBT and internal pipes use mB. Fabric storage uses droplets. */
public final class FluidStack {
    public static final long MB = FluidConstants.BUCKET / 1000;
    public static final FluidStack EMPTY = new FluidStack(FluidVariant.blank(), 0);
    public static final Codec<Holder<Fluid>> FLUID_NON_EMPTY_CODEC = BuiltInRegistries.FLUID.holderByNameCodec()
            .validate(h -> h.value() == Fluids.EMPTY ? DataResult.error(() -> "Empty fluid") : DataResult.success(h));
    public static final Codec<FluidStack> CODEC = RecordCodecBuilder.create(i -> i.group(
            FLUID_NON_EMPTY_CODEC.fieldOf("id").forGetter(FluidStack::getFluidHolder),
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("amount").forGetter(FluidStack::getAmount),
            DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY)
                    .forGetter(FluidStack::getComponentsPatch)).apply(i, FluidStack::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, FluidStack> STREAM_CODEC = StreamCodec.composite(
            FluidVariant.PACKET_CODEC, FluidStack::variant, ByteBufCodecs.VAR_INT, FluidStack::getAmount, FluidStack::new);

    private final FluidVariant fluid;
    private int amount;

    public FluidStack(Fluid fluid, int amount) { this(FluidVariant.of(fluid), amount); }

    public FluidStack(Holder<Fluid> fluid, int amount, DataComponentPatch components) {
        this(FluidVariant.of(fluid.value(), components), amount);
    }

    public FluidStack(FluidVariant variant, int amount) {
        this.fluid = variant;
        this.amount = variant.isBlank() ? 0 : Math.max(0, amount);
    }

    public FluidVariant variant() { return isEmpty() ? FluidVariant.blank() : fluid; }
    public Fluid getFluid() { return variant().getFluid(); }
    public boolean is(Fluid type) { return getFluid() == type; }
    public FluidType getFluidType() { return FluidType.of(getFluid()); }
    public Holder<Fluid> getFluidHolder() { return variant().getRegistryEntry(); }
    public DataComponentPatch getComponentsPatch() { return variant().getComponents(); }
    public DataComponentMap getComponents() { return PatchedDataComponentMap.fromPatch(DataComponentMap.EMPTY, getComponentsPatch()); }
    public Component getHoverName() { return FluidVariantAttributes.getName(variant()); }
    public boolean isEmpty() { return amount <= 0; }
    public int getAmount() { return amount; }
    public void setAmount(int amount) { if (!fluid.isBlank()) this.amount = Math.max(0, amount); }
    public void grow(int add) { setAmount(Math.clamp((long) amount + add, 0, Integer.MAX_VALUE)); }
    public void shrink(int take) { grow(-take); }
    public FluidStack copy() { return copyWithAmount(amount); }
    public FluidStack copyWithAmount(int count) { return isEmpty() || count <= 0 ? EMPTY : new FluidStack(fluid, count); }

    public static boolean matches(FluidStack left, FluidStack right) {
        return left.getAmount() == right.getAmount() && isSameFluidSameComponents(left, right);
    }

    public static boolean isSameFluidSameComponents(FluidStack left, FluidStack right) {
        return left.variant().equals(right.variant());
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        if (isEmpty()) return new CompoundTag();
        return (CompoundTag) CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), this).getOrThrow();
    }

    public static FluidStack parseOptional(HolderLookup.Provider registries, CompoundTag tag) {
        if (tag.isEmpty()) return EMPTY;
        return CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(EMPTY);
    }
}
