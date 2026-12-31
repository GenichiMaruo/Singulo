package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.world.WorldRecord;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** ワールドを開いた版の記録（WorldRecord）。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class WorldRecordGameTests {
    private static WorldRecord reload(GameTestHelper helper, WorldRecord record) {
        var registries = helper.getLevel().registryAccess();
        return WorldRecord.load(record.save(new CompoundTag(), registries), registries);
    }

    /** rc3 のワールドを 1.0.0 で開き、版を上げていっても、1.0.0 で開いたことが残る。 */
    @GameTest(template = "empty")
    public static void worldRemembersEveryVersionThatOpenedIt(GameTestHelper helper) {
        WorldRecord record = new WorldRecord();
        record.open("1.0.0", "1.0.0-rc3");
        helper.assertTrue(record.isDirty(), "The first opening was not marked for saving");
        record = reload(helper, record);
        helper.assertTrue(record.openedWith("1.0.0") && !record.openedWith("1.0.0-rc3"), "Wrong versions: " + record.versions());
        helper.assertTrue(record.before().equals("1.0.0-rc3") && record.format() == WorldRecord.FORMAT, "The version before the record was lost");

        record.open("1.0.0", "");
        helper.assertTrue(!record.isDirty(), "Opening again with the same version rewrote the record");
        record.open("1.1.0", "1.0.0");
        record = reload(helper, record);
        record.open("1.2.0", "1.1.0");
        record = reload(helper, record);
        helper.assertTrue(record.versions().equals(List.of("1.0.0", "1.1.0", "1.2.0")), "Wrong versions: " + record.versions());
        helper.assertTrue(record.before().equals("1.0.0-rc3"), "A later opening replaced the version before the record: " + record.before());
        helper.succeed();
    }

    /** 新しい版のワールドを古い版で開いたことが分かり、履歴は減らない。 */
    @GameTest(template = "empty")
    public static void worldRecordNoticesOlderVersions(GameTestHelper helper) {
        WorldRecord record = new WorldRecord();
        helper.assertTrue(!record.madeByNewer("1.0.0"), "A new world looked newer");
        record.open("1.10.0", "");
        helper.assertTrue(record.madeByNewer("1.9.0") && record.madeByNewer("1.10.0-rc1"), "An older version was not noticed");
        helper.assertTrue(!record.madeByNewer("1.10.0") && !record.madeByNewer("1.11.0"), "The same or a newer version was reported");
        record.open("1.9.0", "1.10.0");
        helper.assertTrue(record.versions().equals(List.of("1.10.0", "1.9.0")) && !record.madeByNewer("1.9.0"), "Wrong versions: " + record.versions());

        CompoundTag future = record.save(new CompoundTag(), helper.getLevel().registryAccess());
        future.putInt("format", WorldRecord.FORMAT + 1);
        record = WorldRecord.load(future, helper.getLevel().registryAccess());
        helper.assertTrue(record.madeByNewer("1.9.0"), "A newer save format was not noticed");
        helper.succeed();
    }

    /** level.dat の版は、そのワールドを開いたときだけ使う（開くのをやめた別のワールドの版を混ぜない）。 */
    @GameTest(template = "empty", batch = "world_record_previous")
    public static void previousVersionBelongsToItsWorld(GameTestHelper helper) {
        WorldRecord.remember(Path.of("saves", "a"), "0.30.1");
        helper.assertTrue(WorldRecord.recall(Path.of("saves", "b", ".")).isEmpty(), "Another world used the version");
        helper.assertTrue(WorldRecord.recall(Path.of("saves", "a")).isEmpty(), "The version stayed after another world was opened");
        WorldRecord.remember(Path.of("saves", "a"), "0.30.1");
        helper.assertTrue(WorldRecord.recall(Path.of("saves", "a", ".")).equals("0.30.1"), "The world lost its previous version");
        helper.succeed();
    }

    /** 今開いているワールドにも記録があり、権限がなくてもコマンドで見られる。 */
    @GameTest(template = "empty")
    public static void worldCommandShowsTheRecord(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        String version = ModList.get().getModContainerById(Singulo.MODID).orElseThrow().getModInfo().getVersion().toString();
        helper.assertTrue(WorldRecord.get(server).openedWith(version), "This world has no record of " + version);
        List<String> lines = new ArrayList<>();
        CommandSource sink = new CommandSource() {
            @Override public void sendSystemMessage(Component message) { lines.add(message.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        var source = new CommandSourceStack(sink, Vec3.ZERO, Vec2.ZERO, helper.getLevel(), 0, "test", Component.literal("test"), server, null);
        server.getCommands().performPrefixedCommand(source, "singulo world");
        helper.assertTrue(lines.size() == 1 && lines.getFirst().contains(version), "Wrong command output: " + lines);
        helper.succeed();
    }
}
