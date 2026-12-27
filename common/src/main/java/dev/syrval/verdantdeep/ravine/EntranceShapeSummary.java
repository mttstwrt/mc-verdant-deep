package dev.syrval.verdantdeep.ravine;

/**
 * One shape in the slope of a hole's entrance bowl as an audit sees it (see {@code AbyssAuditCommand}). {@code (x, y, z)} is its
 * middle on the slope as it would be without shapes, {@code across} its width along the slope, {@code along} its length up it
 * and {@code height} how far an outcrop stands out, a slump sinks or a step drops, all in blocks as they were drawn.
 */
public record EntranceShapeSummary(
        double holeX, double holeZ, int index, String kind, int x, int y, int z, int across, int along, double height) {}
