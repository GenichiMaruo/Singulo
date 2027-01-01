package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloBlockItem;
import io.github.genichimaruo.singulo.ruin.AnomalyEmitterBlock.Field;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AnomalyEmitterGameTests implements ModInitializer, FabricGameTest {
    private static final BlockPos FLOOR = new BlockPos(3, 0, 3);
    private static AnomalyEmitterBlock block;

    @Override
    public void onInitialize() {
        if (!Boolean.getBoolean("singulo.fabric.anomalyEmitter")) throw new IllegalStateException("Isolated server only");
        var id = SinguloFabric.id("anomaly_emitter");
        block = Registry.register(BuiltInRegistries.BLOCK, id, new AnomalyEmitterBlock(
                BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(-1.0F, 3_600_000.0F)
                        .noLootTable().sound(SoundType.STONE).lightLevel(s -> 8)));
        Registry.register(BuiltInRegistries.ITEM, id, new SinguloBlockItem(block, new Item.Properties(), 1));
        AnomalyEmitterBlock.TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(AnomalyEmitterBlockEntity::new, block).build());
    }

    private static void place(GameTestHelper h, Field field) {
        h.setBlock(FLOOR, block.defaultBlockState().setValue(AnomalyEmitterBlock.FIELD, field));
        var pos = h.absolutePos(FLOOR);
        h.assertTrue(h.getLevel().getBlockEntity(pos) instanceof AnomalyEmitterBlockEntity be
                && be.getType() == AnomalyEmitterBlock.TYPE && be.getBlockState().getValue(AnomalyEmitterBlock.FIELD) == field
                && be.area().equals(new AABB(Vec3.atLowerCornerOf(pos.offset(-2, 1, -2)),
                        Vec3.atLowerCornerOf(pos.offset(3, 8, 3)))), "Wrong emitter state or bounds");
    }

    private static Pig pig(GameTestHelper h, BlockPos at) {
        Pig pig = h.spawn(EntityType.PIG, at);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        return pig;
    }

    private static void effect(GameTestHelper h, LivingEntity entity, Holder<MobEffect> type, int amplifier) {
        var effect = entity.getEffect(type);
        h.assertTrue(effect != null && effect.getAmplifier() == amplifier && effect.getDuration() == 10
                && effect.isAmbient() && !effect.isVisible() && effect.showIcon(), "Wrong effect " + type + ": " + effect);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void anomalyFourModesAndHeavyVelocity(GameTestHelper h) {
        h.assertTrue(block.defaultBlockState().getValue(AnomalyEmitterBlock.FIELD) == Field.LIFT, "Default field");
        for (var field : Field.values()) {
            place(h, field);
            Pig target = pig(h, FLOOR.above());
            AnomalyEmitterBlockEntity.apply(target, field);
            switch (field) {
                case LIFT -> effect(h, target, MobEffects.LEVITATION, 1);
                case SLOW -> {
                    effect(h, target, MobEffects.MOVEMENT_SLOWDOWN, 2);
                    effect(h, target, MobEffects.DIG_SLOWDOWN, 1);
                }
                case FAST -> {
                    effect(h, target, MobEffects.MOVEMENT_SPEED, 1);
                    effect(h, target, MobEffects.DIG_SPEED, 0);
                }
                case HEAVY -> {
                    effect(h, target, MobEffects.MOVEMENT_SLOWDOWN, 1);
                    target.setOnGround(true);
                    target.setDeltaMovement(0.25, 0, -0.5);
                    target.hurtMarked = false;
                    AnomalyEmitterBlockEntity.apply(target, field);
                    h.assertTrue(target.getDeltaMovement().equals(new Vec3(0.25, 0, -0.5)) && !target.hurtMarked,
                            "Grounded actor received a pull");
                    target.setOnGround(false);
                    for (double initial : new double[]{0.75, -0.25}) {
                        target.setDeltaMovement(0.25, initial, -0.5);
                        target.hurtMarked = false;
                        AnomalyEmitterBlockEntity.apply(target, field);
                        var v = target.getDeltaMovement();
                        h.assertTrue(v.x == 0.25 && v.z == -0.5 && target.hurtMarked
                                && Math.abs(v.y - (initial > 0 ? 0.11 : -0.34)) < 1e-8, "Airborne pull " + v);
                    }
                }
            }
            target.discard();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60)
    public void anomalyRealTicksExpireWithoutClearingOtherEffects(GameTestHelper h) {
        var target = pig(h, FLOOR.above());
        var speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        var base = speed.getBaseValue();
        var modifiers = Set.copyOf(speed.getModifiers());
        var outside = pig(h, FLOOR.above().east(3));
        outside.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 3));
        var stronger = pig(h, FLOOR.above().north());
        stronger.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 3));
        place(h, Field.FAST);
        // Sample consecutive ticks. Measure the interval from the observed refresh, not from test startup.
        int[] previous = {0}, pulses = {0};
        long[] last = {-1};
        for (int t = 2; t <= 19; t++) {
            h.runAtTickTime(t, () -> {
                var boost = target.getEffect(MobEffects.MOVEMENT_SPEED);
                int left = boost == null ? 0 : boost.getDuration();
                if (previous[0] > 0 && left > previous[0]) {
                    long now = h.getLevel().getGameTime();
                    h.assertTrue(left == 10 && (last[0] < 0 || now - last[0] == 4), "Unexpected refresh interval");
                    last[0] = now;
                    pulses[0]++;
                }
                previous[0] = left;
            });
        }
        h.runAtTickTime(20, () -> {
            h.assertTrue(pulses[0] >= 3 && target.hasEffect(MobEffects.DIG_SPEED), "No recurring real ticker");
            h.assertTrue(!outside.hasEffect(MobEffects.DIG_SPEED) && stronger.hasEffect(MobEffects.DIG_SPEED),
                    "Incorrect area selection");
            target.setPos(Vec3.atBottomCenterOf(h.absolutePos(FLOOR.above().west(3))));
            stronger.setPos(Vec3.atBottomCenterOf(h.absolutePos(FLOOR.above().south(3))));
            h.assertTrue(target.hasEffect(MobEffects.MOVEMENT_SPEED), "Exit forcibly cleared speed");
        });
        h.runAtTickTime(34, () -> {
            h.assertTrue(!target.hasEffect(MobEffects.MOVEMENT_SPEED) && !target.hasEffect(MobEffects.DIG_SPEED)
                    && speed.getBaseValue() == base && modifiers.equals(speed.getModifiers()), "Leaked speed modifier");
            for (var actor : new Pig[]{outside, stronger}) {
                var own = actor.getEffect(MobEffects.MOVEMENT_SPEED);
                h.assertTrue(own != null && own.getAmplifier() == 3 && !actor.hasEffect(MobEffects.DIG_SPEED),
                        "External effect changed or emitter effect leaked");
            }
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void anomalyVanillaOnlyGravityFixture(GameTestHelper h) {
        var tag = AnomalyEmitterBlockEntity.GRAVITY_IMMUNE;
        var expected = Set.of(EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.WARDEN,
                EntityType.ELDER_GUARDIAN, EntityType.ENDERMAN, EntityType.SHULKER);
        h.assertTrue(BuiltInRegistries.ENTITY_TYPE.getTag(tag).orElseThrow().size() == 6
                && expected.stream().allMatch(type -> type.is(tag)) && !EntityType.PIG.is(tag), "Vanilla subset changed");
        var enderman = h.spawn(EntityType.ENDERMAN, FLOOR.above());
        enderman.setNoAi(true);
        enderman.setOnGround(false);
        enderman.setDeltaMovement(0, 0.5, 0);
        AnomalyEmitterBlockEntity.apply(enderman, Field.LIFT);
        AnomalyEmitterBlockEntity.apply(enderman, Field.HEAVY);
        h.assertTrue(!enderman.hasEffect(MobEffects.LEVITATION) && !enderman.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                && enderman.getDeltaMovement().y == 0.5, "Tagged actor affected by gravity");
        AnomalyEmitterBlockEntity.apply(enderman, Field.SLOW);
        effect(h, enderman, MobEffects.DIG_SLOWDOWN, 1);
        AnomalyEmitterBlockEntity.apply(enderman, Field.FAST);
        effect(h, enderman, MobEffects.DIG_SPEED, 0);
        h.succeed();
    }

    private static ServerPlayer actor(GameTestHelper h, GameType mode, BlockPos at) {
        var level = h.getLevel();
        var id = UUID.randomUUID();
        var profile = new GameProfile(id, "field-" + id.toString().substring(0, 8));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(mode);
        player.setPos(Vec3.atBottomCenterOf(h.absolutePos(at)));
        return player;
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 40)
    public void anomalyFlightAndSpectatorSelection(GameTestHelper h) {
        var watcher = actor(h, GameType.SPECTATOR, FLOOR.above().east());
        var flyer = actor(h, GameType.CREATIVE, FLOOR.above().west());
        flyer.getAbilities().flying = true;
        var control = pig(h, FLOOR.above());
        place(h, Field.LIFT);
        h.runAtTickTime(7, () -> {
            h.assertTrue(watcher.isSpectator() && flyer.getAbilities().flying && control.hasEffect(MobEffects.LEVITATION)
                    && !watcher.hasEffect(MobEffects.LEVITATION) && !flyer.hasEffect(MobEffects.LEVITATION),
                    "Gravity selection");
            place(h, Field.SLOW);
        });
        h.runAtTickTime(14, () -> {
            var be = (AnomalyEmitterBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(FLOOR));
            h.assertTrue(watcher.isAlive() && be.area().intersects(watcher.getBoundingBox())
                    && flyer.hasEffect(MobEffects.DIG_SLOWDOWN) && !watcher.hasEffect(MobEffects.DIG_SLOWDOWN),
                    "Time field must affect flying players but exclude spectators");
            h.succeed();
        });
    }
}
