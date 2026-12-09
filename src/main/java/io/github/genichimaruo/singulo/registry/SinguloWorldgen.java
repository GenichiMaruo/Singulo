package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.nature.MeteorCraterPiece;
import io.github.genichimaruo.singulo.nature.MeteorCraterStructure;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 地形に描き込む構造物（隕石クレーター）の種類と部品。 */
public final class SinguloWorldgen {
    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, Singulo.MODID);
    public static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, Singulo.MODID);

    public static final DeferredHolder<StructureType<?>, StructureType<MeteorCraterStructure>> METEOR_CRATER =
            STRUCTURE_TYPES.register("meteor_crater", () -> () -> MeteorCraterStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> METEOR_CRATER_PIECE =
            PIECES.register("meteor_crater", () -> MeteorCraterPiece::new);

    /** 小規模地表イベント遺構: 軌道落下ポッド／墜落衛星（0.26.0 Phase 6）。 */
    public static final DeferredHolder<StructureType<?>, StructureType<io.github.genichimaruo.singulo.ruin.OrbitalDropPodStructure>> ORBITAL_DROP_POD =
            STRUCTURE_TYPES.register("orbital_drop_pod", () -> () -> io.github.genichimaruo.singulo.ruin.OrbitalDropPodStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> ORBITAL_DROP_POD_PIECE =
            PIECES.register("orbital_drop_pod", () -> io.github.genichimaruo.singulo.ruin.OrbitalDropPodPiece::new);

    /** 地下の遺構: 中の構造物（jigsaw）を、近くの古代都市・試練の間・ほかの遺構を避けて置く。 */
    public static final DeferredHolder<StructureType<?>, StructureType<io.github.genichimaruo.singulo.ruin.AvoidingStructure>> AVOIDING =
            STRUCTURE_TYPES.register("avoiding", () -> () -> io.github.genichimaruo.singulo.ruin.AvoidingStructure.CODEC);

    /** 地上の遺構: 中の構造物（jigsaw）を置いたあと、建物の四隅やすき間に残った地面を取り除き、周りをならす。 */
    public static final DeferredHolder<StructureType<?>, StructureType<io.github.genichimaruo.singulo.ruin.GradedStructure>> GRADED =
            STRUCTURE_TYPES.register("graded", () -> () -> io.github.genichimaruo.singulo.ruin.GradedStructure.CODEC);

    /** 地下アンドロイド研究所（部屋の型紙をランダムに並べる）と、その部品。 */
    public static final DeferredHolder<StructureType<?>, StructureType<io.github.genichimaruo.singulo.ruin.lab.LabStructure>> ANDROID_LAB =
            STRUCTURE_TYPES.register("android_lab", () -> () -> io.github.genichimaruo.singulo.ruin.lab.LabStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> LAB_HULL =
            PIECES.register("lab_hull", () -> io.github.genichimaruo.singulo.ruin.lab.LabPieces.Hull::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> LAB_ROOM =
            PIECES.register("lab_room", () -> io.github.genichimaruo.singulo.ruin.lab.LabPieces.Room::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> LAB_CORRIDOR =
            PIECES.register("lab_corridor", () -> io.github.genichimaruo.singulo.ruin.lab.LabPieces.Corridor::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> LAB_DOOR =
            PIECES.register("lab_door", () -> io.github.genichimaruo.singulo.ruin.lab.LabPieces.Doors::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> LAB_ACCESS =
            PIECES.register("lab_access", () -> io.github.genichimaruo.singulo.ruin.lab.LabPieces.AccessShaft::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> LAB_ENTRANCE =
            PIECES.register("lab_entrance", () -> io.github.genichimaruo.singulo.ruin.lab.LabPieces.Entrance::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> LAB_SHAFT =
            PIECES.register("lab_shaft", () -> io.github.genichimaruo.singulo.ruin.lab.LabPieces.Shaft::new);

    private SinguloWorldgen() {}
}
