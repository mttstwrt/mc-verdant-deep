package dev.syrval.verdantdeep.ravine;

import java.util.List;

/**
 * A few blocks of a hole's rim as an audit sees them (see {@code AbyssAuditCommand}): from {@code from} to {@code to} of a turn
 * round the axis, the natural biome read outside it at {@code (x, y, z)} on the ground, the plants that may hang there and
 * whether a curtain of them does. {@code harsh} also counts the ground further out and to either side.
 */
public record RimPlantSummary(
        double holeX, double holeZ, double rim, double from, double to, int x, int y, int z, String biome, float temperature,
        boolean precipitation, boolean harsh, List<String> plants, boolean curtain) {}
