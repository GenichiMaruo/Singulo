package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.android.work.ProcedureStep;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class AndroidRanchGameTests {
    private static final BlockPos CENTER = new BlockPos(3, 1, 3);

    @GameTest(template = "empty")
    public static void cullingUsesTendableCountsAndEncounterOrder(GameTestHelper h) {
        var level = h.getLevel();
        var android = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        var goal = new AndroidWorkGoal(android);
        var center = h.absolutePos(CENTER);
        var pen = new AABB(center).inflate(2, 1, 2);
        var cow = h.spawn(EntityType.COW, CENTER);
        var other = h.spawn(EntityType.COW, CENTER);
        var pig = h.spawn(EntityType.PIG, CENTER);
        h.spawn(EntityType.COW, CENTER).setBaby(true);
        h.spawn(EntityType.COW, CENTER).setCustomName(Component.literal("Keep"));
        h.spawn(EntityType.COW, CENTER).setLeashedTo(pig, false);
        var keepTwo = new ProcedureStep(ProcedureStep.CULL, center, null, ItemStack.EMPTY, 2);
        var keepOne = new ProcedureStep(ProcedureStep.CULL, center, null, ItemStack.EMPTY, 1);
        h.assertTrue(goal.selectRanchTarget(level, keepTwo, pen) == null, "Only two tendable adults of the same type count");

        var first = level.getEntitiesOfClass(Animal.class, pen, a -> a == cow || a == other).getFirst();
        h.assertTrue(goal.selectRanchTarget(level, keepOne, pen) == first, "Equal distances must retain the first animal");
        goal.skipRanchTarget(first);
        var next = first == cow ? other : cow;
        h.assertTrue(goal.selectRanchTarget(level, keepOne, pen) == next, "Skipped animals count toward the limit but cannot be chosen");
        next.setPos(h.absolutePos(new BlockPos(7, 1, 3)).getCenter());
        h.assertTrue(goal.selectRanchTarget(level, keepOne, pen) == null, "Moving out must update the count immediately");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void breedingUsesLivingCountsAndOtherPartners(GameTestHelper h) {
        var level = h.getLevel();
        var android = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        var goal = new AndroidWorkGoal(android);
        var center = h.absolutePos(CENTER);
        var pen = new AABB(center).inflate(2, 1, 2);
        var cow = h.spawn(EntityType.COW, CENTER);
        h.spawn(EntityType.PIG, CENTER);
        var wheat = new ItemStack(Items.WHEAT);
        var breed = new ProcedureStep(ProcedureStep.BREED, center, null, wheat, 3);
        h.assertTrue(goal.selectRanchTarget(level, breed, pen) == null, "A single cow cannot act as its own partner");

        var partner = h.spawn(EntityType.COW, CENTER);
        partner.setCustomName(Component.literal("Partner"));
        partner.setInLove(null);
        var calf = h.spawn(EntityType.COW, CENTER);
        calf.setBaby(true);
        h.assertTrue(goal.selectRanchTarget(level, breed, pen) == null, "Calves count toward the breeding limit");
        calf.discard();
        h.assertTrue(goal.selectRanchTarget(level, breed, pen) == cow, "A named cow in love may be a partner");
        cow.setPos(h.absolutePos(new BlockPos(7, 1, 3)).getCenter());
        h.assertTrue(goal.selectRanchTarget(level, breed, pen) == cow, "An existing target outside the pen can use its sole partner inside");
        var wrongFeed = new ProcedureStep(ProcedureStep.BREED, center, null, new ItemStack(Items.CARROT), 3);
        h.assertTrue(goal.selectRanchTarget(level, wrongFeed, pen) == null, "The remembered cow cannot breed on carrots");
        h.assertTrue(goal.selectRanchTarget(level, breed, pen) == null, "New targets must be in the pen and tendable");
        h.succeed();
    }
}
