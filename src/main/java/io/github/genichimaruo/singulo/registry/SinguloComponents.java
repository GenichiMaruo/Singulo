package io.github.genichimaruo.singulo.registry;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.construction.RecordedStructure;
import io.github.genichimaruo.singulo.item.UsesData;
import io.github.genichimaruo.singulo.wormhole.WormholeData;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;

/** Typed item state stored in stack NBT on Minecraft 1.20.1. */
public final class SinguloComponents {
    public static final Supplier<Key<io.github.genichimaruo.singulo.construction.DiscardFilter>> DISCARD_FILTER =
            key("discard_filter", io.github.genichimaruo.singulo.construction.DiscardFilter.CODEC);
    public record Key<T>(String name, Codec<T> codec) {}
    private static <T> Supplier<Key<T>> key(String name, Codec<T> codec) {
        Key<T> key = new Key<>("singulo:" + name, codec);
        return () -> key;
    }
    public static final Supplier<Key<UsesData>> USES = key("uses", UsesData.CODEC);
    public static final Supplier<Key<WormholeData>> WORMHOLE = key("wormhole", WormholeData.CODEC);
    public static final Supplier<Key<Integer>> ENERGY = key("energy", Codec.INT);
    public static final Supplier<Key<Integer>> GRAVITY_MODE = key("gravity_mode", Codec.INT);
    public static final Supplier<Key<Integer>> EXOTIC_CHARGE = key("exotic_charge", Codec.INT);
    public static final Supplier<Key<Integer>> DARK_MATTER = key("dark_matter", Codec.INT);
    public static final Supplier<Key<Integer>> HOLO_SIZE = key("holo_size", Codec.INT);
    public static final Supplier<Key<Integer>> COMPASS_LEVEL = key("compass_level", Codec.INT);
    public static final Supplier<Key<Integer>> SCANNER_TIER = key("scanner_tier", Codec.INT);
    public static final Supplier<Key<Integer>> CATALYST_TIER = key("catalyst_tier", Codec.INT);
    public static final Supplier<Key<Boolean>> MIXED_SOURCE = key("mixed_source", Codec.BOOL);
    public static final Supplier<Key<Boolean>> CONE = key("cone", Codec.BOOL);
    public static final Supplier<Key<Boolean>> STABILIZED = key("stabilized", Codec.BOOL);
    public static <T> T get(ItemStack stack, Key<T> key) {
        if (stack.getTag() == null || !stack.getTag().contains(key.name())) return null;
        return key.codec().parse(NbtOps.INSTANCE, stack.getTag().get(key.name())).result().orElse(null);
    }
    public static boolean has(ItemStack stack, Key<?> key) {
        return stack.getTag() != null && stack.getTag().contains(key.name());
    }
    public static <T> T getOrDefault(ItemStack stack, Key<T> key, T fallback) {
        T value = get(stack, key);
        return value == null ? fallback : value;
    }
    public static <T> void set(ItemStack stack, Key<T> key, T value) {
        if (value == null) { remove(stack, key); return; }
        stack.getOrCreateTag().put(key.name(), key.codec().encodeStart(NbtOps.INSTANCE, value)
                .getOrThrow(false, message -> { throw new IllegalArgumentException(message); }));
    }
    public static void remove(ItemStack stack, Key<?> key) {
        if (stack.getTag() != null) {
            stack.getTag().remove(key.name());
            // Vanilla distinguishes an absent tag from an empty compound when stacking.
            if (stack.getTag().isEmpty()) stack.setTag(null);
        }
    }
    public static final Supplier<Key<io.github.genichimaruo.singulo.android.work.ChemicalSamples.Content>> CHEMICAL_SAMPLE = key("chemical_sample", io.github.genichimaruo.singulo.android.work.ChemicalSamples.Content.CODEC);
    private static final Codec<net.minecraftforge.fluids.FluidStack> FLUID_CODEC = net.minecraft.nbt.CompoundTag.CODEC.xmap(
            net.minecraftforge.fluids.FluidStack::loadFluidStackFromNBT,
            fluid -> fluid.writeToNBT(new net.minecraft.nbt.CompoundTag()));
    public static final Supplier<Key<net.minecraftforge.fluids.FluidStack>> CAPSULE_FLUID = key("capsule_fluid", FLUID_CODEC);
    public static final Supplier<Key<net.minecraftforge.fluids.FluidStack>> PORT_SEND_FLUID = key("port_send_fluid", FLUID_CODEC);
    public static final Supplier<Key<net.minecraftforge.fluids.FluidStack>> PORT_RECEIVE_FLUID = key("port_receive_fluid", FLUID_CODEC);
    public static final Supplier<Key<ItemStack>> VAULT_ITEM = key("vault_item", ItemStack.CODEC);
    public static final Supplier<Key<Long>> VAULT_COUNT = key("vault_count", Codec.LONG);
    public static final Supplier<Key<io.github.genichimaruo.singulo.food.FoodPaste.Content>> FOOD_PASTE = key("food_paste", io.github.genichimaruo.singulo.food.FoodPaste.Content.CODEC);
    public static final Supplier<Key<Integer>> PRINTER_NEXT = key("printer_next", Codec.INT);
    public static final Supplier<Key<net.minecraftforge.fluids.FluidStack>> CANISTER_FLUID = key("canister_fluid", FLUID_CODEC);
    public static final Supplier<Key<io.github.genichimaruo.singulo.android.AndroidUpgrades>> ANDROID_UPGRADES =
            key("android_upgrades", io.github.genichimaruo.singulo.android.AndroidUpgrades.CODEC);
    public static final Supplier<Key<Boolean>> COMPASS_HANGAR = key("compass_hangar", Codec.BOOL);
    public static final Supplier<Key<String>> PROGRAM =
            key("program", Codec.STRING.flatXmap(SinguloComponents::boundedProgram, SinguloComponents::boundedProgram));
    private static com.mojang.serialization.DataResult<String> boundedProgram(String value) {
        return value.length() <= io.github.genichimaruo.singulo.android.program.Program.MAX_SOURCE
                ? com.mojang.serialization.DataResult.success(value)
                : com.mojang.serialization.DataResult.error(() -> "Program exceeds source limit");
    }
    private SinguloComponents() {}

    public static final Supplier<Key<String>> CONSTRUCTION_KIND = key("construction_kind", Codec.STRING);
    public static final Supplier<Key<Integer>> CONSTRUCTION_SIZE = key("construction_size", Codec.INT);
    public static final Supplier<Key<Integer>> CONSTRUCTION_TRANSFORM = key("construction_transform", Codec.intRange(0, 7));
    public static final Supplier<Key<GlobalPos>> CONSTRUCTION_CORNER = key("construction_corner", GlobalPos.CODEC);
    public static final Supplier<Key<GlobalPos>> CONSTRUCTION_END = key("construction_end", GlobalPos.CODEC);
    public static final Supplier<Key<Direction>> CONSTRUCTION_BACK = key("construction_back", Direction.CODEC);
    public static final Supplier<Key<RecordedStructure>> CONSTRUCTION_RECORD = key("construction_record", RecordedStructure.CODEC);
}
