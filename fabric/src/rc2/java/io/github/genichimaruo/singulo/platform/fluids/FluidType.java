package io.github.genichimaruo.singulo.platform.fluids;

import io.github.genichimaruo.singulo.generated.GeneratedContent.FluidDef;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributeHandler;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Fabric tank attributes used by both Singulo and third-party fluid displays. */
public final class FluidType implements FluidVariantAttributeHandler {
    public static final int BUCKET_VOLUME = 1000;
    private final Component description;
    private final int color, temperature, light;
    private final boolean gas;

    public FluidType(FluidDef fluid, int temperature) {
        description = Component.translatable("fluid_type.singulo." + fluid.id());
        color = fluid.color();
        gas = fluid.gas();
        this.temperature = temperature;
        light = 0;
    }

    private FluidType(FluidVariant variant) {
        description = FluidVariantAttributes.getName(variant);
        color = variant.isOf(Fluids.WATER) ? 0xFF3F76E4 : variant.isOf(Fluids.LAVA) ? 0xFFFF6A00 : 0xFFFFFFFF;
        gas = FluidVariantAttributes.isLighterThanAir(variant);
        temperature = FluidVariantAttributes.getTemperature(variant);
        light = FluidVariantAttributes.getLuminance(variant);
    }

    public static FluidType of(Fluid fluid) {
        return fluid instanceof ContainedFluid f ? f.type() : new FluidType(FluidVariant.of(fluid));
    }

    public Component getDescription() { return description; }
    public int getTintColor() { return color; }
    public int getDensity() { return gas ? -1000 : 1000; }
    public boolean isLighterThanAir() { return gas; }
    public int getLightLevel() { return light; }
    public int getLightLevel(FluidStack stack) { return FluidVariantAttributes.getLuminance(stack.variant()); }
    @Override public Component getName(FluidVariant variant) { return description; }
    @Override public boolean isLighterThanAir(FluidVariant variant) { return gas; }
    @Override public int getTemperature(FluidVariant variant) { return temperature; }
    @Override public int getViscosity(FluidVariant variant, Level level) { return gas ? 200 : 1000; }
}
