package dev.syrval.verdantdeep.ravine;

/**
 * One large shape of a hole's wall as an audit sees it (see {@code AbyssAuditCommand}), measured in blocks over the stretch where
 * it moves the wall by a block or more. {@code (x, y, z)} is the middle of that stretch on the wall as it would be without shapes,
 * {@code width} its widest round the wall, {@code height} its tallest up the wall and {@code depth} the furthest it moves the
 * wall, sideways: for an alcove, from the wall round its opening to its back. {@code floor} is the lowest open block of an
 * alcove and the open block on a shelf's top; for a rib and an overhang it is their lowest block.
 */
public record WallShapeSummary(
        double holeX, double holeZ, int index, String kind, int x, int y, int z, int width, int height, double depth, int floor) {}
