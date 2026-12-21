package io.github.genichimaruo.singulo.nature;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 雷ガラス（フルグライト）のでき方。雷が砂に落ちると、砂が一瞬で溶けて固まる（実在の閃電岩）。
 * 避雷針に落ちたときは、避雷針の下の砂がなる（避雷針を砂の上に立てておけば、雷雨のたびに少しずつ集まる）。
 * ケラウノス放電塔の人工の雷も同じように砂を溶かす（空から本物の雷は落とさない）。
 */
public final class Fulgurite {
    private Fulgurite() {}

    private static Block fulgurite;
    private static SoundEvent formationSound;

    public static void register(java.util.List<Item> items) {
        var blockId = SinguloFabric.id("fulgurite_block");
        fulgurite = Registry.register(BuiltInRegistries.BLOCK, blockId,
                new Block(BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(0.8F).sound(SoundType.GLASS)));
        items.add(Registry.register(BuiltInRegistries.ITEM, blockId, new BlockItem(fulgurite, new Item.Properties()) {
            @Override public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context,
                    java.util.List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
                super.appendHoverText(stack, context, tooltip, flag);
                SinguloItem.addStageLine(tooltip, 3);
            }
        }));
        items.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("fulgurite"), new SinguloItem(new Item.Properties(), 3, false)));
        var soundId = SinguloFabric.id("fulgurite.form");
        formationSound = Registry.register(BuiltInRegistries.SOUND_EVENT, soundId, SoundEvent.createVariableRangeEvent(soundId));
        // LightningBolt is a non-saveable vanilla entity, so load is the actual arrival event.
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof LightningBolt bolt) strike(level, bolt.blockPosition());
        });
    }

    /** strikeAt に雷が落ちた。避雷針ならその下、そうでなければ真下の砂を雷ガラス塊にする。作ったら true。 */
    public static boolean strike(ServerLevel level, BlockPos strikeAt) {
        if (fulgurite == null) return false;
        BlockPos p = strikeAt;
        for (int i = 0; i < 2 && !level.getBlockState(p).is(Blocks.LIGHTNING_ROD) && level.getBlockState(p).isAir(); i++) {
            p = p.below();
        }
        // 避雷針（重ねてあってもよい）の根元へ
        while (level.getBlockState(p).is(Blocks.LIGHTNING_ROD)) {
            p = p.below();
        }
        BlockState base = level.getBlockState(p);
        if (!base.is(BlockTags.SAND)) {
            return false;
        }
        level.setBlockAndUpdate(p, fulgurite.defaultBlockState());
        level.playSound(null, p, formationSound, net.minecraft.sounds.SoundSource.BLOCKS, 1.2F, 1.0F);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 20, 0.4, 0.2, 0.4, 0.2);
        return true;
    }

}
