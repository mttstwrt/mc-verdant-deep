package dev.syrval.verdantdeep.compat;

import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.ravine.RavineFootprint;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/**
 * Keeps structures from outside the mod out of a hole's central shaft and its city. A structure is judged piece by piece
 * before it has placed a block, so one in the wall stays, and one that is turned down leaves the ground as it was.
 */
public final class OutsideStructures {
    /** How far from its pieces a structure that adapts the terrain may change it (the game's {@code Beardifier}). */
    private static final int TERRAIN_REACH = 12;
    /**
     * How far under and over the planks of a mineshaft corridor the game still finds ground to stand it on and a roof to hang it
     * from. It looks at a block before it asks whether that was too far, so both are one more than the number in its code.
     */
    static final int FURTHEST_GROUND = 21;
    static final int FURTHEST_ROOF = 51;

    private OutsideStructures() {}

    /**
     * What may generate of a structure that is about to: all of it, the pieces that keep out of every hole's shaft and city, or
     * nothing where what is left would look cut off.
     */
    public static StructureStart fit(StructureStart start, RavineFootprint footprint, RegistryAccess registries) {
        Structure structure = start.getStructure();
        if (footprint == RavineFootprint.NONE || !start.isValid() || structure instanceof CityStructure || structure instanceof DiscRuinsStructure) {
            return start;
        }
        BoundingBox all = start.getBoundingBox();
        // The planks lie one block under a corridor and the longest post ends one block over its ground, so it is this far down.
        BoundingBox furthest = new BoundingBox(all.minX(), all.minY() - FURTHEST_GROUND, all.minZ(), all.maxX(), all.maxY() + FURTHEST_ROOF, all.maxZ());
        if (!footprint.reachesShaft(furthest) && !footprint.reachesCity(furthest)) {
            return start;
        }

        int margin = structure.terrainAdaptation() == TerrainAdjustment.NONE ? 0 : TERRAIN_REACH;
        List<StructurePiece> kept = new ArrayList<>();
        List<StructurePiece> left = new ArrayList<>();
        for (StructurePiece piece : start.getPieces()) {
            boolean reaches = blocksOf(piece, footprint).map(box -> box.inflatedBy(margin))
                    .anyMatch(box -> footprint.reachesShaft(box) || footprint.reachesCity(box));
            (reaches ? left : kept).add(piece);
        }
        if (left.isEmpty()) {
            return start;
        }
        boolean whole = left.contains(start.getPieces().getFirst()) || !endsAnywhere(structure, registries) || looksCutOff(kept, left, footprint);
        VerdantDeep.LOGGER.debug("Left out {} of the {} pieces of {} at {}, which reach into a hole's shaft or city", whole ? "all" : left.size(),
                start.getPieces().size(), registries.registryOrThrow(Registries.STRUCTURE).getKey(structure), start.getChunkPos());
        return whole ? StructureStart.INVALID_START : new StructureStart(structure, start.getChunkPos(), start.getReferences(), new PiecesContainer(kept));
    }

    /** The boxes that hold every block a piece may place. */
    private static Stream<BoundingBox> blocksOf(StructurePiece piece, RavineFootprint footprint) {
        BoundingBox box = piece.getBoundingBox();
        if (piece.getType() != StructurePieceType.MINE_SHAFT_CORRIDOR && piece.getType() != StructurePieceType.MINE_SHAFT_CROSSING) {
            return Stream.of(box);
        }
        // Over a gap both lay planks one block under their box.
        Stream<BoundingBox> floored = Stream.of(new BoundingBox(box.minX(), box.minY() - 1, box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
        return piece.getType() == StructurePieceType.MINE_SHAFT_CROSSING ? floored : Stream.concat(floored, supportsOf(box, footprint));
    }

    // A corridor over open air stands on posts or hangs from chains, at both its sides two blocks in from each of its ends.
    private static Stream<BoundingBox> supportsOf(BoundingBox corridor, RavineFootprint footprint) {
        int alongX = corridor.getXSpan() > corridor.getZSpan() ? 2 : 0;
        int alongZ = 2 - alongX;
        return Stream.of(corridor.minX() + alongX, corridor.maxX() - alongX)
                .flatMap(x -> Stream.of(corridor.minZ() + alongZ, corridor.maxZ() - alongZ).map(z -> new BlockPos(x, corridor.minY() - 1, z)))
                .flatMap(foot -> supportAt(foot, y -> footprint.isOpen(foot.getX(), y, foot.getZ())).stream());
    }

    /**
     * The post or chain at a plank, with the plank, where {@code open} tells the open heights of its column. The game looks down
     * and up a block at a time and builds towards whichever it meets first, or nothing if it meets neither.
     */
    static Optional<BoundingBox> supportAt(BlockPos plank, IntPredicate open) {
        int y = plank.getY();
        if (!open.test(y)) {
            return Optional.empty();
        }
        for (int blocks = 1; blocks <= FURTHEST_ROOF; blocks++) {
            if (blocks <= FURTHEST_GROUND && !open.test(y - blocks)) {
                return Optional.of(new BoundingBox(plank.getX(), y - blocks + 1, plank.getZ(), plank.getX(), y, plank.getZ()));
            }
            if (!open.test(y + blocks)) {
                return Optional.of(new BoundingBox(plank.getX(), y, plank.getZ(), plank.getX(), y + blocks - 1, plank.getZ()));
            }
        }
        return Optional.empty();
    }

    // A tunnel or a street may stop at rock and look as the game made it. A room elsewhere would be left with a doorway to nowhere.
    private static boolean endsAnywhere(Structure structure, RegistryAccess registries) {
        return structure.type() == StructureType.MINESHAFT
                || structure == registries.registryOrThrow(Registries.STRUCTURE).get(BuiltinStructures.ANCIENT_CITY);
    }

    // Whether the kept pieces, the first of which is the structure's start, end in the hole's open air or have come apart.
    private static boolean looksCutOff(List<StructurePiece> kept, List<StructurePiece> left, RavineFootprint footprint) {
        for (StructurePiece piece : left) {
            BoundingBox near = piece.getBoundingBox().inflatedBy(1);
            for (StructurePiece other : kept) {
                if (near.intersects(other.getBoundingBox()) && opensIn(near, other.getBoundingBox(), footprint)) {
                    return true;
                }
            }
        }

        Set<StructurePiece> apart = new HashSet<>(kept);
        var joined = new ArrayDeque<StructurePiece>();
        joined.add(kept.getFirst());
        apart.remove(kept.getFirst());
        while (!joined.isEmpty()) {
            BoundingBox near = joined.remove().getBoundingBox().inflatedBy(1);
            apart.removeIf(piece -> piece.getBoundingBox().intersects(near) && joined.add(piece));
        }
        return !apart.isEmpty();
    }

    private static boolean opensIn(BoundingBox a, BoundingBox b, RavineFootprint footprint) {
        return BlockPos.betweenClosedStream(
                        Math.max(a.minX(), b.minX()), Math.max(a.minY(), b.minY()), Math.max(a.minZ(), b.minZ()),
                        Math.min(a.maxX(), b.maxX()), Math.min(a.maxY(), b.maxY()), Math.min(a.maxZ(), b.maxZ()))
                .anyMatch(pos -> footprint.isOpen(pos.getX(), pos.getY(), pos.getZ()));
    }
}
