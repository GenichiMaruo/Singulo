package io.github.genichimaruo.singulo.astro;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 宇宙の記録（0.26.0。ワールドに保存）。天文観測所が観測して集める。1つの int のビットで持つ:
 * <ul>
 * <li>0〜4: 銀河の形（{@link io.github.genichimaruo.singulo.genesis.GalaxyTraits} の渦巻・棒渦巻・楕円・環・不規則）</li>
 * <li>5: 大きな銀河（ネザースターで育てた銀河）</li>
 * <li>6〜13: 月の満ち欠け（満月から順に8つ）</li>
 * <li>14: 重力波（観測所が動いているあいだに、どこかの創世炉で銀河が生まれた）</li>
 * </ul>
 * 観測した銀河の種も目録に残す（{@link #CATALOG_MAX} まで。古いものから消える）。
 */
public class SpaceRecords extends SavedData {
    private static final net.minecraft.world.level.saveddata.SavedDataType<SpaceRecords> TYPE =
            io.github.genichimaruo.singulo.compat.LegacySavedDataTypes.create("singulo_space_records", SpaceRecords::new, SpaceRecords::load, SpaceRecords::save);
    static final String NAME = "singulo_space_records";
    public static final int FORMS = 5, GRAND = 5, MOON = 6, MOON_PHASES = 8, GRAVITY_WAVE = 14, COUNT = 15;
    public static final int CATALOG_MAX = 64;

    private int bits;
    private final List<Long> catalog = new ArrayList<>();

    public static SpaceRecords get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public boolean has(int record) {
        return record >= 0 && record < COUNT && (bits & (1 << record)) != 0;
    }

    public int bits() {
        return bits;
    }

    public int count() {
        return Integer.bitCount(bits & ((1 << COUNT) - 1));
    }

    /** 記録を足す。新しい記録なら true。 */
    public boolean add(int record) {
        if (record < 0 || record >= COUNT || has(record)) return false;
        bits |= 1 << record;
        setDirty();
        return true;
    }

    public boolean catalogued(long seed) {
        return catalog.contains(seed);
    }

    /** 銀河の種を目録に足す。新しければ true。 */
    public boolean catalogue(long seed) {
        if (catalog.contains(seed)) return false;
        catalog.add(seed);
        while (catalog.size() > CATALOG_MAX) catalog.remove(0);
        setDirty();
        return true;
    }

    public int catalogSize() {
        return catalog.size();
    }

    /** 銀河の5つの形をみな記録したか。 */
    public boolean formsComplete() {
        return (bits & 0b11111) == 0b11111;
    }

    /** 星界の誘引触媒が使えるか（銀河の5つの形と重力波を記録した）。 */
    public boolean stellarReady() {
        return formsComplete() && has(GRAVITY_WAVE);
    }

    /** 形の記録の名前に使う、銀河の形の ID（galaxy.singulo.form.*）。 */
    public static final String[] FORM_IDS = {"spiral", "barred", "elliptical", "ring", "irregular"};

    /** 記録の名前。 */
    public static Component name(int record) {
        if (record >= 0 && record < FORMS) {
            return Component.translatable("gui.singulo.observatory.record.form", Component.translatable("galaxy.singulo.form." + FORM_IDS[record]));
        }
        if (record >= MOON && record < MOON + MOON_PHASES) {
            return Component.translatable("gui.singulo.observatory.record.moon", Component.translatable("gui.singulo.observatory.moon." + (record - MOON)));
        }
        return Component.translatable("gui.singulo.observatory.record." + record);
    }

    /** 新しい記録を知らせる文。 */
    static Component announce(int record) {
        return Component.translatable("message.singulo.observatory.new_record", name(record)).withStyle(ChatFormatting.AQUA);
    }

    /**
     * どこかの創世炉で銀河が生まれたとき（{@link io.github.genichimaruo.singulo.genesis.GenesisGalaxies#add}）。
     * 動いている天文観測所が読み込まれていれば、重力波を記録して、その近くの人に知らせる。
     */
    public static void onGalaxyBorn(MinecraftServer server) {
        List<ObservatoryBlockEntity> listening = ObservatoryBlockEntity.listening(server);
        if (listening.isEmpty()) return;
        if (get(server).add(GRAVITY_WAVE)) {
            for (ObservatoryBlockEntity be : listening) {
                be.tellNearby(announce(GRAVITY_WAVE));
            }
        }
    }

    private static SpaceRecords load(CompoundTag tag, HolderLookup.Provider registries) {
        SpaceRecords data = new SpaceRecords();
        data.bits = tag.getIntOr("bits", 0) & ((1 << COUNT) - 1);
        for (long seed : tag.getLongArray("catalog").orElseGet(() -> new long[0])) {
            if (!data.catalog.contains(seed)) data.catalog.add(seed);
        }
        while (data.catalog.size() > CATALOG_MAX) data.catalog.remove(0);
        return data;
    }

    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("bits", bits);
        tag.putLongArray("catalog", catalog.stream().mapToLong(Long::longValue).toArray());
        return tag;
    }
}
