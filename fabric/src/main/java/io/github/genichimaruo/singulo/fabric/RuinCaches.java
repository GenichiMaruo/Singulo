package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.UsesData;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlock;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;

public final class RuinCaches {
    public static final RuinCacheBlock CACHE = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("ruin_cache"),
            new RuinCacheBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(-1.0F, 3_600_000.0F)
                    .noLootTable().sound(SoundType.STONE).noOcclusion().lightLevel(s -> 6)));
    public static final BlockEntityType<RuinCacheBlockEntity> CACHE_TYPE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("ruin_cache"),
            FabricBlockEntityTypeBuilder.create(RuinCacheBlockEntity::new, CACHE).build());

    private RuinCaches() {}

    public static final Item OBSERVATION_LOG = Registry.register(BuiltInRegistries.ITEM,
            SinguloFabric.id("observation_log"), new ObservationLog());

    // Same optional world file as the isolated guardian policy. Its reset key remains startup-only.
    private static final Map<MinecraftServer, Long> OBSERVATION_DELAY = Collections.synchronizedMap(new WeakHashMap<>());

    public static long observationRegenTicks(MinecraftServer server) {
        return OBSERVATION_DELAY.getOrDefault(server, RuinCacheBlockEntity.regenTicks("observation_post"));
    }

    static long observationDelay(Properties settings) {
        double multiplier;
        try {
            multiplier = Double.parseDouble(settings.getProperty("regenDaysMultiplier", "1").trim());
            if (!Double.isFinite(multiplier)) throw new NumberFormatException();
        } catch (NumberFormatException ex) {
            SinguloFabric.LOGGER.warn("Invalid regenDaysMultiplier in singulo-ruins.properties, using 1.0");
            multiplier = 1.0;
        }
        multiplier = Math.clamp(multiplier, 0.0, 10.0);
        if ("casual".equals(settings.getProperty("general.preset", "standard").trim())) multiplier *= 0.5;
        return multiplier <= 0 ? -1 : Math.round(RuinCacheBlockEntity.regenTicks("observation_post") * multiplier);
    }

    static void reloadObservation(MinecraftServer server) {
        loadObservation(server, server.getWorldPath(LevelResource.ROOT).resolve("serverconfig/singulo-ruins.properties"));
    }

    static void loadObservation(MinecraftServer server, Path file) {
        try (var reader = Files.newBufferedReader(file)) {
            var settings = new Properties();
            settings.load(reader);
            OBSERVATION_DELAY.put(server, observationDelay(settings));
        } catch (NoSuchFileException ignored) {
            OBSERVATION_DELAY.remove(server);
        } catch (IOException | IllegalArgumentException ex) {
            SinguloFabric.LOGGER.warn("Cannot read {}, keeping the current observation cache delay", file, ex);
        }
    }

    static void register(List<Item> tab) {
        ServerLifecycleEvents.SERVER_STARTING.register(RuinCaches::reloadObservation);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) reloadObservation(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(OBSERVATION_DELAY::remove);

        tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("ruin_cache"), new BlockItem(CACHE, new Item.Properties())));
        tab.add(OBSERVATION_LOG);
        for (String id : List.of("blank_data_card", "data_card_observation_log")) {
            tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new SinguloItem(new Item.Properties(), 1, false)));
        }
        tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("decoded_record"),
                new io.github.genichimaruo.singulo.item.DecodedRecordItem(new Item.Properties(), 1)));
        io.github.genichimaruo.singulo.ruin.AncientRecords.register();
        tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("crystal_memory"), new SinguloItem(new Item.Properties(), 1, false)));
    }

    static UsesData logUses(ItemStack stack) {
        return stack.getOrDefault(SinguloFabric.USES, new UsesData(0, 16, 0));
    }

    static boolean canUseLog(ItemStack stack, int uses) {
        return stack.is(OBSERVATION_LOG) && stack.getCount() == 1 && logUses(stack).remaining() >= uses;
    }

    static ItemStack spendLog(ItemStack stack, int uses) {
        var data = logUses(stack);
        var copy = stack.copyWithCount(1);
        copy.set(SinguloFabric.USES, new UsesData(data.used() + uses, data.max(), data.repairs()));
        copy.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1);
        return copy;
    }

    static boolean canRepairLog(ItemStack stack) {
        return stack.is(OBSERVATION_LOG) && stack.getCount() == 1
                && logUses(stack).remaining() == 0 && logUses(stack).repairs() < 3;
    }

    static ItemStack repairLog(ItemStack stack, ItemStack result) {
        int repairs = logUses(stack).repairs() + 1;
        var copy = result.copyWithCount(1);
        copy.set(SinguloFabric.USES, new UsesData(0, Math.max(1, (int) Math.floor(16 * Math.pow(0.75, repairs))), repairs));
        return copy;
    }

    private static final class ObservationLog extends SinguloItem {
        ObservationLog() { super(new Properties(), 1, false); }

        private static UsesData uses(ItemStack stack) {
            return logUses(stack);
        }

        @Override public boolean isBarVisible(ItemStack stack) { return uses(stack).used() > 0; }

        @Override public int getBarWidth(ItemStack stack) {
            var data = uses(stack);
            return data.max() <= 0 ? 0 : Math.round(13.0F * data.remaining() / data.max());
        }

        @Override public int getBarColor(ItemStack stack) {
            var data = uses(stack);
            float ratio = data.max() <= 0 ? 0 : (float) data.remaining() / data.max();
            return Mth.color(Mth.lerp(ratio, 1.0F, 0.47F), Mth.lerp(ratio, 0.7F, 0.82F),
                    Mth.lerp(ratio, 0.2F, 0.94F));
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            super.appendHoverText(stack, context, tooltip, flag);
            var data = uses(stack);
            tooltip.add(Component.translatable("tooltip.singulo.uses", data.remaining(), data.max()).withStyle(ChatFormatting.GRAY));
            if (data.repairs() > 0) {
                tooltip.add(Component.translatable("tooltip.singulo.repairs", data.repairs(), 3).withStyle(ChatFormatting.GRAY));
            }
            if (data.remaining() == 0) {
                tooltip.add(Component.translatable(canRepairLog(stack) ? "tooltip.singulo.worn_out"
                        : "tooltip.singulo.beyond_repair").withStyle(ChatFormatting.GOLD));
            }
        }
    }
}
