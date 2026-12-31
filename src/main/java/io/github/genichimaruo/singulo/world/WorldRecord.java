package io.github.genichimaruo.singulo.world;

import io.github.genichimaruo.singulo.Singulo;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.ModMismatchEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

/**
 * このワールドを、どの版の Singulo で開いてきたかの記録（data/singulo/singulo_world.dat）。後の版が「1.0.0 で開かれたワールドか」を確かめたり、
 * 保存形式の変換が要るかを決めたりするのに使う。level.dat にも版は残るが、最後に保存したものだけで、開くたびに上書きされる。
 *
 * <p>ワールド全体の目印なので、ブロックやアンドロイドの中身が今の形式かどうかは分からない。訪れていないチャンクは、古い形式のまま残る。
 */
public final class WorldRecord extends SavedData {
    /** 今の保存形式。保存したデータの意味を変えたときだけ1つ上げ、{@link #open} で前の形式から変換する。 */
    public static final int FORMAT = 1;

    private int format = FORMAT;
    /** 記録を始める前に、最後にこのワールドを保存した版（1.0.0 より前のワールドだけ。分からなければ空）。 */
    private String before = "";
    /** 最後に開いた版。 */
    private String last = "";
    /** 開いたことのある版（初めて開いた順）。 */
    private final Set<String> versions = new LinkedHashSet<>();

    private static final net.minecraft.world.level.saveddata.SavedDataType<WorldRecord> TYPE =
        io.github.genichimaruo.singulo.compat.LegacySavedDataTypes.createOrReset("singulo_world", WorldRecord::new, WorldRecord::load, WorldRecord::save);

    public static WorldRecord get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    /** このワールドを、その版で開いたことがあるか（例: "1.0.0"）。 */
    public boolean openedWith(String version) {
        return versions.contains(version);
    }

    public List<String> versions() {
        return List.copyOf(versions);
    }

    public String before() {
        return before;
    }

    public int format() {
        return format;
    }

    /** version で開いたことを書き足す。previous は、記録がまだないワールドを前に保存した版（分からなければ空）。 */
    public void open(String version, String previous) {
        if (versions.isEmpty()) {
            before = previous;
        } else if (madeByNewer(version)) {
            Singulo.LOGGER.warn("This world was last opened with Singulo {} (save format {}), which is newer than {} (save format {}). "
                    + "Things saved by the newer version may be lost", last, format, version, FORMAT);
        }
        // 保存形式を上げたら、ここで format から順に変換する。古い版で開き直すと format は戻るので、変換は二度行っても同じ結果にする
        if (versions.add(version) || format != FORMAT || !last.equals(version)) {
            format = FORMAT;
            last = version;
            setDirty();
        }
    }

    /** 最後に、version より新しい版で開かれたか。 */
    public boolean madeByNewer(String version) {
        return format > FORMAT || !last.isEmpty() && new DefaultArtifactVersion(last).compareTo(new DefaultArtifactVersion(version)) > 0;
    }

    // ------------------------------------------------------------------ 開くとき

    /** これから読み込むワールドと、それを最後に保存した版。開く途中でやめて別のワールドを開くこともあるので、場所と一緒に覚える。 */
    private record Previous(Path world, String version) {}

    @Nullable
    private static volatile Previous previous;

    /** level.dat の版が今と違うワールドを開こうとしている（まだサーバーはない）。 */
    public static void onMismatch(ModMismatchEvent event) {
        var version = event.getPreviousVersion(Singulo.MODID);
        remember(event.getLevelDirectory().path(), version == null ? "" : version.toString());
    }

    public static void remember(Path world, String version) {
        previous = new Previous(world.toAbsolutePath().normalize(), version);
    }

    /** 覚えておいた版を取り出す（一度だけ。ほかのワールドの物なら空）。 */
    public static String recall(Path world) {
        Previous known = previous;
        previous = null;
        return known != null && known.world().equals(world.toAbsolutePath().normalize()) ? known.version() : "";
    }

    /** 地上を読み込んだ直後（チャンクやブロックを読み込む前）に書き足す。途中で落ちても残るように、すぐ保存する。 */
    public static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getServer().overworld() != level) {
            return;
        }
        WorldRecord record = get(level.getServer());
        record.open(ModList.get().getModContainerById(Singulo.MODID).orElseThrow().getModInfo().getVersion().toString(),
                recall(level.getServer().getWorldPath(LevelResource.ROOT)));
        if (record.isDirty()) {
            level.getDataStorage().saveAndJoin();
        }
        Singulo.LOGGER.info("World opened with Singulo {} (save format {}, before the record: {})", record.versions, record.format,
                record.before.isEmpty() ? "-" : record.before);
    }

    // ------------------------------------------------------------------ 保存

    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("format", format);
        tag.putString("before", before);
        tag.putString("last", last);
        ListTag list = new ListTag();
        versions.forEach(version -> list.add(StringTag.valueOf(version)));
        tag.put("versions", list);
        return tag;
    }

    public static WorldRecord load(CompoundTag tag, HolderLookup.Provider registries) {
        WorldRecord record = new WorldRecord();
        record.format = tag.getIntOr("format", 0);
        record.before = tag.getStringOr("before", "");
        record.last = tag.getStringOr("last", "");
        ListTag list = tag.getListOrEmpty("versions");
        for (int i = 0; i < list.size(); i++) {
            record.versions.add(list.getStringOr(i, ""));
        }
        return record;
    }
}
