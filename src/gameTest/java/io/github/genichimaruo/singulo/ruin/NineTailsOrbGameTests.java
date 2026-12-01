package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class NineTailsOrbGameTests {
    private static NineTails owner(GameTestHelper h) {
        return h.spawn(SinguloEntities.NINE_TAILS.get(), new BlockPos(1, 0, 1));
    }

    @GameTest(template = "empty")
    public static void nineTailsOrbFollowsTheVisibleLine(GameTestHelper h) {
        NineTails boss = owner(h);
        Husk corner = h.spawn(EntityType.HUSK, new BlockPos(2, 0, 6));
        Vec3 from = Vec3.atCenterOf(h.absolutePos(new BlockPos(1, 1, 1)));
        Vec3 motion = Vec3.atCenterOf(h.absolutePos(new BlockPos(6, 1, 6))).subtract(from);
        NineTailsOrb miss = NineTailsOrb.shot(h.getLevel(), boss, from, motion);
        miss.tick();
        h.assertTrue(!miss.isRemoved() && corner.getHealth() == corner.getMaxHealth(), "斜めに飛ぶ弾が軌道の外まで当たった");

        Husk far = h.spawn(EntityType.HUSK, new BlockPos(5, 0, 5));
        Husk near = h.spawn(EntityType.HUSK, new BlockPos(3, 0, 3));
        NineTailsOrb hit = NineTailsOrb.shot(h.getLevel(), boss, from, motion);
        hit.tick();
        h.assertTrue(hit.isRemoved() && near.getHealth() < near.getMaxHealth() && far.getHealth() == far.getMaxHealth(),
                "弾の軌道上で最初の相手に当たらなかった");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void nineTailsOrbRespectsThinCover(GameTestHelper h) {
        NineTails boss = owner(h);
        h.setBlock(new BlockPos(4, 1, 4), Blocks.GLASS_PANE);
        Husk covered = h.spawn(EntityType.HUSK, new BlockPos(4, 0, 5));
        Vec3 from = Vec3.atCenterOf(h.absolutePos(new BlockPos(4, 1, 2)));
        Vec3 motion = Vec3.atCenterOf(h.absolutePos(new BlockPos(4, 1, 6))).subtract(from);
        covered.setPos(covered.position().subtract(motion.normalize().scale(0.3)));
        NineTailsOrb shot = NineTailsOrb.shot(h.getLevel(), boss, from, motion);
        shot.tick();
        h.assertTrue(shot.isRemoved() && covered.getHealth() == covered.getMaxHealth(), "遮蔽物の裏の相手へ弾が届いた");
        h.succeed();
    }
}
