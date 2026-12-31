package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.compat.LegacySavedDataTypes;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import io.github.genichimaruo.singulo.world.WorldRecord;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

/** 1.21.1 以前の保存データの取り込み（LegacySavedDataTypes）。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class LegacySavedDataGameTests {
    /** ワールドの更新で動かされずに残った、1.21.1 の置き場所のファイルを見つける。 */
    @GameTest(template = "empty")
    public static void legacyFilesAreFoundWhereTheUpgradeLeavesThem(GameTestHelper helper) throws IOException {
        Path world = Files.createTempDirectory("singulo_legacy");
        try {
            for (var place : List.of(java.util.Map.entry(Level.OVERWORLD, "data"), java.util.Map.entry(Level.NETHER, "DIM-1/data"),
                    java.util.Map.entry(Level.END, "DIM1/data"))) {
                helper.assertTrue(LegacySavedDataTypes.legacyFile(world, place.getKey(), "singulo_wormholes") == null, "Found a file in an empty world");
                Path file = Files.createDirectories(world.resolve(place.getValue())).resolve("singulo_wormholes.dat");
                Files.createFile(file);
                helper.assertTrue(file.equals(LegacySavedDataTypes.legacyFile(world, place.getKey(), "singulo_wormholes")), "Not found: " + file);
            }
        } finally {
            org.apache.commons.io.FileUtils.deleteDirectory(world.toFile());
        }
        helper.succeed();
    }

    /** ワールドの data に残った 1.21.1 のファイルから、中身を引き継ぐ。壊れていたら、作り直してよい物だけ空から始める。 */
    @GameTest(template = "empty")
    public static void legacyWorldDataIsImportedOnce(GameTestHelper helper) throws IOException {
        var level = helper.getLevel().getServer().overworld();
        String name = "singulo_test_legacy_record";
        Path file = Files.createDirectories(level.getServer().getWorldPath(LevelResource.ROOT).resolve("data")).resolve(name + ".dat");
        var strict = LegacySavedDataTypes.create(name, WorldRecord::new, WorldRecord::load, WorldRecord::save);
        var lenient = LegacySavedDataTypes.createOrReset(name, WorldRecord::new, WorldRecord::load, WorldRecord::save);
        try {
            WorldRecord old = new WorldRecord();
            old.open("1.0.0", "1.0.0-rc3");
            CompoundTag root = new CompoundTag();
            root.put("data", old.save(new CompoundTag(), level.registryAccess()));
            NbtIo.writeCompressed(root, file);
            WorldRecord imported = strict.factory().create(level);
            helper.assertTrue(imported.openedWith("1.0.0") && imported.before().equals("1.0.0-rc3") && imported.isDirty(), "The old record was not imported");

            Files.writeString(file, "broken");
            helper.assertTrue(lenient.factory().create(level).versions().isEmpty(), "A broken record was not replaced");
            boolean refused = false;
            try {
                strict.factory().create(level);
            } catch (IllegalStateException expected) {
                refused = true;
            }
            helper.assertTrue(refused, "Broken data was silently reset");
        } finally {
            Files.deleteIfExists(file);
        }
        helper.succeed();
    }
}
