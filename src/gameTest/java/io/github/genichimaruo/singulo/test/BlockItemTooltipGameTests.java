package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** Exercise the registered ItemStack tooltip path, including BlockItem's delegation. */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class BlockItemTooltipGameTests {
    /** 26.1 のアイテムの名前は、ブロックのアイテムでも指定しないと item. で始まるキーになる。 */
    @GameTest(template = "empty")
    public static void everyItemHasATranslatedName(GameTestHelper h) throws java.io.IOException {
        com.google.gson.JsonObject names;
        try (var in = io.github.genichimaruo.singulo.Singulo.class.getResourceAsStream("/assets/singulo/lang/en_us.json")) {
            names = com.google.gson.JsonParser.parseReader(
                    new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        }
        var missing = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
                .filter(item -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getNamespace()
                        .equals(io.github.genichimaruo.singulo.Singulo.MODID))
                // 見本は中身の名前を出す。中身のない見本は作られない
                .filter(item -> !(item instanceof io.github.genichimaruo.singulo.android.work.FluidSampleItem
                        || item instanceof io.github.genichimaruo.singulo.android.work.ChemicalSampleItem))
                .map(item -> new ItemStack(item).getHoverName().getContents())
                .filter(name -> !(name instanceof TranslatableContents t && names.has(t.getKey()))).toList();
        h.assertTrue(missing.isEmpty(), missing.size() + " items without a name: " + missing.stream().limit(5).toList());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void allPipeItemsShowTheirCapacity(GameTestHelper h) {
        var pipes = List.of(SinguloBlocks.FLUID_PIPE.get(), SinguloBlocks.VACUUM_JACKETED_PIPE.get(),
                SinguloBlocks.SUPERFLUID_CONDUIT.get(), SinguloBlocks.HORIZON_DUCT.get());
        long[] capacities = {2_000, 32_000, 512_000, Long.MAX_VALUE};
        for (int i = 0; i < pipes.size(); i++) {
            for (var flag : List.of(TooltipFlag.NORMAL, TooltipFlag.ADVANCED)) {
                var lines = tooltip(h, new ItemStack(pipes.get(i)), flag);
                if (capacities[i] == Long.MAX_VALUE) {
                    line(h, lines, "tooltip.singulo.fluid_pipe.unlimited");
                    absent(h, lines, "tooltip.singulo.fluid_pipe.capacity");
                } else {
                    h.assertTrue(line(h, lines, "tooltip.singulo.fluid_pipe.capacity").getArgs()[0]
                            .equals(String.format("%,d", capacities[i])), "Wrong pipe capacity");
                    absent(h, lines, "tooltip.singulo.fluid_pipe.unlimited");
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void emptyVaultItemShowsCapacity(GameTestHelper h) {
        var lines = tooltip(h, new ItemStack(SinguloBlocks.HORIZON_VAULT.get()), TooltipFlag.NORMAL);
        h.assertTrue(line(h, lines, "tooltip.singulo.horizon_vault.capacity").getArgs()[0]
                .equals(String.format("%,d", HorizonVaultBlockEntity.CAPACITY)), "Wrong empty vault capacity");
        absent(h, lines, "tooltip.singulo.horizon_vault.contents");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void filledVaultItemShowsStoredTypeAndLongCount(GameTestHelper h) {
        ItemStack stack = new ItemStack(SinguloBlocks.HORIZON_VAULT.get());
        ItemStack stored = new ItemStack(Items.DIAMOND);
        stored.set(DataComponents.CUSTOM_NAME, Component.literal("Stored test diamonds"));
        stack.set(SinguloComponents.VAULT_ITEM.get(), ItemContainerContents.fromItems(List.of(stored)));
        long count = 9_876_543_210L;
        stack.set(SinguloComponents.VAULT_COUNT.get(), count);
        var lines = tooltip(h, stack, TooltipFlag.NORMAL);
        Object[] args = line(h, lines, "tooltip.singulo.horizon_vault.contents").getArgs();
        h.assertTrue(args[0].equals(stored.getHoverName()) && args[1].equals(String.format("%,d", count)),
                "Stored item name or long count missing");
        absent(h, lines, "tooltip.singulo.horizon_vault.capacity");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fluidPortItemShowsBothTanksAndSharedMarkers(GameTestHelper h) {
        ItemStack stack = new ItemStack(SinguloBlocks.FLUID_DRONE_PORT.get());
        var empty = tooltip(h, stack, TooltipFlag.NORMAL);
        absent(h, empty, "tooltip.singulo.fluid_drone_port.send");
        absent(h, empty, "tooltip.singulo.fluid_drone_port.receive");
        FluidStack send = new FluidStack(Fluids.WATER, 12_345);
        FluidStack receive = new FluidStack(Fluids.LAVA, 54_321);
        stack.set(SinguloComponents.PORT_SEND_FLUID.get(), SimpleFluidContent.copyOf(send));
        stack.set(SinguloComponents.PORT_RECEIVE_FLUID.get(), SimpleFluidContent.copyOf(receive));
        CompoundTag data = new CompoundTag();
        data.putString("id", "singulo:fluid_drone_port");
        stack.set(DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.FLUID_DRONE_PORT.get(), data));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        stack.set(SinguloComponents.MIXED_SOURCE.get(), true);
        for (var flag : List.of(TooltipFlag.NORMAL, TooltipFlag.ADVANCED)) {
            var lines = tooltip(h, stack, flag);
            for (var entry : List.of(new Object[]{"send", send}, new Object[]{"receive", receive})) {
                FluidStack fluid = (FluidStack) entry[1];
                Object[] args = line(h, lines, "tooltip.singulo.fluid_drone_port." + entry[0]).getArgs();
                h.assertTrue(args[0].equals(fluid.getHoverName()) && args[1].equals(String.format("%,d", fluid.getAmount())),
                        "Wrong fluid name or amount for " + entry[0]);
            }
            line(h, lines, "tooltip.singulo.packed_device");
            line(h, lines, "tooltip.singulo.mixed_source");
        }
        h.succeed();
    }

    private static List<Component> tooltip(GameTestHelper h, ItemStack stack, TooltipFlag flag) {
        ItemStack before = stack.copy();
        var lines = stack.getTooltipLines(Item.TooltipContext.of(h.getLevel()), null, flag);
        h.assertTrue(ItemStack.matches(before, stack), "Tooltip changed item data");
        line(h, lines, "tooltip.singulo.stage");
        return lines;
    }

    private static TranslatableContents line(GameTestHelper h, List<Component> lines, String key) {
        var matches = lines.stream().map(Component::getContents)
                .filter(c -> c instanceof TranslatableContents t && t.getKey().equals(key)).toList();
        h.assertTrue(matches.size() == 1, "Expected exactly one " + key + ", found " + matches.size());
        return (TranslatableContents) matches.get(0);
    }

    private static void absent(GameTestHelper h, List<Component> lines, String key) {
        h.assertFalse(lines.stream().anyMatch(c -> c.getContents() instanceof TranslatableContents t && t.getKey().equals(key)),
                "Unexpected " + key);
    }
}
