package dev.syrval.verdantdeep.ravine;

import java.util.List;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The buildings a level puts in its holes besides the ruins, troves and beehives on their discs, which is the city. A hole's falls are
 * planned while its terrain is made, which may be before any chunk has the city's start, so whoever answers works out where it
 * will stand.
 */
@FunctionalInterface
public interface HoleBuildings {
    /** What a carve reads until its level installs the real buildings. */
    HoleBuildings NONE = cell -> List.of();

    /** The box of every piece of the buildings in a cell that holds a hole. Asked once for a cell, from any thread. */
    List<BoundingBox> in(RavineCell cell);
}
