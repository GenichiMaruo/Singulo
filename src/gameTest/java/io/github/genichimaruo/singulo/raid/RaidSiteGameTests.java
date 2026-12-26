package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RaidSiteGameTests {
    @GameTest(setupTicks = 20, template = "empty")
    public static void pendingRaidBeaconDoesNotDismissRaiders(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var raider = SinguloEntities.SABER_ANDROID.get().create(level);
        PendingChunks.check(h, 200_000, p -> {
            raider.joinRaid(GlobalPos.of(level.dimension(), p), 7L, 1, false);
            h.assertTrue(LureBeaconBlockEntity.stillRaiding(level, raider) && LureBeaconBlockEntity.beaconOf(level, raider, true) == null
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "準備中のビーコンを撤去済みと判定した");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void airDefenseSkipsPendingGround(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var mob = EntityType.ZOMBIE.create(level);
        PendingChunks.check(h, 202_000, p -> {
            mob.setPos(p.getCenter());
            h.assertTrue(!DefenseDeviceBlockEntity.airborne(level, mob)
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null, "対空判定で足元を読み込んだ");
        });
        h.succeed();
    }
}
