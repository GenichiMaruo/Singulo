package io.github.genichimaruo.singulo.platform.client;

import io.github.genichimaruo.singulo.registry.SinguloFluids;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.fabricmc.fabric.api.client.render.fluid.v1.SimpleFluidRenderHandler;
import net.fabricmc.fabric.api.transfer.v1.client.fluid.FluidVariantRenderHandler;
import net.fabricmc.fabric.api.transfer.v1.client.fluid.FluidVariantRendering;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import org.jetbrains.annotations.Nullable;

/** Fabric's default transfer renderer forces alpha to 255. Singulo's tanks and gauges use the full ARGB tint. */
public final class ContainedFluidRendering extends SimpleFluidRenderHandler implements FluidVariantRenderHandler {
    private ContainedFluidRendering(int argb) {
        super(WATER_STILL, WATER_FLOWING, argb);
    }

    public static void register(SinguloFluids.Entry entry) {
        var handler = new ContainedFluidRendering(entry.def().color());
        var source = entry.source().get();
        var flowing = entry.flowing().get();
        FluidRenderHandlerRegistry.INSTANCE.register(source, flowing, handler);
        FluidVariantRendering.register(source, handler);
        FluidVariantRendering.register(flowing, handler);
    }

    @Override
    public int getColor(FluidVariant variant, @Nullable BlockAndTintGetter view, @Nullable BlockPos pos) {
        return tint;
    }
}
